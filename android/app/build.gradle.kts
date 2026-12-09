plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.yunswing.lanmedia"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yunswing.lanmedia"
        minSdk = 24
        targetSdk = 35
        versionCode = 15
        versionName = "1.0.14"
        buildConfigField("String", "DEFAULT_HOST", "\"192.168.31.29\"")
        buildConfigField("int", "DEFAULT_PORT", "8091")
        buildConfigField("int", "CONTROL_PORT", "8787")
        buildConfigField(
            "String",
            "UPDATE_META_URL",
            "\"https://swingbook.cn/ios-beta/lan-media-tv-meta.json\"",
        )
        buildConfigField(
            "String",
            "UPDATE_APK_URL",
            "\"https://swingbook.cn/ios-beta/lan-media-tv.apk\"",
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.5.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}