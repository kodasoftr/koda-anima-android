# Build unificado Windows (x86_64-pc-windows-msvc)
# Compila o runner nativo Win32 (kodanima-windows.exe) + estúdio completo (kodanima-2d.exe)
# e gera pasta portátil pronta para distribuição em dist/Kodanima-Windows-x64/.
#
# Requisitos no Windows:
#   - Rustup + target x86_64-pc-windows-msvc
#   - Visual Studio Build Tools (MSVC + Windows 10/11 SDK)
#   - Opcional: ffmpeg.exe no PATH para exportação MP4/MOV/WebM/GIF

param([switch]$Clean)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

if ($Clean) {
    Write-Host "==> Limpando cache antigo de kodanima-desktop / desktop-ui..." -ForegroundColor Yellow
    cargo clean -p kodanima-desktop -p desktop-ui
}

$IconAsset = Join-Path $Root "assets\icons\ic_kodanima_k.png"
if (-not (Test-Path $IconAsset)) {
    throw "Asset obrigatório ausente: $IconAsset"
}

Write-Host "==> Compilando workspace Rust para x86_64-pc-windows-msvc (release)..." -ForegroundColor Cyan
cargo build --release --target x86_64-pc-windows-msvc -p kodanima-desktop -p kodanima-windows

$OutDir = Join-Path $Root "dist\Kodanima-Windows-x64"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

Copy-Item "target\x86_64-pc-windows-msvc\release\kodanima-2d.exe" -Destination (Join-Path $OutDir "kodanima-2d.exe") -Force
Copy-Item "target\x86_64-pc-windows-msvc\release\kodanima-windows.exe" -Destination (Join-Path $OutDir "kodanima-windows.exe") -Force

# Copia assets compartilhados (temas e shader WGSL)
Copy-Item (Join-Path $Root "assets") -Destination (Join-Path $OutDir "assets") -Recurse -Force

# Copia ffmpeg.exe se estiver instalado no PATH (opcional para exportação de vídeo)
$ffmpeg = Get-Command ffmpeg.exe -ErrorAction SilentlyContinue
if ($ffmpeg) {
    Copy-Item $ffmpeg.Source -Destination (Join-Path $OutDir "ffmpeg.exe") -Force
    Write-Host "  ffmpeg.exe incluído para exportação MP4/MOV/WebM/GIF." -ForegroundColor Green
}

# Copia DLLs extras do target (ex.: runtime opcional se presentes)
Get-ChildItem "target\x86_64-pc-windows-msvc\release\*.dll" -ErrorAction SilentlyContinue | ForEach-Object {
    Copy-Item $_.FullName -Destination $OutDir -Force
}

Write-Host ""
Write-Host "Pacote portátil Windows pronto em: $OutDir" -ForegroundColor Green
Write-Host "  - kodanima-2d.exe      (Estúdio completo Rust DX12/Vulkan/OpenGL)"
Write-Host "  - kodanima-windows.exe (Runner Win32 DPI + Windows Ink/Wintab32)"
Write-Host "Firewall: libere TCP 8765/8767 e UDP 8766 para desenhar junto com Android/Linux."
