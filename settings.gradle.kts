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
        // JaCoCo's Android Gradle Plugin agent can be rate-limited on Maven Central.
        // Mirror only this group; all other artifacts keep the configured repositories.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "GoogleMavenCentralJaCoCo"
            content {
                includeGroup("org.jacoco")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "velum"
include(":app")
