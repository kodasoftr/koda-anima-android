# Matriz de Paridade Cross-Platform — Kodanima (Android ↔ Windows ↔ Linux)

Regra adotada: **toda funcionalidade existente no Android deve existir com o mesmo motor lógico puro-Kotlin (`shared-kmp`) e UI equivalente no Windows e Linux (`:desktop-app`)**, variando apenas o adaptador do sistema operacional quando a API pertence ao kernel/hardware do SO.

| Funcionalidade | Código Compartilhado (`shared-kmp`) | Android (`:app`) | Windows & Linux (`:desktop-app`) |
|---|---|---|---|
| **Modos de Estúdio** (`Kodanima Mod`, `Clip Mode EX`, `Clip Neo`) | `canvas/SharedCanvasModel.kt` | ✅ | ✅ |
| **Matemática de Canvas** (zoom/pan/rotação, estabilizador, espelho X, formas, borracha, laço, HSV) | `canvas/SharedCanvasGeometry.kt` | ✅ | ✅ |
| **12 Temas + Editor 3 Rodas** | `canvas/SharedThemeCatalog.kt`, `SharedWorkspaceExtras.kt` | ✅ | ✅ |
| **Paleta de Comandos (`Ctrl+K`), Atalhos & Idiomas (`PT/EN/ES/JA`)** | `canvas/SharedWorkspaceExtras.kt` | ✅ (shared mounted) | ✅ |
| **Timeline `Heritage Profissional` & `Heritage Junior` + Exposure Sheet** | `animation/SharedRigAndFilterEngine.kt` | ✅ | ✅ |
| **Rig 2D (Bones FK)** | `animation/SharedRigAndFilterEngine.kt` | ✅ | ✅ |
| **Filtros de Cor & Expressão (`Color` / `Gray Rec.709` / `Mono 1-bit`)** | `animation/SharedRigAndFilterEngine.kt` | ✅ (via `NativeRustBridge`) | ✅ |
| **Lip-Sync (WAV PCM 16-bit → Visemas RMS/ZCR)** | `animation/SharedProAnimationEngine.kt` | ✅ (delegado via `VoiceAndLipSyncEngine`) | ✅ |
| **Câmera 2D Keyframes (Pan/Zoom/Rotação + Easing)** | `animation/SharedProAnimationEngine.kt` | ✅ (shared mounted) | ✅ |
| **Biblioteca de Símbolos / Cut-Out** | `animation/SharedProAnimationEngine.kt` | ✅ (shared mounted) | ✅ |
| **Brush Studio (Dureza/Fluxo/Dispersão/Curva de Pressão)** | `animation/SharedProAnimationEngine.kt` | ✅ (shared mounted) | ✅ |
| **Texturas de Papel & Grades (7 modos)** | `animation/SharedProAnimationEngine.kt` | ✅ (shared mounted) | ✅ |
| **Manga Studio Pro** (camadas, 6 Koma + split H/V, 6 retículas, 5 balões + cauda/fontes, linhas de foco, 1-bit, PNG/KHQ) | `manga/SharedMangaModels.kt`, `SharedMangaEngine.kt`, `SharedMangaExtras.kt` | ✅ | ✅ |
| **Studio 3D** (órbita/pan/zoom/picking, 7 primitivas, outliner, iluminação) | `studio3d/Shared3DModels.kt`, `Shared3DMath.kt`, `Shared3DMeshLibrary.kt` | ✅ | ✅ |
| **Formatos 3D (`.obj`, `.stl`, `.ply`, ASCII `.fbx`)** | `studio3d/Shared3DAdvancedEngine.kt` | ✅ (shared mounted) | ✅ |
| **Pintura UV 3D & Editor Procedural de Nós Shader** | `studio3d/Shared3DAdvancedEngine.kt` | ✅ (shared mounted) | ✅ |
| **Exportação de Vídeo (`MP4`, `MOV`, `WebM`, `GIF`, `PNG Seq`)** | Contratos comuns | `MediaCodec` + FFmpeg/Rust | FFmpeg (NVENC/AMF/QSV/VA-API/CPU) + JVM GIF/PNG |
| **Rede Cooperativa (Tempo Real)** | Protocolo TCP 8765 / UDP 8766 | ✅ (Wi-Fi / LAN / Bluetooth / Wi-Fi Direct) | ✅ (LAN TCP/UDP — compatível com Android) |

## Diferenças estritamente dependentes de SO/Hardware
- **Gravação de microfone em tempo real**: Android usa `AudioRecord`; Windows/Linux carregam e analisam `.wav` PCM 16-bit usando o **mesmo** `SharedProAnimationEngine` (captura ao vivo via `javax.sound.sampled.TargetDataLine` pode ser adicionada no desktop se necessário).
- **Rasterizador GPU nativo**: Android tem `rust-core/` via NDK JNI e `NativeGL3DEngine`; Desktop usa Kotlin Compose Skia JVM (com aceleração D3D/Vulkan/OpenGL configurada automaticamente).
- **Formatos binários proprietários fechados (`.max` / FBX binário)**: ASCII `.fbx`, `.obj`, `.stl` e `.ply` já funcionam de forma pura-Kotlin em todas as plataformas; `.max` binário proprietário continua exclusivo do parser legado Android.
- **Bluetooth / Wi-Fi Direct P2P**: específicos do hardware móvel Android; no PC a rede cooperativa opera sobre TCP `8765` / UDP `8766` (compatível com o mesmo protocolo do Android).
