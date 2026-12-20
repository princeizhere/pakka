plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.pakka"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.pakka"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // standard: every phone. snapdragon: adds Qualcomm GenieX (≈240 MB of NPU/GPU runtimes) for
    // the NPU reader and the GPU-vs-NPU benchmark on Snapdragon 8 Elite-class phones (iQOO 16).
    flavorDimensions += "npu"
    productFlavors {
        create("standard") { dimension = "npu"; isDefault = true }
        create("snapdragon") { dimension = "npu"; versionNameSuffix = "-snapdragon" }
    }

    buildTypes {
        release {
            // R8: shrink and optimise code, drop unused resources (the dex was 42 MB unshrunk).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 64-bit phones only: iQOO 16 is arm64, and LiteRT-LM ships no 32-bit library.
            ndk { abiFilters += listOf("arm64-v8a") }
            // Prototype builds are signed with the debug key so the APK installs anywhere.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }

    // Compress native libraries in the APK: a much smaller download, extracted once on install.
    packaging { jniLibs { useLegacyPackaging = true } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    implementation(libs.mlkit.text)
    implementation(libs.mlkit.docscanner)

    // On-device LLM runtime (Gemma 4 E2B .litertlm, sideloaded; never downloaded by the app)
    implementation(libs.litertlm)
    // Offline speech runtime (IndicConformer Hindi, sideloaded)
    implementation(variantOf(libs.sherpa.onnx) { artifactType("aar") })
    // Paper tracking for the AR guide (edges, ORB features, homography)
    implementation(libs.opencv)
    // Fingerprint / face / screen-lock unlock for the encrypted profile
    implementation(libs.androidx.biometric)
    // Qualcomm GenieX: Snapdragon NPU (QAIRT/HTP) runtime, snapdragon flavour only
    add("snapdragonImplementation", libs.geniex)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
