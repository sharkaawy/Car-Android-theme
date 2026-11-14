plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sharkaawy.carlauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sharkaawy.carlauncher"
        minSdk = 23
        targetSdk = 34
        versionCode = 30
        versionName = "1.12.3"
    }

    // One fixed key for every build. A fresh CI runner otherwise invents a new debug key each time, and Android
    // refuses to update an app signed with a different key: you would have to uninstall first and lose all data.
    // This is a personal sideloaded app, so the key lives in the repo instead of in a secret store.
    signingConfigs {
        create("shared") {
            storeFile = file("carlauncher.keystore")
            storePassword = "carlauncher"
            keyAlias = "carlauncher"
            keyPassword = "carlauncher"
        }
    }

    buildTypes {
        release {
            // R8 + resource shrinking: a much smaller, noticeably faster APK than a debug build
            // (Compose is slow without it). Signed with the shared key so it installs by sideloading.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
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
    }
    // The protocol and the transfer log are shared with the phone app (../shared).
    sourceSets.getByName("main").java.srcDir("../shared/src/main/kotlin")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
