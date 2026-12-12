pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // PICO Spatial SDK Maven repository (configured via PICO Developer Center / CLI)
        maven { url = uri("https://maven.picoxr.com/repository/releases") }
    }
}

rootProject.name = "SpatialFlow"
include(":app")
