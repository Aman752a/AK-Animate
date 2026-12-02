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

rootProject.name = "AK Animate Studio"

include(
  ":app",
  ":core:common",
  ":core:model",
  ":core:database",
  ":core:storage",
  ":core:input",
  ":core:rendering",
  ":core:undo",
  ":feature:home",
  ":feature:workspace",
  ":feature:drawing",
  ":feature:timeline",
  ":feature:layers",
  ":feature:properties",
  ":feature:library",
  ":feature:motion",
  ":feature:symbols",
  ":feature:rigging",
  ":feature:audio",
  ":feature:camera",
  ":feature:scenes",
  ":feature:export",
  ":feature:settings",
)
