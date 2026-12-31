# Matriz de Paridade Cross-Platform — Kodanima (Android ↔ Windows ↔ Linux)

Regra adotada: **toda funcionalidade e API exclusiva do Android deve possuir contrato compartilhado puro-Kotlin (`shared-kmp`) e porte nativo equivalente no Windows e Linux (`:desktop-app`)**, variando apenas o driver de baixo nível do sistema operacional.

| Funcionalidade / API | Contrato Compartilhado (`shared-kmp`) | Android (`:app`) | Windows & Linux (`:desktop-app`) |
|---|---|---|---|
| **Modos de Estúdio** (`Kodanima Mod`, `Clip Mode EX`, `Clip Neo`) | `canvas/SharedCanvasModel.kt` | ✅ | ✅ |
| **Barra Superior de Pincéis & Menu 3 Rodas** (`Ferr. Prontas`, ondas, busca, `Mais Ferramentas`, `Opac. Cebola`) | `canvas/SharedCanvasModel.kt` | ✅ | ✅ (`DesktopThreeWheelsAndBrushBar.kt`) |
| **Matemática de Canvas** (zoom/pan/rotação, estabilizador, espelho X, formas, borracha, laço, HSV) | `canvas/SharedCanvasGeometry.kt` | ✅ | ✅ |
| **12 Temas + Editor 3 Rodas** | `canvas/SharedThemeCatalog.kt`, `SharedWorkspaceExtras.kt` | ✅ | ✅ |
| **Paleta de Comandos (`Ctrl+K`), Atalhos & Idiomas (`PT/EN/ES/JA`)** | `canvas/SharedWorkspaceExtras.kt` | ✅ | ✅ |
| **Timelines `Heritage Profissional` & `Heritage Junior` + Régua de Tempo & Zoom (`Ctrl+Scroll`)** | `animation/SharedRigAndFilterEngine.kt` | ✅ | ✅ |
| **Gravação de Microfone ao Vivo (WAV PCM 16-bit)** | `platform/SharedPlatformPorts.kt` (`SharedWavCodec`) | ✅ (`AudioRecord`) | ✅ (`javax.sound.sampled.TargetDataLine` em `DesktopVoiceAndAudioEngine.kt`) |
| **Playback de Áudio & Onda Real na Timeline** | `platform/SharedPlatformPorts.kt` (`SharedWavCodec.extractWaveformPeaks`) | ✅ (`AudioMixer`) | ✅ (`javax.sound.sampled.Clip` + cache real de picos WAV) |
| **Lip-Sync Automático (RMS/ZCR → Visemas)** | `animation/SharedProAnimationEngine.kt` | ✅ | ✅ |
| **Pós-Processamento Anti-Aliasing (`FXAA`/`SMAA`/`TAA`) & Interpolação** | `platform/SharedPlatformPorts.kt` (`SharedImageEnhancer`) | ✅ | ✅ (`DesktopImageExportPort` + `VideoExporterDesktop`) |
| **Exportação TIFF (Uncompressed RGBA Little-Endian)** | `platform/SharedPlatformPorts.kt` (`SharedImageEnhancer.encodeArgbToTiffBytes`) | ✅ | ✅ (Manga Studio Pro + Sequência TIFF na exportação de vídeo) |
| **Arquivo `.KHQ` (ZIP Atômico com `temp -> fsync -> atomic move`)** | `platform/SharedPlatformPorts.kt` (`SharedKhqZipSpec`) | ✅ (`KhqStorageEngine`) | ✅ (`DesktopKhqArchive` em `DesktopKhqAndRenderPort.kt`, compatível com JSON legado) |
| **Diálogos Nativos de Arquivo / Clipboard / Revelar na Pasta** | `platform/SharedPlatformPorts.kt` (`SharedPlatformCapabilities`) | ✅ (SAF / `FileProvider`) | ✅ (`FileDialog` no Windows, `zenity`/`kdialog` no Linux, fallback Swing; `explorer.exe /select,` / `xdg-open`; `Toolkit.systemClipboard`) |
| **Câmera 2D Keyframes, Símbolos / Cut-Out, Brush Studio, Texturas de Papel** | `animation/SharedProAnimationEngine.kt` | ✅ | ✅ |
| **Rig 2D (Bones FK) & Filtros de Expressão** | `animation/SharedRigAndFilterEngine.kt` | ✅ | ✅ |
| **Manga Studio Pro** (camadas, 6 Koma + split H/V, 6 retículas, 5 balões + cauda/fontes, linhas de foco, 1-bit, PNG/TIFF/KHQ) | `manga/SharedMangaModels.kt`, `SharedMangaEngine.kt`, `SharedMangaExtras.kt` | ✅ | ✅ |
| **Studio 3D** (órbita/pan/zoom/picking, 7 primitivas, outliner, iluminação, `.obj`/`.stl`/`.ply`/ASCII `.fbx`, UV Paint & Nós Shader) | `studio3d/Shared3DModels.kt`, `Shared3DMath.kt`, `Shared3DMeshLibrary.kt`, `Shared3DAdvancedEngine.kt` | ✅ | ✅ |
| **Exportação de Vídeo (`MP4`, `MOV`, `WebM`, `GIF`, `PNG Seq`, `TIFF Seq`)** | Contratos comuns + `SharedImageEnhancer` | `MediaCodec` + FFmpeg/Rust | FFmpeg (NVENC/AMF/QSV/VA-API/CPU) + JVM GIF/PNG/TIFF |
| **Rede Cooperativa (Wi-Fi/LAN, Wi-Fi Direct/Hotspot, Bluetooth)** | `platform/SharedRadioPorts.kt` + TCP 8765 / UDP 8766 | ✅ (`BluetoothCoopManager`, `WifiDirectP2pHelper`, `NetworkStudioScreen`) | ✅ (`DesktopRadioHardwareEngine`: `bluetoothctl`/`nmcli`/`iw` no Linux, PowerShell/`netsh wlan` no Windows + `DesktopNetworkStudioScreen` com 3 abas e ícones idênticos) |

## Diferenças restantes estritamente de kernel/hardware
- **Formatos binários proprietários fechados (`.max` / FBX binário)**: `.obj`, `.stl`, `.ply` e ASCII `.fbx` rodam em puro-Kotlin nas 3 plataformas; `.max` binário legado permanece exclusivo do parser Android.
- **Rasterizador GPU nativo**: Android mantém `rust-core/` via NDK JNI e `NativeGL3DEngine`; Desktop usa Kotlin Compose Skia JVM com aceleração D3D/Vulkan/OpenGL detectada automaticamente (`platform-windows-hw` / `platform-linux-hw`).
- **RFCOMM / Wi-Fi Direct socket de baixo nível sem roteador**: Android usa `BluetoothServerSocket` e `WifiP2pManager`; Windows/Linux escaneiam, pareiam/conectam dispositivos Bluetooth reais e criam Hotspot Wi-Fi local (AP/Hosted Network) pelos subsistemas nativos do SO, rodando o mesmo protocolo TCP `8765` / UDP `8766` assim que o enlace está ativo.
