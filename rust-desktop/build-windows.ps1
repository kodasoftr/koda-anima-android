# Compila o Kodanima 2D Studio nativo em Rust para Windows (.exe) com DirectX 12 / Vulkan / OpenGL
# Requisitos: Rust toolchain (rustup + cargo) e Visual Studio Build Tools (MSVC)
$ErrorActionPreference = "Stop"

Write-Host "==> Compilando kodanima-2d.exe (release, DirectX 12 + Vulkan + OpenGL)..." -ForegroundColor Cyan
Set-Location $PSScriptRoot
cargo build --release

$outDir = Join-Path $PSScriptRoot "dist-windows"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Copy-Item "target\release\kodanima-2d.exe" -Destination (Join-Path $outDir "kodanima-2d.exe") -Force

Write-Host ""
Write-Host "Build concluido! Executavel pronto em:" -ForegroundColor Green
Write-Host "  $outDir\kodanima-2d.exe" -ForegroundColor Yellow
Write-Host "Dica de rede: libere TCP 8765/8767 e UDP 8766 no Firewall do Windows para desenhar junto com Android."
