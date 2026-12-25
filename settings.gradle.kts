pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "Kodanima 2D"

include(":app")

// Opt-in Kotlin Multiplatform + Desktop (Windows/Linux) modules.
// Build Android normally without flags; pass -PenableKmpDesktop=true on Windows/Linux PC.
val enableKmpDesktop = providers.gradleProperty("enableKmpDesktop")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()
if (enableKmpDesktop) {
    include(":shared-kmp")
    include(":platform-windows-hw")
    include(":platform-linux-hw")
    include(":desktop-app")
}
