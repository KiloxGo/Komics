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

rootProject.name = "Komics"
include(":app", ":miglass-core", ":miglass-compose")
project(":miglass-core").projectDir = file("third_party/miglass-core")
project(":miglass-compose").projectDir = file("third_party/miglass-compose")
