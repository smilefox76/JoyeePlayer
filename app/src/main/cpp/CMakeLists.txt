cmake_minimum_required(VERSION 3.22.1)
project("joyee_audio")

set(FFMPEG_DIR "${CMAKE_CURRENT_SOURCE_DIR}/ffmpeg/${ANDROID_ABI}")

if(NOT EXISTS "${FFMPEG_DIR}/lib/libavcodec.a")
    message(FATAL_ERROR "Prebuilt FFmpeg static libs not found at ${FFMPEG_DIR}. Run native/ffmpeg-build/build_android.sh first.")
endif()

add_library(avformat STATIC IMPORTED)
set_target_properties(avformat PROPERTIES IMPORTED_LOCATION "${FFMPEG_DIR}/lib/libavformat.a")

add_library(avcodec STATIC IMPORTED)
set_target_properties(avcodec PROPERTIES IMPORTED_LOCATION "${FFMPEG_DIR}/lib/libavcodec.a")

add_library(swresample STATIC IMPORTED)
set_target_properties(swresample PROPERTIES IMPORTED_LOCATION "${FFMPEG_DIR}/lib/libswresample.a")

add_library(avutil STATIC IMPORTED)
set_target_properties(avutil PROPERTIES IMPORTED_LOCATION "${FFMPEG_DIR}/lib/libavutil.a")

add_library(joyee_audio SHARED
    joyee_audio_jni.cpp
)

target_include_directories(joyee_audio PRIVATE
    "${FFMPEG_DIR}/include"
)

target_link_options(joyee_audio PRIVATE
    -Wl,-Bsymbolic
    -Wl,--exclude-libs,ALL
    -Wl,-z,max-page-size=16384
    -Wl,-z,relro
    -Wl,-z,now
)

find_library(log-lib log)

target_link_libraries(joyee_audio
    avformat
    avcodec
    swresample
    avutil
    z
    m
    ${log-lib}
)
