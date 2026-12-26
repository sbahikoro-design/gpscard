plugins { id("com.android.application") }
android {
    namespace = "com.bsinaly.bsiptvges"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.bsinaly.bsiptvges"
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs { create("bs") {
        storeFile = file("bsiptv.keystore"); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
    } }
    buildTypes { release { isMinifyEnabled = true; proguardFiles("regles.pro"); signingConfig = signingConfigs.getByName("bs") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies { implementation("androidx.webkit:webkit:1.12.1") }
