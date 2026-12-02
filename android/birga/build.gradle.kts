// Android Gradle plugin 8.10 is the first that supports API level 36, which Google Play asks of
// new apps. It needs Gradle 8.11.1 or newer; the wrapper here brings 8.14.3.
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
}
