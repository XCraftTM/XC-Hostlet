import com.android.build.api.variant.LibraryAndroidComponentsExtension
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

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
 * Builds the Java launcher (native/launcher) for every ABI with the NDK's clang and adds the NDK's
 * libc++_shared.so, which some runtimes need. It is an
 * executable, but named lib*.so so that the APK installer extracts it into the native library
 * directory, the only app-owned place Android lets us execute from.
 */
abstract class BuildLauncher : DefaultTask() {
    @get:InputFile abstract val source: RegularFileProperty
    /** The preload library for programs from downloaded packages (native/exec). */
    @get:InputFile abstract val execSource: RegularFileProperty
    /** The Java runtimes' libsyslookup.so with functions Android's C library lacks (native/syslookup). */
    @get:InputFile abstract val lookupSource: RegularFileProperty
    @get:Internal abstract val ndkDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        val prebuilt = ndkDir.get().asFile.resolve("toolchains/llvm/prebuilt/linux-x86_64")
        val clangDir = prebuilt.resolve("bin")
        val abis = mapOf("arm64-v8a" to "aarch64-linux-android", "x86_64" to "x86_64-linux-android")
        for ((abi, target) in abis) {
            val triple = "${target}26"
            // Newer runtimes (e.g. Java 25) link against the NDK's shared C++ library.
            prebuilt.resolve("sysroot/usr/lib/$target/libc++_shared.so")
                .copyTo(outputDir.get().asFile.resolve("$abi/libc++_shared.so"), overwrite = true)
            val out = outputDir.get().asFile.resolve("$abi/libhostletlaunch.so")
            out.parentFile.mkdirs()
            exec.exec {
                commandLine(
                    clangDir.resolve("$triple-clang").absolutePath,
                    "-O2", "-Wall", "-Wextra", "-Werror", "-fPIE", "-pie", "-s",
                    // export close() so it interposes libc's for the runtime's libraries
                    "-Wl,--export-dynamic",
                    "-o", out.absolutePath, source.get().asFile.absolutePath, "-ldl",
                )
            }
            exec.exec {
                commandLine(
                    clangDir.resolve("$triple-clang").absolutePath,
                    "-O2", "-Wall", "-Wextra", "-Werror", "-fPIC", "-shared", "-s", "-Wl,-z,max-page-size=16384",
                    "-o", outputDir.get().asFile.resolve("$abi/libhostletexec.so").absolutePath, execSource.get().asFile.absolutePath, "-ldl",
                )
            }
            exec.exec {
                commandLine(
                    clangDir.resolve("$triple-clang").absolutePath,
                    "-O2", "-Wall", "-Wextra", "-Werror", "-fPIC", "-shared", "-s", "-Wl,-z,max-page-size=16384",
                    // Like the original: it is the lookup's dependencies that are searched.
                    "-Wl,--no-as-needed", "-lc", "-lm", "-ldl",
                    "-o", outputDir.get().asFile.resolve("$abi/libhostletsyslookup.so").absolutePath, lookupSource.get().asFile.absolutePath,
                )
            }
        }
    }
}

val androidComponents = extensions.getByType<LibraryAndroidComponentsExtension>()

val buildLauncher = tasks.register<BuildLauncher>("buildLauncher") {
    source.set(rootProject.layout.projectDirectory.file("native/launcher/hostlet_launch.c"))
    execSource.set(rootProject.layout.projectDirectory.file("native/exec/hostlet_exec.c"))
    lookupSource.set(rootProject.layout.projectDirectory.file("native/syslookup/syslookup.c"))
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory)
}

androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(buildLauncher, BuildLauncher::outputDir)
}

// hostlet-tools.jar (native/tools): helpers that run inside the server's own Java runtime
// (trust store, network check). Compiled for Java 8 so every runtime can run it.
val compileTools = tasks.register<JavaCompile>("compileHostletTools") {
    source(rootProject.layout.projectDirectory.dir("native/tools/src"))
    classpath = files()
    destinationDirectory.set(layout.buildDirectory.dir("hostletTools/classes"))
    options.release.set(8)
    options.compilerArgs.addAll(listOf("-Xlint:-options"))
}

/** Packs the compiled tools into hostlet-tools.jar inside a generated assets folder. */
abstract class PackTools : DefaultTask() {
    @get:InputFiles abstract val classes: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun pack() {
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }.resolve("hostlet-tools.jar")
        val manifest = Manifest().apply {
            mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            mainAttributes[Attributes.Name.MAIN_CLASS] = "dev.xcrafttm.hostlet.tools.Tools"
        }
        JarOutputStream(out.outputStream(), manifest).use { jar ->
            classes.asFileTree.visit {
                if (!isDirectory) {
                    jar.putNextEntry(JarEntry(relativePath.pathString))
                    file.inputStream().use { it.copyTo(jar) }
                    jar.closeEntry()
                }
            }
        }
    }
}

val toolsJar = tasks.register<PackTools>("hostletToolsJar") {
    classes.from(compileTools)
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(toolsJar, PackTools::outputDir)
}
