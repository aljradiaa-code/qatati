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
        versionCode = 2
        versionName = "1.1"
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
    debugImplementation(libs.androidx.compose.ui.tooling)
}
