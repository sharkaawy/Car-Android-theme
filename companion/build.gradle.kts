plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Push for the chat (Firebase Cloud Messaging): on when companion/google-services.json is there (from the Firebase console, with both
// apps: com.sharkaawy.carlauncher.phone and com.sharkaawy.carlauncher.link). Without it the app builds the same and the chat only checks by itself.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.sharkaawy.carlauncher.phone"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sharkaawy.carlauncher.phone"
        minSdk = 23
        targetSdk = 34
        versionCode = 100
        versionName = "1.88.0"
    }

    // The same fixed key as the launcher app (see app/build.gradle.kts), so updates install over older builds.
    // The release key. A private key kept in the build server's secrets (CL_KEYSTORE_FILE and friends, see docs/DISTRIBUTION.md) is used
    // when it is there; otherwise the key kept in the repository, so a build without the secrets still works.
    signingConfigs {
        create("shared") {
            val secretStore = System.getenv("CL_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
            storeFile = if (secretStore != null) file(secretStore) else file("../app/carlauncher.keystore")
            storePassword = if (secretStore != null) System.getenv("CL_KEYSTORE_PASSWORD") else "carlauncher"
            keyAlias = if (secretStore != null) System.getenv("CL_KEY_ALIAS") else "carlauncher"
            keyPassword = if (secretStore != null) System.getenv("CL_KEY_PASSWORD") else "carlauncher"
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
        buildConfig = true
    }

    // Two editions of the phone app. "owner" is the original one (its applicationId is unchanged, so it updates over what is installed) and has the
    // licence tools: the owner key and the licence files for screens. "link" is for the people the theme is sold to: everything else (pairing,
    // files, player, trips, destinations, find my car) and none of the licensing, so no key ever reaches their phones.
    flavorDimensions += "edition"
    productFlavors {
        create("owner") {
            dimension = "edition"
            buildConfigField("boolean", "OWNER_TOOLS", "true")
        }
        create("link") {
            dimension = "edition"
            applicationId = "com.sharkaawy.carlauncher.link"
            buildConfigField("boolean", "OWNER_TOOLS", "false")
        }
    }
    // The protocol, the client and the transfer log are shared with the launcher app (../shared).
    sourceSets.getByName("main").java.srcDir("../shared/src/main/kotlin")
    // The OBD adapter code shared with the screen: the owner's car test talks to an adapter directly (../obdcore).
    sourceSets.getByName("main").java.srcDir("../obdcore/src/main/kotlin")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // Scanning the unit's pairing QR code: Google's ready-made scanner screen, which needs no camera permission.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(platform("com.google.firebase:firebase-bom:33.4.0"))
    implementation("com.google.firebase:firebase-messaging")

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
