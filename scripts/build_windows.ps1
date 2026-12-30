# Build Windows — Kodanima 2D Studio (Kotlin Compose Multiplatform Desktop)
# Compila a interface Kotlin Jetpack Compose / Skia nativa (:desktop-app)
# com exportacao de video (FFmpeg + GIF/PNG nativos JVM) e gera instalador .exe/.msi.
#
# Requisitos no Windows:
#   - JDK 17+ (configurado em JAVA_HOME)
#   - WiX Toolset 3.11+ (necessario apenas para empacotar .exe / .msi)
#   - Opcional: ffmpeg.exe no PATH para exportacao MP4/MOV/WebM (NVENC/AMF/QSV/x264)

param(
    [switch]$Clean,
    [switch]$Msi,
    [switch]$RunOnly
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

if ($Clean) {
    Write-Host "==> Limpando build de :desktop-app..." -ForegroundColor Yellow
    .\gradlew.bat -PenableKmpDesktop=true :desktop-app:clean
}

if ($RunOnly) {
    Write-Host "==> Iniciando Kodanima 2D Studio Desktop (Kotlin Compose)..." -ForegroundColor Cyan
    .\gradlew.bat -PenableKmpDesktop=true :desktop-app:run
    exit 0
}

$Task = if ($Msi) { ":desktop-app:packageReleaseMsi" } else { ":desktop-app:packageReleaseExe" }
$SubDir = if ($Msi) { "msi" } else { "exe" }

Write-Host "==> Compilando e empacotando $Task ..." -ForegroundColor Cyan
.\gradlew.bat -PenableKmpDesktop=true $Task --no-daemon

$OutDir = Join-Path $Root "desktop-app\build\compose\binaries\main-release\$SubDir"
$DistDir = Join-Path $Root "dist\Kodanima-Windows-x64"
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

if (Test-Path $OutDir) {
    Copy-Item (Join-Path $OutDir "*") -Destination $DistDir -Recurse -Force
}

# Gera tambem versao portatil app-image se existir
.\gradlew.bat -PenableKmpDesktop=true :desktop-app:createReleaseDistributable --no-daemon
$AppImageSrc = Join-Path $Root "desktop-app\build\compose\binaries\main-release\app\Kodanima2D"
$AppImageDst = Join-Path $DistDir "Kodanima2D-Portable"
if (Test-Path $AppImageSrc) {
    if (Test-Path $AppImageDst) { Remove-Item $AppImageDst -Recurse -Force }
    Copy-Item $AppImageSrc -Destination $AppImageDst -Recurse -Force
}

# Verifica/copia ffmpeg.exe se estiver instalado no PATH (opcional para MP4/MOV/WebM)
$ffmpeg = Get-Command ffmpeg.exe -ErrorAction SilentlyContinue
if ($ffmpeg) {
    if (Test-Path $AppImageDst) {
        Copy-Item $ffmpeg.Source -Destination (Join-Path $AppImageDst "ffmpeg.exe") -Force
    }
    Write-Host "  ffmpeg.exe incluido para exportacao MP4/MOV/WebM (GPU/CPU)." -ForegroundColor Green
} else {
    Write-Host "  Aviso: ffmpeg.exe nao encontrado no PATH. GIF e PNG funcionam nativamente; instale FFmpeg para MP4/MOV/WebM." -ForegroundColor Yellow
}

Write-Host ""
Write-Host "Build Windows concluido! Saida em: $DistDir" -ForegroundColor Green
Write-Host "  - Instalador: .$SubDir"
Write-Host "  - Portatil:   Kodanima2D-Portable\Kodanima2D.exe"
Write-Host "Firewall: libere TCP 8765 e UDP 8766 para desenhar junto com Android/Linux."
