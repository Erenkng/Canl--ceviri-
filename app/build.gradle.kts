plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val surum = providers.gradleProperty("surum").get()
val (major, minor, patch) = surum.split(".").map(String::toInt)
val signingStore = providers.environmentVariable("IMZA_DOSYASI").orNull

// Sanal telefon için: -Pmimari=x86_64
val architecture = providers.gradleProperty("mimari").orNull

android {
    namespace = "com.erenkng.canliceviri"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.erenkng.canliceviri"
        minSdk = 29
        targetSdk = 37
        versionCode = major * 10_000 + minor * 100 + patch
        versionName = surum
        ndk { abiFilters += if (architecture == null) listOf("arm64-v8a", "armeabi-v7a") else listOf(architecture) }
    }

    signingConfigs {
        if (signingStore != null) {
            create("release") {
                storeFile = file(signingStore)
                storePassword = System.getenv("IMZA_SIFRESI")
                keyAlias = System.getenv("IMZA_ADI")
                keyPassword = System.getenv("IMZA_SIFRESI")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug { applicationIdSuffix = ".deneme" }
    }

    buildFeatures { compose = true }
    androidResources { localeFilters += "tr" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        isReturnDefaultValues = true
        all {
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("roborazzi.test.record", "true")
            it.maxHeapSize = "3g"
        }
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.window)
    implementation(libs.datastore)
    implementation(libs.core)
    implementation(libs.splashscreen)
    implementation(libs.coroutines.play)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
