plugins {
    kotlin("jvm") version "2.2.10"
}

kotlin {
    jvmToolchain(17)
}

group = "com.kodanima.platform"
version = "1.0.0"

dependencies {
    implementation(project(":shared-kmp"))
}
