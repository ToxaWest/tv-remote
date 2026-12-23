plugins {
    id("com.android.application")
}

android {
    namespace = "ua.west.tvremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "ua.west.tvremote"
        minSdk = 36
        targetSdk = 36
        versionCode = 7
        versionName = "1.6"
    }

    // CI passes the key through SIGNING_* env vars. Without them a local build signs with
    // ~/.android/debug.keystore, which is the same key, so updates install over each other.
    val keystore = System.getenv("SIGNING_KEYSTORE")
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
