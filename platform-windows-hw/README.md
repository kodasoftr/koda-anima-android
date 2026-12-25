# platform-windows-hw

Módulo de detecção de **CPU / GPU** e **aceleração via hardware** para **Windows (x64 / ARM64)**.

## Recursos
- Identifica CPU (`Win32_Processor` / núcleos lógicos / `AVX2` / `SSE4.2`).
- Identifica adaptadores GPU (`NVIDIA`, `AMD`, `Intel`, `Microsoft Basic/WARP`) com versão de driver e VRAM.
- Seleciona automaticamente o melhor backend de renderização:
  1. `VULKAN` (quando `System32\vulkan-1.dll` está presente)
  2. `DIRECT3D11` (padrão estável no Windows / Skiko `DIRECT3D`)
  3. `OPENGL` (fallback acelerado)
  4. `SOFTWARE_WARP` (fallback seguro em VM / sem GPU dedicada)
- Configura propriedades `skiko.renderApi`, `skiko.vsync.enabled`, `sun.java2d.d3d` antes da abertura da janela Compose Desktop.

## Como compilar no Windows
```powershell
.\gradlew.bat :desktop-app:packageMsi -PenableKmpDesktop=true
.\gradlew.bat :desktop-app:packageExe -PenableKmpDesktop=true
```
