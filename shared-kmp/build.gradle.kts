plugins {
    kotlin("multiplatform") version "2.2.10"
}

kotlin {
    jvmToolchain(17)

    jvm("desktop")

    sourceSets {
        val commonMain by getting
        val desktopMain by getting
    }
}

group = "com.kodanima.shared"
version = "1.0.0"
