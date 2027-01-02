#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.1.12297006}"
export PATH="$HOME/.blood/bin:$PATH"
libs="$PWD/app/src/main/jniLibs/arm64-v8a"
made="$PWD/app/build/engine"
mkdir -p "$libs" "$made"
(cd .. && blood build droid --release --emit cdylib --emit-header "$made/droid.h" --target android-arm64 -o "$libs/libbloodytube.so")
"$(echo "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)/clang" --target=aarch64-linux-android28 -I"$made" -O2 -Wall -Wextra -fPIC -shared \
  -Wl,-z,max-page-size=16384 -Wl,--no-undefined app/src/main/cpp/bridge.c -L"$libs" -lbloodytube -llog -o "$libs/libbridge.so"
