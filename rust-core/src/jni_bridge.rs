use crate::chunk_engine::{self, WorldBounds};
use crate::coop_lan;
use crate::module3_symbols::{self, SymbolInstanceInput};
use crate::power_perf;
use crate::render_engine::{self, StylusSample};
use jni::objects::{JByteBuffer, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeSetPowerSubModeJson<'local>(
    mut env: JNIEnv<'local>,
    _cls: JClass<'local>,
    sub_mode_code: JString<'local>,
) -> JString<'local> {
    let raw: String = env
        .get_string(&sub_mode_code)
        .map(|s| s.into())
        .unwrap_or_default();
    let policy = power_perf::set_power_sub_mode_code(&raw);
    match serde_json::to_string(&policy) {
        Ok(json) => env.new_string(json).unwrap_or_default(),
        Err(_) => JString::default(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_NativeRustBridge_nativeGetPowerPolicyJson<'local>(
    env: JNIEnv<'local>,
    _cls: JClass<'local>,
) -> JString<'local> {
    let policy = power_perf::current_power_policy();
    match serde_json::to_string(&policy) {
        Ok(json) => env.new_string(json).unwrap_or_default(),
        Err(_) => JString::default(),
    }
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
    let sample = StylusSample {
        x: floats[0],
        y: floats[1],
        pressure: floats[2],
        tilt_x: floats[3],
        tilt_y: floats[4],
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
    let p = render_engine::compute_play_projection(buf_w, buf_h, proj_w, proj_h);
    let arr_vals = [p.scale_x, p.scale_y, p.proj_width, p.proj_height];
    let Ok(out) = env.new_float_array(4) else {
        return JFloatArray::default();
    };
    if env.set_float_array_region(&out, 0, &arr_vals).is_err() {
        return JFloatArray::default();
    }
    out
}
