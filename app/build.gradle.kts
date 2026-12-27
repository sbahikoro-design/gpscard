plugins { id("com.android.application") }
android {
    namespace = "com.bsinaly.bslive"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.bsinaly.bslive"; minSdk = 26; targetSdk = 34
        versionCode = (findProperty("verCode") as String?)?.toInt() ?: 1; versionName = "1.0." + versionCode
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs { create("bs") { storeFile = file("bs-live.jks"); storePassword = System.getenv("BSLIVE_PASS") ?: "bsinaly2026"; keyAlias = "bslive"; keyPassword = storePassword } }
    buildTypes { debug { signingConfig = signingConfigs.getByName("bs") }; release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("bs") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    packaging { resources { excludes += setOf("META-INF/versions/**", "META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties") } }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.2")
    implementation("com.google.zxing:core:3.5.3")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
