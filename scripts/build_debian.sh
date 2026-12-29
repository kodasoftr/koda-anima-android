#!/usr/bin/env bash
set -euo pipefail

# Build unificado Linux Debian (x86_64-unknown-linux-gnu) -> pacote .deb pronto para dpkg/apt.
#
# Dependências de build no Debian / Ubuntu:
#   sudo apt install build-essential pkg-config libvulkan-dev libgl1-mesa-dev \
#     libx11-dev libxi-dev libwayland-dev libxkbcommon-dev libasound2-dev \
#     libgtk-3-dev mesa-vulkan-drivers vulkan-tools mesa-utils ffmpeg

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VER="4.7.0"
ARCH="$(dpkg --print-architecture 2>/dev/null || echo amd64)"
TARGET="x86_64-unknown-linux-gnu"
if [[ "$ARCH" == "arm64" ]]; then
  TARGET="aarch64-unknown-linux-gnu"
fi

if [[ "${1:-}" == "--clean" ]]; then
  echo "==> Limpando cache antigo de kodanima-desktop / desktop-ui..."
  cargo clean -p kodanima-desktop -p desktop-ui
fi

if [[ ! -f "$ROOT_DIR/assets/icons/ic_kodanima_k.png" ]]; then
  echo "ERRO: Asset obrigatório ausente: assets/icons/ic_kodanima_k.png" >&2
  exit 1
fi

echo "==> Compilando workspace Rust ($TARGET, release)..."
cargo build --release --target "$TARGET" -p kodanima-desktop -p kodanima-debian

PKG_DIR="$ROOT_DIR/dist/deb/kodanima-2d_${VER}_${ARCH}"
rm -rf "$PKG_DIR"
mkdir -p "$PKG_DIR/DEBIAN" "$PKG_DIR/usr/bin" "$PKG_DIR/usr/share/applications" "$PKG_DIR/usr/share/kodanima/assets"

cp "target/$TARGET/release/kodanima-2d" "$PKG_DIR/usr/bin/kodanima-2d"
cp "target/$TARGET/release/kodanima-debian" "$PKG_DIR/usr/bin/kodanima-debian"
chmod 755 "$PKG_DIR/usr/bin/kodanima-2d" "$PKG_DIR/usr/bin/kodanima-debian"

cp "$ROOT_DIR/platforms/debian/kodanima-2d.desktop" "$PKG_DIR/usr/share/applications/kodanima-2d.desktop"
chmod 644 "$PKG_DIR/usr/share/applications/kodanima-2d.desktop"
cp -r "$ROOT_DIR/assets/"* "$PKG_DIR/usr/share/kodanima/assets/"

sed "s/^Architecture:.*/Architecture: ${ARCH}/" "$ROOT_DIR/platforms/debian/DEBIAN/control" > "$PKG_DIR/DEBIAN/control"
chmod 644 "$PKG_DIR/DEBIAN/control"

mkdir -p "$ROOT_DIR/dist"
OUT_DEB="$ROOT_DIR/dist/kodanima-2d_${VER}_${ARCH}.deb"
dpkg-deb --build "$PKG_DIR" "$OUT_DEB"

echo "==> Pacote Debian gerado com sucesso: $OUT_DEB"
echo "    Instale com: sudo dpkg -i $OUT_DEB && sudo apt -f install"
