pub mod archive_batch;
pub mod archive_relink;
pub mod audio_mixer;
pub mod brush_tip_cache;
pub mod camera_physics;
pub mod canvas_tools;
pub mod chunk_engine;
pub mod continuous_canvas;
pub mod coop_lan;
pub mod custom_brushes;
pub mod export_engine;
pub mod frame_interp;
pub mod hardware_backend;
pub mod hybrid_renderer;
pub mod i18n;
#[cfg(feature = "android-jni")]
pub mod jni_bridge;
pub mod khq_format;
pub mod krita_brush_engine;
pub mod lan_network;
pub mod lan_vault;
pub mod manga_engine;
pub mod mesh_parser;
pub mod module3_symbols;
pub mod module_orchestrator;
pub mod paper_textures;
pub mod power_perf;
pub mod render_engine;
pub mod rig_skinning;
pub mod simd_blend;
pub mod studio3d_paint;
pub mod texture_decoder;
pub mod timeline_symbol;
pub mod dock_manager;
pub mod keymap_manager;
pub mod mode_engines;
pub mod selection_engine;
pub mod workspace_studio;

#[cfg(feature = "desktop-native")]
pub fn desktop_core_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

#[cfg(feature = "desktop-native")]
pub fn probe_desktop_hardware_summary(supports_vulkan: bool, gl_major: i32, renderer_hint: &str) -> hardware_backend::HardwareCapabilitiesReport {
    hardware_backend::probe_hardware_report(supports_vulkan, gl_major, renderer_hint)
}

#[cfg(feature = "android-jni")]
mod android_jni_exports {
use super::*;
use jni::objects::{JByteArray, JByteBuffer, JClass, JFloatArray, JIntArray, JObject, JString};
use jni::sys::{jboolean, jfloat, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::cell::RefCell;
use std::path::Path;

thread_local! {
    static THREAD_STROKE_RENDERER: RefCell<krita_brush_engine::StrokeRenderer> =
        RefCell::new(krita_brush_engine::StrokeRenderer::new());
}

#[inline]
fn jni_catch<T, F>(default: T, f: F) -> T
where
    F: FnOnce() -> T,
{
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).unwrap_or(default)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePing(
    _env: JNIEnv,
    _cls: JClass,
) -> jboolean {
    jni_catch(JNI_FALSE, || JNI_TRUE)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecodeTextureRgba<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_bytes: JByteArray<'local>,
    ext_hint: JString<'local>,
    out_dims: JIntArray<'local>,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let Ok(bytes) = env.convert_byte_array(&raw_bytes) else {
            return JIntArray::default();
        };
        let hint: String = env.get_string(&ext_hint).map(|s| s.into()).unwrap_or_default();

        let Some(decoded) = texture_decoder::decode_universal_to_argb8(&bytes, &hint) else {
            return JIntArray::default();
        };

        let dims = [
            decoded.width as jint,
            decoded.height as jint,
            if decoded.has_alpha { 1 } else { 0 },
        ];
        let _ = env.set_int_array_region(&out_dims, 0, &dims);

        let Ok(arr) = env.new_int_array(decoded.argb_pixels.len() as i32) else {
            return JIntArray::default();
        };
        let signed: Vec<jint> = decoded.argb_pixels.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&arr, 0, &signed).is_err() {
            return JIntArray::default();
        }
        arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplyPostAaArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_argb: JIntArray<'local>,
    prev_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    mode_id: jint,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JIntArray::default();
        };
        if total == 0 {
            return JIntArray::default();
        }
        let mut src = vec![0i32; total];
        if env.get_int_array_region(&src_argb, 0, &mut src).is_err() {
            return JIntArray::default();
        }
        let prev: Option<Vec<u32>> = if !prev_argb.is_null() {
            let mut p = vec![0i32; total];
            if env.get_int_array_region(&prev_argb, 0, &mut p).is_ok() {
                Some(p.into_iter().map(|v| v as u32).collect())
            } else {
                None
            }
        } else {
            None
        };

        let src_u32: Vec<u32> = src.into_iter().map(|v| v as u32).collect();
        let out_u32 = frame_interp::apply_aa_argb(&src_u32, prev.as_deref(), w, h, mode_id);
        let Ok(out_arr) = env.new_int_array(out_u32.len() as i32) else {
            return JIntArray::default();
        };
        let signed: Vec<jint> = out_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&out_arr, 0, &signed).is_err() {
            return JIntArray::default();
        }
        out_arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeInterpolateFrameArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    prev_argb: JIntArray<'local>,
    next_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    alpha: jfloat,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JIntArray::default();
        };
        if total == 0 {
            return JIntArray::default();
        }
        let mut a = vec![0i32; total];
        let mut b = vec![0i32; total];
        if env.get_int_array_region(&prev_argb, 0, &mut a).is_err()
            || env.get_int_array_region(&next_argb, 0, &mut b).is_err()
        {
            return JIntArray::default();
        }
        let au: Vec<u32> = a.into_iter().map(|v| v as u32).collect();
        let bu: Vec<u32> = b.into_iter().map(|v| v as u32).collect();
        let out_u32 = frame_interp::blend_motion_compensated(&au, &bu, w, h, alpha.clamp(0.0, 1.0));
        let Ok(out_arr) = env.new_int_array(out_u32.len() as i32) else {
            return JIntArray::default();
        };
        let signed: Vec<jint> = out_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&out_arr, 0, &signed).is_err() {
            return JIntArray::default();
        }
        out_arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeNormalizeArchivePath<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_ref: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let input: String = env.get_string(&raw_ref).map(|s| s.into()).unwrap_or_default();
        let norm = archive_relink::normalize_texture_basename(&input);
        env.new_string(norm).unwrap_or_default()
    })
}

/// Clips a 3D quad (4 corners x [x,y,z,u,v] = 20 floats) against camera near-plane (`near_z`)
/// and returns flat `[sx, sy, cam_z, u, v, ...]`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeClipAndProjectStageQuad<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    quad_xyzuv: JFloatArray<'local>,
    yaw_deg: jfloat,
    pitch_deg: jfloat,
    focal: jfloat,
    vp_cx: jfloat,
    vp_cy: jfloat,
    near_z: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let mut raw = [0.0f32; 20];
        if env.get_float_array_region(&quad_xyzuv, 0, &mut raw).is_err() {
            return JFloatArray::default();
        }
        let quad = [
            hybrid_renderer::Vertex3DUv { x: raw[0], y: raw[1], z: raw[2], u: raw[3], v: raw[4] },
            hybrid_renderer::Vertex3DUv { x: raw[5], y: raw[6], z: raw[7], u: raw[8], v: raw[9] },
            hybrid_renderer::Vertex3DUv { x: raw[10], y: raw[11], z: raw[12], u: raw[13], v: raw[14] },
            hybrid_renderer::Vertex3DUv { x: raw[15], y: raw[16], z: raw[17], u: raw[18], v: raw[19] },
        ];
        let Ok(clipped) = hybrid_renderer::clip_quad_near_plane(
            &quad, yaw_deg, pitch_deg, focal, vp_cx, vp_cy, near_z,
        ) else {
            return JFloatArray::default();
        };
        let mut flat = Vec::with_capacity(clipped.len() * 5);
        for vt in clipped {
            flat.push(vt.sx);
            flat.push(vt.sy);
            flat.push(vt.cam_z);
            flat.push(vt.u);
            flat.push(vt.v);
        }
        let Ok(out) = env.new_float_array(flat.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &flat).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeImportArchivePackageToDir<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    archive_bytes: JByteArray<'local>,
    ext_hint: JString<'local>,
    dest_dir_path: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let Ok(bytes) = env.convert_byte_array(&archive_bytes) else {
            return JString::default();
        };
        let hint: String = env.get_string(&ext_hint).map(|s| s.into()).unwrap_or_default();
        let dest_str: String = env.get_string(&dest_dir_path).map(|s| s.into()).unwrap_or_default();
        if dest_str.is_empty() {
            return JString::default();
        }
        match archive_batch::extract_archive_package_to_dir(&bytes, &hint, Path::new(&dest_str)) {
            Ok(manifest) => match serde_json::to_string(&manifest) {
                Ok(json) => env.new_string(json).unwrap_or_default(),
                Err(_) => JString::default(),
            },
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeParseKritaBrushPackage<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_bytes: JByteArray<'local>,
    file_name: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let Ok(bytes) = env.convert_byte_array(&raw_bytes) else {
            return JString::default();
        };
        let name: String = env.get_string(&file_name).map(|s| s.into()).unwrap_or_default();
        match krita_brush_engine::parse_brush_package(&bytes, &name) {
            Ok(list) => match serde_json::to_string(&list) {
                Ok(json) => env.new_string(json).unwrap_or_default(),
                Err(_) => JString::default(),
            },
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStampKritaStrokeArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    points_xyp_flat: JFloatArray<'local>,
    argb_color: jint,
    brush_size: jfloat,
    spacing: jfloat,
    hardness: jfloat,
    flow: jfloat,
    tip_alpha: JByteArray<'local>,
    tip_w: jint,
    tip_h: jint,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 {
            return JNI_FALSE;
        }
        let mut buf_i32 = vec![0i32; total];
        if env.get_int_array_region(&target_argb, 0, &mut buf_i32).is_err() {
            return JNI_FALSE;
        }
        let Ok(pts_len) = env.get_array_length(&points_xyp_flat) else {
            return JNI_FALSE;
        };
        let mut flat_pts = vec![0.0f32; pts_len.max(0) as usize];
        if !flat_pts.is_empty() && env.get_float_array_region(&points_xyp_flat, 0, &mut flat_pts).is_err() {
            return JNI_FALSE;
        }
        let points: Vec<[f32; 3]> = flat_pts
            .chunks_exact(3)
            .map(|c| [c[0], c[1], c[2]])
            .collect();

        let tip_bytes_opt = if !tip_alpha.is_null() && tip_w > 0 && tip_h > 0 {
            env.convert_byte_array(&tip_alpha).ok()
        } else {
            None
        };

        let mut argb_u32: Vec<u32> = buf_i32.into_iter().map(|v| v as u32).collect();
        let tip_tuple = tip_bytes_opt
            .as_ref()
            .map(|b| (b.as_slice(), tip_w as usize, tip_h as usize));
        THREAD_STROKE_RENDERER.with(|cell| {
            if let Ok(mut renderer) = cell.try_borrow_mut() {
                renderer.render_stroke_argb(
                    &mut argb_u32,
                    w,
                    h,
                    &points,
                    argb_color as u32,
                    brush_size,
                    spacing,
                    hardness,
                    1.0,
                    flow,
                    0.0,
                    1.0,
                    tip_tuple,
                );
            } else {
                krita_brush_engine::stamp_krita_stroke_onto_argb(
                    &mut argb_u32,
                    w,
                    h,
                    &points,
                    argb_color as u32,
                    brush_size,
                    spacing,
                    hardness,
                    flow,
                    tip_tuple,
                );
            }
        });

        let out_i32: Vec<i32> = argb_u32.into_iter().map(|v| v as i32).collect();
        if env.set_int_array_region(&target_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStampKritaStrokeDirectBuffer<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_direct: JByteBuffer<'local>,
    width: jint,
    height: jint,
    points_xyp_flat: JFloatArray<'local>,
    argb_color: jint,
    brush_size: jfloat,
    spacing: jfloat,
    hardness: jfloat,
    stroke_opacity: jfloat,
    flow: jfloat,
    angle_deg: jfloat,
    aspect_ratio: jfloat,
    tip_alpha: JByteArray<'local>,
    tip_w: jint,
    tip_h: jint,
    is_rgba_byte_order: jboolean,
    out_dirty_rect: JIntArray<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(pixel_count) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        let Some(required_bytes) = pixel_count.checked_mul(4) else {
            return JNI_FALSE;
        };
        if pixel_count == 0 || target_direct.is_null() {
            return JNI_FALSE;
        }

        let Ok(ptr) = env.get_direct_buffer_address(&target_direct) else {
            return JNI_FALSE;
        };
        let Ok(cap) = env.get_direct_buffer_capacity(&target_direct) else {
            return JNI_FALSE;
        };
        if ptr.is_null() || cap < required_bytes || (ptr as usize) % std::mem::align_of::<u32>() != 0 {
            return JNI_FALSE;
        }

        const MAX_STROKE_FLOATS: usize = 65_536 * 3;
        let Ok(pts_len) = env.get_array_length(&points_xyp_flat) else {
            return JNI_FALSE;
        };
        let safe_pts_len = (pts_len.max(0) as usize).min(MAX_STROKE_FLOATS);
        if safe_pts_len < 3 {
            return JNI_FALSE;
        }
        let mut flat_pts = vec![0.0f32; safe_pts_len];
        if env.get_float_array_region(&points_xyp_flat, 0, &mut flat_pts).is_err() {
            return JNI_FALSE;
        }
        let points: Vec<[f32; 3]> = flat_pts
            .chunks_exact(3)
            .filter(|c| c[0].is_finite() && c[1].is_finite() && c[2].is_finite())
            .map(|c| [c[0], c[1], c[2]])
            .collect();
        if points.is_empty() {
            return JNI_FALSE;
        }

        let tip_bytes_opt = if !tip_alpha.is_null() && tip_w > 0 && tip_h > 0 {
            let expected_tip = (tip_w as usize).checked_mul(tip_h as usize);
            match (expected_tip, env.convert_byte_array(&tip_alpha).ok()) {
                (Some(req), Some(bytes)) if bytes.len() >= req => Some(bytes),
                _ => None,
            }
        } else {
            None
        };
        let tip_tuple = tip_bytes_opt
            .as_ref()
            .map(|b| (b.as_slice(), tip_w as usize, tip_h as usize));

        let raw_argb = argb_color as u32;
        let color_for_mem = if is_rgba_byte_order == JNI_TRUE {
            (raw_argb & 0xFF00_FF00) | ((raw_argb & 0x00FF_0000) >> 16) | ((raw_argb & 0x0000_00FF) << 16)
        } else {
            raw_argb
        };

        // SAFETY: `ptr` is non-null, 4-byte aligned, and `cap >= pixel_count * 4` verified above.
        let target_slice = unsafe { std::slice::from_raw_parts_mut(ptr as *mut u32, pixel_count) };

        let dirty = THREAD_STROKE_RENDERER.with(|cell| {
            if let Ok(mut renderer) = cell.try_borrow_mut() {
                renderer.render_stroke_argb(
                    target_slice,
                    w,
                    h,
                    &points,
                    color_for_mem,
                    brush_size,
                    spacing,
                    hardness,
                    stroke_opacity,
                    flow,
                    angle_deg,
                    aspect_ratio,
                    tip_tuple,
                )
            } else {
                let mut fallback = krita_brush_engine::StrokeRenderer::new();
                fallback.render_stroke_argb(
                    target_slice,
                    w,
                    h,
                    &points,
                    color_for_mem,
                    brush_size,
                    spacing,
                    hardness,
                    stroke_opacity,
                    flow,
                    angle_deg,
                    aspect_ratio,
                    tip_tuple,
                )
            }
        });

        if !out_dirty_rect.is_null() {
            let rect_vals = [
                dirty.min_x as jint,
                dirty.min_y as jint,
                dirty.max_x as jint,
                dirty.max_y as jint,
                if dirty.is_empty { 0 } else { 1 },
            ];
            let _ = env.set_int_array_region(&out_dirty_rect, 0, &rect_vals);
        }

        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeCreateSymbolTimelineJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    timeline_json: JString<'local>,
    request_json: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let tl_str: String = env.get_string(&timeline_json).map(|s| s.into()).unwrap_or_default();
        let req_str: String = env.get_string(&request_json).map(|s| s.into()).unwrap_or_default();
        if tl_str.is_empty() || req_str.is_empty() {
            return JString::default();
        }
        match timeline_symbol::create_symbol_from_json(&tl_str, &req_str) {
            Ok(out_json) => env.new_string(out_json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEncodeLanDeltaBinary<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    packet_json: JString<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let json_str: String = env.get_string(&packet_json).map(|s| s.into()).unwrap_or_default();
        let Ok(pkt) = serde_json::from_str::<lan_network::LanWirePacket>(&json_str) else {
            return JByteArray::default();
        };
        let Ok(encoded) = lan_network::encode_binary_delta(&pkt) else {
            return JByteArray::default();
        };
        env.byte_array_from_slice(&encoded).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecodeLanDeltaBinary<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    frame_bytes: JByteArray<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let Ok(bytes) = env.convert_byte_array(&frame_bytes) else {
            return JString::default();
        };
        let Ok(pkt) = lan_network::decode_binary_delta(&bytes) else {
            return JString::default();
        };
        match serde_json::to_string(&pkt) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStartMdnsRoom<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    service_instance: JString<'local>,
    host_ip: JString<'local>,
    tcp_port: jint,
    room_id: JString<'local>,
    host_name: JString<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let inst: String = env.get_string(&service_instance).map(|s| s.into()).unwrap_or_default();
        let ip: String = env.get_string(&host_ip).map(|s| s.into()).unwrap_or_default();
        let rid: String = env.get_string(&room_id).map(|s| s.into()).unwrap_or_default();
        let hname: String = env.get_string(&host_name).map(|s| s.into()).unwrap_or_default();
        match lan_network::start_mdns_advertisement(&inst, &ip, tcp_port.clamp(1, 65535) as u16, &rid, &hname) {
            Ok(()) => JNI_TRUE,
            Err(_) => JNI_FALSE,
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStopMdnsRoom(
    _env: JNIEnv,
    _cls: JClass,
) {
    jni_catch((), || {
        lan_network::stop_mdns_advertisement();
    });
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetHardwareCapabilitiesJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    supports_vulkan: jboolean,
    gles_major: jint,
    gpu_renderer_hint: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let hint: String = env
            .get_string(&gpu_renderer_hint)
            .map(|s| s.into())
            .unwrap_or_default();
        let report = hardware_backend::probe_hardware_report(
            supports_vulkan == JNI_TRUE,
            gles_major,
            &hint,
        );
        match serde_json::to_string(&report) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetPowerProfile<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_code: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&profile_code).map(|s| s.into()).unwrap_or_default();
        let mode = module_orchestrator::PowerProfileMode::from_str_lossy(&raw);
        let snap = module_orchestrator::set_power_profile(mode);
        match serde_json::to_string(&snap) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetThermalState<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    thermal_code: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&thermal_code).map(|s| s.into()).unwrap_or_default();
        let state = module_orchestrator::ThermalState::from_str_lossy(&raw);
        let snap = module_orchestrator::set_thermal_state(state);
        match serde_json::to_string(&snap) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetRustModuleEnabled<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    module_id: JString<'local>,
    enabled: jboolean,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&module_id).map(|s| s.into()).unwrap_or_default();
        if let Some(mid) = module_orchestrator::RustModuleId::from_str_lossy(&raw) {
            let snap = module_orchestrator::set_module_enabled(mid, enabled == JNI_TRUE);
            if let Ok(json) = serde_json::to_string(&snap) {
                return env.new_string(json).unwrap_or_default();
            }
        }
        let fallback = module_orchestrator::get_snapshot();
        match serde_json::to_string(&fallback) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetOrchestratorStatusJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let snap = module_orchestrator::get_snapshot();
        match serde_json::to_string(&snap) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeNotifyPenUp(
    _env: JNIEnv,
    _cls: JClass,
) {
    jni_catch((), || {
        module_orchestrator::record_pen_up();
    });
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetActiveColor(
    _env: JNIEnv,
    _cls: JClass,
    argb_color: jint,
) -> jint {
    jni_catch(argb_color, || i18n::set_active_color(argb_color as u32) as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetActiveColor(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(0, || i18n::get_active_color() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeResolveLocale<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_locale_tag: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&raw_locale_tag).map(|s| s.into()).unwrap_or_default();
        let code = i18n::resolve_and_set_locale(&raw);
        env.new_string(code).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetTranslationCatalogJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    locale_tag: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&locale_tag).map(|s| s.into()).unwrap_or_default();
        let json = i18n::catalog_json_for_tag(&raw);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeBlitDirtyRectToNativeSurface<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    surface: JObject<'local>,
    src_direct: JByteBuffer<'local>,
    width: jint,
    height: jint,
    min_x: jint,
    min_y: jint,
    max_x: jint,
    max_y: jint,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(pixel_count) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        let Some(req_bytes) = pixel_count.checked_mul(4) else {
            return JNI_FALSE;
        };
        if pixel_count == 0 || surface.is_null() || src_direct.is_null() {
            return JNI_FALSE;
        }
        let Ok(ptr) = env.get_direct_buffer_address(&src_direct) else {
            return JNI_FALSE;
        };
        let Ok(cap) = env.get_direct_buffer_capacity(&src_direct) else {
            return JNI_FALSE;
        };
        if ptr.is_null() || cap < req_bytes || (ptr as usize) % std::mem::align_of::<u32>() != 0 {
            return JNI_FALSE;
        }
        // SAFETY: `ptr` verified non-null, 4-byte aligned, `cap >= req_bytes`.
        let src_rgba = unsafe { std::slice::from_raw_parts(ptr as *const u32, pixel_count) };
        let env_raw = env.get_native_interface() as *mut std::ffi::c_void;
        let surf_raw = surface.as_raw() as *mut std::ffi::c_void;
        // SAFETY: `env_raw` and `surf_raw` are active JNI pointers within this call frame.
        let ok = unsafe {
            hardware_backend::blit_dirty_rect_to_android_surface(
                env_raw,
                surf_raw,
                src_rgba,
                w,
                h,
                min_x.max(0) as usize,
                min_y.max(0) as usize,
                max_x.max(0) as usize,
                max_y.max(0) as usize,
            )
        };
        if ok { JNI_TRUE } else { JNI_FALSE }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeFloodFillBounded<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    ref_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    seed_x: jint,
    seed_y: jint,
    tolerance: jint,
    expand_px: jint,
    close_gaps_px: jint,
    out_bounds: JIntArray<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JByteArray::default();
        };
        const MAX_FLOOD_FILL_PIXELS: usize = 33_554_432;
        if total == 0 || total > MAX_FLOOD_FILL_PIXELS {
            return JByteArray::default();
        }
        let mut src = vec![0i32; total];
        if env.get_int_array_region(&ref_argb, 0, &mut src).is_err() {
            return JByteArray::default();
        }
        // SAFETY: `i32` and `u32` have identical size (4), alignment (4), and all bit patterns are valid.
        let src_u32 = unsafe { std::slice::from_raw_parts(src.as_ptr() as *const u32, src.len()) };
        let mut mask = Vec::new();
        let Ok((min_x, min_y, max_x, max_y)) = canvas_tools::flood_fill_bounded(
            src_u32,
            w,
            h,
            seed_x,
            seed_y,
            tolerance,
            expand_px,
            close_gaps_px,
            &mut mask,
        ) else {
            return JByteArray::default();
        };
        if !out_bounds.is_null() {
            let bounds = [min_x as jint, min_y as jint, max_x as jint, max_y as jint];
            let _ = env.set_int_array_region(&out_bounds, 0, &bounds);
        }
        env.byte_array_from_slice(&mask).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeCancelFloodFill(
    _env: JNIEnv,
    _cls: JClass,
) {
    jni_catch((), || {
        canvas_tools::request_cancel_flood_fill();
    });
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeTransformPointsAffine2D<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    points_xy: JFloatArray<'local>,
    pivot_x: jfloat,
    pivot_y: jfloat,
    dx: jfloat,
    dy: jfloat,
    scale_x: jfloat,
    scale_y: jfloat,
    rot_deg: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&points_xy).unwrap_or(0).max(0) as usize;
        if len < 2 {
            return JFloatArray::default();
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&points_xy, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        canvas_tools::transform_points_affine_2d(&mut buf, pivot_x, pivot_y, dx, dy, scale_x, scale_y, rot_deg);
        let Ok(out) = env.new_float_array(buf.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &buf).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMeshWarpRgba<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_argb: JIntArray<'local>,
    src_w: jint,
    src_h: jint,
    dst_w: jint,
    dst_h: jint,
    grid_n: jint,
    ctrl_xy: JFloatArray<'local>,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let sw = src_w.max(0) as usize;
        let sh = src_h.max(0) as usize;
        let dw = dst_w.max(0) as usize;
        let dh = dst_h.max(0) as usize;
        let gn = grid_n.clamp(2, 6) as usize;
        let Some(s_tot) = sw.checked_mul(sh) else { return JIntArray::default(); };
        let Some(d_tot) = dw.checked_mul(dh) else { return JIntArray::default(); };
        if s_tot == 0 || d_tot == 0 {
            return JIntArray::default();
        }
        let mut src = vec![0i32; s_tot];
        if env.get_int_array_region(&src_argb, 0, &mut src).is_err() {
            return JIntArray::default();
        }
        let ctrl_len = env.get_array_length(&ctrl_xy).unwrap_or(0).max(0) as usize;
        let mut ctrl = vec![0.0f32; ctrl_len];
        if ctrl_len > 0 && env.get_float_array_region(&ctrl_xy, 0, &mut ctrl).is_err() {
            return JIntArray::default();
        }
        let src_u32: Vec<u32> = src.into_iter().map(|v| v as u32).collect();
        let mut dst_u32 = vec![0u32; d_tot];
        if canvas_tools::mesh_warp_argb(&src_u32, sw, sh, &mut dst_u32, dw, dh, gn, &ctrl).is_err() {
            return JIntArray::default();
        }
        let Ok(out) = env.new_int_array(d_tot as i32) else {
            return JIntArray::default();
        };
        let signed: Vec<jint> = dst_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&out, 0, &signed).is_err() {
            return JIntArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplyColorJitterArgb(
    _env: JNIEnv,
    _cls: JClass,
    argb: jint,
    dab_index: jint,
    seed: jint,
    hue_jitter: jfloat,
    sat_jitter: jfloat,
    val_jitter: jfloat,
) -> jint {
    jni_catch(argb, || {
        canvas_tools::apply_hsv_jitter_argb(
            argb as u32,
            dab_index.max(0) as u32,
            seed.max(0) as u64,
            hue_jitter,
            sat_jitter,
            val_jitter,
        ) as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeReconcileCoopCommit<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    author_id: JString<'local>,
    stroke_id: JString<'local>,
    tiles_ready: jboolean,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let a: String = env.get_string(&author_id).map(|s| s.into()).unwrap_or_default();
        let s: String = env.get_string(&stroke_id).map(|s| s.into()).unwrap_or_default();
        let keep = lan_network::reconcile_coop_commit(&a, &s, tiles_ready == JNI_TRUE);
        if keep { JNI_TRUE } else { JNI_FALSE }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePlanSymbolFlyweightAndCull<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    items_json: JString<'local>,
    vp_left: jfloat,
    vp_top: jfloat,
    vp_right: jfloat,
    vp_bottom: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env.get_string(&items_json).map(|s| s.into()).unwrap_or_default();
        let Ok(items) = serde_json::from_str::<Vec<timeline_symbol::SymbolRenderCullInput>>(&raw) else {
            return JString::default();
        };
        let out = timeline_symbol::plan_symbol_flyweight_and_cull(&items, vp_left, vp_top, vp_right, vp_bottom);
        match serde_json::to_string(&out) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMangaSmoothStrokeXYP<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    points_xyp: JFloatArray<'local>,
    stabilizer: jint,
    brush_id: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&points_xyp).unwrap_or(0).max(0) as usize;
        if len < 3 {
            return JFloatArray::default();
        }
        let mut raw = vec![0.0f32; len];
        if env.get_float_array_region(&points_xyp, 0, &mut raw).is_err() {
            return JFloatArray::default();
        }
        let smoothed = manga_engine::smooth_and_taper_manga_stroke(&raw, stabilizer, brush_id);
        let Ok(out) = env.new_float_array(smoothed.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &smoothed).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMangaRenderStrokeArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    points_xyp: JFloatArray<'local>,
    argb_color: jint,
    brush_size: jfloat,
    opacity: jfloat,
    brush_id: jint,
    one_bit: jboolean,
    out_dirty_rect: JIntArray<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 {
            return JNI_FALSE;
        }
        let pts_len = env.get_array_length(&points_xyp).unwrap_or(0).max(0) as usize;
        if pts_len < 3 {
            return JNI_FALSE;
        }
        let mut pts = vec![0.0f32; pts_len];
        if env.get_float_array_region(&points_xyp, 0, &mut pts).is_err() {
            return JNI_FALSE;
        }
        let mut buf = vec![0i32; total];
        if env.get_int_array_region(&target_argb, 0, &mut buf).is_err() {
            return JNI_FALSE;
        }
        let mut u32_buf: Vec<u32> = buf.into_iter().map(|v| v as u32).collect();
        let mut dirty = [0i32; 5];
        let ok = manga_engine::render_manga_stroke_argb(
            &mut u32_buf,
            w,
            h,
            &pts,
            argb_color as u32,
            brush_size,
            opacity,
            brush_id,
            one_bit == JNI_TRUE,
            &mut dirty,
        );
        if !ok {
            return JNI_FALSE;
        }
        let out_i32: Vec<i32> = u32_buf.into_iter().map(|v| v as i32).collect();
        if env.set_int_array_region(&target_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        if !out_dirty_rect.is_null() {
            let _ = env.set_int_array_region(&out_dirty_rect, 0, &dirty);
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMangaComposeLayerArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    dst_argb: JIntArray<'local>,
    src_argb: JIntArray<'local>,
    blend_id: jint,
    layer_alpha: jfloat,
    mask_below_argb: JIntArray<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let dlen = env.get_array_length(&dst_argb).unwrap_or(0).max(0) as usize;
        let slen = env.get_array_length(&src_argb).unwrap_or(0).max(0) as usize;
        let len = dlen.min(slen);
        if len == 0 {
            return JNI_FALSE;
        }
        let mut dst_i32 = vec![0i32; len];
        let mut src_i32 = vec![0i32; len];
        if env.get_int_array_region(&dst_argb, 0, &mut dst_i32).is_err()
            || env.get_int_array_region(&src_argb, 0, &mut src_i32).is_err()
        {
            return JNI_FALSE;
        }
        let mask_u32: Option<Vec<u32>> = if !mask_below_argb.is_null() {
            let mlen = env.get_array_length(&mask_below_argb).unwrap_or(0).max(0) as usize;
            if mlen >= len {
                let mut m = vec![0i32; len];
                if env.get_int_array_region(&mask_below_argb, 0, &mut m).is_ok() {
                    Some(m.into_iter().map(|v| v as u32).collect())
                } else {
                    None
                }
            } else {
                None
            }
        } else {
            None
        };
        let mut dst_u32: Vec<u32> = dst_i32.into_iter().map(|v| v as u32).collect();
        let src_u32: Vec<u32> = src_i32.into_iter().map(|v| v as u32).collect();
        manga_engine::compose_manga_layer_argb(
            &mut dst_u32,
            &src_u32,
            blend_id,
            layer_alpha,
            mask_u32.as_deref(),
        );
        let out_i32: Vec<i32> = dst_u32.into_iter().map(|v| v as i32).collect();
        if env.set_int_array_region(&dst_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMangaApplyHslBlurArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    pixels_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    hue_deg: jfloat,
    sat_delta: jfloat,
    lum_delta: jfloat,
    blur_radius: jfloat,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 {
            return JNI_FALSE;
        }
        let mut buf = vec![0i32; total];
        if env.get_int_array_region(&pixels_argb, 0, &mut buf).is_err() {
            return JNI_FALSE;
        }
        let mut u32_buf: Vec<u32> = buf.into_iter().map(|v| v as u32).collect();
        manga_engine::apply_hsl_and_blur_argb(
            &mut u32_buf,
            w,
            h,
            hue_deg,
            sat_delta,
            lum_delta,
            blur_radius,
        );
        let out_i32: Vec<i32> = u32_buf.into_iter().map(|v| v as i32).collect();
        if env.set_int_array_region(&pixels_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

/// Safe bounded scanline flood fill with anti-infinity perimeter lock & anti-aliasing feathering.
/// `out_meta` must have length >= 5: `[min_x, min_y, max_x, max_y, status_code]` where status:
/// `0 = OK`, `1 = UNBOUNDED_VOID`, `2 = CANCELLED`, `3 = INVALID`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeFloodFillBoundedSafe<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    ref_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    seed_x: jint,
    seed_y: jint,
    tolerance: jint,
    expand_px: jint,
    close_gaps_px: jint,
    abort_on_outer_perimeter: jboolean,
    aa_feather: jboolean,
    out_meta: JIntArray<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let write_meta = |min_x: i32, min_y: i32, max_x: i32, max_y: i32, status: i32| {
            if !out_meta.is_null() {
                let vals = [min_x as jint, min_y as jint, max_x as jint, max_y as jint, status as jint];
                let _ = env.set_int_array_region(&out_meta, 0, &vals);
            }
        };
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            write_meta(0, 0, 0, 0, 3);
            return JByteArray::default();
        };
        const MAX_FLOOD_FILL_PIXELS: usize = 33_554_432;
        if total == 0 || total > MAX_FLOOD_FILL_PIXELS {
            write_meta(0, 0, 0, 0, 3);
            return JByteArray::default();
        }
        let mut src = vec![0i32; total];
        if env.get_int_array_region(&ref_argb, 0, &mut src).is_err() {
            write_meta(0, 0, 0, 0, 3);
            return JByteArray::default();
        }
        // SAFETY: `i32` and `u32` have identical size (4), alignment (4), and all bit patterns are valid.
        let src_u32 = unsafe { std::slice::from_raw_parts(src.as_ptr() as *const u32, src.len()) };
        let mut mask = Vec::new();
        match canvas_tools::flood_fill_bounded_ex(
            src_u32,
            w,
            h,
            seed_x,
            seed_y,
            tolerance,
            expand_px,
            close_gaps_px,
            abort_on_outer_perimeter == JNI_TRUE,
            aa_feather == JNI_TRUE,
            &mut mask,
        ) {
            Ok((min_x, min_y, max_x, max_y)) => {
                write_meta(min_x as i32, min_y as i32, max_x as i32, max_y as i32, 0);
                env.byte_array_from_slice(&mask).unwrap_or_default()
            }
            Err(canvas_tools::CanvasToolsError::UnboundedVoid) => {
                write_meta(0, 0, 0, 0, 1);
                JByteArray::default()
            }
            Err(canvas_tools::CanvasToolsError::Cancelled) => {
                write_meta(0, 0, 0, 0, 2);
                JByteArray::default()
            }
            Err(_) => {
                write_meta(0, 0, 0, 0, 3);
                JByteArray::default()
            }
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeRenderPaperTextureArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    out_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    pattern_id: jint,
    primary_argb: jint,
    secondary_argb: jint,
    intensity: jfloat,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 || out_argb.is_null() {
            return JNI_FALSE;
        }
        let mut buf = vec![0u32; total];
        let kind = paper_textures::PaperPatternKind::from_id(pattern_id);
        let ok = paper_textures::render_paper_texture_argb(
            &mut buf,
            w,
            h,
            kind,
            primary_argb as u32,
            secondary_argb as u32,
            intensity,
        );
        if !ok {
            return JNI_FALSE;
        }
        let out_i32: Vec<jint> = buf.into_iter().map(|v| v as jint).collect();
        if env.set_int_array_region(&out_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

/// Evaluates Bendy-Bone + Dual Quaternion Skinning on flattened `[x0, y0, ...]` mesh vertices.
/// `bones_flat`: 9 floats per bone `[rest_hx, rest_hy, rest_tx, rest_ty, pose_hx, pose_hy, pose_tx, pose_ty, curvature]`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDeformMeshDualQuaternion<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    rest_xy: JFloatArray<'local>,
    bones_flat: JFloatArray<'local>,
    weights_flat: JFloatArray<'local>,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let v_len = env.get_array_length(&rest_xy).unwrap_or(0).max(0) as usize;
        if v_len < 2 {
            return JFloatArray::default();
        }
        let mut v_buf = vec![0.0f32; v_len];
        if env.get_float_array_region(&rest_xy, 0, &mut v_buf).is_err() {
            return JFloatArray::default();
        }

        let b_len = env.get_array_length(&bones_flat).unwrap_or(0).max(0) as usize;
        let mut b_buf = vec![0.0f32; b_len];
        if b_len > 0 && env.get_float_array_region(&bones_flat, 0, &mut b_buf).is_err() {
            return JFloatArray::default();
        }
        let bones: Vec<rig_skinning::RigBonePose> = b_buf
            .chunks_exact(9)
            .map(|c| rig_skinning::RigBonePose {
                rest_hx: c[0],
                rest_hy: c[1],
                rest_tx: c[2],
                rest_ty: c[3],
                pose_hx: c[4],
                pose_hy: c[5],
                pose_tx: c[6],
                pose_ty: c[7],
                curvature: c[8],
            })
            .collect();

        let w_buf: Vec<f32> = if !weights_flat.is_null() {
            let wl = env.get_array_length(&weights_flat).unwrap_or(0).max(0) as usize;
            let mut tmp = vec![0.0f32; wl];
            if wl > 0 && env.get_float_array_region(&weights_flat, 0, &mut tmp).is_ok() {
                tmp
            } else {
                Vec::new()
            }
        } else {
            Vec::new()
        };

        let mut out_xy = Vec::new();
        if !rig_skinning::deform_mesh_dual_quaternion(&v_buf, &bones, &w_buf, &mut out_xy) {
            return JFloatArray::default();
        }
        let Ok(out) = env.new_float_array(out_xy.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &out_xy).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStepOrbitCameraPhysics<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    yaw_deg: jfloat,
    pitch_deg: jfloat,
    zoom: jfloat,
    pan_x: jfloat,
    pan_y: jfloat,
    vel_yaw: jfloat,
    vel_pitch: jfloat,
    vel_zoom: jfloat,
    vel_pan_x: jfloat,
    vel_pan_y: jfloat,
    dt_sec: jfloat,
    damping: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let res = camera_physics::step_orbit_camera_physics(
            yaw_deg, pitch_deg, zoom, pan_x, pan_y,
            vel_yaw, vel_pitch, vel_zoom, vel_pan_x, vel_pan_y,
            dt_sec, damping,
        );
        let Ok(out) = env.new_float_array(res.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSolveAxisLockedGizmoDelta<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    mode: jint,
    axis_lock: jint,
    screen_dx: jfloat,
    screen_dy: jfloat,
    axis_x_dx: jfloat,
    axis_x_dy: jfloat,
    axis_y_dx: jfloat,
    axis_y_dy: jfloat,
    axis_z_dx: jfloat,
    axis_z_dy: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let res = camera_physics::solve_axis_locked_gizmo_delta(
            mode, axis_lock, screen_dx, screen_dy,
            axis_x_dx, axis_x_dy, axis_y_dx, axis_y_dy, axis_z_dx, axis_z_dy,
        );
        let Ok(out) = env.new_float_array(3) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStabilizeRealtimeStylusPoint<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    prev_x: jfloat,
    prev_y: jfloat,
    raw_x: jfloat,
    raw_y: jfloat,
    velocity_px: jfloat,
    stabilizer_level: jint,
    lazy_radius_px: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let res = camera_physics::stabilize_realtime_stylus_point(
            prev_x, prev_y, raw_x, raw_y, velocity_px, stabilizer_level, lazy_radius_px,
        );
        let Ok(out) = env.new_float_array(2) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEvalLayer2DTween<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    kfs_flat: JFloatArray<'local>,
    tick_float: jfloat,
    auto_interp: jboolean,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&kfs_flat).unwrap_or(0).max(0) as usize;
        if len < 12 {
            return JFloatArray::default();
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&kfs_flat, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let res = camera_physics::eval_layer_2d_tween(&buf, tick_float, auto_interp == JNI_TRUE);
        let Ok(out) = env.new_float_array(7) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGenerateScreentonePatternArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    out_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    pattern_kind: jint,
    density: jfloat,
    angle_deg: jfloat,
    spacing_px: jfloat,
    intensity: jfloat,
    ink_argb: jint,
    one_bit: jboolean,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 || out_argb.is_null() {
            return JNI_FALSE;
        }
        let mut buf = vec![0u32; total];
        let ok = manga_engine::generate_screentone_pattern_argb(
            &mut buf,
            w,
            h,
            pattern_kind,
            density,
            angle_deg,
            spacing_px,
            intensity,
            ink_argb as u32,
            one_bit == JNI_TRUE,
        );
        if !ok {
            return JNI_FALSE;
        }
        let signed: Vec<jint> = buf.into_iter().map(|v| v as jint).collect();
        if env.set_int_array_region(&out_argb, 0, &signed).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGenerateSpeedOrFocusLines<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    is_radial: jboolean,
    cx: jfloat,
    cy: jfloat,
    x0: jfloat,
    y0: jfloat,
    x1: jfloat,
    y1: jfloat,
    inner_r: jfloat,
    outer_r: jfloat,
    count: jint,
    thickness: jfloat,
    intensity: jfloat,
    seed: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let quads = manga_engine::generate_speed_or_focus_lines(
            is_radial == JNI_TRUE, cx, cy, x0, y0, x1, y1, inner_r, outer_r, count, thickness, intensity, seed,
        );
        if quads.is_empty() {
            return JFloatArray::default();
        }
        let Ok(out) = env.new_float_array(quads.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &quads).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSplitKomaPanelPolygon<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    poly_xy: JFloatArray<'local>,
    x1: jfloat,
    y1: jfloat,
    x2: jfloat,
    y2: jfloat,
    gutter_px: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&poly_xy).unwrap_or(0).max(0) as usize;
        if len < 6 {
            return JFloatArray::default();
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&poly_xy, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let res = manga_engine::split_koma_panel_polygon(&buf, x1, y1, x2, y2, gutter_px);
        if res.is_empty() {
            return JFloatArray::default();
        }
        let Ok(out) = env.new_float_array(res.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeComputeCspStrokeWaveform<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    brush_size: jfloat,
    hardness: jfloat,
    stabilization: jint,
    anti_alias_level: jint,
    taper_strength: jfloat,
    aspect_ratio: jfloat,
    samples: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let wave = workspace_studio::compute_stroke_waveform(
            brush_size,
            hardness,
            stabilization,
            anti_alias_level,
            taper_strength,
            aspect_ratio,
            samples.max(8) as usize,
        );
        let Ok(out) = env.new_float_array(wave.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &wave).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStabilizeAndCorrectStrokeXYP<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_xyp: JFloatArray<'local>,
    stabilization: jint,
    post_correction: jint,
    anti_alias_level: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&raw_xyp).unwrap_or(0).max(0) as usize;
        if len < 6 {
            return raw_xyp;
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&raw_xyp, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let smoothed = workspace_studio::stabilize_and_correct_stroke_xyp(
            &buf,
            stabilization,
            post_correction,
            anti_alias_level,
        );
        let Ok(out) = env.new_float_array(smoothed.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &smoothed).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeHsvToArgb(
    _env: JNIEnv,
    _cls: JClass,
    hue_deg: jfloat,
    sat: jfloat,
    val_f: jfloat,
    alpha: jint,
) -> jint {
    jni_catch(0xFF000000u32 as jint, || {
        workspace_studio::hsv_to_argb(hue_deg, sat, val_f, alpha.clamp(0, 255) as u8) as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeArgbToHsv<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    argb: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let hsv = workspace_studio::argb_to_hsv(argb as u32);
        let Ok(out) = env.new_float_array(3) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &hsv).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeComputeNavigatorViewportRect<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    zoom: jfloat,
    pan_x: jfloat,
    pan_y: jfloat,
    project_w: jfloat,
    project_h: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let rect = workspace_studio::compute_navigator_viewport_rect(zoom, pan_x, pan_y, project_w, project_h);
        let Ok(out) = env.new_float_array(4) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &rect).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEvalBlendModeArgb(
    _env: JNIEnv,
    _cls: JClass,
    dst_argb: jint,
    src_argb: jint,
    mode_id: jint,
    opacity: jfloat,
) -> jint {
    jni_catch(dst_argb, || {
        workspace_studio::eval_blend_mode_argb(dst_argb as u32, src_argb as u32, mode_id, opacity) as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDefaultDockLayoutJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    viewport_w_dp: jfloat,
    viewport_h_dp: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let json = dock_manager::default_dock_layout_json(&profile, viewport_w_dp, viewport_h_dp);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDispatchDockActionJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    current_json: JString<'local>,
    action: JString<'local>,
    panel_id: JString<'local>,
    region_id: JString<'local>,
    delta_a: jfloat,
    delta_b: jfloat,
    viewport_w_dp: jfloat,
    viewport_h_dp: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let cur: String = env.get_string(&current_json).map(|s| s.into()).unwrap_or_default();
        let act: String = env.get_string(&action).map(|s| s.into()).unwrap_or_default();
        let pid: String = env.get_string(&panel_id).map(|s| s.into()).unwrap_or_default();
        let reg: String = env.get_string(&region_id).map(|s| s.into()).unwrap_or_default();
        let json = dock_manager::dispatch_dock_action_json(
            &profile,
            &cur,
            &act,
            &pid,
            &reg,
            delta_a,
            delta_b,
            viewport_w_dp,
            viewport_h_dp,
        );
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeResolveThemeTokens<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    bg: jint,
    panel: jint,
    accent: jint,
    text: jint,
    is_light: jboolean,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let tokens = mode_engines::resolve_theme_tokens(
            bg as u32,
            panel as u32,
            accent as u32,
            text as u32,
            is_light != JNI_FALSE,
        );
        let mapped: [jint; 16] = tokens.map(|v| v as jint);
        let Ok(out) = env.new_int_array(16) else {
            return JIntArray::default();
        };
        if env.set_int_array_region(&out, 0, &mapped).is_err() {
            return JIntArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePropagateLinkedSwatchArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    stroke_colors: JIntArray<'local>,
    old_argb: jint,
    new_argb: jint,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let len = env.get_array_length(&stroke_colors).unwrap_or(0).max(0) as usize;
        if len == 0 {
            return stroke_colors;
        }
        let mut buf = vec![0i32; len];
        if env.get_int_array_region(&stroke_colors, 0, &mut buf).is_err() {
            return JIntArray::default();
        }
        let u32_in: Vec<u32> = buf.iter().map(|&v| v as u32).collect();
        let u32_out = mode_engines::propagate_linked_swatch_argb(&u32_in, old_argb as u32, new_argb as u32);
        let i32_out: Vec<jint> = u32_out.iter().map(|&v| v as jint).collect();
        let Ok(out) = env.new_int_array(i32_out.len() as i32) else {
            return JIntArray::default();
        };
        if env.set_int_array_region(&out, 0, &i32_out).is_err() {
            return JIntArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEvalScreentoneDotMask(
    _env: JNIEnv,
    _cls: JClass,
    x: jfloat,
    y: jfloat,
    frequency_lpi: jfloat,
    angle_deg: jfloat,
    density_01: jfloat,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        if mode_engines::eval_screentone_dot_mask(x, y, frequency_lpi, angle_deg, density_01) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeCloseGapLevelToPx(
    _env: JNIEnv,
    _cls: JClass,
    level: jint,
) -> jint {
    jni_catch(0, || mode_engines::close_gap_level_to_px(level))
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplyFlaxColorEffectArgb(
    _env: JNIEnv,
    _cls: JClass,
    src_argb: jint,
    effect_mode: jint,
    amount_01: jfloat,
    tint_argb: jint,
) -> jint {
    jni_catch(src_argb, || {
        mode_engines::apply_flax_color_effect_argb(
            src_argb as u32,
            effect_mode,
            amount_01,
            tint_argb as u32,
        ) as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEvalFlaxTweenProgress(
    _env: JNIEnv,
    _cls: JClass,
    t_01: jfloat,
    tween_mode: jint,
    ease_neg1_to_1: jfloat,
) -> jfloat {
    jni_catch(t_01, || mode_engines::eval_flax_tween_progress(t_01, tween_mode, ease_neg1_to_1))
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSwitchWorkspaceProfileJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    saved_json: JString<'local>,
    viewport_w_dp: jfloat,
    viewport_h_dp: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let saved: String = env.get_string(&saved_json).map(|s| s.into()).unwrap_or_default();
        let json = dock_manager::switch_workspace_profile_json(&profile, &saved, viewport_w_dp, viewport_h_dp);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetActiveToolJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    raw_tool_id: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let tool: String = env.get_string(&raw_tool_id).map(|s| s.into()).unwrap_or_default();
        let json = dock_manager::set_active_tool_json(&profile, &tool);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetActiveToolId<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let id = dock_manager::get_active_tool_id(&profile);
        env.new_string(id).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetToolCatalogJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let json = mode_engines::tool_catalog_json(&profile);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeResolveKeymapActionJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    key_combo: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let combo: String = env.get_string(&key_combo).map(|s| s.into()).unwrap_or_default();
        let json = keymap_manager::resolve_keymap_action_json(&profile, &combo);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetKeymapCatalogJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let profile: String = env.get_string(&profile_id).map(|s| s.into()).unwrap_or_default();
        let json = keymap_manager::keymap_catalog_json(&profile);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeBuildSelectionShapePolygon<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    shape_id: JString<'local>,
    x0: jfloat,
    y0: jfloat,
    x1: jfloat,
    y1: jfloat,
    segments: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let shape_str: String = env.get_string(&shape_id).map(|s| s.into()).unwrap_or_default();
        let shape = selection_engine::SelectionShape::from_id(&shape_str);
        let pts = selection_engine::build_shape_polygon(shape, x0, y0, x1, y1, segments.max(4) as usize);
        let Ok(out) = env.new_float_array(pts.len() as i32) else {
            return JFloatArray::default();
        };
        if !pts.is_empty() && env.set_float_array_region(&out, 0, &pts).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExpandShrinkSelectionPolygon<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    points_xy: JFloatArray<'local>,
    delta_px: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&points_xy).unwrap_or(0).max(0) as usize;
        if len < 6 {
            return points_xy;
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&points_xy, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let res = selection_engine::expand_shrink_polygon(&buf, delta_px);
        let Ok(out) = env.new_float_array(res.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeFlipSelectionPolygon<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    points_xy: JFloatArray<'local>,
    flip_x: jboolean,
    pivot_x: jfloat,
    pivot_y: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let len = env.get_array_length(&points_xy).unwrap_or(0).max(0) as usize;
        if len < 2 {
            return points_xy;
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&points_xy, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let res = selection_engine::flip_polygon(&buf, flip_x != JNI_FALSE, pivot_x, pivot_y);
        let Ok(out) = env.new_float_array(res.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &res).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplySelectionActionJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    state_json: JString<'local>,
    action: JString<'local>,
    arg_a: jfloat,
    arg_b: jfloat,
    arg_c: jfloat,
    arg_d: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let s: String = env.get_string(&state_json).map(|x| x.into()).unwrap_or_default();
        let a: String = env.get_string(&action).map(|x| x.into()).unwrap_or_default();
        let json = selection_engine::apply_selection_action_json(&s, &a, arg_a, arg_b, arg_c, arg_d);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeTonyPaintModeApplies(
    _env: JNIEnv,
    _cls: JClass,
    paint_mode_id: jint,
    dst_alpha: jint,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        if mode_engines::tony_paint_mode_applies(paint_mode_id, dst_alpha) { JNI_TRUE } else { JNI_FALSE }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeClipEffectiveFillExpandPx(
    _env: JNIEnv,
    _cls: JClass,
    area_scaling_px: jint,
) -> jint {
    jni_catch(0, || mode_engines::clip_effective_fill_expand_px(area_scaling_px))
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeComputeDockSnapZoneJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    profile_id: JString<'local>,
    panel_id: JString<'local>,
    cursor_x_dp: jfloat,
    cursor_y_dp: jfloat,
    viewport_w_dp: jfloat,
    viewport_h_dp: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let p: String = env.get_string(&profile_id).map(|x| x.into()).unwrap_or_default();
        let pid: String = env.get_string(&panel_id).map(|x| x.into()).unwrap_or_default();
        let json = dock_manager::compute_snap_zone_json(&p, &pid, cursor_x_dp, cursor_y_dp, viewport_w_dp, viewport_h_dp);
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeResolveThreeWheelThemeTokensJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    bg_argb: jint,
    panel_argb: jint,
    accent_argb: jint,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let json = mode_engines::resolve_three_wheel_theme_tokens_json(
            bg_argb as u32,
            panel_argb as u32,
            accent_argb as u32,
        );
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeTonyEvalArtLayerAlpha(
    _env: JNIEnv,
    _cls: JClass,
    active_layer_id: jint,
    target_layer_id: jint,
    drawing_view_isolated: jboolean,
) -> jfloat {
    jni_catch(1.0, || {
        mode_engines::tony_eval_art_layer_alpha(
            active_layer_id,
            target_layer_id,
            drawing_view_isolated != JNI_FALSE,
        )
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeClipExpressionColorArgb(
    _env: JNIEnv,
    _cls: JClass,
    src_argb: jint,
    expr_mode_id: jint,
) -> jint {
    jni_catch(src_argb, || {
        mode_engines::clip_expression_color_argb(src_argb as u32, expr_mode_id) as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeFlaxEvalEaseCurvePoints<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    tween_mode: jint,
    ease_neg1_to_1: jfloat,
    steps: jint,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let pts = mode_engines::flax_eval_ease_curve_points(tween_mode, ease_neg1_to_1, steps);
        let Ok(out) = env.new_float_array(pts.len() as i32) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &pts).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeComputeBrushDabSpacingPx(
    _env: JNIEnv,
    _cls: JClass,
    radius_px: jfloat,
    base_spacing_ratio: jfloat,
) -> jfloat {
    jni_catch(1.5, || brush_tip_cache::compute_dab_spacing_px(radius_px, base_spacing_ratio))
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeBrushTipMask<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    radius_px: jfloat,
    hardness: jfloat,
    shape_id: jint,
    angle_rad: jfloat,
    out_side: JIntArray<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let mask = brush_tip_cache::get_or_build_tip_mask(radius_px, hardness, shape_id.clamp(0, 2) as u8, angle_rad);
        let _ = env.set_int_array_region(&out_side, 0, &[mask.side as jint]);
        env.byte_array_from_slice(&mask.alpha).unwrap_or_default()
    })
}
} // mod android_jni_exports

