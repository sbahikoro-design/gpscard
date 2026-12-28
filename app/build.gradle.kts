plugins { id("com.android.application") }
android {
    namespace = "com.bsinaly.bsliveges"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.bsinaly.bsliveges"
        minSdk = 23
        targetSdk = 34
        versionCode = (findProperty("verCode") as String?)?.toInt() ?: 1
        versionName = "1.0"
    }
    signingConfigs { create("bs") {
        storeFile = file("bs-live.jks"); storePassword = System.getenv("BSLIVE_PASS") ?: "bsinaly2026"; keyAlias = "bslive"; keyPassword = storePassword
    } }
    buildTypes { release { isMinifyEnabled = true; proguardFiles("regles.pro"); signingConfig = signingConfigs.getByName("bs") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies { implementation("androidx.webkit:webkit:1.12.1") }
