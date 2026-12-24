pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Daura"

include(":app", ":widgets", ":benchmark")
include(":core:design", ":core:data", ":core:audio", ":core:content", ":core:media")
include(":recite-engine", ":recite-model")
include(":feature:today", ":feature:quran", ":feature:qaida", ":feature:practice")
include(":feature:prayer", ":feature:arabic", ":feature:ask", ":feature:family", ":feature:settings")
