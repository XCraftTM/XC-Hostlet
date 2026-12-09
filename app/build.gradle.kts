plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "dev.xcrafttm.hostlet"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.xcrafttm.hostlet"
        minSdk = 26
        targetSdk = 36
        // A release sets both (see release.sh); other builds are the development version.
        versionCode = (findProperty("hostlet.versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("hostlet.versionName") as String?) ?: "0.1.0-dev"
        // The runtimes servers need exist for 64-bit ARM only.
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // One fixed signing key for every build: the gateway only accepts apps signed with it
    // (Android Key Attestation reports the signing certificate). Kept outside git in .signing/.
    val signingFile = rootProject.file(".signing/hostlet.jks")
    signingConfigs {
        create("hostlet") {
            if (signingFile.exists()) {
                storeFile = signingFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug { if (signingFile.exists()) signingConfig = signingConfigs.getByName("hostlet") }
        release {
            if (signingFile.exists()) signingConfig = signingConfigs.getByName("hostlet")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // The packaged Java runtimes are compressed already; stored as they are they can be read in place.
    androidResources { noCompress += "xz" }
    packaging {
        // The Java launcher must exist as a real file in the native library directory to be
        // executable, so native libraries are extracted at install time.
        jniLibs { useLegacyPackaging = true }
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core:runtime"))
    implementation(project(":core:server"))
    implementation(project(":core:mcjars"))
    implementation(project(":core:data"))
    implementation(project(":core:tunnel"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.serialization.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.junit)
    testImplementation(libs.junit)
}
