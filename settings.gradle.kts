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

rootProject.name = "komnibus"

include(":app")

include(":core:model")
include(":core:database")
include(":core:datastore")
include(":core:network")
include(":core:ui")

include(":source:api")
include(":source:local")
include(":source:selfhosted")
include(":source:mihon-compat")
include(":source:quickjs")

include(":engine:reader")
include(":engine:downloader")
include(":engine:resolver")
include(":engine:metadata")
include(":engine:smartpanel")
include(":engine:sync")
include(":engine:notes")

include(":feature:home")
include(":feature:library")
include(":feature:pulllist")
include(":feature:guides")
include(":feature:extensions")
include(":feature:workdetail")
include(":feature:reader")
