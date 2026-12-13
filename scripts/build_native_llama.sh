#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SDK_DIR="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
NDK_DIR="${ANDROID_NDK_HOME:-$(ls -d "$SDK_DIR/ndk/"* 2>/dev/null | sort -V | tail -n1)}"
CMAKE_BIN="${CMAKE_BIN:-$(ls -d "$SDK_DIR/cmake/"*/bin/cmake 2>/dev/null | sort -V | tail -n1)}"
NINJA_BIN="$(dirname "$CMAKE_BIN")/ninja"
export PATH="$(dirname "$CMAKE_BIN"):$PATH"
LLAMA_SRC_DIR="${LLAMA_SRC_DIR:-$REPO_ROOT/../llama.cpp-src}"
VULKAN_PREFIX="${VULKAN_PREFIX:-$REPO_ROOT/../vulkan-deps/prefix}"
BUILD_DIR="${BUILD_DIR:-$REPO_ROOT/../centimo-native-build}"
OUT_DIR="$REPO_ROOT/app/src/main/jniLibs/arm64-v8a"
GLSLC_BIN="$NDK_DIR/shader-tools/linux-x86_64/glslc"
VULKAN_LIB="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/28/libvulkan.so"

if [ ! -d "$LLAMA_SRC_DIR" ]; then
  echo "Clonando llama.cpp en $LLAMA_SRC_DIR..."
  git clone --depth 1 https://github.com/ggml-org/llama.cpp.git "$LLAMA_SRC_DIR"
fi

VULKAN_ARGS=(-DCENTIMO_ENABLE_VULKAN=OFF)
if [ -d "$VULKAN_PREFIX/include/vulkan" ] && [ -x "$GLSLC_BIN" ] && [ -f "$VULKAN_LIB" ]; then
  VULKAN_ARGS=(
    -DCENTIMO_ENABLE_VULKAN=ON
    -DVulkan_INCLUDE_DIR="$VULKAN_PREFIX/include"
    -DVulkan_LIBRARY="$VULKAN_LIB"
    -DVulkan_GLSLC_EXECUTABLE="$GLSLC_BIN"
    -DSPIRV-Headers_DIR="$VULKAN_PREFIX/share/cmake/SPIRV-Headers"
    -DGGML_VULKAN_SPIRV_INCLUDE_DIR="$VULKAN_PREFIX/include"
  )
fi

"$CMAKE_BIN" \
  -S "$REPO_ROOT/app/src/main/cpp" \
  -B "$BUILD_DIR" \
  -G Ninja \
  -DCMAKE_MAKE_PROGRAM="$NINJA_BIN" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK_DIR/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=Release \
  -DGGML_CPU_KLEIDIAI=ON \
  -DGGML_CPU_REPACK=ON \
  -DGGML_CPU_ARM_ARCH=armv8.2-a+fp16+dotprod \
  -DLLAMA_SRC_DIR="$LLAMA_SRC_DIR" \
  "${VULKAN_ARGS[@]}"

"$CMAKE_BIN" --build "$BUILD_DIR" --target centimo_native -j"$(nproc)"

mkdir -p "$OUT_DIR"
cp "$BUILD_DIR/libcentimo_native.so" "$OUT_DIR/libcentimo_native.so"
"$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$OUT_DIR/libcentimo_native.so"
ls -lh "$OUT_DIR/libcentimo_native.so"
