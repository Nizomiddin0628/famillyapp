import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "uz.famillyapp.parent"
    // Google Play takes new apps only when they target Android 16 (API 36) or newer.
    compileSdk = 36

    defaultConfig {
        // A working id, settled with the app's final name before the first upload to Google Play.
        applicationId = "uz.famillyapp.parent"
        minSdk = 26 // Android 8.0
        targetSdk = 36
        versionCode = 4
        versionName = "0.2.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// No libraries on purpose, like the child app: only what Android itself provides.
