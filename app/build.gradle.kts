plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bsinaly.bsnotes"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.bsinaly.bsnotes"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("bs") {
            storeFile = file("bs-notes.jks")
            storePassword = "bsinaly2026"
            keyAlias = "bsnotes"
            keyPassword = "bsinaly2026"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("bs") }
        release { ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }; isMinifyEnabled = false; signingConfig = signingConfigs.getByName("bs") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true } }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
