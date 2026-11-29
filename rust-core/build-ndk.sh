#!/usr/bin/env bash
set -euo pipefail

# Requires: rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
#           cargo install cargo-ndk
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o ../app/src/main/jniLibs \
  build --release
