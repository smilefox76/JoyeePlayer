#!/usr/bin/env bash
set -euo pipefail

FFMPEG_VERSION="${FFMPEG_VERSION:-7.1}"
API_LEVEL="${API_LEVEL:-26}"
ABI="arm64-v8a"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"
SRC_ROOT="$SCRIPT_DIR/src"
SRC_DIR="$SRC_ROOT/ffmpeg-${FFMPEG_VERSION}"
OUT_DIR="$ROOT_DIR/app/src/main/cpp/ffmpeg/${ABI}"

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  exit 1
fi

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
if [ ! -d "$TOOLCHAIN" ]; then
  echo "ERROR: NDK toolchain not found at $TOOLCHAIN" >&2
  exit 1
fi

if [ -f "$OUT_DIR/lib/libavcodec.a" ] && [ -f "$OUT_DIR/lib/libavformat.a" ] && [ -f "$OUT_DIR/lib/libswresample.a" ] && [ -f "$OUT_DIR/lib/libavutil.a" ]; then
  echo "Prebuilt FFmpeg static libs already exist at $OUT_DIR, skipping build."
  exit 0
fi

mkdir -p "$SRC_ROOT" "$OUT_DIR"

if [ ! -d "$SRC_DIR" ]; then
  TARBALL="$SRC_ROOT/ffmpeg-${FFMPEG_VERSION}.tar.xz"
  if [ ! -f "$TARBALL" ]; then
    echo "Downloading FFmpeg ${FFMPEG_VERSION}..."
    curl -fL "https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz" -o "$TARBALL"
  fi
  echo "Extracting FFmpeg ${FFMPEG_VERSION}..."
  tar -xf "$TARBALL" -C "$SRC_ROOT"
fi

cd "$SRC_DIR"
make distclean >/dev/null 2>&1 || true

CC="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang"
CXX="$TOOLCHAIN/bin/aarch64-linux-android${API_LEVEL}-clang++"

echo "Configuring audio-only FFmpeg ${FFMPEG_VERSION} for ${ABI} (API ${API_LEVEL})..."
./configure \
  --prefix="$OUT_DIR" \
  --target-os=android \
  --arch=aarch64 \
  --cpu=armv8-a \
  --enable-cross-compile \
  --cc="$CC" \
  --cxx="$CXX" \
  --ar="$TOOLCHAIN/bin/llvm-ar" \
  --nm="$TOOLCHAIN/bin/llvm-nm" \
  --ranlib="$TOOLCHAIN/bin/llvm-ranlib" \
  --strip="$TOOLCHAIN/bin/llvm-strip" \
  --sysroot="$TOOLCHAIN/sysroot" \
  --enable-static \
  --disable-shared \
  --enable-pic \
  --enable-small \
  --disable-debug \
  --disable-doc \
  --disable-programs \
  --disable-network \
  --disable-vulkan \
  --disable-avdevice \
  --disable-avfilter \
  --disable-postproc \
  --disable-swscale \
  --disable-everything \
  --enable-protocol=file \
  --enable-demuxer=ape,flac,wav,aiff,wv,tta,dsf,iff,asf,mov,mp3,ogg,matroska,dts,mpc,mpc8,aac,ac3 \
  --enable-decoder=ape,flac,alac,wavpack,tta,dsd_lsbf,dsd_msbf,dsd_lsbf_planar,dsd_msbf_planar,wmav1,wmav2,wmapro,wmalossless,mp3,mp3float,aac,vorbis,opus,dca,mpc7,mpc8,pcm_s16le,pcm_s16be,pcm_s24le,pcm_s24be,pcm_s32le,pcm_s32be,pcm_f32le,pcm_f32be,pcm_u8 \
  --enable-parser=aac,flac,mpegaudio,opus,vorbis,dca \
  --enable-swresample \
  --extra-cflags="-O2 -fPIC -fstack-protector-strong -D_FORTIFY_SOURCE=2" \
  --extra-ldflags="-Wl,-z,max-page-size=16384"

echo "Building FFmpeg..."
make -j"$(nproc)"
make install

echo "Audio-only FFmpeg ${FFMPEG_VERSION} built successfully at $OUT_DIR"
ls -lh "$OUT_DIR/lib"
