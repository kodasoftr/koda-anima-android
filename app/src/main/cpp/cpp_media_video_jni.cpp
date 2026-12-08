#include <jni.h>
#include <cstdint>
#include <string>

#include "cpp_media_video.h"

extern "C" {

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeInit(JNIEnv* /*env*/, jclass /*cls*/) {
    return static_cast<jint>(cpp_media_video_init());
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeWake(JNIEnv* /*env*/, jclass /*cls*/) {
    return static_cast<jint>(cpp_media_video_wake());
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeEnterSleep(JNIEnv* /*env*/, jclass /*cls*/) {
    return static_cast<jint>(cpp_media_video_enter_sleep());
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeRelease(JNIEnv* /*env*/, jclass /*cls*/) {
    return static_cast<jint>(cpp_media_video_release());
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeStatus(JNIEnv* /*env*/, jclass /*cls*/) {
    return static_cast<jint>(cpp_media_video_status());
}

JNIEXPORT jlong JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeOpenSession(
    JNIEnv* env,
    jclass /*cls*/,
    jstring output_path,
    jint width,
    jint height,
    jint fps,
    jint bitrate_kbps,
    jint container_id,
    jint audio_sample_rate_hz,
    jint audio_channels,
    jboolean audio_enabled
) {
    if (output_path == nullptr) return 0;
    const char* raw_path = env->GetStringUTFChars(output_path, nullptr);
    if (raw_path == nullptr) return 0;

    CppVideoSession* session = cpp_media_video_open_session(
        raw_path,
        static_cast<int32_t>(width),
        static_cast<int32_t>(height),
        static_cast<int32_t>(fps),
        static_cast<int32_t>(bitrate_kbps),
        static_cast<int32_t>(container_id),
        static_cast<int32_t>(audio_sample_rate_hz),
        static_cast<int32_t>(audio_channels),
        audio_enabled == JNI_TRUE ? 1 : 0
    );
    env->ReleaseStringUTFChars(output_path, raw_path);
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativePushRgbaFrame(
    JNIEnv* env,
    jclass /*cls*/,
    jlong handle,
    jbyteArray rgba_bytes,
    jint width,
    jint height,
    jlong pts_us
) {
    if (handle == 0 || rgba_bytes == nullptr) return -1;
    auto* session = reinterpret_cast<CppVideoSession*>(handle);
    const jsize len = env->GetArrayLength(rgba_bytes);
    if (len <= 0) return -1;
    jbyte* elems = env->GetByteArrayElements(rgba_bytes, nullptr);
    if (elems == nullptr) return -1;

    const int32_t rc = cpp_media_video_push_rgba_frame(
        session,
        reinterpret_cast<const uint8_t*>(elems),
        static_cast<int32_t>(len),
        static_cast<int32_t>(width),
        static_cast<int32_t>(height),
        static_cast<int64_t>(pts_us)
    );
    env->ReleaseByteArrayElements(rgba_bytes, elems, JNI_ABORT);
    return static_cast<jint>(rc);
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativePushAudioPcm(
    JNIEnv* env,
    jclass /*cls*/,
    jlong handle,
    jshortArray pcm_samples,
    jlong pts_us
) {
    if (handle == 0 || pcm_samples == nullptr) return -1;
    auto* session = reinterpret_cast<CppVideoSession*>(handle);
    const jsize len = env->GetArrayLength(pcm_samples);
    if (len <= 0) return 0;
    jshort* elems = env->GetShortArrayElements(pcm_samples, nullptr);
    if (elems == nullptr) return -1;

    const int32_t rc = cpp_media_video_push_audio_pcm(
        session,
        reinterpret_cast<const int16_t*>(elems),
        static_cast<int32_t>(len),
        static_cast<int64_t>(pts_us)
    );
    env->ReleaseShortArrayElements(pcm_samples, elems, JNI_ABORT);
    return static_cast<jint>(rc);
}

JNIEXPORT void JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeRequestCancel(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle
) {
    if (handle != 0) {
        cpp_media_video_request_cancel(reinterpret_cast<CppVideoSession*>(handle));
    }
}

JNIEXPORT jint JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeFinishAndMux(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle
) {
    if (handle == 0) return -1;
    return static_cast<jint>(cpp_media_video_finish_and_mux(reinterpret_cast<CppVideoSession*>(handle)));
}

JNIEXPORT void JNICALL
Java_com_example_engine_CppMediaVideoBridge_nativeDestroySession(
    JNIEnv* /*env*/,
    jclass /*cls*/,
    jlong handle
) {
    if (handle != 0) {
        cpp_media_video_destroy_session(reinterpret_cast<CppVideoSession*>(handle));
    }
}

} // extern "C"
