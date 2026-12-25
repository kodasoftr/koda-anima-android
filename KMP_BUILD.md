# Compilação Multiplataforma (KMP) — Android, Windows e Linux

A arquitetura do projeto mantém o app **Android (`:app`)** como módulo principal estável e adiciona módulos **KMP / Compose Multiplatform** opcionais (`-PenableKmpDesktop=true`):

- `:app` — Aplicativo Android completo (Kotlin + Jetpack Compose + Rust JNI).
- `:shared-kmp` — Lógica e modelos compartilhados (`HardwareAccelerationProfile`, `RenderBackendKind`, `SharedStudioMode`, `FpsValidator`, `BrushFormatSupport`).
- `:platform-windows-hw` — Detecção de CPU/GPU Windows e aceleração (`Vulkan → Direct3D11 → OpenGL → WARP`).
- `:platform-linux-hw` — Detecção de CPU/GPU Linux e aceleração (**Mesa / OpenGL / Vulkan**).
- `:desktop-app` — Entrada Compose Multiplatform Desktop (Windows `.msi`/`.exe` e Linux `.deb`/`.AppImage`).

## 1. Android
```bash
# APK Debug
./gradlew :app:assembleDebug

# AAB Release
./gradlew :app:bundleRelease

# Testes unitários JVM
./gradlew :app:testDebugUnitTest
```

## 2. Linux (executar em um PC Linux com JDK 17+)
```bash
# Instalar ferramentas de detecção Mesa/Vulkan (Ubuntu/Debian)
sudo apt install mesa-utils vulkan-tools libvulkan1 mesa-vulkan-drivers

# Rodar direto
./gradlew :desktop-app:run -PenableKmpDesktop=true

# Empacotar .deb
./gradlew :desktop-app:packageDeb -PenableKmpDesktop=true

# Empacotar AppImage / Distribuição portátil
./gradlew :desktop-app:packageAppImage -PenableKmpDesktop=true
./gradlew :desktop-app:createDistributable -PenableKmpDesktop=true
```

## 3. Windows (executar em um PC Windows com JDK 17+ e WiX Toolset para MSI/EXE)
```powershell
# Rodar direto
.\gradlew.bat :desktop-app:run -PenableKmpDesktop=true

# Empacotar instalador .msi
.\gradlew.bat :desktop-app:packageMsi -PenableKmpDesktop=true

# Empacotar executável .exe
.\gradlew.bat :desktop-app:packageExe -PenableKmpDesktop=true
```

> **Nota**: Os pacotes nativos Windows (`.msi`/`.exe`) e Linux (`.deb`/`.AppImage`) devem ser compilados na respectiva plataforma (limitação do Skiko/jpackage).
