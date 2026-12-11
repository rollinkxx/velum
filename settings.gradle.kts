pluginManagement {
    repositories {
        google()
        // The shared CI pipeline resolves buildscript plugins here; Maven Central
        // also rate-limits (HTTP 429). Use the same official mirror as dependencies.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "GoogleMavenCentralMirror"
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central rate-limits CI (HTTP 429), including mockk and JaCoCo. Route
        // Maven Central artifacts through Google's official mirror; mavenCentral()
        // remains as fallback.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "GoogleMavenCentralMirror"
        }
        mavenCentral()
    }
}

rootProject.name = "velum"
include(":app")
