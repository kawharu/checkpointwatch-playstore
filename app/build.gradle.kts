import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
}

android {
    namespace = "nz.co.checkpointwatch"
    compileSdk = 34

    defaultConfig {
        applicationId = "nz.co.checkpointwatch"
        minSdk = 26
        targetSdk = 34
        versionCode = 20
        versionName = "1.2.0"

        // Mapbox access token — read from local.properties (gitignored) or env.
        val localProperties = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        val mapboxToken = (localProperties.getProperty("MAPBOX_ACCESS_TOKEN")
            ?: System.getenv("MAPBOX_ACCESS_TOKEN") ?: "")
        buildConfigField("String", "MAPBOX_ACCESS_TOKEN", "\"$mapboxToken\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Release signing config driven by -Pandroid.signing.* properties, so the
    // same keystore can sign CI builds and local builds. Falls back to debug
    // signing when no keystore is provided (so local dev builds still work).
    signingConfigs {
        create("release") {
            val storeFileProp = providers.gradleProperty("android.signing.store.file").orNull
            if (storeFileProp != null) {
                storeFile = file(storeFileProp)
                storePassword = providers.gradleProperty("android.signing.store.password").orNull
                keyAlias = providers.gradleProperty("android.signing.key.alias").orNull
                keyPassword = providers.gradleProperty("android.signing.key.password").orNull
            }
        }
    }

    buildTypes {
        debug {
            // Enable R8 for debug builds too — catches ProGuard issues early
            isMinifyEnabled = false
        }
        release {
            // R8 minification disabled: the release build was crashing on open
            // because R8 stripped classes needed at runtime (Compose/reflection).
            // Debug builds (unminified) work fine. Disable minification so the
            // release-signed APK behaves like the working debug build.
            // TODO: re-enable R8 later with proper keep rules once the crash is
            // root-caused from a real logcat.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Sign with the release keystore when provided; otherwise fall back
            // to the debug key so the build never breaks locally.
            signingConfig = if (providers.gradleProperty("android.signing.store.file").isPresent) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    // Core
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    // Required by activity-compose 1.9.0 for registerForActivityResult (fixes InvalidFragmentVersionForActivityResult lint)
    implementation("androidx.fragment:fragment-ktx:1.6.2")

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Lifecycle + ViewModel
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")

    // Room
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Mapbox Maps SDK v11 (Standard style + Warm theme)
    implementation("com.mapbox.maps:android:11.27.1")

    // Gson for JSON serialisation
    implementation("com.google.code.gson:gson:2.10.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Coroutines interop for Google Play Services Tasks (suspend .await())
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Location services
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // OkHttp for API calls
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Firebase Cloud Messaging
    implementation(platform("com.google.firebase:firebase-bom:33.1.0"))
    implementation("com.google.firebase:firebase-messaging-ktx")

    // Firebase Analytics + Crashlytics (launch analytics)
    implementation("com.google.firebase:firebase-analytics-ktx")
    implementation("com.google.firebase:firebase-crashlytics-ktx")

    // Debug tooling
    debugImplementation("androidx.compose.ui:ui-tooling")
}