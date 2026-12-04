import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val appId = "uz.famillyapp.app"

// Push (Firebase Cloud Messaging) needs the app's Firebase settings: app/google-services.json from
// the Firebase console (Project settings, Your apps, the Android app uz.famillyapp.app). The file
// stays out of git and out of the zip, because the repository is public; copy it to each laptop
// that builds. Without it the app builds and works, only without push. These are the Android
// resources the google-services plugin would make (Google documents both ways); the plugin is not used.
val firebase: Map<String, String> = file("google-services.json").takeIf { it.exists() }?.let { json ->
    @Suppress("UNCHECKED_CAST")
    val root = JsonSlurper().parse(json) as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    val project = root["project_info"] as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    val clients = root["client"] as List<Map<String, Any?>>
    @Suppress("UNCHECKED_CAST")
    val client = clients.firstOrNull {
        val info = it["client_info"] as Map<String, Any?>
        (info["android_client_info"] as Map<String, Any?>)["package_name"] == appId
    } ?: throw GradleException("google-services.json has no Android app $appId: add it in the Firebase console and download the file again.")
    @Suppress("UNCHECKED_CAST")
    val info = client["client_info"] as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    val keys = client["api_key"] as List<Map<String, Any?>>
    mapOf(
        "google_app_id" to info["mobilesdk_app_id"].toString(),
        "google_api_key" to keys.first()["current_key"].toString(),
        "gcm_defaultSenderId" to project["project_number"].toString(),
        "project_id" to project["project_id"].toString(),
        "google_storage_bucket" to (project["storage_bucket"] ?: "").toString(),
    )
} ?: emptyMap()

android {
    // One app for the whole family: on first start the user says whose phone it is (a parent's
    // or a child's), and the app works as the parent app or as the child's helper.
    namespace = "uz.famillyapp"
    // Google Play takes new apps only when they target Android 16 (API 36) or newer.
    compileSdk = 36

    defaultConfig {
        // A working id. It cannot be changed after the first upload to Google Play, so it is
        // settled together with the app's final name before that.
        applicationId = appId
        minSdk = 26 // Android 8.0
        targetSdk = 36
        // One more with every version that goes out: Android and Google Play tell builds apart by it.
        versionCode = 8
        // The same text as APP_VERSION in Version.kt, which the screens show and the server gets.
        versionName = "0.9.1"
        for ((name, value) in firebase) resValue("string", name, value)
    }

    buildFeatures {
        resValues = true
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

// Two libraries, each used in one file only (decided 2026-12-03 and 2026-12-04); everything else is
// what Android itself provides.
dependencies {
    // Push: Firebase Cloud Messaging, only in lib/Push.kt. BoM 34.3.0 (messaging 25.0.1, September
    // 2025): built for a Kotlin this project's 2.1 compiler can read. Newer BoMs come with a newer Kotlin.
    implementation(platform("com.google.firebase:firebase-bom:34.3.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Counting exercises with the camera: ML Kit pose detection, only in lib/PoseKit.kt. The model is
    // inside the app (about 10 MB) and runs on the phone; no picture leaves it.
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
}
