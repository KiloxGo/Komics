plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.kiloxgo.komics"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.kiloxgo.komics"
        minSdk = 30
        targetSdk = 36
        versionCode = 6
        versionName = "0.4.2"
    }

    buildTypes {
        release {
            // 暂用本机调试签名，可以直接覆盖安装调试版。
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(project(":miglass-compose"))
    implementation("androidx.compose.animation:animation:1.9.5")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.foundation:foundation:1.9.5")
}
