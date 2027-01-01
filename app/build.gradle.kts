plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.alisync.importer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alisync.importer"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "2.0.0"
        buildConfigField("String", "DEFAULT_SITE_URL", "\"https://bloominggo.com\"")
        buildConfigField("String", "DEFAULT_GITHUB_REPO", "\"sohelpct/AliSync-Importer\"")
    }

    buildFeatures {
        buildConfig = true
    }

    val ksPath = System.getenv("ALISYNC_KEYSTORE_PATH")
    val ksPass = System.getenv("ALISYNC_KEYSTORE_PASSWORD")
    val kAlias = System.getenv("ALISYNC_KEY_ALIAS")
    val kPass = System.getenv("ALISYNC_KEY_PASSWORD")
    if (
        !ksPath.isNullOrBlank() &&
        !ksPass.isNullOrBlank() &&
        !kAlias.isNullOrBlank() &&
        !kPass.isNullOrBlank() &&
        file(ksPath).exists()
    ) {
        signingConfigs {
            getByName("debug") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
