plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "ir.codeland.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.codeland.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0-filament"
        resValue("string", "google_web_client_id", "1065537208748-eddbjmsv0i15l01lp5k6kr2vro3bucd7.apps.googleusercontent.com")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    androidResources {
        noCompress += listOf("glb", "gltf", "ktx", "filamat")
    }
}

dependencies {
    // Google Sign-In using Android Credential Manager
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Backend integration: Retrofit + first-party Kotlin Serialization converter.
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Feature 1: Google Filament / SceneView 3D Engine (supports .glb/.gltf PBR models + procedural 3D nodes)
    implementation("io.github.sceneview:sceneview:2.2.1")

    // Feature 2: Jetpack DataStore Preferences for permanent XP, levels & settings persistence
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Feature 3: Google Play Billing Library (v7) for real in-app purchases
    implementation("com.android.billingclient:billing-ktx:7.1.1")
}
