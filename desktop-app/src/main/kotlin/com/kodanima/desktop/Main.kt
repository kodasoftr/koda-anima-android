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
import com.kodanima.shared.SharedStudioMode
import com.kodanima.shared.detectPlatformName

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

fun main() {
    val hwProfile = bootstrapHardwareAcceleration()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Kodanima 2D Studio — ${hwProfile.backend.name} (${hwProfile.platform})"
        ) {
            DesktopShellApp(hwProfile)
        }
    }
}

@Composable
private fun DesktopShellApp(hw: HardwareAccelerationProfile) {
    var activeMode by remember { mutableStateOf(SharedStudioMode.CLIP_MODE) }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize().background(Color(0xFF3A3A3A))) {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Kodanima 2D Studio (KMP Desktop)", style = MaterialTheme.typography.headlineSmall)
                Text("Modo ativo: ${activeMode.displayName}")
                Text("Plataforma: ${hw.platform} • CPU: ${hw.cpuName} (${hw.cpuCores} threads)")
                Text("GPU: ${hw.gpuName} [${hw.gpuVendor}] • Backend: ${hw.backend.name}")
                Text("Vulkan: ${hw.vulkanAvailable} • OpenGL: ${hw.openGlAvailable} • Direct3D: ${hw.direct3DAvailable}")
                hw.mesaDriver?.let { Text("Mesa driver: $it") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SharedStudioMode.entries.forEach { mode ->
                        Button(onClick = { activeMode = mode }) {
                            Text(mode.displayName)
                        }
                    }
                }
            }
        }
    }
}
