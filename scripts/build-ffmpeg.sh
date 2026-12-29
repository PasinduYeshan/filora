#!/usr/bin/env bash
# Build the DTS and TrueHD decoder the Android apps carry: FFmpeg with only those two
# decoders, and Media3's JNI wrapper for it, as one library per processor type.
#
#   scripts/build-ffmpeg.sh              build into android/ffmpeg/src/main/jniLibs
#
# The results are in the repository, so the apps build without this. Run it after changing
# the FFmpeg version, the decoders or the wrapper, and commit what it writes.
# Needs the Android NDK named below (sdkmanager "ndk;<version>"), make and curl.
# FFmpeg is built under the LGPL 2.1: never add --enable-gpl or --enable-nonfree.
set -euo pipefail
trap 'echo "build-ffmpeg.sh: failed at line $LINENO" >&2' ERR
[[ "${1:-}" == "-h" || "${1:-}" == "--help" ]] && { sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'; exit 0; }

FFMPEG=6.1.7
FFMPEG_SHA256=bda602e66efa78163a8c6d3280b984f75e680d6fe4d521761fa8d72c816e2e08
NDK=28.2.13676358
API=24 # minSdk of the apps
DECODERS=(dca truehd)

root="$(cd "$(dirname "$0")/.." && pwd)"
module="$root/android/ffmpeg"
work="$module/build/native"
sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
bin="$(ls -d "$sdk/ndk/$NDK"/toolchains/llvm/prebuilt/*/bin 2>/dev/null | head -1 || true)"
[[ -d "$bin" ]] || { echo "build-ffmpeg.sh: NDK $NDK not found in $sdk/ndk" >&2; exit 1; }
jobs="$(nproc 2>/dev/null || sysctl -n hw.ncpu)"

mkdir -p "$work"
archive="$work/ffmpeg-$FFMPEG.tar.xz"
[[ -f "$archive" ]] || curl -fL --retry 3 -o "$archive" "https://ffmpeg.org/releases/ffmpeg-$FFMPEG.tar.xz"
echo "$FFMPEG_SHA256  $archive" | shasum -a 256 -c - >/dev/null
source="$work/ffmpeg-$FFMPEG"
rm -rf "$source"
tar -xJf "$archive" -C "$work"

# build <abi> <compiler prefix> <FFmpeg configure options...>
build() {
  local abi="$1" target="$2"; shift 2
  local out="$work/$abi" lib="$module/src/main/jniLibs/$abi/libffmpegJNI.so" d
  local decoders=()
  for d in "${DECODERS[@]}"; do decoders+=("--enable-decoder=$d"); done
  rm -rf "$out" && mkdir -p "$out" "$(dirname "$lib")"
  (
    cd "$out"
    # Relative path: FFmpeg keeps the configure line in the library, and it shouldn't name this computer.
    "../ffmpeg-$FFMPEG/configure" \
      --target-os=android --enable-cross-compile --enable-pic \
      --cc="$target$API-clang" --cxx="$target$API-clang++" --ld="$target$API-clang" --as="$target$API-clang" \
      --nm=llvm-nm --ar=llvm-ar --ranlib=llvm-ranlib --strip=llvm-strip \
      --disable-everything --disable-autodetect --disable-programs --disable-doc --disable-network \
      --disable-avdevice --disable-avformat --disable-avfilter --disable-swscale --disable-postproc \
      --disable-debug --disable-symver --enable-swresample \
      --extra-cflags="-ffunction-sections -fdata-sections" \
      "${decoders[@]}" "$@"
    make -j"$jobs"
    # Only the JNI functions stay visible, so unused code can be dropped. FFmpeg's folders are
    # searched last: its VERSION file hides C++'s <version> on a Mac's disk.
    "$target$API-clang++" -std=c++17 -O2 -fPIC -fvisibility=hidden -shared \
      -idirafter . -idirafter "../ffmpeg-$FFMPEG" "$module/src/main/cpp/ffmpeg_jni.cc" \
      libswresample/libswresample.a libavcodec/libavcodec.a libavutil/libavutil.a \
      -static-libstdc++ -llog -lm \
      -Wl,--exclude-libs,ALL -Wl,-Bsymbolic -Wl,--gc-sections -Wl,-z,max-page-size=16384 -Wl,-s \
      -Wl,-soname,libffmpegJNI.so -o "$lib"
  ) >"$work/$abi.log" 2>&1 || { tail -30 "$work/$abi.log" >&2; return 1; }
  if llvm-readelf -d "$lib" | grep -q TEXTREL; then
    echo "build-ffmpeg.sh: $lib has text relocations, which Android refuses" >&2
    return 1
  fi
  chmod 644 "$lib"
  echo "$abi: $(wc -c <"$lib" | tr -d ' ') bytes"
}

export PATH="$bin:$PATH"
build arm64-v8a aarch64-linux-android --arch=aarch64 --cpu=armv8-a & arm64=$!
build armeabi-v7a armv7a-linux-androideabi --arch=arm --cpu=armv7-a --extra-cflags="-mfloat-abi=softfp" & arm32=$!
wait "$arm64"
wait "$arm32"
