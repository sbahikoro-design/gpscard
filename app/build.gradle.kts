plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bsinaly.bscompress"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.bsinaly.bscompress"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("bs") {
            storeFile = file("bs-compress.jks")
            storePassword = "bsinaly2026"
            keyAlias = "bscompress"
            keyPassword = "bsinaly2026"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("bs") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("bs") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.media3:media3-transformer:1.4.1")
    implementation("androidx.media3:media3-effect:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
