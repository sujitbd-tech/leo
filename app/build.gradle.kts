plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.sathi"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.sathi"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.0"
    }

    // Signing key comes from GitHub Secrets (never stored in the repo).
    // Same key every build, so new versions install over the old app.
    val keystorePath: String? = System.getenv("KEYSTORE_PATH")
    val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")

    signingConfigs {
        if (keystorePath != null && keystorePassword != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "leo"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            if (keystorePath != null && keystorePassword != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
