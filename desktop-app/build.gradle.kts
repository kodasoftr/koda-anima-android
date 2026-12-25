import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.10"
    id("org.jetbrains.compose") version "1.8.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

kotlin {
    jvmToolchain(17)
}

group = "com.kodanima.desktop"
version = "1.0.0"

dependencies {
    implementation(project(":shared-kmp"))
    implementation(project(":platform-windows-hw"))
    implementation(project(":platform-linux-hw"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
}

compose.desktop {
    application {
        mainClass = "com.kodanima.desktop.MainKt"
        nativeDistributions {
            targetFormats(
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb,
                TargetFormat.AppImage
            )
            packageName = "Kodanima2D"
            packageVersion = "1.0.0"
            description = "Kodanima 2D Studio — Android, Windows e Linux (KMP)"
            windows {
                menuGroup = "Kodanima 2D"
                upgradeUuid = "9B7E3C12-4F55-4A28-9E11-7A2D0C102026"
            }
            linux {
                packageName = "kodanima-2d"
                menuGroup = "Graphics;2DGraphics"
            }
        }
    }
}
