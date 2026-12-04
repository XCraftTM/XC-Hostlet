plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "dev.xcrafttm.hostlet.server"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    api(project(":core:runtime"))
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
