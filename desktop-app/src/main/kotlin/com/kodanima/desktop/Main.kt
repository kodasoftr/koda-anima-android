package com.kodanima.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.kodanima.hw.linux.LinuxAccelerationConfigurator
import com.kodanima.hw.linux.LinuxHardwareDetector
import com.kodanima.hw.windows.WindowsAccelerationConfigurator
import com.kodanima.hw.windows.WindowsHardwareDetector
import com.kodanima.shared.HardwareAccelerationProfile
import com.kodanima.shared.detectPlatformName
import java.io.File

private fun bootstrapHardwareAcceleration(): HardwareAccelerationProfile {
    return when (detectPlatformName()) {
        "windows" -> {
            val report = WindowsAccelerationConfigurator.applySystemProperties(WindowsHardwareDetector.detect())
            WindowsHardwareDetector.toSharedProfile(report)
        }
        "linux" -> {
            val report = LinuxAccelerationConfigurator.applySystemProperties(LinuxHardwareDetector.detect())
            LinuxHardwareDetector.toSharedProfile(report)
        }
        else -> {
            val report = LinuxHardwareDetector.detect()
            LinuxHardwareDetector.toSharedProfile(report)
        }
    }
}

private fun findNativeRustBinary(): File? {
    val isWin = detectPlatformName() == "windows"
    val exeName = if (isWin) "kodanima-2d.exe" else "kodanima-2d"
    val candidates = listOf(
        File("rust-desktop/target/release/$exeName"),
        File("../rust-desktop/target/release/$exeName"),
        File("rust-desktop/dist-windows/$exeName"),
        File("/usr/bin/$exeName"),
        File(exeName)
    )
    return candidates.firstOrNull { it.exists() && it.canExecute() }
}

fun main() {
    val hwProfile = bootstrapHardwareAcceleration()
    val nativeBin = findNativeRustBinary()

    // Se o binário nativo Rust (DirectX/Vulkan/Mesa) já foi compilado, inicia diretamente!
    if (nativeBin != null) {
        ProcessBuilder(nativeBin.absolutePath)
            .inheritIO()
            .start()
        return
    }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Kodanima 2D Studio — Launcher (${hwProfile.platform} • ${hwProfile.backend.name})"
        ) {
            DesktopLauncherApp(hwProfile)
        }
    }
}

@Composable
private fun DesktopLauncherApp(hw: HardwareAccelerationProfile) {
    var status by remember { mutableStateOf("Compile rust-desktop para abrir a interface nativa 100% em Rust.") }
    val isWin = hw.platform == "windows"

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize().background(Color(0xFF14151A))) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Kodanima 2D Studio — Desktop Launcher", style = MaterialTheme.typography.headlineSmall)
                Text("A interface desktop oficial agora foi transcrita 100% para Rust nativo (eframe/egui + wgpu) em rust-desktop/.")
                Text("Plataforma: ${hw.platform} • CPU: ${hw.cpuName} (${hw.cpuCores} threads)")
                Text("GPU: ${hw.gpuName} [${hw.gpuVendor}] • Backend: ${hw.backend.name}")
                Text("Direct3D: ${hw.direct3DAvailable} • Vulkan: ${hw.vulkanAvailable} • OpenGL: ${hw.openGlAvailable}")
                hw.mesaDriver?.let { Text("Mesa driver: $it") }
                Text("Cooperação Android compatível: TCP 8765 (canvas) • UDP 8766 (beacon) • TCP 8767 (controle) • mDNS _kodanima._tcp.local.")
                Text(
                    if (isWin) "Build Windows (.exe DirectX/Vulkan): powershell -ExecutionPolicy Bypass -File rust-desktop\\build-windows.ps1"
                    else "Build Linux Debian (.deb Mesa/Vulkan): bash rust-desktop/build-linux-deb.sh",
                    color = Color(0xFF4FA3FF)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        val bin = findNativeRustBinary()
                        if (bin != null) {
                            ProcessBuilder(bin.absolutePath).inheritIO().start()
                            status = "Iniciado: ${bin.absolutePath}"
                        } else {
                            status = "Binário nativo ainda não encontrado. Execute o script de build acima."
                        }
                    }) {
                        Text("Abrir Interface Nativa Rust")
                    }
                }
                Text(status, color = Color(0xFFB5BAC6))
            }
        }
    }
}
