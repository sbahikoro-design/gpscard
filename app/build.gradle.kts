plugins {
    id("com.android.application")
}

val media3 = "1.9.0"

android {
    namespace = "com.bsinaly.bsiptv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bsinaly.bsiptv"
        minSdk = 23
        targetSdk = 34
        versionCode = 24
        versionName = "14.3"
    }
    signingConfigs {
        create("bs") {
            // Même clé que les v13.2 / v13.3 : la mise à jour s'installe par-dessus
            // sans désinstaller (favoris et récents conservés).
            storeFile = file("bsiptv.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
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
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    // Décodeur audio FFmpeg (AC3, E-AC3, DTS, TrueHD, MP3, AAC…) : le son des films
    // que le téléphone ne sait pas décoder seul.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:$media3+1")
}
