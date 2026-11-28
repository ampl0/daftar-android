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

rootProject.name = "Daftar"

include(
    ":core-model",
    ":parser",
    ":rules-engine",
    ":forecast",
    ":data",
    ":sms-ingest",
    ":ai",
    ":notifications",
    ":ui",
)
