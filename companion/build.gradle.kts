plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sharkaawy.carlauncher.phone"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sharkaawy.carlauncher.phone"
        minSdk = 23
        targetSdk = 34
        versionCode = 4
        versionName = "1.15.0"
    }

    // The same fixed key as the launcher app (see app/build.gradle.kts), so updates install over older builds.
    signingConfigs {
        create("shared") {
            storeFile = file("../app/carlauncher.keystore")
            storePassword = "carlauncher"
            keyAlias = "carlauncher"
            keyPassword = "carlauncher"
        }
    }

    buildTypes {
        release {
            // Small app: no shrinking, so there is nothing to go wrong with it.
            isMinifyEnabled = false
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
    // The protocol, the client and the transfer log are shared with the launcher app (../shared).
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
