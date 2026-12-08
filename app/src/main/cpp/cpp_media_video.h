#ifndef KODANIMA_CPP_MEDIA_VIDEO_H
#define KODANIMA_CPP_MEDIA_VIDEO_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef enum CppVideoModuleState {
    CPP_VIDEO_STATE_UNLOADED = 0,
    CPP_VIDEO_STATE_IDLE_SLEEP = 1,
    CPP_VIDEO_STATE_ACTIVE = 2,
    CPP_VIDEO_STATE_DRAINING = 3
} CppVideoModuleState;

typedef enum CppVideoContainer {
    CPP_CONTAINER_MP4 = 0,
    CPP_CONTAINER_MOV = 1,
    CPP_CONTAINER_WEBM = 2
} CppVideoContainer;

typedef struct CppVideoSession CppVideoSession;

/* Minimal lifecycle C ABI */
int32_t cpp_media_video_init(void);
int32_t cpp_media_video_wake(void);
int32_t cpp_media_video_enter_sleep(void);
int32_t cpp_media_video_release(void);
int32_t cpp_media_video_status(void);

/* Video session ABI */
CppVideoSession* cpp_media_video_open_session(
    const char* output_path,
    int32_t width,
    int32_t height,
    int32_t fps,
    int32_t bitrate_kbps,
    int32_t container_id,
    int32_t audio_sample_rate_hz,
    int32_t audio_channels,
    int32_t audio_enabled
);

int32_t cpp_media_video_push_rgba_frame(
    CppVideoSession* session,
    const uint8_t* rgba_bytes,
    int32_t byte_len,
    int32_t width,
    int32_t height,
    int64_t pts_us
);

int32_t cpp_media_video_push_audio_pcm(
    CppVideoSession* session,
    const int16_t* pcm_samples,
    int32_t sample_count,
    int64_t pts_us
);

void cpp_media_video_request_cancel(CppVideoSession* session);
int32_t cpp_media_video_finish_and_mux(CppVideoSession* session);
void cpp_media_video_destroy_session(CppVideoSession* session);

#ifdef __cplusplus
}
#endif

#endif /* KODANIMA_CPP_MEDIA_VIDEO_H */
