plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
    // Screenshots of single screens drawn on the JVM (only with -Pshots, see .github/workflows/screens.yml)
    id("app.cash.paparazzi") version "1.3.4" apply false
}
