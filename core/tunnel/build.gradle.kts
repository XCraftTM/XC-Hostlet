import com.android.build.api.variant.LibraryAndroidComponentsExtension

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.xcrafttm.hostlet.tunnel"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    ndkVersion = "30.0.16248370"
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    testImplementation(libs.junit)
}

/** Builds native/playit (the playit.gg agent, Rust) for every ABI with cargo-ndk. */
abstract class BuildPlayit : DefaultTask() {
    @get:InputDirectory abstract val crateDir: DirectoryProperty
    @get:Internal abstract val ndkDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        exec.exec {
            workingDir = crateDir.get().asFile
            environment("ANDROID_NDK_HOME", ndkDir.get().asFile.absolutePath)
            commandLine(
                "cargo", "ndk", "-t", "arm64-v8a", "-t", "x86_64", "--platform", "26",
                "-o", outputDir.get().asFile.absolutePath, "build", "--release",
            )
        }
    }
}

val androidComponents = extensions.getByType<LibraryAndroidComponentsExtension>()

val buildPlayit = tasks.register<BuildPlayit>("buildPlayit") {
    crateDir.set(rootProject.layout.projectDirectory.dir("native/playit"))
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory)
}

androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(buildPlayit, BuildPlayit::outputDir)
}
