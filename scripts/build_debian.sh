#!/usr/bin/env bash
set -euo pipefail

# Build Linux Debian / Ubuntu — Kodanima 2D Studio (Kotlin Compose Multiplatform Desktop)
# Compila a interface Kotlin Jetpack Compose / Skia nativa (:desktop-app)
# e gera pacote .deb pronto para dpkg/apt.
#
# Dependências recomendadas no Debian / Ubuntu:
#   sudo apt install openjdk-17-jdk dpkg-dev fakeroot libgl1-mesa-dri libx11-6 libxi6 libxtst6 libxrender1 ffmpeg

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

CLEAN=0
RUN_ONLY=0
APPIMAGE=0

for arg in "$@"; do
  case "$arg" in
    --clean) CLEAN=1 ;;
    --run) RUN_ONLY=1 ;;
    --appimage) APPIMAGE=1 ;;
    *) echo "Opção desconhecida: $arg (use --clean, --run ou --appimage)" >&2; exit 1 ;;
  esac
done

chmod +x "$ROOT_DIR/gradlew"

if [[ "$CLEAN" -eq 1 ]]; then
  echo "==> Limpando build de :desktop-app..."
  ./gradlew -PenableKmpDesktop=true :desktop-app:clean
fi

if [[ "$RUN_ONLY" -eq 1 ]]; then
  echo "==> Iniciando Kodanima 2D Studio Desktop (Kotlin Compose)..."
  ./gradlew -PenableKmpDesktop=true :desktop-app:run
  exit 0
fi

if [[ "$APPIMAGE" -eq 1 ]]; then
  echo "==> Gerando AppImage via :desktop-app:packageReleaseAppImage..."
  ./gradlew -PenableKmpDesktop=true -PdesktopInstallerFormat=appimage :desktop-app:packageReleaseAppImage --no-daemon
  OUT_SRC="$ROOT_DIR/desktop-app/build/compose/binaries/main-release/appimage"
else
  echo "==> Gerando pacote .deb via :desktop-app:packageReleaseDeb..."
  ./gradlew -PenableKmpDesktop=true -PdesktopInstallerFormat=deb :desktop-app:packageReleaseDeb --no-daemon
  OUT_SRC="$ROOT_DIR/desktop-app/build/compose/binaries/main-release/deb"
fi

mkdir -p "$ROOT_DIR/dist"
if [[ -d "$OUT_SRC" ]]; then
  cp -f "$OUT_SRC"/* "$ROOT_DIR/dist/"
fi

if command -v ffmpeg >/dev/null 2>&1; then
  echo "  ffmpeg detectado ($(command -v ffmpeg)) — exportação MP4/MOV/WebM pronta!"
else
  echo "  Aviso: ffmpeg não instalado. GIF e PNG funcionam nativamente;"
  echo "         instale com 'sudo apt install ffmpeg' para habilitar MP4/MOV/WebM (VA-API/NVENC/x264)."
fi

echo ""
echo "==> Build Linux concluído! Arquivos em: $ROOT_DIR/dist/"
if [[ "$APPIMAGE" -eq 0 ]]; then
  echo "    Instale com: sudo dpkg -i dist/kodanima2d_*.deb && sudo apt -f install"
  echo "    Opcional (vídeo): sudo apt install ffmpeg"
fi
echo "    Firewall: libere TCP 8765 e UDP 8766 para desenhar junto com Android/Windows."
