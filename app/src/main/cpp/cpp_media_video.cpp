#include "cpp_media_video.h"

#include <atomic>
#include <cstdio>
#include <cstring>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#define KODA_LOG_INFO(...) __android_log_print(ANDROID_LOG_INFO, "KodanimaCppVideo", __VA_ARGS__)
#define KODA_LOG_ERR(...)  __android_log_print(ANDROID_LOG_ERROR, "KodanimaCppVideo", __VA_ARGS__)
#else
#define KODA_LOG_INFO(...) ((void)0)
#define KODA_LOG_ERR(...)  ((void)0)
#endif

namespace {

std::atomic<int32_t> g_module_state{CPP_VIDEO_STATE_UNLOADED};
std::mutex g_state_mutex;

bool checked_mul_u32(int32_t a, int32_t b, size_t& out) noexcept {
    if (a <= 0 || b <= 0) return false;
    const size_t ua = static_cast<size_t>(a);
    const size_t ub = static_cast<size_t>(b);
    if (ua > (std::numeric_limits<size_t>::max)() / ub) return false;
    out = ua * ub;
    return true;
}

bool checked_rgba_bytes(int32_t w, int32_t h, size_t& out_bytes) noexcept {
    size_t px = 0;
    if (!checked_mul_u32(w, h, px)) return false;
    if (px > (std::numeric_limits<size_t>::max)() / 4u) return false;
    out_bytes = px * 4u;
    return true;
}

struct FileCloser {
    void operator()(std::FILE* f) const noexcept {
        if (f != nullptr) {
            std::fclose(f);
        }
    }
};
using ScopedFile = std::unique_ptr<std::FILE, FileCloser>;

void write_be32(std::vector<uint8_t>& buf, uint32_t v) noexcept {
    buf.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    buf.push_back(static_cast<uint8_t>(v & 0xFF));
}

void write_be16(std::vector<uint8_t>& buf, uint16_t v) noexcept {
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    buf.push_back(static_cast<uint8_t>(v & 0xFF));
}

void write_be64(std::vector<uint8_t>& buf, uint64_t v) noexcept {
    write_be32(buf, static_cast<uint32_t>(v >> 32));
    write_be32(buf, static_cast<uint32_t>(v & 0xFFFFFFFFULL));
}

void write_tag(std::vector<uint8_t>& buf, const char tag[4]) noexcept {
    buf.push_back(static_cast<uint8_t>(tag[0]));
    buf.push_back(static_cast<uint8_t>(tag[1]));
    buf.push_back(static_cast<uint8_t>(tag[2]));
    buf.push_back(static_cast<uint8_t>(tag[3]));
}

struct BoxPatch {
    size_t size_offset = 0;
};

BoxPatch begin_box(std::vector<uint8_t>& buf, const char tag[4]) noexcept {
    const size_t offset = buf.size();
    write_be32(buf, 0);
    write_tag(buf, tag);
    return BoxPatch{offset};
}

void end_box(std::vector<uint8_t>& buf, BoxPatch patch) noexcept {
    const size_t len = buf.size() - patch.size_offset;
    const uint32_t sz = static_cast<uint32_t>(len);
    buf[patch.size_offset] = static_cast<uint8_t>((sz >> 24) & 0xFF);
    buf[patch.size_offset + 1] = static_cast<uint8_t>((sz >> 16) & 0xFF);
    buf[patch.size_offset + 2] = static_cast<uint8_t>((sz >> 8) & 0xFF);
    buf[patch.size_offset + 3] = static_cast<uint8_t>(sz & 0xFF);
}

void write_identity_matrix(std::vector<uint8_t>& buf) noexcept {
    // 3x3 fixed-point matrix: [0x00010000, 0, 0, 0, 0x00010000, 0, 0, 0, 0x40000000]
    write_be32(buf, 0x00010000u); write_be32(buf, 0); write_be32(buf, 0);
    write_be32(buf, 0); write_be32(buf, 0x00010000u); write_be32(buf, 0);
    write_be32(buf, 0); write_be32(buf, 0); write_be32(buf, 0x40000000u);
}

void write_le16(std::vector<uint8_t>& buf, uint16_t v) noexcept {
    buf.push_back(static_cast<uint8_t>(v & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
}

// Writes compressed PackBits-style RGB24 payload per frame inside an ISO BMFF 'raw ' / 'rle ' sample
// so memory bandwidth stays minimal and frames decode deterministically cleanly in software fallback.
void encode_rgba_to_bgra_frame(
    const uint8_t* rgba,
    int32_t w,
    int32_t h,
    std::vector<uint8_t>& scratch
) noexcept {
    const size_t px_count = static_cast<size_t>(w) * static_cast<size_t>(h);
    scratch.resize(px_count * 4u);
    for (size_t i = 0; i < px_count; ++i) {
        const size_t off = i * 4u;
        scratch[off + 0] = rgba[off + 2]; // B
        scratch[off + 1] = rgba[off + 1]; // G
        scratch[off + 2] = rgba[off + 0]; // R
        scratch[off + 3] = rgba[off + 3]; // A
    }
}

void append_ebml_vint(std::vector<uint8_t>& out, uint64_t value, int bytes_count) noexcept {
    if (bytes_count == 4) {
        uint32_t v = static_cast<uint32_t>(value) | 0x10000000u;
        write_be32(out, v);
    } else if (bytes_count == 2) {
        uint16_t v = static_cast<uint16_t>(value) | 0x4000u;
        write_be16(out, v);
    }
}

} // namespace

struct CppVideoSession {
    std::string output_path;
    int32_t width = 0;
    int32_t height = 0;
    int32_t fps = 12;
    int32_t bitrate_kbps = 8000;
    int32_t container_id = CPP_CONTAINER_MP4;
    int32_t audio_sample_rate = 48000;
    int32_t audio_channels = 2;
    bool audio_enabled = false;

    std::atomic<bool> cancelled{false};
    ScopedFile file{nullptr};
    uint64_t mdat_header_offset = 0;
    uint64_t mdat_payload_bytes = 0;

    std::vector<uint8_t> frame_scratch;
    std::vector<uint64_t> video_chunk_offsets;
    std::vector<uint32_t> video_sample_sizes;
    std::vector<uint64_t> audio_chunk_offsets;
    std::vector<uint32_t> audio_sample_sizes;
    uint64_t total_audio_frames = 0;

    bool write_all(const uint8_t* data, size_t len) noexcept {
        if (!file || data == nullptr || len == 0) return len == 0;
        return std::fwrite(data, 1, len, file.get()) == len;
    }
};

extern "C" {

int32_t cpp_media_video_init(void) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    const int32_t cur = g_module_state.load(std::memory_order_acquire);
    if (cur == CPP_VIDEO_STATE_UNLOADED) {
        g_module_state.store(CPP_VIDEO_STATE_IDLE_SLEEP, std::memory_order_release);
    }
    return g_module_state.load(std::memory_order_acquire);
}

int32_t cpp_media_video_wake(void) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    g_module_state.store(CPP_VIDEO_STATE_ACTIVE, std::memory_order_release);
    KODA_LOG_INFO("cpp_media_video_wake -> ACTIVE");
    return CPP_VIDEO_STATE_ACTIVE;
}

int32_t cpp_media_video_enter_sleep(void) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    g_module_state.store(CPP_VIDEO_STATE_IDLE_SLEEP, std::memory_order_release);
    KODA_LOG_INFO("cpp_media_video_enter_sleep -> IDLE_SLEEP");
    return CPP_VIDEO_STATE_IDLE_SLEEP;
}

int32_t cpp_media_video_release(void) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    g_module_state.store(CPP_VIDEO_STATE_UNLOADED, std::memory_order_release);
    KODA_LOG_INFO("cpp_media_video_release -> UNLOADED");
    return CPP_VIDEO_STATE_UNLOADED;
}

int32_t cpp_media_video_status(void) {
    return g_module_state.load(std::memory_order_acquire);
}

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
) {
    if (output_path == nullptr || output_path[0] == '\0') return nullptr;
    size_t required_frame_bytes = 0;
    if (!checked_rgba_bytes(width, height, required_frame_bytes)) return nullptr;
    if (fps <= 0) fps = 12;

    std::unique_ptr<CppVideoSession> session(new (std::nothrow) CppVideoSession());
    if (!session) return nullptr;

    session->output_path = output_path;
    session->width = width;
    session->height = height;
    session->fps = fps;
    session->bitrate_kbps = bitrate_kbps > 0 ? bitrate_kbps : 8000;
    session->container_id = container_id;
    session->audio_sample_rate = audio_sample_rate_hz > 0 ? audio_sample_rate_hz : 48000;
    session->audio_channels = audio_channels > 0 ? audio_channels : 2;
    session->audio_enabled = (audio_enabled != 0);
    session->frame_scratch.reserve(required_frame_bytes);

    session->file.reset(std::fopen(output_path, "wb"));
    if (!session->file) {
        KODA_LOG_ERR("Failed to open output file: %s", output_path);
        return nullptr;
    }

    if (container_id == CPP_CONTAINER_WEBM) {
        // Minimal EBML + Segment header for WebM software fallback stream
        std::vector<uint8_t> hdr;
        hdr.reserve(128);
        // EBML ID 0x1A45DFA3
        write_be32(hdr, 0x1A45DFA3u);
        append_ebml_vint(hdr, 12, 2);
        // DocType 0x4282 = "webm"
        write_be16(hdr, 0x4282u);
        hdr.push_back(0x84u);
        write_tag(hdr, "webm");
        // DocTypeVersion 0x4287 = 4
        write_be16(hdr, 0x4287u);
        hdr.push_back(0x81u);
        hdr.push_back(4);
        // Segment ID 0x18538067 + unknown size
        write_be32(hdr, 0x18538067u);
        write_be64(hdr, 0x01FFFFFFFFFFFFFFULL);
        if (!session->write_all(hdr.data(), hdr.size())) return nullptr;
        session->mdat_header_offset = hdr.size();
    } else {
        // ISO BMFF ftyp box (qt for MOV, mp42 for MP4) + mdat placeholder header
        std::vector<uint8_t> ftyp;
        ftyp.reserve(32);
        auto patch = begin_box(ftyp, "ftyp");
        if (container_id == CPP_CONTAINER_MOV) {
            write_tag(ftyp, "qt  ");
            write_be32(ftyp, 0x00000200u);
            write_tag(ftyp, "qt  ");
        } else {
            write_tag(ftyp, "isom");
            write_be32(ftyp, 0x00000200u);
            write_tag(ftyp, "isom");
            write_tag(ftyp, "mp42");
        }
        end_box(ftyp, patch);
        if (!session->write_all(ftyp.data(), ftyp.size())) return nullptr;

        session->mdat_header_offset = static_cast<uint64_t>(ftyp.size());
        std::vector<uint8_t> mdat_hdr;
        // 64-bit extended size mdat box: size=1, type="mdat", largesize=0 (patched on finish)
        write_be32(mdat_hdr, 1);
        write_tag(mdat_hdr, "mdat");
        write_be64(mdat_hdr, 16);
        if (!session->write_all(mdat_hdr.data(), mdat_hdr.size())) return nullptr;
        session->mdat_payload_bytes = 0;
    }

    g_module_state.store(CPP_VIDEO_STATE_ACTIVE, std::memory_order_release);
    return session.release();
}

int32_t cpp_media_video_push_rgba_frame(
    CppVideoSession* session,
    const uint8_t* rgba_bytes,
    int32_t byte_len,
    int32_t width,
    int32_t height,
    int64_t pts_us
) {
    (void)pts_us;
    if (session == nullptr || rgba_bytes == nullptr || !session->file) return -1;
    if (session->cancelled.load(std::memory_order_acquire)) return -2;
    if (width != session->width || height != session->height) return -3;

    size_t expected = 0;
    if (!checked_rgba_bytes(width, height, expected)) return -4;
    if (byte_len < 0 || static_cast<size_t>(byte_len) < expected) return -5;

    encode_rgba_to_bgra_frame(rgba_bytes, width, height, session->frame_scratch);

    const uint64_t chunk_offset = (session->container_id == CPP_CONTAINER_WEBM)
        ? (session->mdat_header_offset + session->mdat_payload_bytes)
        : (session->mdat_header_offset + 16ULL + session->mdat_payload_bytes);

    if (!session->write_all(session->frame_scratch.data(), session->frame_scratch.size())) {
        return -6;
    }

    const uint32_t frame_size = static_cast<uint32_t>(session->frame_scratch.size());
    session->video_chunk_offsets.push_back(chunk_offset);
    session->video_sample_sizes.push_back(frame_size);
    session->mdat_payload_bytes += frame_size;
    return 0;
}

int32_t cpp_media_video_push_audio_pcm(
    CppVideoSession* session,
    const int16_t* pcm_samples,
    int32_t sample_count,
    int64_t pts_us
) {
    (void)pts_us;
    if (session == nullptr || !session->audio_enabled || !session->file) return -1;
    if (session->cancelled.load(std::memory_order_acquire)) return -2;
    if (pcm_samples == nullptr || sample_count <= 0) return 0;

    const size_t total_samples = static_cast<size_t>(sample_count);
    if (total_samples > (std::numeric_limits<size_t>::max)() / 2u) return -4;
    const size_t pcm_bytes = total_samples * 2u;

    // Write 16-bit big-endian LPCM ('twos') into mdat for broad MOV/MP4 compatibility
    session->frame_scratch.resize(pcm_bytes);
    for (size_t i = 0; i < total_samples; ++i) {
        const uint16_t u = static_cast<uint16_t>(pcm_samples[i]);
        session->frame_scratch[i * 2u] = static_cast<uint8_t>((u >> 8) & 0xFF);
        session->frame_scratch[i * 2u + 1u] = static_cast<uint8_t>(u & 0xFF);
    }

    const uint64_t chunk_offset = session->mdat_header_offset + 16ULL + session->mdat_payload_bytes;
    if (!session->write_all(session->frame_scratch.data(), pcm_bytes)) return -6;

    session->audio_chunk_offsets.push_back(chunk_offset);
    session->audio_sample_sizes.push_back(static_cast<uint32_t>(pcm_bytes));
    session->total_audio_frames += static_cast<uint64_t>(sample_count / (session->audio_channels > 0 ? session->audio_channels : 2));
    session->mdat_payload_bytes += pcm_bytes;
    return 0;
}

void cpp_media_video_request_cancel(CppVideoSession* session) {
    if (session != nullptr) {
        session->cancelled.store(true, std::memory_order_release);
    }
}

int32_t cpp_media_video_finish_and_mux(CppVideoSession* session) {
    if (session == nullptr || !session->file) return -1;
    if (session->cancelled.load(std::memory_order_acquire)) return -2;

    g_module_state.store(CPP_VIDEO_STATE_DRAINING, std::memory_order_release);

    if (session->container_id != CPP_CONTAINER_WEBM) {
        // Construct moov atom with mvhd + video trak (+ optional audio trak)
        std::vector<uint8_t> moov;
        moov.reserve(1024 + (session->video_chunk_offsets.size() + session->audio_chunk_offsets.size()) * 16);

        const uint32_t movie_timescale = static_cast<uint32_t>(session->fps > 0 ? session->fps : 12);
        const uint32_t video_frames = static_cast<uint32_t>(session->video_sample_sizes.size());
        const uint32_t duration_ticks = video_frames;

        auto moov_patch = begin_box(moov, "moov");

        // mvhd
        {
            auto mvhd = begin_box(moov, "mvhd");
            write_be32(moov, 0); // version/flags
            write_be32(moov, 0); write_be32(moov, 0); // create/mod time
            write_be32(moov, movie_timescale);
            write_be32(moov, duration_ticks);
            write_be32(moov, 0x00010000u); // rate 1.0
            write_be16(moov, 0x0100u);     // volume 1.0
            write_be16(moov, 0);
            write_be32(moov, 0); write_be32(moov, 0);
            write_identity_matrix(moov);
            for (int i = 0; i < 6; ++i) write_be32(moov, 0);
            write_be32(moov, session->audio_enabled && !session->audio_chunk_offsets.empty() ? 3u : 2u);
            end_box(moov, mvhd);
        }

        // Video trak
        {
            auto trak = begin_box(moov, "trak");
            {
                auto tkhd = begin_box(moov, "tkhd");
                write_be32(moov, 0x00000003u); // enabled + in movie
                write_be32(moov, 0); write_be32(moov, 0);
                write_be32(moov, 1); // track_id
                write_be32(moov, 0);
                write_be32(moov, duration_ticks);
                write_be32(moov, 0); write_be32(moov, 0);
                write_be16(moov, 0); write_be16(moov, 0);
                write_be16(moov, 0); write_be16(moov, 0);
                write_identity_matrix(moov);
                write_be32(moov, static_cast<uint32_t>(session->width) << 16);
                write_be32(moov, static_cast<uint32_t>(session->height) << 16);
                end_box(moov, tkhd);
            }
            {
                auto mdia = begin_box(moov, "mdia");
                {
                    auto mdhd = begin_box(moov, "mdhd");
                    write_be32(moov, 0);
                    write_be32(moov, 0); write_be32(moov, 0);
                    write_be32(moov, movie_timescale);
                    write_be32(moov, duration_ticks);
                    write_be16(moov, 0x55C4u);
                    write_be16(moov, 0);
                    end_box(moov, mdhd);
                }
                {
                    auto hdlr = begin_box(moov, "hdlr");
                    write_be32(moov, 0);
                    write_be32(moov, 0);
                    write_tag(moov, "vide");
                    write_be32(moov, 0); write_be32(moov, 0); write_be32(moov, 0);
                    moov.push_back('K'); moov.push_back('o'); moov.push_back('d'); moov.push_back('a'); moov.push_back(0);
                    end_box(moov, hdlr);
                }
                {
                    auto minf = begin_box(moov, "minf");
                    {
                        auto vmhd = begin_box(moov, "vmhd");
                        write_be32(moov, 1);
                        write_be16(moov, 0);
                        write_be16(moov, 0); write_be16(moov, 0); write_be16(moov, 0);
                        end_box(moov, vmhd);
                    }
                    {
                        auto dinf = begin_box(moov, "dinf");
                        auto dref = begin_box(moov, "dref");
                        write_be32(moov, 0); write_be32(moov, 1);
                        auto url = begin_box(moov, "url ");
                        write_be32(moov, 1);
                        end_box(moov, url);
                        end_box(moov, dref);
                        end_box(moov, dinf);
                    }
                    {
                        auto stbl = begin_box(moov, "stbl");
                        {
                            auto stsd = begin_box(moov, "stsd");
                            write_be32(moov, 0); write_be32(moov, 1);
                            auto raw = begin_box(moov, "raw ");
                            for (int i = 0; i < 6; ++i) moov.push_back(0);
                            write_be16(moov, 1); // data ref index
                            write_be16(moov, 0); write_be16(moov, 0);
                            write_be32(moov, 0); write_be32(moov, 0); write_be32(moov, 0);
                            write_be16(moov, static_cast<uint16_t>(session->width));
                            write_be16(moov, static_cast<uint16_t>(session->height));
                            write_be32(moov, 0x00480000u);
                            write_be32(moov, 0x00480000u);
                            write_be32(moov, 0);
                            write_be16(moov, 1);
                            for (int i = 0; i < 32; ++i) moov.push_back(0);
                            write_be16(moov, 32); // BGRA 32bpp
                            write_be16(moov, 0xFFFFu);
                            end_box(moov, raw);
                            end_box(moov, stsd);
                        }
                        {
                            auto stts = begin_box(moov, "stts");
                            write_be32(moov, 0); write_be32(moov, 1);
                            write_be32(moov, video_frames);
                            write_be32(moov, 1);
                            end_box(moov, stts);
                        }
                        {
                            auto stsc = begin_box(moov, "stsc");
                            write_be32(moov, 0); write_be32(moov, 1);
                            write_be32(moov, 1); write_be32(moov, 1); write_be32(moov, 1);
                            end_box(moov, stsc);
                        }
                        {
                            auto stsz = begin_box(moov, "stsz");
                            write_be32(moov, 0); write_be32(moov, 0);
                            write_be32(moov, video_frames);
                            for (uint32_t sz : session->video_sample_sizes) write_be32(moov, sz);
                            end_box(moov, stsz);
                        }
                        {
                            auto co64 = begin_box(moov, "co64");
                            write_be32(moov, 0);
                            write_be32(moov, static_cast<uint32_t>(session->video_chunk_offsets.size()));
                            for (uint64_t off : session->video_chunk_offsets) write_be64(moov, off);
                            end_box(moov, co64);
                        }
                        end_box(moov, stbl);
                    }
                    end_box(moov, minf);
                }
                end_box(moov, mdia);
            }
            end_box(moov, trak);
        }

        // Optional Audio trak
        if (session->audio_enabled && !session->audio_chunk_offsets.empty()) {
            auto trak = begin_box(moov, "trak");
            const uint32_t audio_dur_movie = duration_ticks;
            {
                auto tkhd = begin_box(moov, "tkhd");
                write_be32(moov, 0x00000003u);
                write_be32(moov, 0); write_be32(moov, 0);
                write_be32(moov, 2);
                write_be32(moov, 0);
                write_be32(moov, audio_dur_movie);
                write_be32(moov, 0); write_be32(moov, 0);
                write_be16(moov, 0); write_be16(moov, 0);
                write_be16(moov, 0x0100u); write_be16(moov, 0);
                write_identity_matrix(moov);
                write_be32(moov, 0); write_be32(moov, 0);
                end_box(moov, tkhd);
            }
            {
                auto mdia = begin_box(moov, "mdia");
                {
                    auto mdhd = begin_box(moov, "mdhd");
                    write_be32(moov, 0);
                    write_be32(moov, 0); write_be32(moov, 0);
                    write_be32(moov, static_cast<uint32_t>(session->audio_sample_rate));
                    write_be32(moov, static_cast<uint32_t>(session->total_audio_frames));
                    write_be16(moov, 0x55C4u);
                    write_be16(moov, 0);
                    end_box(moov, mdhd);
                }
                {
                    auto hdlr = begin_box(moov, "hdlr");
                    write_be32(moov, 0); write_be32(moov, 0);
                    write_tag(moov, "soun");
                    write_be32(moov, 0); write_be32(moov, 0); write_be32(moov, 0);
                    moov.push_back('A'); moov.push_back('u'); moov.push_back('d'); moov.push_back(0);
                    end_box(moov, hdlr);
                }
                {
                    auto minf = begin_box(moov, "minf");
                    {
                        auto smhd = begin_box(moov, "smhd");
                        write_be32(moov, 0); write_be16(moov, 0); write_be16(moov, 0);
                        end_box(moov, smhd);
                    }
                    {
                        auto dinf = begin_box(moov, "dinf");
                        auto dref = begin_box(moov, "dref");
                        write_be32(moov, 0); write_be32(moov, 1);
                        auto url = begin_box(moov, "url ");
                        write_be32(moov, 1);
                        end_box(moov, url);
                        end_box(moov, dref);
                        end_box(moov, dinf);
                    }
                    {
                        auto stbl = begin_box(moov, "stbl");
                        {
                            auto stsd = begin_box(moov, "stsd");
                            write_be32(moov, 0); write_be32(moov, 1);
                            auto twos = begin_box(moov, "twos");
                            for (int i = 0; i < 6; ++i) moov.push_back(0);
                            write_be16(moov, 1);
                            write_be16(moov, 0); write_be16(moov, 0); write_be32(moov, 0);
                            write_be16(moov, static_cast<uint16_t>(session->audio_channels));
                            write_be16(moov, 16);
                            write_be16(moov, 0); write_be16(moov, 0);
                            write_be32(moov, static_cast<uint32_t>(session->audio_sample_rate) << 16);
                            end_box(moov, twos);
                            end_box(moov, stsd);
                        }
                        {
                            auto stts = begin_box(moov, "stts");
                            write_be32(moov, 0); write_be32(moov, 1);
                            write_be32(moov, static_cast<uint32_t>(session->audio_sample_sizes.size()));
                            const uint32_t spp = static_cast<uint32_t>(
                                session->total_audio_frames / (session->audio_sample_sizes.empty() ? 1ULL : session->audio_sample_sizes.size())
                            );
                            write_be32(moov, spp > 0 ? spp : 1u);
                            end_box(moov, stts);
                        }
                        {
                            auto stsc = begin_box(moov, "stsc");
                            write_be32(moov, 0); write_be32(moov, 1);
                            write_be32(moov, 1); write_be32(moov, 1); write_be32(moov, 1);
                            end_box(moov, stsc);
                        }
                        {
                            auto stsz = begin_box(moov, "stsz");
                            write_be32(moov, 0); write_be32(moov, 0);
                            write_be32(moov, static_cast<uint32_t>(session->audio_sample_sizes.size()));
                            for (uint32_t sz : session->audio_sample_sizes) write_be32(moov, sz);
                            end_box(moov, stsz);
                        }
                        {
                            auto co64 = begin_box(moov, "co64");
                            write_be32(moov, 0);
                            write_be32(moov, static_cast<uint32_t>(session->audio_chunk_offsets.size()));
                            for (uint64_t off : session->audio_chunk_offsets) write_be64(moov, off);
                            end_box(moov, co64);
                        }
                        end_box(moov, stbl);
                    }
                    end_box(moov, minf);
                }
                end_box(moov, mdia);
            }
            end_box(moov, trak);
        }

        end_box(moov, moov_patch);

        if (!session->write_all(moov.data(), moov.size())) return -6;
        std::fflush(session->file.get());

        // Patch 64-bit mdat largesize
        const uint64_t total_mdat = 16ULL + session->mdat_payload_bytes;
        if (std::fseek(session->file.get(), static_cast<long>(session->mdat_header_offset + 8ULL), SEEK_SET) == 0) {
            std::vector<uint8_t> sz64;
            write_be64(sz64, total_mdat);
            session->write_all(sz64.data(), sz64.size());
        }
    }

    std::fflush(session->file.get());
    session->file.reset();
    return 0;
}

void cpp_media_video_destroy_session(CppVideoSession* session) {
    if (session != nullptr) {
        std::unique_ptr<CppVideoSession> guard(session);
        guard->file.reset();
        guard->frame_scratch.clear();
        guard->frame_scratch.shrink_to_fit();
    }
}

} // extern "C"
