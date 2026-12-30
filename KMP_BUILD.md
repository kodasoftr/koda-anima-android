# Compilação Multiplataforma — Android (`:app`) e Windows / Linux (`:desktop-app` Kotlin Compose)

O tradutor de interface em Rust (`egui` / `desktop-ui` / `engine-ui` / `rust-desktop`) foi **removido completamente**.
Agora o app desktop usa diretamente **Kotlin + Compose Multiplatform (Skia JVM)** em `:desktop-app`, mantendo o mesmo visual minimalista do Android (`Kodanima Mod` com pills flutuantes, `Heritage Profissional` com bolinhas/keyframes, `Música`, `Vídeo/Ref`, `Heritage Junior`, `Clip Mode EX` e `Clip Neo`), enquanto o **Android (`:app`)** e o **núcleo gráfico em Rust (`rust-core/`)** permanecem 100% preservados. Os modos **Tony Mode** e **Flax Neo** foram removidos para liberar espaço e simplificar a manutenção.

## Estrutura de Módulos
- **Núcleo Compartilhado Puro-Kotlin (`shared-kmp/src/commonMain/kotlin/com/kodanima/shared/`)** — compilado diretamente tanto no **Android (`:app`)** via `kotlin.srcDirs` quanto no **Windows e Linux (`:desktop-app`)** via `implementation(project(":shared-kmp"))`:
  - `canvas/` (`SharedCanvasGeometry.kt`, `SharedCanvasModel.kt`, `SharedThemeCatalog.kt`): matemática de canvas, zoom/pan/rotação, estabilizador, espelhamento X, formas proporcionais, borracha por divisão de segmento, recorte de laço/polígono, transformações afins, roda HSV, gestos multitoque, blend modes, presets de pincel e os 12 temas exatos.
  - `studio3d/` (`Shared3DModels.kt`, `Shared3DMath.kt`, `Shared3DMeshLibrary.kt`): câmera orbital, projeção 3D, shading Blinn-Phong / normal / wireframe, backface culling, painter's depth sort, picking, 7 primitivas procedurais e parser/exportador real de **Wavefront `.obj`**.
  - `manga/` (`SharedMangaModels.kt`, `SharedMangaEngine.kt`): presets de página (`B4`, `A4`, `A5`, `Webtoon`, `Quadrado`), 6 templates de quadros Koma, divisão horizontal/vertical, 6 padrões de retícula (screentone), 5 estilos de balão de fala, linhas de velocidade e modo tinta 1-bit.
  - `animation/` (`SharedRigAndFilterEngine.kt`): **Rig 2D FK** (hierarquia de bones e `resolveWorldTransforms`), curvas de easing, exposure sheet, pipeline completo de filtros de cor (`brilho`, `contraste`, `saturação`, `sépia`, `posterize`, `inversão`) e **Cor de Expressão do Clip Mode** (`Color`, `Gray Rec.709`, `Mono 1-bit`).
- **Android (`:app`)**: Kotlin + Jetpack Compose + Rust JNI (`rust-core/` com `android-jni`).
- **Windows (`.exe` / `.msi` / portátil) e Linux (`.deb` / `.AppImage`)**: `:desktop-app` (Kotlin + Compose Multiplatform Skia JVM).
  - Usa **Exportação de Vídeo multiplataforma** (`VideoExporterDesktop.kt`): `MP4 (H.264/HEVC)`, `MOV` e `WebM (VP9/VP8)` via FFmpeg com detecção real de encoders (`NVENC`, `AMF`, `QSV`, `VA-API`, `libx264`, `libx265`, `libvpx`), muxing opcional de trilha **`Música`**, além de exportação nativa em JVM pura para **`GIF Animado`** e **`Sequência PNG`**.
- **Núcleo Rust preservado (`rust-core/`, `crates/platform-hal/`, `crates/engine-core/`)**: mantido para o motor nativo Android NDK (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) e uso nativo opcional (`desktop-native`).

> **Nota técnica transparente**: o núcleo matemático e lógico dos 3 pilares (**Animação 2D / Rig / Filtros**, **Manga Studio** e **Studio 3D**) agora é realmente compartilhado em Kotlin puro entre Android, Windows e Linux. Recursos nativos específicos do Android — como rasterização GPU via Rust/JNI, `MediaCodec`, parsers binários `FBX/MAX`, pintura 3D direta sobre textura UV e editor nodal de shaders — permanecem exclusivos do `:app` por enquanto.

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

## 2. Windows (portátil sem WiX ou instalador `.exe` / `.msi`)
No Windows com **JDK 17+**:
```powershell
# Executar direto sem empacotar
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -RunOnly

# Gerar SOMENTE a versão portátil (NÃO precisa de WiX)
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1
# ou:
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -Portable

# Gerar instalador .exe (requer WiX Toolset 3.11+)
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -Exe

# Gerar instalador .msi (requer WiX Toolset 3.11+)
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -Msi

# Gerar portátil + instalador juntos (requer WiX Toolset 3.11+)
powershell -ExecutionPolicy Bypass -File scripts\build_windows.ps1 -All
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
- **Modos de Workspace**: `Kodanima Mod` (padrão limpo com pills flutuantes), `Heritage Profissional` (keyframes/bolinhas + camadas + `Música` + `Vídeo/Ref`), `Heritage Junior` (compacto com `T1`), `Clip Mode EX` e `Clip Neo`.
- **Animação 2D / Rig / Filtros**: estabilizador, espelhamento X, rotação do canvas, opacidade do onion skin, blend modes de camada, borracha e laço (`SharedCanvasGeometry`), **Filtros de Cor** (`brilho`, `contraste`, `saturação`, `sépia`, `posterize`, `inversão`), **Cor de Expressão** (`Cor`, `Cinza Rec.709`, `Mono 1-bit`), **Rig 2D (Bones FK)** com overlay e **Propriedades do Projeto**.
- **Manga Studio Pro (`.khq`)**: múltiplas camadas por página, opacidade/visibilidade/trava, 6 templates Koma + divisão H/V, 6 retículas (screentone), 5 estilos de balão de fala, tinta 1-bit, estabilizador, laço, presets `B4`/`A4`/`A5`/`Webtoon`/`Quadrado`, múltiplas páginas e exportação PNG / Todos PNG / `.khq`.
- **Studio 3D**: viewport interativo (órbita, pan, zoom, picking por clique), grade de chão, 4 modos de sombreamento, 7 primitivas, importação/exportação real `.obj`, outliner, presets de câmera, inspetor de transformação/material/luz, aba **Mapa UV** e snapshot PNG.
- **Exportação de Vídeo**: `MP4`, `MOV`, `WebM` (FFmpeg com encoders GPU/CPU reais), `GIF Animado` e `Sequência PNG`.
- **12 Temas exatos do Android** (`SharedThemeCatalog`), seletor HSV (`SharedCanvasGeometry`), paleta flutuante `Q`, atalhos de teclado/mouse (scroll zoom, `Space` pan, `Shift` proporção, `K` Rig 2D, `F12` Exportar, clique direito).
