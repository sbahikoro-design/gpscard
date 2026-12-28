plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bsinaly.bssusoexport"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.bsinaly.bssusoexport"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("bs") {
            storeFile = file("bs-suso-export.jks")
            storePassword = "bsinaly2026"
            keyAlias = "bssusoexport"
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
    implementation("androidx.work:work-runtime:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.work:work-testing:2.9.1")
}
