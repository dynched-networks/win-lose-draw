plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.dynched.winlosedraw.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dynched.winlosedraw.tv"
        minSdk = 26
        targetSdk = 35
        // CI passes -PversionCode=100000+<run number> so every release is newer.
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    // QR code generation only; the TV shows the code, the phone scans it.
    implementation(libs.zxing.core)
    // FileProvider for sharing the downloaded update APK with the installer.
    implementation(libs.androidx.core.ktx)
}
