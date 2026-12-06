import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val stableKeystore = layout.buildDirectory.file("signing/kingremote.keystore").get().asFile
val encodedKeystore = rootProject.file("signing/kingremote-debug.keystore.b64")
if (!stableKeystore.exists()) {
    stableKeystore.parentFile.mkdirs()
    stableKeystore.writeBytes(Base64.getDecoder().decode(encodedKeystore.readText().trim()))
}
android {
    namespace = "com.kingremote.tv"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.kingremote.tv"
        minSdk = 23
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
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
        getByName("debug") { signingConfig = signingConfigs.getByName("stable") }
        getByName("release") { signingConfig = signingConfigs.getByName("stable"); isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { disable += "ExpiredTargetSdkVersion" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
}
