plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.sideby.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sideby.mobile"
        minSdk = 26
        targetSdk = 34
        versionCode = 30
        versionName = "1.29"
    }

    // Kunci tanda tangan disimpan di folder sendiri (bukan ~/.android) supaya ikut dicadangkan dan tidak hilang lagi.
    // Tanpa kunci yang sama, APK baru tidak bisa memperbarui aplikasi yang sudah terpasang.
    val sidebyKeystore = file("${System.getProperty("user.home")}/Documents/Sideby-signing/debug.keystore")
    if (sidebyKeystore.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = sidebyKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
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
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    // Compose Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Google Play Services Wearable (Sync HP <-> Jam)
    implementation(libs.play.services.wearable)
    implementation(libs.play.services.location)

    // Glance Home Screen Widget
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // Coroutines & Serialization
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
}
