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
        versionCode = 130
        versionName = "1.88.0"
    }

    // One fixed key for every build: a fresh CI runner would otherwise invent a new one each time, and Android refuses to update an app
    // signed with a different key (you would have to uninstall first and lose all data).
    // The release key. A private key kept in the build server's secrets (CL_KEYSTORE_FILE and friends, see docs/DISTRIBUTION.md) is used
    // when it is there; otherwise the key kept in the repository, so a build without the secrets still works.
    signingConfigs {
        create("shared") {
            val secretStore = System.getenv("CL_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            storeFile = if (secretStore != null) file(secretStore) else file("carlauncher.keystore")
            storePassword = if (secretStore != null) System.getenv("CL_KEYSTORE_PASSWORD") else "carlauncher"
            keyAlias = if (secretStore != null) System.getenv("CL_KEY_ALIAS") else "carlauncher"
            keyPassword = if (secretStore != null) System.getenv("CL_KEY_PASSWORD") else "carlauncher"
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
    // The OBD adapter code (ELM327 over Bluetooth), also used by the owner's phone to test other cars (../obdcore).
    sourceSets.getByName("main").java.srcDir("../obdcore/src/main/kotlin")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // The pairing QR code shown on the "Phone and data" page (pure Java, no Google services).
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}

// Screenshots (gradle -Pshots recordPaparazzi...): the screens in src/shots are drawn on the JVM, no device needed.
if (providers.gradleProperty("shots").isPresent) {
    apply(plugin = "app.cash.paparazzi")
    android.sourceSets.getByName("test").java.srcDir("src/shots/kotlin")
    dependencies { add("testImplementation", "junit:junit:4.13.2") }
}
