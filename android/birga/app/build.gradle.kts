import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    // One app for the whole family: on first start the user says whose phone it is (a parent's
    // or a child's), and the app works as the parent app or as the child's helper.
    namespace = "uz.famillyapp"
    // Google Play takes new apps only when they target Android 16 (API 36) or newer.
    compileSdk = 36

    defaultConfig {
        // A working id. It cannot be changed after the first upload to Google Play, so it is
        // settled together with the app's final name before that.
        applicationId = "uz.famillyapp.app"
        minSdk = 26 // Android 8.0
        targetSdk = 36
        // One more with every version that goes out: Android and Google Play tell builds apart by it.
        versionCode = 5
        // The same text as APP_VERSION in Version.kt, which the screens show and the server gets.
        versionName = "0.7.1"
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

// No libraries on purpose: the app uses only what Android itself provides.
