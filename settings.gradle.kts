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
    }
}

rootProject.name = "LuckyFuse"
include(":app")
include(":libs:dexkit")
project(":libs:dexkit").projectDir = file("libs/dexkit")
include(":libs:shadowhook")
project(":libs:shadowhook").projectDir = file("libs/shadowhook")