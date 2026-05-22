@file:Suppress("UnstableApiUsage")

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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "PhotoMemory"

include(":app")

include(":core:core-db")
include(":core:core-model")
include(":core:core-util")

include(":feature:feature-search")
include(":feature:feature-gallery")
include(":feature:feature-faces")
include(":feature:feature-indexing")

include(":ml:ml-clip")
include(":ml:ml-face")
include(":ml:ml-ocr")
