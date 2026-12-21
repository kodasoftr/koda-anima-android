use crate::chunk_engine::{self, WorldBounds};
use crate::coop_lan;
use crate::custom_brushes::{self, CustomBrushSpec};
use crate::hardware_backend;
use crate::lan_vault;
use crate::mesh_parser;
use crate::module3_symbols::{self, SymbolInstanceInput};
use crate::module_orchestrator;
use crate::power_perf;
use crate::render_engine::{self, StylusSample};
use crate::studio3d_paint::{self, MeshBvh};
use jni::objects::{JByteArray, JByteBuffer, JClass, JFloatArray, JIntArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

#[inline]
fn jni_catch<T, F>(default: T, f: F) -> T
where
    F: FnOnce() -> T,
{
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).unwrap_or(default)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetPowerSubModeJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    sub_mode_code: JString<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env
            .get_string(&sub_mode_code)
            .map(|s| s.into())
            .unwrap_or_default();
        let policy = power_perf::set_power_sub_mode_code(&raw);
        match serde_json::to_string(&policy) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetPowerPolicyJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let policy = power_perf::current_power_policy();
        match serde_json::to_string(&policy) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

/// Zero-copy `DirectByteBuffer` pointer packet `[f32 x, f32 y, f32 pressure, f32 tiltX, f32 tiltY]` (20 bytes)
/// updating Rust `EngineCore` dirty queue & returning 1-frame predicted `[predX, predY, predPressure]`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeIngestStylusDirectBuffer<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    sample_direct: JByteBuffer<'local>,
    timestamp_ms: jlong,
    brush_radius_px: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        if sample_direct.is_null() {
            return JFloatArray::default();
        }
        let Ok(ptr) = env.get_direct_buffer_address(&sample_direct) else {
            return JFloatArray::default();
        };
        let Ok(cap) = env.get_direct_buffer_capacity(&sample_direct) else {
            return JFloatArray::default();
        };
        if ptr.is_null() || cap < 20 || (ptr as usize) % std::mem::align_of::<f32>() != 0 {
            return JFloatArray::default();
        }
        // SAFETY: `ptr` verified non-null, 4-byte aligned, `cap >= 20` bytes (5 floats).
        let floats = unsafe { std::slice::from_raw_parts(ptr as *const f32, 5) };
        if !floats.iter().all(|v| v.is_finite()) {
            return JFloatArray::default();
        }
        let sample = StylusSample {
            x: floats[0],
            y: floats[1],
            pressure: floats[2].clamp(0.0, 2.0),
            tilt_x: floats[3].clamp(-90.0, 90.0),
            tilt_y: floats[4].clamp(-90.0, 90.0),
            timestamp_ms: timestamp_ms.max(0) as u64,
        };
        let pred = match render_engine::global_engine_core().lock() {
            Ok(mut core) => core.ingest_stylus_sample(sample, brush_radius_px),
            Err(_) => [sample.x, sample.y, sample.pressure],
        };
        let Ok(out) = env.new_float_array(3) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &pred).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePlanViewportChunksJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    slice_id: jlong,
    generation: jlong,
    vp_left: jfloat,
    vp_top: jfloat,
    vp_right: jfloat,
    vp_bottom: jfloat,
    screen_px_per_world_px: jfloat,
    brush_radius_px: jfloat,
    overscan_world: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let vp = WorldBounds {
            min_x: vp_left.min(vp_right),
            min_y: vp_top.min(vp_bottom),
            max_x: vp_left.max(vp_right),
            max_y: vp_top.max(vp_bottom),
        };
        let plan = match chunk_engine::global_chunk_engine().lock() {
            Ok(mut mgr) => mgr.plan_viewport_and_cull(
                slice_id as u64,
                generation.max(0) as u64,
                vp,
                screen_px_per_world_px,
                brush_radius_px,
                overscan_world,
            ),
            Err(_) => return JString::default(),
        };
        match serde_json::to_string(&plan) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStageChunkBackAndTrySwap(
    _env: JNIEnv,
    _cls: JClass,
    slice_id: jlong,
    generation: jlong,
    lod_level: jint,
    cx: jint,
    cy: jint,
    chunk_span: jfloat,
    try_swap: jboolean,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let Ok(mut mgr) = chunk_engine::global_chunk_engine().lock() else {
            return JNI_FALSE;
        };
        mgr.stage_back_chunk(
            slice_id as u64,
            generation.max(0) as u64,
            lod_level,
            cx,
            cy,
            chunk_span,
        );
        if try_swap == JNI_TRUE {
            let coords = [[cx, cy]];
            if mgr.commit_atomic_swap(slice_id as u64, generation.max(0) as u64, lod_level, &coords) {
                return JNI_TRUE;
            }
        }
        JNI_FALSE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePushCoopJitterAndSmooth<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    peer_id: JString<'local>,
    seq_id: jint,
    stroke_id: JString<'local>,
    points_xyp: JFloatArray<'local>,
    flush: jboolean,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let pid: String = env.get_string(&peer_id).map(|s| s.into()).unwrap_or_default();
        let sid: String = env.get_string(&stroke_id).map(|s| s.into()).unwrap_or_default();
        let len = env.get_array_length(&points_xyp).unwrap_or(0).max(0) as usize;
        if len < 3 {
            return JFloatArray::default();
        }
        let mut buf = vec![0.0f32; len];
        if env.get_float_array_region(&points_xyp, 0, &mut buf).is_err() {
            return JFloatArray::default();
        }
        let smoothed = match coop_lan::global_coop_tracker().lock() {
            Ok(mut tracker) => tracker
                .push_jitter_sample(&pid, seq_id.max(0) as u32, &sid, &buf, flush == JNI_TRUE)
                .unwrap_or_else(|| coop_lan::catmull_rom_smooth_xyp(&buf, 2)),
            Err(_) => coop_lan::catmull_rom_smooth_xyp(&buf, 2),
        };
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
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePlanModule3InstancedBatchesJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    inputs_json: JString<'local>,
    vp_left: jfloat,
    vp_top: jfloat,
    vp_right: jfloat,
    vp_bottom: jfloat,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let raw: String = env
            .get_string(&inputs_json)
            .map(|s| s.into())
            .unwrap_or_default();
        let Ok(items) = serde_json::from_str::<Vec<SymbolInstanceInput>>(&raw) else {
            return JString::default();
        };
        let vp = WorldBounds {
            min_x: vp_left.min(vp_right),
            min_y: vp_top.min(vp_bottom),
            max_x: vp_left.max(vp_right),
            max_y: vp_top.max(vp_bottom),
        };
        let plan = module3_symbols::build_gpu_instanced_symbol_batches(&items, vp);
        match serde_json::to_string(&plan) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeComputePlayProjection<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    buf_w: jint,
    buf_h: jint,
    proj_w: jfloat,
    proj_h: jfloat,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let p = render_engine::compute_play_projection(buf_w, buf_h, proj_w, proj_h);
        let arr_vals = [p.scale_x, p.scale_y, p.proj_width, p.proj_height];
        let Ok(out) = env.new_float_array(4) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &arr_vals).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeProbeExtendedHardwareProfileJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    supports_vulkan: jboolean,
    gles_major: jint,
    gpu_renderer_hint: JString<'local>,
    max_texture_size: jint,
    max_color_attachments: jint,
    supports_float_fbo: jboolean,
    supports_front_buffer_ext: jboolean,
    available_ram_mb: jint,
    display_max_hz: jint,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let hint: String = env
            .get_string(&gpu_renderer_hint)
            .map(|s| s.into())
            .unwrap_or_default();
        let report = hardware_backend::probe_hardware_report_extended(
            supports_vulkan == JNI_TRUE,
            gles_major,
            &hint,
            max_texture_size.max(512) as u32,
            max_color_attachments.max(1) as u32,
            supports_float_fbo == JNI_TRUE,
            supports_front_buffer_ext == JNI_TRUE,
            available_ram_mb.max(128) as u32,
            display_max_hz.clamp(24, 240) as u32,
        );
        match serde_json::to_string(&report) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplyThreadAffinityBestEffort<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    policy_code: JString<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let raw: String = env.get_string(&policy_code).map(|s| s.into()).unwrap_or_default();
        if hardware_backend::apply_thread_affinity_best_effort(&raw) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetDisplayAndRamMetrics<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    display_max_hz: jint,
    front_buffer_supported: jboolean,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let policy = power_perf::update_display_and_hw_metrics(
            display_max_hz.clamp(24, 240) as u32,
            front_buffer_supported == JNI_TRUE,
        );
        match serde_json::to_string(&policy) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeOnLifecyclePause<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let snap = module_orchestrator::on_lifecycle_pause();
        match serde_json::to_string(&snap) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeOnLifecycleResume<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let snap = module_orchestrator::on_lifecycle_resume();
        match serde_json::to_string(&snap) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

/// BVH-accelerated 3D triangle raycast returning 10 floats:
/// `[triIndex, distance, hitU, hitV, worldX, worldY, worldZ, normalX, normalY, normalZ]`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeRaycastMeshBvh<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    ox: jfloat,
    oy: jfloat,
    oz: jfloat,
    dx: jfloat,
    dy: jfloat,
    dz: jfloat,
    vertices: JFloatArray<'local>,
    uvs: JFloatArray<'local>,
    indices: JIntArray<'local>,
) -> JFloatArray<'local> {
    jni_catch(JFloatArray::default(), || {
        let v_len = env.get_array_length(&vertices).unwrap_or(0).max(0) as usize;
        let uv_len = env.get_array_length(&uvs).unwrap_or(0).max(0) as usize;
        let i_len = env.get_array_length(&indices).unwrap_or(0).max(0) as usize;
        if v_len < 9 || i_len < 3 {
            return JFloatArray::default();
        }
        let mut verts = vec![0.0f32; v_len];
        let mut uv_buf = vec![0.0f32; uv_len];
        let mut idx_i32 = vec![0i32; i_len];
        if env.get_float_array_region(&vertices, 0, &mut verts).is_err()
            || (uv_len > 0 && env.get_float_array_region(&uvs, 0, &mut uv_buf).is_err())
            || env.get_int_array_region(&indices, 0, &mut idx_i32).is_err()
        {
            return JFloatArray::default();
        }
        let idx_u32: Vec<u32> = idx_i32.into_iter().map(|i| i.max(0) as u32).collect();
        let bvh = MeshBvh::build(&verts, &idx_u32);
        let Some(hit) = bvh.raycast([ox, oy, oz], [dx, dy, dz], &verts, &uv_buf, &idx_u32) else {
            return JFloatArray::default();
        };
        let out_vals = [
            hit.tri_index as f32,
            hit.distance,
            hit.hit_uv[0],
            hit.hit_uv[1],
            hit.world_pos[0],
            hit.world_pos[1],
            hit.world_pos[2],
            hit.world_normal[0],
            hit.world_normal[1],
            hit.world_normal[2],
        ];
        let Ok(out) = env.new_float_array(10) else {
            return JFloatArray::default();
        };
        if env.set_float_array_region(&out, 0, &out_vals).is_err() {
            return JFloatArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePaint3DSphericalArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_argb: JIntArray<'local>,
    tex_w: jint,
    tex_h: jint,
    vertices: JFloatArray<'local>,
    uvs: JFloatArray<'local>,
    indices: JIntArray<'local>,
    hit_x: jfloat,
    hit_y: jfloat,
    hit_z: jfloat,
    world_radius: jfloat,
    argb_color: jint,
    opacity: jfloat,
    hardness: jfloat,
    is_eraser: jboolean,
    sym_mask: jint,
    out_dirty_rect: JIntArray<'local>,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let w = tex_w.max(0) as usize;
        let h = tex_h.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return JNI_FALSE;
        };
        if total == 0 {
            return JNI_FALSE;
        }
        let v_len = env.get_array_length(&vertices).unwrap_or(0).max(0) as usize;
        let uv_len = env.get_array_length(&uvs).unwrap_or(0).max(0) as usize;
        let i_len = env.get_array_length(&indices).unwrap_or(0).max(0) as usize;
        if v_len < 9 || i_len < 3 {
            return JNI_FALSE;
        }
        let mut px_i32 = vec![0i32; total];
        let mut verts = vec![0.0f32; v_len];
        let mut uv_buf = vec![0.0f32; uv_len];
        let mut idx_i32 = vec![0i32; i_len];
        if env.get_int_array_region(&target_argb, 0, &mut px_i32).is_err()
            || env.get_float_array_region(&vertices, 0, &mut verts).is_err()
            || (uv_len > 0 && env.get_float_array_region(&uvs, 0, &mut uv_buf).is_err())
            || env.get_int_array_region(&indices, 0, &mut idx_i32).is_err()
        {
            return JNI_FALSE;
        }
        let mut px_u32: Vec<u32> = px_i32.into_iter().map(|p| p as u32).collect();
        let idx_u32: Vec<u32> = idx_i32.into_iter().map(|i| i.max(0) as u32).collect();

        let dirty = studio3d_paint::paint_3d_spherical_argb(
            &mut px_u32,
            w,
            h,
            &verts,
            &uv_buf,
            &idx_u32,
            [hit_x, hit_y, hit_z],
            world_radius,
            argb_color as u32,
            opacity,
            hardness,
            is_eraser == JNI_TRUE,
            sym_mask.max(0) as u32,
        );
        if !out_dirty_rect.is_null() {
            let _ = env.set_int_array_region(&out_dirty_rect, 0, &dirty);
        }
        let out_i32: Vec<jint> = px_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&target_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeApplyUvSeamPaddingArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    radius_px: jint,
) -> jint {
    jni_catch(0, || {
        let w = width.max(0) as usize;
        let h = height.max(0) as usize;
        let Some(total) = w.checked_mul(h) else {
            return 0;
        };
        if total == 0 {
            return 0;
        }
        let mut px_i32 = vec![0i32; total];
        if env.get_int_array_region(&target_argb, 0, &mut px_i32).is_err() {
            return 0;
        }
        let mut px_u32: Vec<u32> = px_i32.into_iter().map(|p| p as u32).collect();
        let padded = studio3d_paint::apply_uv_seam_padding_argb(
            &mut px_u32,
            w,
            h,
            radius_px.clamp(0, 16) as usize,
        );
        if padded > 0 {
            let out_i32: Vec<jint> = px_u32.into_iter().map(|p| p as jint).collect();
            let _ = env.set_int_array_region(&target_argb, 0, &out_i32);
        }
        padded as jint
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeBucketFillUvArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_argb: JIntArray<'local>,
    width: jint,
    height: jint,
    seed_x: jint,
    seed_y: jint,
    fill_argb: jint,
    tolerance: jint,
    out_bounds: JIntArray<'local>,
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
        let mut px_i32 = vec![0i32; total];
        if env.get_int_array_region(&target_argb, 0, &mut px_i32).is_err() {
            return JNI_FALSE;
        }
        let mut px_u32: Vec<u32> = px_i32.into_iter().map(|p| p as u32).collect();
        let bounds = studio3d_paint::uv_bucket_fill_argb(
            &mut px_u32,
            w,
            h,
            seed_x,
            seed_y,
            fill_argb as u32,
            tolerance,
        );
        if bounds[2] < bounds[0] || bounds[3] < bounds[1] {
            return JNI_FALSE;
        }
        if !out_bounds.is_null() {
            let _ = env.set_int_array_region(&out_bounds, 0, &bounds);
        }
        let out_i32: Vec<jint> = px_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&target_argb, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

/// Bit-packed tier mesh decimation: returns `[posBits..., nrmBits..., uvBits..., indices...]`
/// and sets `outCounts = [newVertexCount, newIndexCount]`.
#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecimateMeshPacked<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    positions: JFloatArray<'local>,
    normals: JFloatArray<'local>,
    uvs: JFloatArray<'local>,
    indices: JIntArray<'local>,
    max_triangles: jint,
    out_counts: JIntArray<'local>,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let p_len = env.get_array_length(&positions).unwrap_or(0).max(0) as usize;
        let n_len = env.get_array_length(&normals).unwrap_or(0).max(0) as usize;
        let uv_len = env.get_array_length(&uvs).unwrap_or(0).max(0) as usize;
        let i_len = env.get_array_length(&indices).unwrap_or(0).max(0) as usize;
        if p_len < 9 || i_len < 3 {
            return JIntArray::default();
        }
        let mut p_buf = vec![0.0f32; p_len];
        let mut n_buf = vec![0.0f32; n_len];
        let mut uv_buf = vec![0.0f32; uv_len];
        let mut i_buf = vec![0i32; i_len];
        if env.get_float_array_region(&positions, 0, &mut p_buf).is_err()
            || (n_len > 0 && env.get_float_array_region(&normals, 0, &mut n_buf).is_err())
            || (uv_len > 0 && env.get_float_array_region(&uvs, 0, &mut uv_buf).is_err())
            || env.get_int_array_region(&indices, 0, &mut i_buf).is_err()
        {
            return JIntArray::default();
        }
        let i_u32: Vec<u32> = i_buf.into_iter().map(|i| i.max(0) as u32).collect();
        let dec = mesh_parser::decimate_mesh_for_tier(
            &p_buf,
            &n_buf,
            &uv_buf,
            &i_u32,
            max_triangles.max(12) as usize,
        );
        let new_v = dec.positions.len() / 3;
        let new_i = dec.indices.len();
        if !out_counts.is_null() {
            let _ = env.set_int_array_region(&out_counts, 0, &[new_v as jint, new_i as jint]);
        }
        let mut packed: Vec<jint> = Vec::with_capacity(
            dec.positions.len() + dec.normals.len() + dec.uvs.len() + dec.indices.len(),
        );
        for v in dec.positions {
            packed.push(v.to_bits() as jint);
        }
        for v in dec.normals {
            packed.push(v.to_bits() as jint);
        }
        for v in dec.uvs {
            packed.push(v.to_bits() as jint);
        }
        for idx in dec.indices {
            packed.push(idx as jint);
        }
        let Ok(out) = env.new_int_array(packed.len() as i32) else {
            return JIntArray::default();
        };
        if env.set_int_array_region(&out, 0, &packed).is_err() {
            return JIntArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeCompressLanVaultZip<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    json_payload: JString<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let json: String = env
            .get_string(&json_payload)
            .map(|s| s.into())
            .unwrap_or_default();
        if json.is_empty() {
            return JByteArray::default();
        }
        match lan_vault::compress_lan_vault_zip(&json) {
            Ok(bytes) => env.byte_array_from_slice(&bytes).unwrap_or_default(),
            Err(_) => JByteArray::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeDecompressLanVaultZip<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    zip_bytes: JByteArray<'local>,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let Ok(bytes) = env.convert_byte_array(&zip_bytes) else {
            return JString::default();
        };
        match lan_vault::decompress_lan_vault_zip(&bytes) {
            Ok(json) => env.new_string(json).unwrap_or_default(),
            Err(_) => JString::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeStampCustomBrushDirectBuffer<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    target_direct: JByteBuffer<'local>,
    width: jint,
    height: jint,
    style_code: JString<'local>,
    points_5f: JFloatArray<'local>,
    primary_argb: jint,
    secondary_argb: jint,
    multi_colors_argb: JIntArray<'local>,
    multi_mix: jfloat,
    brush_size: jfloat,
    opacity: jfloat,
    hardness: jfloat,
    spacing: jfloat,
    bite_size: jfloat,
    wc_color_shift: jfloat,
    wc_blur_bleed: jfloat,
    wc_auto_dots: jboolean,
    wc_shape_idx: jint,
    wc_settled: jboolean,
    troinha_seed: jlong,
    troinha_mechanics: JString<'local>,
    scenery_shape_idx: jint,
    scenery_blur: jfloat,
    scenery_particles: jfloat,
    is_rgba_byte_order: jboolean,
    out_dirty_rect: JIntArray<'local>,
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
        if pixel_count == 0 || target_direct.is_null() {
            return JNI_FALSE;
        }
        let Ok(ptr) = env.get_direct_buffer_address(&target_direct) else {
            return JNI_FALSE;
        };
        let Ok(cap) = env.get_direct_buffer_capacity(&target_direct) else {
            return JNI_FALSE;
        };
        if ptr.is_null() || cap < req_bytes || (ptr as usize) % std::mem::align_of::<u32>() != 0 {
            return JNI_FALSE;
        }

        let style_str: String = env.get_string(&style_code).map(|s| s.into()).unwrap_or_default();
        let mechs_str: String = env
            .get_string(&troinha_mechanics)
            .map(|s| s.into())
            .unwrap_or_default();

        const MAX_BRUSH_FLOATS: usize = 65_536;
        let p_len = (env.get_array_length(&points_5f).unwrap_or(0).max(0) as usize).min(MAX_BRUSH_FLOATS);
        if p_len < 5 {
            return JNI_FALSE;
        }
        let mut pts = vec![0.0f32; p_len];
        if env.get_float_array_region(&points_5f, 0, &mut pts).is_err() {
            return JNI_FALSE;
        }

        let swizzle = |raw: u32| -> u32 {
            if is_rgba_byte_order == JNI_TRUE {
                (raw & 0xFF00_FF00) | ((raw & 0x00FF_0000) >> 16) | ((raw & 0x0000_00FF) << 16)
            } else {
                raw
            }
        };

        let mc_len = if !multi_colors_argb.is_null() {
            env.get_array_length(&multi_colors_argb).unwrap_or(0).max(0) as usize
        } else {
            0
        };
        let mut mc_i32 = vec![0i32; mc_len.min(8)];
        if !mc_i32.is_empty() {
            let _ = env.get_int_array_region(&multi_colors_argb, 0, &mut mc_i32);
        }
        let mc_u32: Vec<u32> = mc_i32.into_iter().map(|c| swizzle(c as u32)).collect();

        // SAFETY: `ptr` non-null, 4-byte aligned, `cap >= pixel_count * 4` verified above.
        let target_slice = unsafe { std::slice::from_raw_parts_mut(ptr as *mut u32, pixel_count) };
        let spec = CustomBrushSpec {
            style: &style_str,
            primary_argb: swizzle(primary_argb as u32),
            secondary_argb: swizzle(secondary_argb as u32),
            multi_colors: &mc_u32,
            multi_mix,
            brush_size,
            opacity,
            hardness,
            spacing,
            bite_size,
            wc_color_shift,
            wc_blur_bleed,
            wc_auto_dots: wc_auto_dots == JNI_TRUE,
            wc_shape_idx,
            wc_settled: wc_settled == JNI_TRUE,
            troinha_seed: troinha_seed.max(0) as u64,
            troinha_mechanics: &mechs_str,
            scenery_shape_idx,
            scenery_blur,
            scenery_particles,
        };
        let dirty = custom_brushes::stamp_custom_brush_argb(target_slice, w, h, &pts, &spec);
        if !out_dirty_rect.is_null() {
            let _ = env.set_int_array_region(&out_dirty_rect, 0, &dirty);
        }
        if dirty[4] == 1 { JNI_TRUE } else { JNI_FALSE }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportInit(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(0, || crate::export_engine::rust_export_init() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportWake(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(2, || crate::export_engine::rust_export_wake() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportBeginDrain(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(3, || crate::export_engine::rust_export_begin_drain() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportEnterSleep(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(1, || crate::export_engine::rust_export_enter_sleep() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportRelease(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(0, || crate::export_engine::rust_export_release() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportStatus(
    _env: JNIEnv,
    _cls: JClass,
) -> jint {
    jni_catch(0, || crate::export_engine::rust_export_status() as jint)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportRequestCancel(
    _env: JNIEnv,
    _cls: JClass,
) {
    jni_catch((), || crate::export_engine::request_export_cancel());
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportProcessFrameArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_argb: JIntArray<'local>,
    src_w: jint,
    src_h: jint,
    dst_w: jint,
    dst_h: jint,
    sharpen_amount: jfloat,
    dither_deband: jboolean,
    scale_algo: jint,
    color_space: jint,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let sw = src_w.max(0) as usize;
        let sh = src_h.max(0) as usize;
        let Some(src_total) = sw.checked_mul(sh) else {
            return JIntArray::default();
        };
        if src_total == 0 {
            return JIntArray::default();
        }
        let mut raw = vec![0i32; src_total];
        if env.get_int_array_region(&src_argb, 0, &mut raw).is_err() {
            return JIntArray::default();
        }
        let u32_pixels: Vec<u32> = raw.into_iter().map(|v| v as u32).collect();
        let cfg = crate::export_engine::FilterPipelineConfig {
            sharpen_amount,
            dither_deband: dither_deband == JNI_TRUE,
            scale_algo: crate::export_engine::RustScaleAlgo::from_i32(scale_algo),
            dst_width: dst_w.max(0) as usize,
            dst_height: dst_h.max(0) as usize,
            color_space: crate::export_engine::RustColorSpace::from_i32(color_space),
        };
        let out_u32 = crate::export_engine::process_frame_argb(&u32_pixels, sw, sh, &cfg);
        let Ok(out_arr) = env.new_int_array(out_u32.len() as i32) else {
            return JIntArray::default();
        };
        let out_i32: Vec<jint> = out_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&out_arr, 0, &out_i32).is_err() {
            return JIntArray::default();
        }
        out_arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeExportArgbToI420Padded<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_argb: JIntArray<'local>,
    src_w: jint,
    src_h: jint,
    out_dims: JIntArray<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let sw = src_w.max(0) as usize;
        let sh = src_h.max(0) as usize;
        let Some(total) = sw.checked_mul(sh) else {
            return JByteArray::default();
        };
        if total == 0 {
            return JByteArray::default();
        }
        let mut raw = vec![0i32; total];
        if env.get_int_array_region(&src_argb, 0, &mut raw).is_err() {
            return JByteArray::default();
        }
        let u32_pixels: Vec<u32> = raw.into_iter().map(|v| v as u32).collect();
        let (ew, eh, yuv) = crate::export_engine::argb_to_i420_even_padded(&u32_pixels, sw, sh);
        if !out_dims.is_null() {
            let dims = [ew as jint, eh as jint];
            let _ = env.set_int_array_region(&out_dims, 0, &dims);
        }
        env.byte_array_from_slice(&yuv).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGifStreamBegin(
    _env: JNIEnv,
    _cls: JClass,
    width: jint,
    height: jint,
    repeat_count: jint,
    dither: jboolean,
) -> jlong {
    jni_catch(0, || {
        let w = width.clamp(1, 65535) as u16;
        let h = height.clamp(1, 65535) as u16;
        let rep = repeat_count.clamp(0, 65535) as u16;
        crate::export_engine::gif_stream_begin(w, h, rep, dither == JNI_TRUE) as jlong
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGifStreamPushFrame<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
    argb_pixels: JIntArray<'local>,
    delay_cs: jint,
) -> jboolean {
    jni_catch(JNI_FALSE, || {
        let Ok(len) = env.get_array_length(&argb_pixels) else {
            return JNI_FALSE;
        };
        if len <= 0 || handle <= 0 {
            return JNI_FALSE;
        }
        let mut raw = vec![0i32; len as usize];
        if env.get_int_array_region(&argb_pixels, 0, &mut raw).is_err() {
            return JNI_FALSE;
        }
        let u32_pixels: Vec<u32> = raw.into_iter().map(|v| v as u32).collect();
        let ok = crate::export_engine::gif_stream_push_frame(
            handle as u64,
            &u32_pixels,
            delay_cs.clamp(1, 65535) as u16,
        );
        if ok { JNI_TRUE } else { JNI_FALSE }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGifStreamFinish<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    handle: jlong,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        if handle <= 0 {
            return JByteArray::default();
        }
        let bytes = crate::export_engine::gif_stream_finish(handle as u64);
        env.byte_array_from_slice(&bytes).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeMixAudioTrackStereo<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    pcm_samples: jni::objects::JShortArray<'local>,
    start_sec: jni::sys::jdouble,
    trim_in_sec: jni::sys::jdouble,
    trim_out_sec: jni::sys::jdouble,
    volume_percent: jint,
    muted: jboolean,
    solo: jboolean,
    fade_in_sec: jfloat,
    fade_out_sec: jfloat,
    total_duration_sec: jni::sys::jdouble,
    sample_rate_hz: jint,
) -> jni::objects::JShortArray<'local> {
    jni_catch(jni::objects::JShortArray::default(), || {
        let Ok(len) = env.get_array_length(&pcm_samples) else {
            return jni::objects::JShortArray::default();
        };
        if len <= 0 || sample_rate_hz <= 0 {
            return jni::objects::JShortArray::default();
        }
        let mut raw = vec![0i16; len as usize];
        if env.get_short_array_region(&pcm_samples, 0, &mut raw).is_err() {
            return jni::objects::JShortArray::default();
        }
        let spec = crate::audio_mixer::AudioTrackMixSpec {
            track_id: "track".to_string(),
            start_sec,
            trim_in_sec,
            trim_out_sec,
            volume_percent,
            muted: muted == JNI_TRUE,
            solo: solo == JNI_TRUE,
            fade_in_sec,
            fade_out_sec,
            stereo_pcm_i16: raw,
        };
        let mixed = crate::audio_mixer::mix_tracks_to_stereo_i16(
            &[spec],
            total_duration_sec,
            sample_rate_hz as u32,
            crate::export_engine::export_cancel_flag(),
        );
        let Ok(out) = env.new_short_array(mixed.len() as i32) else {
            return jni::objects::JShortArray::default();
        };
        if env.set_short_array_region(&out, 0, &mixed).is_err() {
            return jni::objects::JShortArray::default();
        }
        out
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeFloodFillCanonicalRgba8(
    mut env: JNIEnv,
    _cls: JClass,
    argb_pixels: JIntArray,
    width: jint,
    height: jint,
    start_x: jint,
    start_y: jint,
    fill_color_argb: jint,
    tolerance: jint,
    is_premultiplied: jboolean,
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
        let mut raw = vec![0i32; total];
        if env.get_int_array_region(&argb_pixels, 0, &mut raw).is_err() {
            return JNI_FALSE;
        }
        let mut pixels_u32: Vec<u32> = raw.into_iter().map(|v| v as u32).collect();
        let changed = crate::canvas_tools::flood_fill_canonical_rgba8(
            &mut pixels_u32,
            w,
            h,
            start_x,
            start_y,
            fill_color_argb as u32,
            tolerance,
            is_premultiplied == JNI_TRUE,
        );
        if changed.is_err() {
            return JNI_FALSE;
        }
        let out_i32: Vec<jint> = pixels_u32.into_iter().map(|p| p as jint).collect();
        if env.set_int_array_region(&argb_pixels, 0, &out_i32).is_err() {
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativePackKhqZip<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    manifest_json: JString<'local>,
    pages_json: jni::objects::JObjectArray<'local>,
    font_names: jni::objects::JObjectArray<'local>,
    font_blobs: jni::objects::JObjectArray<'local>,
) -> JByteArray<'local> {
    jni_catch(JByteArray::default(), || {
        let Ok(manifest) = env.get_string(&manifest_json) else {
            return JByteArray::default();
        };
        let manifest_str: String = manifest.into();

        let page_count = env.get_array_length(&pages_json).unwrap_or(0).max(0) as i32;
        let mut pages = Vec::with_capacity(page_count as usize);
        for i in 0..page_count {
            let Ok(obj) = env.get_object_array_element(&pages_json, i) else {
                return JByteArray::default();
            };
            let jstr = JString::from(obj);
            let Ok(s) = env.get_string(&jstr) else {
                return JByteArray::default();
            };
            pages.push(String::from(s));
        }

        let font_count = env.get_array_length(&font_names).unwrap_or(0).max(0) as i32;
        let blob_count = env.get_array_length(&font_blobs).unwrap_or(0).max(0) as i32;
        let pair_count = font_count.min(blob_count);
        let mut owned_fonts: Vec<(String, Vec<u8>)> = Vec::with_capacity(pair_count as usize);
        for i in 0..pair_count {
            let Ok(name_obj) = env.get_object_array_element(&font_names, i) else {
                continue;
            };
            let name_str = JString::from(name_obj);
            let Ok(name_java) = env.get_string(&name_str) else {
                continue;
            };
            let Ok(blob_obj) = env.get_object_array_element(&font_blobs, i) else {
                continue;
            };
            let blob_arr = JByteArray::from(blob_obj);
            let Ok(bytes) = env.convert_byte_array(&blob_arr) else {
                continue;
            };
            owned_fonts.push((String::from(name_java), bytes));
        }

        let font_refs: Vec<(&str, &[u8])> = owned_fonts
            .iter()
            .map(|(n, b)| (n.as_str(), b.as_slice()))
            .collect();

        match crate::khq_format::pack_khq_zip(&manifest_str, &pages, &font_refs) {
            Ok(zip_bytes) => env.byte_array_from_slice(&zip_bytes).unwrap_or_default(),
            Err(_) => JByteArray::default(),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeUnpackKhqZip<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    zip_bytes: JByteArray<'local>,
) -> jni::objects::JObjectArray<'local> {
    jni_catch(jni::objects::JObjectArray::default(), || {
        let Ok(raw) = env.convert_byte_array(&zip_bytes) else {
            return jni::objects::JObjectArray::default();
        };
        let Ok((manifest, pages)) = crate::khq_format::unpack_khq_zip(&raw) else {
            return jni::objects::JObjectArray::default();
        };
        let Ok(str_cls) = env.find_class("java/lang/String") else {
            return jni::objects::JObjectArray::default();
        };
        let total = 1 + pages.len();
        let Ok(empty_str) = env.new_string("") else {
            return jni::objects::JObjectArray::default();
        };
        let Ok(out_arr) = env.new_object_array(total as i32, &str_cls, &empty_str) else {
            return jni::objects::JObjectArray::default();
        };
        let Ok(m_jstr) = env.new_string(&manifest) else {
            return jni::objects::JObjectArray::default();
        };
        if env.set_object_array_element(&out_arr, 0, &m_jstr).is_err() {
            return jni::objects::JObjectArray::default();
        }
        for (idx, p) in pages.iter().enumerate() {
            let Ok(p_jstr) = env.new_string(p) else {
                return jni::objects::JObjectArray::default();
            };
            if env
                .set_object_array_element(&out_arr, (idx + 1) as i32, &p_jstr)
                .is_err()
            {
                return jni::objects::JObjectArray::default();
            }
        }
        out_arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeConfigureContinuousCanvasJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    min_zoom: jfloat,
    max_zoom: jfloat,
    anisotropy: jfloat,
    requested_zoom: jfloat,
    max_mip_levels: jint,
) -> JString<'local> {
    jni_catch(JString::default(), || {
        let mut core = match crate::render_engine::global_engine_core().lock() {
            Ok(g) => g,
            Err(poisoned) => poisoned.into_inner(),
        };
        core.continuous_filter.zoom_min = if min_zoom.is_finite() {
            min_zoom.clamp(0.01, 1.0)
        } else {
            crate::continuous_canvas::DEFAULT_MIN_ZOOM
        };
        core.continuous_filter.zoom_max = if max_zoom.is_finite() {
            max_zoom.clamp(1.0, 100.0)
        } else {
            crate::continuous_canvas::DEFAULT_MAX_ZOOM
        };
        core.continuous_filter.anisotropy = if anisotropy.is_finite() {
            anisotropy.clamp(1.0, 16.0)
        } else {
            crate::continuous_canvas::DEFAULT_ANISOTROPY
        };
        core.continuous_filter.continuous_mipmap_enabled = true;
        core.continuous_filter.chunk_pipeline_enabled = false;
        let plan = core.plan_continuous(requested_zoom, max_mip_levels);
        let json = serde_json::to_string(&plan).unwrap_or_else(|_| "{}".to_string());
        env.new_string(json).unwrap_or_default()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeCommitStrokeDirtyRectArgb<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    layer_dst_argb: JIntArray<'local>,
    dst_w: jint,
    dst_h: jint,
    patch_argb: JIntArray<'local>,
    patch_x: jint,
    patch_y: jint,
    patch_w: jint,
    patch_h: jint,
    opacity: jfloat,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let dw = dst_w.max(0) as usize;
        let dh = dst_h.max(0) as usize;
        let pw = patch_w.max(0) as usize;
        let ph = patch_h.max(0) as usize;
        let Some(dst_total) = dw.checked_mul(dh) else {
            return JIntArray::default();
        };
        let Some(patch_total) = pw.checked_mul(ph) else {
            return JIntArray::default();
        };
        if dst_total == 0 || patch_total == 0 {
            return JIntArray::default();
        }
        let mut dst_i32 = vec![0i32; dst_total];
        let mut patch_i32 = vec![0i32; patch_total];
        if env.get_int_array_region(&layer_dst_argb, 0, &mut dst_i32).is_err()
            || env.get_int_array_region(&patch_argb, 0, &mut patch_i32).is_err()
        {
            return JIntArray::default();
        }
        let mut dst_u32: Vec<u32> = dst_i32.into_iter().map(|v| v as u32).collect();
        let patch_u32: Vec<u32> = patch_i32.into_iter().map(|v| v as u32).collect();
        let dirty = crate::continuous_canvas::commit_patch_dirty_rect_argb(
            &mut dst_u32,
            dw,
            dh,
            &patch_u32,
            patch_x,
            patch_y,
            pw,
            ph,
            opacity,
        );
        if dirty[4] == 1 {
            let out_dst_i32: Vec<jint> = dst_u32.into_iter().map(|v| v as jint).collect();
            if env.set_int_array_region(&layer_dst_argb, 0, &out_dst_i32).is_err() {
                return JIntArray::default();
            }
        }
        let Ok(out_dirty) = env.new_int_array(5) else {
            return JIntArray::default();
        };
        let _ = env.set_int_array_region(&out_dirty, 0, &dirty);
        out_dirty
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGenerateMipLevelArgb<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
    src_argb: JIntArray<'local>,
    src_w: jint,
    src_h: jint,
) -> JIntArray<'local> {
    jni_catch(JIntArray::default(), || {
        let sw = src_w.max(0) as usize;
        let sh = src_h.max(0) as usize;
        let Some(total) = sw.checked_mul(sh) else {
            return JIntArray::default();
        };
        if total == 0 {
            return JIntArray::default();
        }
        let mut raw = vec![0i32; total];
        if env.get_int_array_region(&src_argb, 0, &mut raw).is_err() {
            return JIntArray::default();
        }
        let src_u32: Vec<u32> = raw.into_iter().map(|v| v as u32).collect();
        let (mip_u32, _mw, _mh) = crate::continuous_canvas::generate_mip_level_argb(&src_u32, sw, sh);
        let Ok(out_arr) = env.new_int_array(mip_u32.len() as i32) else {
            return JIntArray::default();
        };
        let mip_i32: Vec<jint> = mip_u32.into_iter().map(|v| v as jint).collect();
        if env.set_int_array_region(&out_arr, 0, &mip_i32).is_err() {
            return JIntArray::default();
        }
        out_arr
    })
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSelectContinuousMipLevel(
    _env: JNIEnv,
    _cls: JClass,
    screen_px_per_proj_px: jfloat,
    max_levels: jint,
) -> jint {
    jni_catch(0, || {
        crate::continuous_canvas::select_mip_level_for_scale(screen_px_per_proj_px, max_levels)
    })
}



