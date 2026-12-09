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
    }
}

rootProject.name = "StremioMobile"
include(":app")
// third_party/mpv-android-lib is not built: the Fire TV build uses ExoPlayer only.
includeBuild("streamio-core-kotlin/stremio-core-kotlin")
