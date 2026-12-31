#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libavutil/channel_layout.h>
#include <libavutil/dict.h>
#include <libavutil/error.h>
#include <libavutil/mathematics.h>
#include <libswresample/swresample.h>
}

namespace {

std::mutex g_err_mutex;
std::string g_last_error;

void setLastError(const std::string& msg) {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    g_last_error = msg;
}

std::string avErrToString(int errnum) {
    char buf[AV_ERROR_MAX_STRING_SIZE] = {0};
    av_strerror(errnum, buf, sizeof(buf));
    return std::string(buf);
}

std::string getDictValue(AVDictionary* dict, const char* key) {
    if (!dict) return "";
    AVDictionaryEntry* entry = av_dict_get(dict, key, nullptr, 0);
    return (entry && entry->value) ? std::string(entry->value) : "";
}

// Safely create a Java String from arbitrary UTF-8 / non-UTF-8 tag bytes without
// risking ART NewStringUTF JNI aborts on 4-byte emoji or legacy GBK tag bytes.
jstring bytesToJavaString(JNIEnv* env, const std::string& s) {
    if (s.empty()) return env->NewStringUTF("");
    jbyteArray bytes = env->NewByteArray(static_cast<jsize>(s.size()));
    if (!bytes) return env->NewStringUTF("");
    env->SetByteArrayRegion(
        bytes,
        0,
        static_cast<jsize>(s.size()),
        reinterpret_cast<const jbyte*>(s.data())
    );
    jclass strClass = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(strClass, "<init>", "([B)V");
    jstring result = static_cast<jstring>(env->NewObject(strClass, ctor, bytes));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(strClass);
    return result ? result : env->NewStringUTF("");
}

struct CodecCheck {
    const char* label;
    enum AVCodecID id;
};

struct DecoderSession {
    AVFormatContext* fmt_ctx = nullptr;
    AVCodecContext* codec_ctx = nullptr;
    SwrContext* swr_ctx = nullptr;
    AVPacket* pkt = nullptr;
    AVFrame* frame = nullptr;
    int audio_stream_idx = -1;

    int out_sample_rate = 44100;
    int out_channels = 2;
    int64_t duration_us = 0;
    int64_t bit_rate = 0;
    int bits_per_sample = 16;

    std::string codec_name;
    std::string title;
    std::string artist;
    std::string album;

    std::vector<uint8_t> pcm_queue;
    size_t pcm_offset = 0;
    int64_t current_pts_us = 0;
    bool has_pts = false;
    int64_t packets_read = 0;
    int64_t frames_decoded = 0;
    int decode_errors = 0;
    bool draining = false;
    bool eof = false;
    std::string last_error;

    static constexpr int MAX_CONSECUTIVE_ERRORS = 32;

    ~DecoderSession() {
        if (frame) av_frame_free(&frame);
        if (pkt) av_packet_free(&pkt);
        if (swr_ctx) swr_free(&swr_ctx);
        if (codec_ctx) avcodec_free_context(&codec_ctx);
        if (fmt_ctx) avformat_close_input(&fmt_ctx);
    }

    void appendConvertedFrame(AVFrame* f) {
        if (!f || f->nb_samples <= 0 || !f->extended_data || !swr_ctx) return;

        // Sync PTS when valid. For codecs like APE where one AVPacket yields dozens of
        // AVFrames sharing the same packet timestamp, keep current_pts_us monotonic.
        if (f->best_effort_timestamp != AV_NOPTS_VALUE && audio_stream_idx >= 0) {
            AVRational tb = fmt_ctx->streams[audio_stream_idx]->time_base;
            int64_t frame_pts_us = av_rescale_q(f->best_effort_timestamp, tb, AVRational{1, 1000000});
            if (frame_pts_us >= 0 && pcm_offset >= pcm_queue.size()) {
                if (!has_pts || frame_pts_us > current_pts_us) {
                    current_pts_us = frame_pts_us;
                    has_pts = true;
                }
            }
        }

        int64_t delay = swr_get_delay(swr_ctx, codec_ctx->sample_rate);
        int64_t dst_nb_samples = av_rescale_rnd(
            delay + f->nb_samples,
            out_sample_rate,
            codec_ctx->sample_rate,
            AV_ROUND_UP
        );
        if (dst_nb_samples <= 0 || dst_nb_samples > 4 * 1024 * 1024) return;

        const size_t bytes_per_sample_frame = static_cast<size_t>(out_channels) * 2; // S16
        const size_t old_size = pcm_queue.size();
        const size_t needed = static_cast<size_t>(dst_nb_samples) * bytes_per_sample_frame;
        pcm_queue.resize(old_size + needed);

        uint8_t* out_planes[1] = { pcm_queue.data() + old_size };
        int converted = swr_convert(
            swr_ctx,
            out_planes,
            static_cast<int>(dst_nb_samples),
            const_cast<const uint8_t**>(f->extended_data),
            f->nb_samples
        );
        if (converted > 0) {
            pcm_queue.resize(old_size + static_cast<size_t>(converted) * bytes_per_sample_frame);
        } else {
            pcm_queue.resize(old_size);
        }
    }

    bool fillPcmQueue() {
        pcm_queue.clear();
        pcm_offset = 0;
        int consecutive_errors = 0;

        while (pcm_queue.empty() && !eof) {
            int ret = avcodec_receive_frame(codec_ctx, frame);
            if (ret == 0) {
                consecutive_errors = 0;
                frames_decoded++;
                appendConvertedFrame(frame);
                av_frame_unref(frame);
                if (!pcm_queue.empty()) return true;
                continue;
            }
            if (ret == AVERROR_EOF) {
                eof = true;
                return false;
            }
            if (ret != AVERROR(EAGAIN)) {
                decode_errors++;
                consecutive_errors++;
                last_error =
                    "avcodec_receive_frame err #" + std::to_string(decode_errors) +
                    " (pkt=" + std::to_string(packets_read) +
                    ", frames=" + std::to_string(frames_decoded) +
                    ", pts=" + std::to_string(current_pts_us / 1000) + "ms): " +
                    avErrToString(ret);
                if (draining || consecutive_errors >= MAX_CONSECUTIVE_ERRORS) {
                    eof = true;
                    return false;
                }
                // Flush decoder state and try skipping to the next packet
                avcodec_flush_buffers(codec_ctx);
            } else if (draining) {
                eof = true;
                return false;
            }

            while (true) {
                int read_ret = av_read_frame(fmt_ctx, pkt);
                if (read_ret < 0) {
                    if (read_ret == AVERROR_EOF) {
                        last_error =
                            "EOF normal (pkts=" + std::to_string(packets_read) +
                            ", frames=" + std::to_string(frames_decoded) +
                            ", errs=" + std::to_string(decode_errors) +
                            ", pts=" + std::to_string(current_pts_us / 1000) + "ms)";
                    } else {
                        last_error =
                            "av_read_frame err (pkts=" + std::to_string(packets_read) +
                            ", frames=" + std::to_string(frames_decoded) +
                            ", pts=" + std::to_string(current_pts_us / 1000) + "ms): " +
                            avErrToString(read_ret);
                    }
                    draining = true;
                    avcodec_send_packet(codec_ctx, nullptr);
                    break;
                }
                if (pkt->stream_index != audio_stream_idx) {
                    av_packet_unref(pkt);
                    continue;
                }
                packets_read++;
                int send_ret = avcodec_send_packet(codec_ctx, pkt);
                av_packet_unref(pkt);
                if (send_ret < 0 && send_ret != AVERROR(EAGAIN)) {
                    decode_errors++;
                    consecutive_errors++;
                    last_error =
                        "avcodec_send_packet err #" + std::to_string(decode_errors) +
                        " (pkt=" + std::to_string(packets_read) +
                        ", pts=" + std::to_string(current_pts_us / 1000) + "ms): " +
                        avErrToString(send_ret);
                    if (consecutive_errors >= MAX_CONSECUTIVE_ERRORS) {
                        eof = true;
                        return false;
                    }
                    continue;
                }
                break;
            }
        }
        return !pcm_queue.empty();
    }
};

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeGetEngineSummary(
        JNIEnv* env,
        jobject /* thiz */) {
    std::ostringstream oss;
    oss << "FFmpeg " << av_version_info() << "\n";
    oss << "avcodec=" << AV_VERSION_MAJOR(avcodec_version()) << "."
        << AV_VERSION_MINOR(avcodec_version()) << "."
        << AV_VERSION_MICRO(avcodec_version())
        << ", avformat=" << AV_VERSION_MAJOR(avformat_version()) << "."
        << AV_VERSION_MINOR(avformat_version()) << "."
        << AV_VERSION_MICRO(avformat_version())
        << ", swresample=" << AV_VERSION_MAJOR(swresample_version()) << "."
        << AV_VERSION_MINOR(swresample_version()) << "."
        << AV_VERSION_MICRO(swresample_version()) << "\n";

    const CodecCheck checks[] = {
        {"APE", AV_CODEC_ID_APE},
        {"FLAC", AV_CODEC_ID_FLAC},
        {"ALAC", AV_CODEC_ID_ALAC},
        {"WavPack", AV_CODEC_ID_WAVPACK},
        {"TTA", AV_CODEC_ID_TTA},
        {"DSD", AV_CODEC_ID_DSD_LSBF},
        {"WMA", AV_CODEC_ID_WMAV2},
        {"MP3", AV_CODEC_ID_MP3},
        {"Opus", AV_CODEC_ID_OPUS},
    };

    oss << "Decoders: ";
    bool first = true;
    for (const auto& c : checks) {
        if (!first) oss << ", ";
        first = false;
        const AVCodec* dec = avcodec_find_decoder(c.id);
        oss << c.label << (dec != nullptr ? "[OK]" : "[NO]");
    }

    const std::string result = oss.str();
    return env->NewStringUTF(result.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeGetLastError(
        JNIEnv* env,
        jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    return bytesToJavaString(env, g_last_error);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeGetSessionError(
        JNIEnv* env,
        jobject /* thiz */,
        jlong handle) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session) {
        std::lock_guard<std::mutex> lock(g_err_mutex);
        return bytesToJavaString(env, g_last_error);
    }
    return bytesToJavaString(env, session->last_error);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeOpen(
        JNIEnv* env,
        jobject /* thiz */,
        jstring jpath) {
    if (!jpath) return 0;
    const char* cpath = env->GetStringUTFChars(jpath, nullptr);
    if (!cpath) return 0;
    std::string path(cpath);
    env->ReleaseStringUTFChars(jpath, cpath);

    auto* session = new DecoderSession();
    setLastError("");

    int ret = avformat_open_input(&session->fmt_ctx, path.c_str(), nullptr, nullptr);
    if (ret < 0) {
        setLastError("avformat_open_input failed (" + path + "): " + avErrToString(ret));
        delete session;
        return 0;
    }

    ret = avformat_find_stream_info(session->fmt_ctx, nullptr);
    if (ret < 0) {
        setLastError("avformat_find_stream_info failed: " + avErrToString(ret));
        delete session;
        return 0;
    }

    const AVCodec* decoder = nullptr;
    session->audio_stream_idx = av_find_best_stream(
        session->fmt_ctx, AVMEDIA_TYPE_AUDIO, -1, -1, &decoder, 0
    );
    if (session->audio_stream_idx < 0 || !decoder) {
        setLastError("No supported audio stream found in: " + path);
        delete session;
        return 0;
    }

    AVStream* stream = session->fmt_ctx->streams[session->audio_stream_idx];
    session->codec_ctx = avcodec_alloc_context3(decoder);
    if (!session->codec_ctx) {
        setLastError("avcodec_alloc_context3 failed");
        delete session;
        return 0;
    }

    ret = avcodec_parameters_to_context(session->codec_ctx, stream->codecpar);
    if (ret < 0) {
        setLastError("avcodec_parameters_to_context failed: " + avErrToString(ret));
        delete session;
        return 0;
    }

    ret = avcodec_open2(session->codec_ctx, decoder, nullptr);
    if (ret < 0) {
        setLastError("avcodec_open2 failed (" + std::string(decoder->name) + "): " + avErrToString(ret));
        delete session;
        return 0;
    }

    AVChannelLayout in_layout{};
    if (session->codec_ctx->ch_layout.nb_channels > 0) {
        ret = av_channel_layout_copy(&in_layout, &session->codec_ctx->ch_layout);
        if (ret < 0) {
            setLastError("av_channel_layout_copy failed: " + avErrToString(ret));
            av_channel_layout_uninit(&in_layout);
            delete session;
            return 0;
        }
    } else {
        av_channel_layout_default(&in_layout, 2);
    }

    session->out_channels = (in_layout.nb_channels == 1) ? 1 : 2;
    AVChannelLayout out_layout{};
    av_channel_layout_default(&out_layout, session->out_channels);

    int in_sample_rate = session->codec_ctx->sample_rate > 0 ? session->codec_ctx->sample_rate : 44100;
    session->out_sample_rate = (in_sample_rate > 192000) ? 176400 : in_sample_rate;

    ret = swr_alloc_set_opts2(
        &session->swr_ctx,
        &out_layout, AV_SAMPLE_FMT_S16, session->out_sample_rate,
        &in_layout, session->codec_ctx->sample_fmt, in_sample_rate,
        0, nullptr
    );
    av_channel_layout_uninit(&in_layout);
    av_channel_layout_uninit(&out_layout);

    if (ret < 0 || !session->swr_ctx || swr_init(session->swr_ctx) < 0) {
        setLastError("swr_init failed for sample_fmt=" + std::to_string(session->codec_ctx->sample_fmt));
        delete session;
        return 0;
    }

    session->pkt = av_packet_alloc();
    session->frame = av_frame_alloc();
    if (!session->pkt || !session->frame) {
        setLastError("Failed to allocate AVPacket/AVFrame");
        delete session;
        return 0;
    }

    if (stream->duration != AV_NOPTS_VALUE && stream->duration > 0) {
        session->duration_us = av_rescale_q(stream->duration, stream->time_base, AVRational{1, 1000000});
    } else if (session->fmt_ctx->duration != AV_NOPTS_VALUE && session->fmt_ctx->duration > 0) {
        session->duration_us = session->fmt_ctx->duration;
    } else {
        session->duration_us = 0;
    }

    session->bit_rate = stream->codecpar->bit_rate > 0
        ? stream->codecpar->bit_rate
        : session->fmt_ctx->bit_rate;

    if (stream->codecpar->bits_per_raw_sample > 0) {
        session->bits_per_sample = stream->codecpar->bits_per_raw_sample;
    } else if (stream->codecpar->bits_per_coded_sample > 0) {
        session->bits_per_sample = stream->codecpar->bits_per_coded_sample;
    } else {
        int bps = av_get_bytes_per_sample(session->codec_ctx->sample_fmt) * 8;
        session->bits_per_sample = bps > 0 ? bps : 16;
    }

    session->codec_name = decoder->name ? decoder->name : "unknown";

    AVDictionary* meta = session->fmt_ctx->metadata;
    AVDictionary* smeta = stream->metadata;
    session->title = getDictValue(meta, "title");
    if (session->title.empty()) session->title = getDictValue(smeta, "title");
    session->artist = getDictValue(meta, "artist");
    if (session->artist.empty()) session->artist = getDictValue(smeta, "artist");
    session->album = getDictValue(meta, "album");
    if (session->album.empty()) session->album = getDictValue(smeta, "album");

    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeGetStreamInfo(
        JNIEnv* env,
        jobject /* thiz */,
        jlong handle) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    jlongArray arr = env->NewLongArray(5);
    if (!session || !arr) return arr;

    jlong info[5] = {
        static_cast<jlong>(session->out_sample_rate),
        static_cast<jlong>(session->out_channels),
        static_cast<jlong>(session->duration_us),
        static_cast<jlong>(session->bit_rate),
        static_cast<jlong>(session->bits_per_sample)
    };
    env->SetLongArrayRegion(arr, 0, 5, info);
    return arr;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeGetMetadata(
        JNIEnv* env,
        jobject /* thiz */,
        jlong handle) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    jclass strClass = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(4, strClass, env->NewStringUTF(""));
    if (!session || !arr) return arr;

    env->SetObjectArrayElement(arr, 0, bytesToJavaString(env, session->codec_name));
    env->SetObjectArrayElement(arr, 1, bytesToJavaString(env, session->title));
    env->SetObjectArrayElement(arr, 2, bytesToJavaString(env, session->artist));
    env->SetObjectArrayElement(arr, 3, bytesToJavaString(env, session->album));
    return arr;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeReadPcm(
        JNIEnv* env,
        jobject /* thiz */,
        jlong handle,
        jbyteArray outBuffer,
        jlongArray outPtsUs) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session || !outBuffer) return -1;

    if (session->pcm_offset >= session->pcm_queue.size()) {
        if (!session->fillPcmQueue()) {
            return -1; // EOF
        }
    }

    const jsize capacity = env->GetArrayLength(outBuffer);
    const size_t available = session->pcm_queue.size() - session->pcm_offset;
    const size_t frame_align = static_cast<size_t>(session->out_channels) * 2;
    size_t to_copy = std::min(static_cast<size_t>(capacity), available);
    to_copy = (to_copy / frame_align) * frame_align;
    if (to_copy == 0) return -1;

    const int64_t chunk_pts_us = session->current_pts_us;
    env->SetByteArrayRegion(
        outBuffer,
        0,
        static_cast<jsize>(to_copy),
        reinterpret_cast<const jbyte*>(session->pcm_queue.data() + session->pcm_offset)
    );
    session->pcm_offset += to_copy;

    const int64_t samples_read = static_cast<int64_t>(to_copy / frame_align);
    session->current_pts_us += (samples_read * 1000000LL) / session->out_sample_rate;

    if (outPtsUs && env->GetArrayLength(outPtsUs) >= 1) {
        jlong pts = static_cast<jlong>(chunk_pts_us);
        env->SetLongArrayRegion(outPtsUs, 0, 1, &pts);
    }

    return static_cast<jint>(to_copy);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeSeek(
        JNIEnv* env,
        jobject /* thiz */,
        jlong handle,
        jlong timeUs) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    if (!session || !session->fmt_ctx) return -1;

    int64_t target_us = timeUs < 0 ? 0 : timeUs;
    AVStream* stream = session->fmt_ctx->streams[session->audio_stream_idx];
    int64_t target_ts = av_rescale_q(target_us, AVRational{1, 1000000}, stream->time_base);

    int ret = av_seek_frame(session->fmt_ctx, session->audio_stream_idx, target_ts, AVSEEK_FLAG_BACKWARD);
    if (ret < 0) {
        ret = avformat_seek_file(session->fmt_ctx, -1, INT64_MIN, target_us, INT64_MAX, 0);
    }

    avcodec_flush_buffers(session->codec_ctx);
    session->pcm_queue.clear();
    session->pcm_offset = 0;
    session->draining = false;
    session->eof = false;
    session->has_pts = false;
    session->current_pts_us = target_us;

    if (ret < 0) {
        session->last_error = "av_seek_frame failed: " + avErrToString(ret);
    } else {
        session->last_error.clear();
    }
    return ret;
}

extern "C" JNIEXPORT void JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeClose(
        JNIEnv* /* env */,
        jobject /* thiz */,
        jlong handle) {
    auto* session = reinterpret_cast<DecoderSession*>(handle);
    delete session;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeExtractArtwork(
        JNIEnv* env,
        jobject /* thiz */,
        jstring jpath) {
    if (!jpath) return nullptr;
    const char* cpath = env->GetStringUTFChars(jpath, nullptr);
    if (!cpath) return nullptr;
    std::string path(cpath);
    env->ReleaseStringUTFChars(jpath, cpath);

    AVFormatContext* fmt_ctx = nullptr;
    if (avformat_open_input(&fmt_ctx, path.c_str(), nullptr, nullptr) < 0) {
        return nullptr;
    }

    jbyteArray result = nullptr;
    for (unsigned int i = 0; i < fmt_ctx->nb_streams; ++i) {
        AVStream* st = fmt_ctx->streams[i];
        if ((st->disposition & AV_DISPOSITION_ATTACHED_PIC) &&
            st->attached_pic.data != nullptr &&
            st->attached_pic.size > 0 &&
            st->attached_pic.size <= 8 * 1024 * 1024) {
            result = env->NewByteArray(st->attached_pic.size);
            if (result) {
                env->SetByteArrayRegion(
                    result,
                    0,
                    st->attached_pic.size,
                    reinterpret_cast<const jbyte*>(st->attached_pic.data)
                );
            }
            break;
        }
    }

    avformat_close_input(&fmt_ctx);
    return result;
}

static bool isLyricsKey(const char* key) {
    if (!key) return false;
    std::string lower;
    for (const char* p = key; *p; ++p) {
        char c = *p;
        if (c >= 'A' && c <= 'Z') c = static_cast<char>(c - 'A' + 'a');
        lower.push_back(c);
    }
    return lower == "lyrics" ||
           lower == "lyric" ||
           lower == "unsyncedlyrics" ||
           lower == "syncedlyrics" ||
           lower == "uslt" ||
           lower == "slt" ||
           lower == "\xc2\xa9lyr" ||
           lower.rfind("lyrics-", 0) == 0 ||
           lower.rfind("lyrics_", 0) == 0 ||
           lower.rfind("unsyncedlyrics-", 0) == 0;
}

static std::string findLyricsInDict(AVDictionary* dict) {
    if (!dict) return "";
    AVDictionaryEntry* entry = nullptr;
    while ((entry = av_dict_get(dict, "", entry, AV_DICT_IGNORE_SUFFIX)) != nullptr) {
        if (entry->key && entry->value && entry->value[0] != '\0' && isLyricsKey(entry->key)) {
            return std::string(entry->value);
        }
    }
    return "";
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_joyee_player_nativebridge_AudioDecoderBridge_nativeExtractLyrics(
        JNIEnv* env,
        jobject /* thiz */,
        jstring jpath) {
    if (!jpath) return nullptr;
    const char* cpath = env->GetStringUTFChars(jpath, nullptr);
    if (!cpath) return nullptr;
    std::string path(cpath);
    env->ReleaseStringUTFChars(jpath, cpath);

    AVFormatContext* fmt_ctx = nullptr;
    if (avformat_open_input(&fmt_ctx, path.c_str(), nullptr, nullptr) < 0) {
        return nullptr;
    }

    std::string lyrics = findLyricsInDict(fmt_ctx->metadata);
    if (lyrics.empty()) {
        for (unsigned int i = 0; i < fmt_ctx->nb_streams; ++i) {
            lyrics = findLyricsInDict(fmt_ctx->streams[i]->metadata);
            if (!lyrics.empty()) break;
        }
    }

    avformat_close_input(&fmt_ctx);

    if (lyrics.empty() || lyrics.size() > 2 * 1024 * 1024) {
        return nullptr;
    }
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(lyrics.size()));
    if (!arr) return nullptr;
    env->SetByteArrayRegion(
        arr,
        0,
        static_cast<jsize>(lyrics.size()),
        reinterpret_cast<const jbyte*>(lyrics.data())
    );
    return arr;
}

