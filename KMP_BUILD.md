# Compilação Multiplataforma — Android (`:app`) e Windows / Linux (`:desktop-app` Kotlin Compose)

O tradutor de interface em Rust (`egui` / `desktop-ui` / `engine-ui` / `rust-desktop`) foi **removido completamente**.
Agora o app desktop usa diretamente **Kotlin + Compose Multiplatform (Skia JVM)** em `:desktop-app`, mantendo o mesmo visual minimalista do Android (Kodanima Mod com pills flutuantes, `Heritage Profissional` com bolinhas/keyframes, `Música`, `Vídeo/Ref`, `Heritage Junior`, `Clip Mode EX`, `Flax Neo` e `Tony Mode`), enquanto o **Android (`:app`)** e o **núcleo gráfico em Rust (`rust-core/`)** permanecem 100% preservados.

## Estrutura de Módulos
- **Android (`:app`)**: Kotlin + Jetpack Compose + Rust JNI (`rust-core/` com `android-jni`).
- **Windows (`.exe` / `.msi` / portátil) e Linux (`.deb` / `.AppImage`)**: `:desktop-app` (Kotlin + Compose Multiplatform Skia JVM).
  - Usa **Exportação de Vídeo multiplataforma** (`VideoExporterDesktop.kt`): `MP4 (H.264/HEVC)`, `MOV` e `WebM (VP9/VP8)` via FFmpeg com detecção real de encoders (`NVENC`, `AMF`, `QSV`, `VA-API`, `libx264`, `libx265`, `libvpx`), muxing opcional de trilha **`Música`**, além de exportação nativa em JVM pura para **`GIF Animado`** e **`Sequência PNG`**.
- **Núcleo Rust preservado (`rust-core/`, `crates/platform-hal/`, `crates/engine-core/`)**: mantido para o motor nativo Android NDK (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) e uso nativo opcional (`desktop-native`).

> **Nota técnica transparente**: o módulo Android `:app` possui 148 arquivos Kotlin, sendo 80 dependentes de APIs exclusivas do sistema Android (`android.*`, como `android.graphics.Bitmap`, `Canvas`, `Context` e `MediaCodec`). Por isso, `:desktop-app` executa a interface Kotlin Compose diretamente na JVM Desktop sem `android.*`, replicando fielmente o layout, temas e fluxos do mobile.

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

## 2. Windows (`.exe` / `.msi` / portátil)
No Windows com **JDK 17+** (e **WiX Toolset 3.11+** para `.exe`/`.msi`):
```powershell
# Executar direto sem empacotar
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -RunOnly

# Gerar instalador .exe + versão portátil
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1

# Gerar instalador .msi
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -Msi
```
Para habilitar exportação `MP4`/`MOV`/`WebM`, tenha `ffmpeg.exe` no `PATH` (o script copia automaticamente para a pasta portátil se encontrado). **`GIF Animado`** e **`Sequência PNG`** funcionam mesmo sem FFmpeg.

> **Firewall Windows**: libere **TCP 8765** e **UDP 8766** para desenhar em conjunto com Android e Linux.

## 3. Linux Debian / Ubuntu (`.deb` / `.AppImage`)
Instale os pré-requisitos:
```bash
sudo apt install openjdk-17-jdk dpkg-dev fakeroot libgl1-mesa-dri libx11-6 libxi6 libxtst6 libxrender1 ffmpeg
```
Execute o build:
```bash
chmod +x scripts/build_debian.sh

# Rodar direto
./scripts/build_debian.sh --run

# Gerar pacote .deb
./scripts/build_debian.sh
sudo dpkg -i dist/kodanima2d_*.deb && sudo apt -f install

# Ou gerar AppImage
./scripts/build_debian.sh --appimage
```
Se o `ffmpeg` não estiver instalado, o app ainda exporta **`GIF Animado`** e **`Sequência PNG`** nativamente.

## 4. Rede Cooperativa (Android ↔ Windows ↔ Linux)
`DesktopCoopNetwork.kt` usa o mesmo protocolo do Android:
- **TCP `8765`**: sincronização de traços, cursores e projeto em tempo real.
- **UDP `8766`**: descoberta automática na LAN (`KODANIMA_ROOM_BEACON_V2`).
- Para desenhar pela **Internet**, use **Tailscale/ZeroTier** ou redirecione **TCP 8765** no roteador e informe `IP:Porta`.

## 5. Recursos Principais no `:desktop-app`
- **Modos de Workspace**: `Kodanima Mod` (padrão limpo com pills flutuantes), `Heritage Profissional` (keyframes/bolinhas + camadas + `Música` + `Vídeo/Ref`), `Heritage Junior` (compacto com `T1`), `Clip Mode EX`, `Clip Neo`, `Flax Neo` (`F5`/`F6`/`F7`) e `Tony Mode`.
- **Manga Studio (`.khq`)**: páginas, quadros Koma, screentone, balões de fala, borracha, laço, desfazer e exportação PNG.
- **Exportação de Vídeo**: `MP4`, `MOV`, `WebM` (FFmpeg com encoders GPU/CPU reais), `GIF Animado` e `Sequência PNG`.
- **12 Temas exatos do Android**, seletor HSV, paleta flutuante `Q`, atalhos de teclado/mouse (scroll zoom, `Space` pan, `Shift` proporção, clique direito).
