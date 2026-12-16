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

rootProject.name = "missing-widget"

include(":app")
include(":core:model")
include(":core:ui")
include(":core:data")
include(":core:sync")
include(":feature:onboarding")
include(":feature:cases")
include(":feature:settings")
include(":widget")
include(":lockscreen")
