pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central. The original answers GitHub runners with "too many requests".
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        // Google's mirror of Maven Central. The original answers GitHub runners with "too many requests".
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "ogar"
include(":app")
