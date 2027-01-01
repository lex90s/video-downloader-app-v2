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
        versionCode = 8
        versionName = "1.3"

        // The download engine includes separate versions for each kind of phone
        // processor. Only keep the ones we need, so the app stays smaller:
        // arm64-v8a is almost every real phone, x86_64 is the computer emulator.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    // Three versions of the app from the same code ("build flavors"). Pick which
    // one Android Studio builds under Build > Select Build Variant:
    //  - foss: no ads, downloads from every site. For APKPure and F-Droid.
    //    It's the default. F-Droid needs it to keep this name.
    //  - uptodown: no ads, refuses YouTube and Patreon, and has a video
    //    library. For Uptodown only.
    //  - ads: like foss, plus one small Start.io banner. Not used at the
    //    moment, kept for when the banner comes back.
    // Everything in src/main/ is shared, so every fix lands in all of them.
    flavorDimensions += "store"
    productFlavors {
        create("foss") {
            dimension = "store"
            isDefault = true
            buildConfigField("boolean", "BLOCK_PAID_SITES", "false")
        }
        create("uptodown") {
            dimension = "store"
            // Shows as "1.3-uptodown" under the app's details, so you can tell them apart.
            versionNameSuffix = "-uptodown"
            // Turns on the block for YouTube and Patreon. See BlockedSites.kt.
            buildConfigField("boolean", "BLOCK_PAID_SITES", "true")
        }
        create("ads") {
            dimension = "store"
            versionNameSuffix = "-ads"
            buildConfigField("boolean", "BLOCK_PAID_SITES", "false")
        }
    }
    sourceSets {
        // The Uptodown version has no ads either, so it shares foss's empty Ads.kt.
        getByName("uptodown") { java.srcDir("src/foss/java") }
        // Only the Uptodown version has the video library (in src/uptodown/).
        // The other two share an empty Library.kt.
        getByName("foss") { java.srcDir("src/nolibrary/java") }
        getByName("ads") { java.srcDir("src/nolibrary/java") }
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
        // Lets the code read BLOCK_PAID_SITES, set for each version above.
        buildConfig = true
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

    // Media3 plays videos inside the library, ONLY in the "uptodown" version.
    "uptodownImplementation"("androidx.media3:media3-exoplayer:1.8.0")
    "uptodownImplementation"("androidx.media3:media3-ui:1.8.0")

    // The Start.io ad library, ONLY in the "ads" version. It's written out here
    // instead of in libs.versions.toml so F-Droid's scanner can see straight
    // away that the "foss" version it builds doesn't use it.
    "adsImplementation"("com.startapp:inapp-sdk:5.5.2")
}
