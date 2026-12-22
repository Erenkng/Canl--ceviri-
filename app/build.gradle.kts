import java.net.URI
import java.security.MessageDigest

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
    androidResources { noCompress += "task" }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // APK elden indirildiği için kitaplıklar sıkıştırılır: indirme yarı yarıya küçülür.
        jniLibs.useLegacyPackaging = true
    }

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

val signModels = tasks.register<DownloadModels>("isaretModelleri") {
    files.put(
        "isaret/govde.task",
        "https://storage.googleapis.com/mediapipe-models/holistic_landmarker/holistic_landmarker/float16/1/holistic_landmarker.task" +
            "#e2dab61191e2dcd0a15f943d8e3ed1dce13c82dfa597b9dd39f562975a50c3f8",
    )
    files.put(
        "isaret/asl.tflite",
        "https://huggingface.co/sign/kaggle-asl-signs-1st-place/resolve/d831c2f58cefbc5110dfbb91cc8e6eb516b4ccfc/model.tflite" +
            "#f55a2bb1ebe6d1e912a98e31c6ef3f995c9ae261f408fe115f2008099d3f0bb7",
    )
}
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(signModels, DownloadModels::output) }

/** Büyük modelleri depoda tutmak yerine derlerken indirir. Adresin sonundaki SHA-256 tutmazsa derleme durur. */
@CacheableTask
abstract class DownloadModels : DefaultTask() {
    @get:Input
    abstract val files: MapProperty<String, String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun download() {
        val root = output.get().asFile
        root.deleteRecursively()
        files.get().forEach { (name, address) ->
            val (url, wanted) = address.split("#")
            val bytes = URI(url).toURL().openStream().use { it.readBytes() }
            val found = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            check(found == wanted) { "$name beklenen dosya değil: $found" }
            root.resolve(name).apply { parentFile.mkdirs() }.writeBytes(bytes)
        }
    }
}

configurations.implementation {
    // Modelleri mağazadan indirmek için; bizimkiler uygulamanın içinde.
    exclude("com.google.android.play", "ai-delivery")
}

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
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.mediapipe.vision) {
        // Yalnız başka görevlerde kullanılıyor, uygulamayı onlarca MB büyütürdü.
        exclude("com.google.ai.edge.litertlm")
        exclude("com.google.ai.edge.litert", "litert-gpu")
    }
    implementation(libs.litert)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
