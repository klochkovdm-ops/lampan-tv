pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com.android.*")
                includeGroupByRegex("com.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // CI may select the documented Google Cloud mirror when Central is rate limited.
        if (System.getenv("LAMPAN_MAVEN_MIRROR") == "1") {
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // CI may select the documented Google Cloud mirror when Central is rate limited.
        if (System.getenv("LAMPAN_MAVEN_MIRROR") == "1") {
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        }
        mavenCentral()
    }
}

rootProject.name = "Lampan"
include(":app")
