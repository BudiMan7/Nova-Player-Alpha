plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.nova.player"
    // Compose 1.12 (BOM 2026.09.00) requires compileSdk 37 and AGP >= 9.1.1.
    compileSdk = 37

    defaultConfig {
        applicationId = "app.nova.player"
        minSdk = 24 // Navigation 2.10 needs 24
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.0"
    }

    // A fixed key, committed on purpose: CI runners create a fresh debug key on every run, which
    // would make each new APK refuse to install over the previous one (and lose its data).
    // This is a convenience key for personal sideloading, NOT a secret. Replace it before
    // publishing the app anywhere (see docs/08-release.md).
    signingConfigs {
        create("nova") {
            storeFile = file("nova.keystore")
            storePassword = "novaplayer"
            keyAlias = "nova"
            keyPassword = "novaplayer"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("nova")
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "NOVA Debug")
        }
        release {
            signingConfig = signingConfigs.getByName("nova")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "app_name", "NOVA")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true // needed for the per-build-type app_name
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Lint is not part of the CI gate; it must not fail a release build on its own.
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.2.21")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Compose 1.12.1 + Material 3 1.4.0
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    implementation("androidx.datastore:datastore-preferences:1.3.0")

    testImplementation("junit:junit:4.13.2")
}
