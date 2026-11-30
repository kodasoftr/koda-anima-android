pub mod archive_batch;
pub mod archive_relink;
pub mod frame_interp;
pub mod hybrid_renderer;
pub mod krita_brush_engine;
pub mod lan_network;
pub mod mesh_parser;
pub mod texture_decoder;

use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JString};
use jni::sys::{jboolean, jfloat, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::path::Path;

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePing(
    _env: JNIEnv,
    _cls: JClass,
) -> jboolean {
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecodeTextureRgba<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_bytes: JByteArray<'local>,
    ext_hint: JString<'local>,
    out_dims: JIntArray<'local>,
) -> JIntArray<'local> {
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
    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    if w == 0 || h == 0 {
        return JIntArray::default();
    }
    let mut src = vec![0i32; w * h];
    if env.get_int_array_region(&src_argb, 0, &mut src).is_err() {
        return JIntArray::default();
    }
    let prev: Option<Vec<u32>> = if !prev_argb.is_null() {
        let mut p = vec![0i32; w * h];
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
    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    if w == 0 || h == 0 {
        return JIntArray::default();
    }
    let mut a = vec![0i32; w * h];
    let mut b = vec![0i32; w * h];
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
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeNormalizeArchivePath<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_ref: JString<'local>,
) -> JString<'local> {
    let input: String = env.get_string(&raw_ref).map(|s| s.into()).unwrap_or_default();
    let norm = archive_relink::normalize_texture_basename(&input);
    env.new_string(norm).unwrap_or_default()
}

/// Task 1 JNI: Clips a 3D quad (4 corners x [x,y,z,u,v] = 20 floats) against camera near-plane (`near_z`)
/// and returns flat `[sx, sy, cam_z, u, v, ...]` preventing close-zoom homography flips & ghost copies.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeClipAndProjectStageQuad<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    quad_xyzuv: JFloatArray<'local>,
    yaw_deg: jfloat,
    pitch_deg: jfloat,
    focal: jfloat,
    vp_cx: jfloat,
    vp_cy: jfloat,
    near_z: jfloat,
) -> JFloatArray<'local> {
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
}

/// Task 2 JNI: Extracts a .zip or .rar 3D bundle cleanly into `dest_dir_path` and returns JSON manifest.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeImportArchivePackageToDir<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    archive_bytes: JByteArray<'local>,
    ext_hint: JString<'local>,
    dest_dir_path: JString<'local>,
) -> JString<'local> {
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
}

/// Task 3 JNI: Parses `.kpp`, `.bundle`, `.gbr`, `.gih`, `.pat`, `.xml` in Rust and returns JSON array of presets + dynamics + alpha tip masks.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeParseKritaBrushPackage<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    raw_bytes: JByteArray<'local>,
    file_name: JString<'local>,
) -> JString<'local> {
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
}

/// Task 3 JNI: Stamps a Krita brush stroke directly into an ARGB8888 canvas buffer.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStampKritaStrokeArgb<'local>(
    mut env: JNIEnv<'local>,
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
    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    if w == 0 || h == 0 {
        return JNI_FALSE;
    }
    let mut buf_i32 = vec![0i32; w * h];
    if env.get_int_array_region(&target_argb, 0, &mut buf_i32).is_err() {
        return JNI_FALSE;
    }
    let Ok(pts_len) = env.get_array_length(&points_xyp_flat) else {
        return JNI_FALSE;
    };
    let mut flat_pts = vec![0.0f32; pts_len as usize];
    if env.get_float_array_region(&points_xyp_flat, 0, &mut flat_pts).is_err() {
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

    let out_i32: Vec<i32> = argb_u32.into_iter().map(|v| v as i32).collect();
    if env.set_int_array_region(&target_argb, 0, &out_i32).is_err() {
        return JNI_FALSE;
    }
    JNI_TRUE
}

/// Task 4 JNI: Encodes a JSON LAN vector event into `KDB1` bincode binary packet bytes.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeEncodeLanDeltaBinary<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    packet_json: JString<'local>,
) -> JByteArray<'local> {
    let json_str: String = env.get_string(&packet_json).map(|s| s.into()).unwrap_or_default();
    let Ok(pkt) = serde_json::from_str::<lan_network::LanWirePacket>(&json_str) else {
        return JByteArray::default();
    };
    let Ok(encoded) = lan_network::encode_binary_delta(&pkt) else {
        return JByteArray::default();
    };
    env.byte_array_from_slice(&encoded).unwrap_or_default()
}

/// Task 4 JNI: Decodes a `KDB1` bincode binary packet back into JSON for Kotlin callbacks.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecodeLanDeltaBinary<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    frame_bytes: JByteArray<'local>,
) -> JString<'local> {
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
}

/// Task 4 JNI: Starts/stops mDNS (`_kodanima._tcp.local.`) advertisement via Rust `mdns-sd`.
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
    let inst: String = env.get_string(&service_instance).map(|s| s.into()).unwrap_or_default();
    let ip: String = env.get_string(&host_ip).map(|s| s.into()).unwrap_or_default();
    let rid: String = env.get_string(&room_id).map(|s| s.into()).unwrap_or_default();
    let hname: String = env.get_string(&host_name).map(|s| s.into()).unwrap_or_default();
    match lan_network::start_mdns_advertisement(&inst, &ip, tcp_port.clamp(1, 65535) as u16, &rid, &hname) {
        Ok(()) => JNI_TRUE,
        Err(_) => JNI_FALSE,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStopMdnsRoom(
    _env: JNIEnv,
    _cls: JClass,
) {
    lan_network::stop_mdns_advertisement();
}
