plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val numeroBuild = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1
val cleFichier: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "com.bsinaly.gestionprimaire"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bsinaly.gestionprimaire"
        minSdk = 24
        targetSdk = 34
        versionCode = numeroBuild
        versionName = "1.$numeroBuild"
    }
    signingConfigs {
        if (cleFichier != null && file(cleFichier).exists()) {
            create("stable") {
                storeFile = file(cleFichier)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Clé stable si les secrets du dépôt existent, sinon clé debug (installation directe)
            signingConfig = signingConfigs.findByName("stable") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.core:core:1.13.1")
}
