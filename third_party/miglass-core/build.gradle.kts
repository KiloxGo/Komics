plugins {
    id("com.android.library")
    id("maven-publish")
}

android {
    namespace = "dev.miglasskit"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        minSdk = 30
    }
    publishing { singleVariant("release") { withSourcesJar() } }
}
