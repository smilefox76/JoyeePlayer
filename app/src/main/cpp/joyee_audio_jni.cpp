#include <jni.h>
#include <sstream>
#include <string>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/avutil.h>
#include <libswresample/swresample.h>
}

namespace {
struct CodecCheck {
    const char* label;
    enum AVCodecID id;
};
}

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
