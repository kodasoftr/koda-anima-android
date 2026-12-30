# Build Windows — Kodanima 2D Studio (Kotlin Compose Multiplatform Desktop)
# Compila a interface Kotlin Jetpack Compose / Skia nativa (:desktop-app)
# diretamente em dist\Kodanima-Windows-x64\.
#
# Modos (portatil separado do instalador — gerar portatil NAO depende do WiX):
#   .\scripts\build_windows.ps1                 -> gera APENAS o portatil (sem WiX)
#   .\scripts\build_windows.ps1 -Portable       -> gera APENAS o portatil (sem WiX)
#   .\scripts\build_windows.ps1 -Exe            -> gera APENAS o instalador .exe (requer WiX 3.11+)
#   .\scripts\build_windows.ps1 -Msi            -> gera APENAS o instalador .msi (requer WiX 3.11+)
#   .\scripts\build_windows.ps1 -All            -> gera portatil + instalador .exe (ou .msi com -Msi)
#   .\scripts\build_windows.ps1 -RunOnly        -> executa o app direto sem empacotar
#   .\scripts\build_windows.ps1 -Clean          -> limpa :desktop-app antes de compilar
#
# Requisitos no Windows:
#   - JDK 17+ (configurado em JAVA_HOME)
#   - WiX Toolset 3.11+ (SOMENTE para -Exe, -Msi ou -All)
#   - Opcional: ffmpeg.exe no PATH para exportacao MP4/MOV/WebM (NVENC/AMF/QSV/x264)

param(
    [switch]$Clean,
    [switch]$Portable,
    [switch]$Exe,
    [switch]$Msi,
    [switch]$All,
    [switch]$RunOnly
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

# Se nenhuma flag de saida for informada, gera apenas o portatil (nao depende de WiX).
$BuildPortable = $Portable -or $All -or (-not $Exe -and -not $Msi -and -not $RunOnly)
$BuildInstaller = $Exe -or $Msi -or $All

function Assert-WixInstalled {
    $hasCandle = Get-Command candle.exe -ErrorAction SilentlyContinue
    $hasLight = Get-Command light.exe -ErrorAction SilentlyContinue
    $wixDirs = @(
        "C:\Program Files (x86)\WiX Toolset v3.11\bin",
        "C:\Program Files (x86)\WiX Toolset v3.14\bin",
        "C:\Program Files\WiX Toolset v3.11\bin",
        "C:\Program Files\WiX Toolset v3.14\bin"
    )
    $foundDir = $wixDirs | Where-Object { Test-Path (Join-Path $_ "candle.exe") } | Select-Object -First 1
    if (-not ($hasCandle -and $hasLight) -and -not $foundDir) {
        throw "WiX Toolset (candle.exe / light.exe) nao encontrado. Instale o WiX 3.11+ para gerar instalador .exe/.msi, ou execute .\scripts\build_windows.ps1 -Portable para gerar a versao portatil sem WiX."
    }
}

if ($Clean) {
    Write-Host "==> Limpando build de :desktop-app..." -ForegroundColor Yellow
    .\gradlew.bat -PenableKmpDesktop=true :desktop-app:clean
}

if ($RunOnly) {
    Write-Host "==> Iniciando Kodanima 2D Studio Desktop (Kotlin Compose)..." -ForegroundColor Cyan
    .\gradlew.bat -PenableKmpDesktop=true :desktop-app:run
    exit 0
}

$DistDir = Join-Path $Root "dist\Kodanima-Windows-x64"
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

$ffmpeg = Get-Command ffmpeg.exe -ErrorAction SilentlyContinue

if ($BuildPortable) {
    Write-Host "==> Gerando versao PORTATIL (sem WiX) via :desktop-app:createReleaseDistributable ..." -ForegroundColor Cyan
    .\gradlew.bat -PenableKmpDesktop=true :desktop-app:createReleaseDistributable --no-daemon

    $AppImageSrc = Join-Path $Root "desktop-app\build\compose\binaries\main-release\app\Kodanima2D"
    $AppImageDst = Join-Path $DistDir "Kodanima2D-Portable"
    if (-not (Test-Path $AppImageSrc)) {
        throw "Pasta portatil esperada nao foi gerada em: $AppImageSrc"
    }
    if (Test-Path $AppImageDst) { Remove-Item $AppImageDst -Recurse -Force }
    Copy-Item $AppImageSrc -Destination $AppImageDst -Recurse -Force

    if ($ffmpeg) {
        Copy-Item $ffmpeg.Source -Destination (Join-Path $AppImageDst "ffmpeg.exe") -Force
        Write-Host "  ffmpeg.exe incluido na pasta portatil para exportacao MP4/MOV/WebM." -ForegroundColor Green
    } else {
        Write-Host "  Aviso: ffmpeg.exe nao encontrado no PATH. GIF e PNG funcionam nativamente; instale FFmpeg para MP4/MOV/WebM." -ForegroundColor Yellow
    }

    Write-Host "  Portatil pronto: $AppImageDst\Kodanima2D.exe" -ForegroundColor Green
}

if ($BuildInstaller) {
    Assert-WixInstalled
    $InstallerTask = if ($Msi) { ":desktop-app:packageReleaseMsi" } else { ":desktop-app:packageReleaseExe" }
    $SubDir = if ($Msi) { "msi" } else { "exe" }

    Write-Host "==> Gerando INSTALADOR ($SubDir, requer WiX) via $InstallerTask ..." -ForegroundColor Cyan
    .\gradlew.bat -PenableKmpDesktop=true -PdesktopInstallerFormat=$SubDir $InstallerTask --no-daemon

    $OutDir = Join-Path $Root "desktop-app\build\compose\binaries\main-release\$SubDir"
    if (Test-Path $OutDir) {
        Copy-Item (Join-Path $OutDir "*") -Destination $DistDir -Recurse -Force
        Write-Host "  Instalador ($SubDir) copiado para: $DistDir" -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "Build Windows concluido! Saida em: $DistDir" -ForegroundColor Green
if ($BuildPortable) {
    Write-Host "  - Portatil (sem WiX): $DistDir\Kodanima2D-Portable\Kodanima2D.exe"
}
if ($BuildInstaller) {
    Write-Host "  - Instalador:         $DistDir (.$SubDir)"
}
Write-Host "Firewall: libere TCP 8765 e UDP 8766 para desenhar junto com Android/Linux."
