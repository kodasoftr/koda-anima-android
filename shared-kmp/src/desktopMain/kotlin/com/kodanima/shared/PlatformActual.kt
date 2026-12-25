package com.kodanima.shared

actual fun detectPlatformName(): String {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        os.contains("win") -> "windows"
        os.contains("linux") -> "linux"
        os.contains("mac") -> "macos"
        else -> "jvm"
    }
}
