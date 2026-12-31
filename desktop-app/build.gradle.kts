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
version = "4.7.0"

dependencies {
    implementation(project(":shared-kmp"))
    implementation(project(":platform-windows-hw"))
    implementation(project(":platform-linux-hw"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.google.code.gson:gson:2.11.0")
}

compose.desktop {
    application {
        mainClass = "com.kodanima.desktop.MainKt"
        jvmArgs(
            "-Xms128m",
            "-Xmx768m",
            "-XX:+UseG1GC",
            "-XX:MaxMetaspaceSize=256m",
            "-XX:G1PeriodicGCInterval=15000",
            "-XX:SoftRefLRUPolicyMSPerMB=100",
            "-XX:MaxGCPauseMillis=100",
            "-Dsun.java2d.dpiaware=true",
            "-Dskiko.vsync.enabled=true"
        )
        buildTypes.release.proguard {
            isEnabled.set(false)
        }
        nativeDistributions {
            val installerFmt = providers.gradleProperty("desktopInstallerFormat").orNull?.lowercase()
            when (installerFmt) {
                "msi" -> targetFormats(TargetFormat.Msi)
                "exe" -> targetFormats(TargetFormat.Exe)
                "deb" -> targetFormats(TargetFormat.Deb)
                "appimage" -> targetFormats(TargetFormat.AppImage)
                else -> targetFormats(
                    TargetFormat.Exe,
                    TargetFormat.Msi,
                    TargetFormat.Deb,
                    TargetFormat.AppImage
                )
            }
            packageName = "Kodanima2D"
            packageVersion = "4.7.0"
            description = "Kodanima 2D Studio — Interface Kotlin Compose nativa para Windows e Linux"
            vendor = "Kodanima Studio"
            includeAllModules = false
            modules("java.desktop", "java.logging", "java.prefs", "jdk.unsupported")
            windows {
                menuGroup = "Kodanima 2D"
                upgradeUuid = "9B7E3C12-4F55-4A28-9E11-7A2D0C102026"
                shortcut = true
                dirChooser = true
                val ico = project.rootProject.file("assets/icons/ic_kodanima_k.ico")
                if (ico.exists()) iconFile.set(ico)
            }
            linux {
                packageName = "kodanima-2d"
                menuGroup = "Graphics;2DGraphics"
                shortcut = true
                val png = project.rootProject.file("assets/icons/ic_kodanima_k.png")
                if (png.exists()) iconFile.set(png)
            }
        }
    }
}
