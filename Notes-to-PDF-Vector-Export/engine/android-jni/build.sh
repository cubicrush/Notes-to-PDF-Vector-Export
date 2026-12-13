#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
ndk="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="../app/src/debug/jniLibs"
for pair in "aarch64-linux-android arm64-v8a" "x86_64-linux-android x86_64"; do
  read -r target abi <<<"$pair"
  rustup target add "$target"
  clang="$toolchain/$target"26-clang
  var="CARGO_TARGET_$(echo "$target" | tr '[:lower:]-' '[:upper:]_')_LINKER"
  env "$var=$clang" cargo build --locked --release -p sdocx-cli --lib --target "$target"
  mkdir -p "$out/$abi"
  "$clang" -shared -fPIC -O2 android-jni/bridge.c "target/$target/release/libsdocx_native.a" \
    -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
    -ldl -llog -lm -landroid -o "$out/$abi/libnotes_native.so"
  "$toolchain/llvm-strip" --strip-unneeded "$out/$abi/libnotes_native.so"
  "$toolchain/llvm-readelf" -h "$out/$abi/libnotes_native.so"
  "$toolchain/llvm-nm" -D "$out/$abi/libnotes_native.so" | grep Java_hu_notesexport_pdf_NativeRenderer_convertNative
done
