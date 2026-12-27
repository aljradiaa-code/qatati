plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.qatati.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.qatati.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"

        ndk {
            // OCR native library is bundled for 32/64-bit ARM phones only.
            abiFilters.add("arm64-v8a")
            abiFilters.add("armeabi-v7a")
        }
    }

    androidResources {
        // Traineddata is copied from assets at first OCR run; keep it uncompressed.
        noCompress.add("traineddata")
    }

    signingConfigs {
        // Fixed debug keystore committed to the repo so local builds and GitHub Actions
        // produce APKs with the same signature (updates install over each other).
        // Debug-only key: replace with your own private keystore before publishing.
        create("qatati") {
            storeFile = rootProject.file("app/qatati-debug.keystore")
            storePassword = "qatati2026"
            keyAlias = "qatati"
            keyPassword = "qatati2026"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("qatati")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("qatati")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.pdfbox.android)
    implementation(libs.tesseract4android)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
