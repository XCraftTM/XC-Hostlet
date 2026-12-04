import com.android.build.api.variant.LibraryAndroidComponentsExtension

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "dev.xcrafttm.hostlet.runtime"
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
    implementation(libs.commons.compress)
    implementation(libs.xz)
    testImplementation(libs.junit)
}

/**
 * Builds the Java launcher (native/launcher) for every ABI with the NDK's clang. It is an
 * executable, but named lib*.so so that the APK installer extracts it into the native library
 * directory, the only app-owned place Android lets us execute from.
 */
abstract class BuildLauncher : DefaultTask() {
    @get:InputFile abstract val source: RegularFileProperty
    @get:Internal abstract val ndkDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        val clangDir = ndkDir.get().asFile.resolve("toolchains/llvm/prebuilt/linux-x86_64/bin")
        val abis = mapOf("arm64-v8a" to "aarch64-linux-android26", "x86_64" to "x86_64-linux-android26")
        for ((abi, triple) in abis) {
            val out = outputDir.get().asFile.resolve("$abi/libhostletlaunch.so")
            out.parentFile.mkdirs()
            exec.exec {
                commandLine(
                    clangDir.resolve("$triple-clang").absolutePath,
                    "-O2", "-Wall", "-Wextra", "-Werror", "-fPIE", "-pie", "-s",
                    "-o", out.absolutePath, source.get().asFile.absolutePath, "-ldl",
                )
            }
        }
    }
}

val androidComponents = extensions.getByType<LibraryAndroidComponentsExtension>()

val buildLauncher = tasks.register<BuildLauncher>("buildLauncher") {
    source.set(rootProject.layout.projectDirectory.file("native/launcher/hostlet_launch.c"))
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory)
}

androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(buildLauncher, BuildLauncher::outputDir)
}
