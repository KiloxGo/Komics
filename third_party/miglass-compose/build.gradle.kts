plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("maven-publish")
}

android {
    namespace = "dev.miglasskit.compose"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig { minSdk = 30 }

    buildFeatures { compose = true }
    publishing { singleVariant("release") { withSourcesJar() } }
}

dependencies {
    api(project(":miglass-core"))
    api("androidx.compose.foundation:foundation-layout:1.9.5")
    api("androidx.compose.ui:ui:1.9.5")
}
