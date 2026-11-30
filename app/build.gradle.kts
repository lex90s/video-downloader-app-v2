plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // The app's unique ID on phones and in app stores. It can't change after
    // the app is published, so change it now if you want a different one.
    namespace = "com.lex90s.videodownloader"
    compileSdk = 36

    defaultConfig {
        // The app's ID in app stores and in its web address there. It has its
        // own ID so it can be installed next to the original app. Once the app
        // is published in a store this can NEVER change again.
        applicationId = "com.lex90s.keepframe"
        minSdk = 29        // Android 10 and newer
        targetSdk = 36
        // Raise versionCode by 1 for every version you upload to a store.
        // versionName is what people see in the store.
        versionCode = 6
        versionName = "1.1"

        // The download engine includes separate versions for each kind of phone
        // processor. Only keep the ones we need, so the app stays smaller:
        // arm64-v8a is almost every real phone, x86_64 is the computer emulator.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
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
    buildFeatures {
        compose = true
    }
    // Android Studio normally hides a list of the app's libraries inside the
    // app file, readable only by Google. F-Droid and IzzyOnDroid ask apps to
    // leave it out, because nobody else can check what's in it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    packaging {
        jniLibs {
            // The download engine runs programs stored as ".so" files, which
            // only works if they're unpacked when the app is installed.
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // yt-dlp (the download engine) and ffmpeg (joins video and sound together).
    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    // Coil shows each found video's preview picture in the "Find videos" list.
    implementation(libs.coil.compose)
    debugImplementation(libs.androidx.ui.tooling)
}
