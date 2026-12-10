plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.crisp.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.crisp.app"
        minSdk = 28; targetSdk = 34
        versionCode = 17; versionName = "5.2"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    signingConfigs {
        create("crisp") {
            storeFile = file("../crisp.jks"); storePassword = System.getenv("KS_PASS")?.takeIf { it.isNotEmpty() } ?: "crisp123456"
            keyAlias = "crisp"; keyPassword = System.getenv("KS_PASS")?.takeIf { it.isNotEmpty() } ?: "crisp123456"
        }
    }
    buildTypes { release { isMinifyEnabled = false; signingConfig = if (file("../crisp.jks").exists()) signingConfigs.getByName("crisp") else signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    lint { checkReleaseBuilds = false }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}
dependencies {
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    val cx = "1.3.4"
    implementation("androidx.camera:camera-core:$cx")
    implementation("androidx.camera:camera-camera2:$cx")
    implementation("androidx.camera:camera-lifecycle:$cx")
    implementation("androidx.camera:camera-view:$cx")
    implementation("androidx.camera:camera-extensions:$cx")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}

