import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val stableKeystore = layout.buildDirectory.file("signing/kingremote.keystore").get().asFile
val encodedKeystore = rootProject.file("signing/kingremote-debug.keystore.b64")
if (!stableKeystore.exists()) {
    stableKeystore.parentFile.mkdirs()
    stableKeystore.writeBytes(Base64.getDecoder().decode(encodedKeystore.readText().trim()))
}

android {
    namespace = "com.kingremote.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kingremote.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.3"
    }

    signingConfigs {
        create("stable") {
            storeFile = stableKeystore
            storePassword = "kingremote-debug"
            keyAlias = "kingremote"
            keyPassword = "kingremote-debug"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("stable")
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("stable")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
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
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
