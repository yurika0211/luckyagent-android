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
        if (providers.gradleProperty("flutterTaskDetail").orNull == "true") {
            val storage = providers.environmentVariable("FLUTTER_STORAGE_BASE_URL")
                .getOrElse("https://storage.googleapis.com")
            maven("$storage/download.flutter.io") { content { includeGroup("io.flutter") } }
        }
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "luckyagent-android"
include(":app")
