# platform-linux-hw

Módulo de detecção de **CPU / GPU** e **aceleração via hardware** com **Mesa / OpenGL / Vulkan** para **Linux (x86_64 / ARM64)**.

## Recursos
- Detecta CPU via `/proc/cpuinfo` (fabricante, modelo, núcleos e flags `avx2`, `sse4_2`, `neon`).
- Detecta GPUs via `/sys/class/drm` (`card*`, `renderD*`) e `lspci -nn` (**AMD**, **Intel**, **NVIDIA**).
- Detecta driver e versão **Mesa / OpenGL** (`glxinfo -B`: `radeonsi`, `iris`, `zink`, `llvmpipe`).
- Detecta ICDs **Vulkan** (`/usr/share/vulkan/icd.d/*.json` e `vulkaninfo --summary`).
- Escolhe automaticamente o melhor backend:
  1. `VULKAN` (preferencial quando há ICD de GPU física)
  2. `OPENGL_MESA` (Mesa DRI ou driver proprietário NVIDIA PRIME)
  3. `SOFTWARE_LLVMPIPE` (fallback seguro em VM / headless)
- Gera variáveis de ambiente recomendadas (`VK_ICD_FILENAMES`, `MESA_LOADER_DRIVER_OVERRIDE`, `__NV_PRIME_RENDER_OFFLOAD`, `LIBGL_ALWAYS_SOFTWARE`) e propriedades Skiko.

## Dependências recomendadas no Linux
- **Ubuntu/Debian**: `sudo apt install mesa-utils vulkan-tools libvulkan1 mesa-vulkan-drivers`
- **Arch Linux**: `sudo pacman -S mesa-utils vulkan-tools vulkan-radeon vulkan-intel`

## Como compilar no Linux
```bash
./gradlew :desktop-app:packageDeb -PenableKmpDesktop=true
./gradlew :desktop-app:packageAppImage -PenableKmpDesktop=true
./gradlew :desktop-app:createDistributable -PenableKmpDesktop=true
```
