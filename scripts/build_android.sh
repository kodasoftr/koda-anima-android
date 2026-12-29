#!/usr/bin/env bash
set -euo pipefail

# Build unificado Android — PRESERVA 100% do pipeline existente (Gradle + JNI + todas as ABIs).
# Uso:
#   ./scripts/build_android.sh            # APK Debug (default)
#   ./scripts/build_android.sh release    # AAB Release
#   INCLUDE_X86=1 ./scripts/build_android.sh   # Inclui x86 32-bit alem de arm64-v8a/armeabi-v7a/x86_64

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="${1:-debug}"
cd "$ROOT_DIR"

ABIS=(-t arm64-v8a -t armeabi-v7a -t x86_64)
if [[ "${INCLUDE_X86:-0}" == "1" ]]; then
  ABIS+=(-t x86)
fi

if command -v cargo-ndk >/dev/null 2>&1; then
  echo "==> Compilando rust-core (.so) via cargo-ndk para: ${ABIS[*]}"
  (
    cd "$ROOT_DIR/rust-core"
    cargo ndk "${ABIS[@]}" -o "$ROOT_DIR/app/src/main/jniLibs" build --release --features android-jni
  )
else
  echo "AVISO: cargo-ndk nao encontrado; reutilizando libs .so existentes em app/src/main/jniLibs."
fi

if [[ "$MODE" == "release" ]]; then
  echo "==> Empacotando AAB Release via Gradle..."
  ./gradlew :app:bundleRelease
else
  echo "==> Empacotando APK Debug via Gradle..."
  ./gradlew :app:assembleDebug
fi

echo "==> Build Android concluido!"
