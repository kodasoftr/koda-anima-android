pub mod archive_relink;
pub mod frame_interp;
pub mod mesh_parser;
pub mod texture_decoder;

use jni::objects::{JByteArray, JClass, JIntArray, JString};
use jni::sys::{jboolean, jfloat, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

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
    let hint: String = env
        .get_string(&ext_hint)
        .map(|s| s.into())
        .unwrap_or_default();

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
