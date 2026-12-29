#!/usr/bin/env bash
set -euo pipefail

# Compila o Kodanima 2D Studio nativo em Rust para Linux Debian (.deb)
# com aceleração Mesa / OpenGL / Vulkan e cooperação em tempo real com Android.
#
# Dependências no Debian/Ubuntu:
#   sudo apt install build-essential pkg-config libvulkan-dev libgl1-mesa-dev \
#                    libx11-dev libwayland-dev libxkbcommon-dev libgtk-3-dev \
#                    mesa-vulkan-drivers vulkan-tools mesa-utils

cd "$(dirname "$0")"

echo "==> Compilando kodanima-2d (release, Mesa/OpenGL/Vulkan)..."
cargo build --release

if command -v cargo-deb >/dev/null 2>&1; then
  echo "==> Gerando pacote .deb via cargo-deb..."
  cargo deb --no-build
  echo "Pacote .deb gerado em target/debian/"
  exit 0
fi

echo "==> cargo-deb nao encontrado; gerando .deb via dpkg-deb..."
VER="4.7.0"
ARCH="$(dpkg --print-architecture)"
PKG_DIR="target/deb-pkg/kodanima-2d_${VER}_${ARCH}"
rm -rf "$PKG_DIR"
mkdir -p "$PKG_DIR/DEBIAN" "$PKG_DIR/usr/bin" "$PKG_DIR/usr/share/applications"

cp "target/release/kodanima-2d" "$PKG_DIR/usr/bin/kodanima-2d"
chmod 755 "$PKG_DIR/usr/bin/kodanima-2d"
cp "kodanima-2d.desktop" "$PKG_DIR/usr/share/applications/kodanima-2d.desktop"
chmod 644 "$PKG_DIR/usr/share/applications/kodanima-2d.desktop"

cat > "$PKG_DIR/DEBIAN/control" <<EOF
Package: kodanima-2d
Version: ${VER}
Section: graphics
Priority: optional
Architecture: ${ARCH}
Depends: libc6, libvulkan1 | libgl1, libx11-6, libwayland-client0, libxkbcommon0
Recommends: mesa-vulkan-drivers, vulkan-tools, mesa-utils
Maintainer: Kodanima Studio <dev@kodanima.local>
Description: Kodanima 2D Studio (Rust Native Desktop)
 Estúdio 2D de animação e mangá com 5 modos (Kodanima Mod, Tony Mode,
 Clip Mode EX, Clip Neo, Flax Neo), 12 temas, Mesa/Vulkan e coop LAN/Internet com Android.
EOF

mkdir -p target/debian
dpkg-deb --build "$PKG_DIR" "target/debian/kodanima-2d_${VER}_${ARCH}.deb"
echo "Pacote .deb gerado em: target/debian/kodanima-2d_${VER}_${ARCH}.deb"
echo "Instale com: sudo dpkg -i target/debian/kodanima-2d_${VER}_${ARCH}.deb"
