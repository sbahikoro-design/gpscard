plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bsinaly.bsbtremote"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bsinaly.bsbtremote"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        create("bs") {
            // Clé fixe : les prochaines versions s'installeront par-dessus sans désinstaller
            storeFile = file("bs-bt-remote.jks")
            storePassword = "bsinaly2026"
            keyAlias = "bsbtremote"
            keyPassword = "bsinaly2026"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("bs")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
