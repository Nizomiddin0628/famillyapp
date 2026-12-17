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
        versionCode = 14
        // The same text as APP_VERSION in Version.kt, which the screens show and the server gets.
        versionName = "0.12.1"
        for ((name, value) in firebase) resValue("string", name, value)
    }

    buildFeatures {
        resValues = true
    }

    // Size. Nearly all of it is the camera model's machine code (ML Kit), made for four kinds of
    // processor; a phone needs one. So the APKs built here are one per processor: arm64-v8a for
    // every phone of the last years, armeabi-v7a for old 32-bit ones. x86 and x86_64 are for
    // emulators only. Google Play gets an App Bundle (bundleRelease) and itself sends each phone
    // only its own part, so this block does not touch what Play gets.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    // The test APKs must all be signed with one key: Android installs a new build over the old one
    // only when the key is the same. A build machine without a key of its own (GitHub's runner)
    // makes a new one at every run, and then each APK ends with "App not installed as package
    // conflicts with an existing package". So: app/debug.keystore when it is there (the workflow
    // writes it from the repository secret DEBUG_KEYSTORE_B64; *.keystore stays out of git), else
    // the machine's own ~/.android/debug.keystore as before. The password and the alias are the
    // ones every Android debug key has; this key signs test builds only, never a release.
    signingConfigs {
        getByName("debug") {
            val shared = file("debug.keystore")
            if (shared.exists()) {
                storeFile = shared
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            // R8: unused code of the libraries and unused resources are left out, names shortened.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Pictures of the screens on the build machine (ScreensTest, Robolectric): resources included.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The test APKs (debug) are passed around by hand (Telegram): their machine code is packed
// compressed, which makes the file much smaller; Android unpacks it once on install. Release builds
// keep Google's choice for Play (stored uncompressed, smaller on the phone).
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Four libraries, each used in one file only (decided 2026-12-03, 2026-12-04, 2026-12-05 and, for
// the location, 2026-12-05 again; the map moved from Google to MapLibre the same day, 0.12.1);
// everything else is what Android itself provides.
dependencies {
    // Push: Firebase Cloud Messaging, only in lib/Push.kt. BoM 34.3.0 (messaging 25.0.1, September
    // 2025): built for a Kotlin this project's 2.1 compiler can read. Newer BoMs come with a newer Kotlin.
    implementation(platform("com.google.firebase:firebase-bom:34.3.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Counting exercises with the camera: ML Kit pose detection, only in lib/PoseKit.kt. The models are
    // inside the app and run on the phone; no picture leaves it. The accurate model finds arms and
    // legs much more surely (it makes the app a few MB bigger); a phone too slow for it gets the fast one.
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
    implementation("com.google.mlkit:pose-detection-accurate:18.0.0-beta5")
    // The map (0.12.1): MapLibre, only in lib/Maps.kt, showing OpenFreeMap's free map of
    // OpenStreetMap: no key, no account, no limit. It took the place of Google's Maps SDK, which
    // showed nothing without a key tied to a billing account. The OpenGL ES build (the plain
    // "android-sdk" draws with Vulkan, which some older phones do badly). 13.0.2 (2025): the last
    // one built with Kotlin 2.0, which this project's 2.1 compiler reads; 13.1 and newer use 2.3.
    implementation("org.maplibre.gl:android-sdk-opengl:13.0.2")
    // Where the phone is during a walk or a run, and Android's own "turn on location" window:
    // Google's location library, only in lib/Gps.kt (0.11). With GPS alone the first fix between
    // buildings took minutes and a phone with location off was only told to go to the settings.
    // 21.3.0 (May 2024): built with Kotlin 2.0, which this project's 2.1 compiler reads.
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Reading the teacher's group QR code inside the app (lib/Scan.kt): Google's code scanner. Play
    // services shows the camera and gives back only the text, so there is no camera permission to ask
    // for and the model is not inside the app.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // Only for ScreensTest on the build machine, never inside the app: Robolectric draws the
    // screens without a phone so a change to the look can be seen in the CI run's pictures.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
