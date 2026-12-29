# Compilação Multiplataforma — Android, Windows (`.exe` Rust) e Linux Debian (`.deb` Rust)

A arquitetura mantém o app **Android (`:app`)** intacto e separa o núcleo Rust (`rust-core/`) com features independentes:
- `default = ["android-jni"]` → usado pelo Android NDK (`rust-core/build-ndk.sh`)
- `desktop-native` → usado pelo app desktop nativo em Rust (`rust-desktop/`) **sem** dependência JNI

## Estrutura de Apps por Plataforma
- **Android (`:app`)**: Kotlin + Jetpack Compose + Rust JNI (`kodanima_core`)
- **Windows (`.exe`)**: `rust-desktop/` (Rust nativo `eframe/egui` + `wgpu` com **DirectX 12 / DirectX 11 / Vulkan / OpenGL / WARP**)
- **Linux Debian (`.deb`)**: `rust-desktop/` (Rust nativo `eframe/egui` + `wgpu` com **Mesa / OpenGL / Vulkan / llvmpipe**)
- **Launcher KMP opcional (`:desktop-app`)**: detecta hardware e inicia automaticamente `kodanima-2d` / `kodanima-2d.exe` quando compilado

---

## 1. Android
```bash
# APK Debug
./gradlew :app:assembleDebug

# AAB Release
./gradlew :app:bundleRelease

# Testes unitários JVM
./gradlew :app:testDebugUnitTest
```

## 2. Windows (`.exe` nativo Rust + DirectX 12 / Vulkan)
No PC Windows com **Rust (`rustup` + `cargo`)** e **Visual Studio Build Tools (MSVC)**:
```powershell
powershell -ExecutionPolicy Bypass -File rust-desktop\build-windows.ps1
```
O executável final será salvo em `rust-desktop\dist-windows\kodanima-2d.exe`.

> **Firewall Windows**: libere as portas **TCP 8765**, **TCP 8767** e **UDP 8766** para que aparelhos Android encontrem e desenhem junto com o PC na rede local (ou via Tailscale/ZeroTier/Internet).

## 3. Linux Debian / Ubuntu (`.deb` nativo Rust + Mesa / OpenGL / Vulkan)
Instale as dependências de build:
```bash
sudo apt install build-essential pkg-config libvulkan-dev libgl1-mesa-dev \
  libx11-dev libwayland-dev libxkbcommon-dev libgtk-3-dev \
  mesa-vulkan-drivers vulkan-tools mesa-utils
```
Gere o pacote `.deb`:
```bash
chmod +x rust-desktop/build-linux-deb.sh
./rust-desktop/build-linux-deb.sh
```
Instale o `.deb` gerado em `rust-desktop/target/debian/`:
```bash
sudo dpkg -i rust-desktop/target/debian/kodanima-2d_*.deb
kodanima-2d
```

## 4. Desenhar Junto: Android ↔ Windows / Linux (LAN ou Internet)
O `rust-desktop/src/network_coop.rs` implementa o **mesmo protocolo de rede do Android** (`MultiplayerStudioEngine.kt`):
- **TCP `8765`**: sincronização em tempo real de traços (`STROKE`), cursores (`CURSOR`), quadros, camadas e desfazer/refazer
- **UDP `8766`**: descoberta automática (`KODANIMA_ROOM_BEACON_V2`)
- **TCP `8767`**: porta de controle
- **mDNS `_kodanima._tcp.local.`**: descoberta zero-config na mesma rede Wi-Fi
- **Handshake `CHUNKED_V2`**: envio/recebimento de projeto compactado em gzip+base64

Para usar pela **Internet** fora do Wi-Fi local, use o mesmo IP via **Tailscale/ZeroTier** ou redirecionamento de porta **TCP 8765** no roteador e informe `IP:Porta` na tela **Rede LAN / Online** de ambos os dispositivos.

---

## 5. Paridade de Interface (Kotlin → Rust)
O app `rust-desktop/` transcreve em Rust nativo:
- **Home**: abas `Animação 2D (.koda2d)` e `Manga Studio (.khq)`, grade responsiva, 2 botões quadrados arredondados minimalistas (Importar e Criar), modal com FPS digitável, banner LAN e 3 Rodas de Tema.
- **Editor**: os **5 modos** (`Kodanima Mod`, `Tony Mode`, `Clip Mode EX`, `Clip Neo`, `Flax Neo`), 15 ferramentas com ícones vetoriais, estabilizador nativo Rust, prévia em waveform dos sub-pincéis, seletor HSV, Navigator, camadas e pastas, linha do tempo (F5/F6/F7) e **botão único** de importação de pincel (`.kpp` / `.sut` / `.abr`).
- **Manga Studio**: páginas, quadros Koma, screentone real em Rust (`eval_screentone_dot_mask`), balões de fala, tinta 1-bit, borracha, laço (apagar dentro ou fora) e exportação PNG.
- **Configurações**: Mobile/PC, perfil de dispositivo, escala automática (58% TV até 115%), 12 temas de cores exatos, 12 idiomas, curva/níveis de mesa digitalizadora, diagnóstico DirectX/Mesa/Vulkan, perfil de energia (`ECO`/`NORMAL`/`TURBO`) e atalhos.
