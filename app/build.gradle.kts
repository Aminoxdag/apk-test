plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.aminox.randomvideoclips"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aminox.randomvideoclips"
        minSdk = 29
        targetSdk = 35
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = 100 + run
        versionName = "2.$run"
    }

    // Fixed debug keystore so every build is signed with the same key
    // (otherwise each GitHub runner signs differently and updates fail to install).
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
}
