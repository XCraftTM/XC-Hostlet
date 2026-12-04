package dev.xcrafttm.hostlet.runtime

import android.content.Context
import java.io.File

/**
 * Starts Java processes through `libhostletlaunch.so` (see native/launcher), which may be executed
 * because it lives in the app's native library directory.
 */
class JavaLauncher(private val context: Context) {
    private val launcher: File
        get() = File(context.applicationInfo.nativeLibraryDir, "libhostletlaunch.so")

    fun processBuilder(runtime: JavaRuntime, workDir: File, javaArgs: List<String>): ProcessBuilder {
        val tmp = File(context.cacheDir, "java-tmp").apply { mkdirs() }
        val args = buildList {
            add(launcher.absolutePath)
            add("-Djava.io.tmpdir=${tmp.absolutePath}")
            add("-Duser.home=${workDir.absolutePath}")
            // posix_spawn goes through the jspawnhelper executable, which Android won't execute
            // from app storage; fork/exec of system binaries still works.
            add("-Djdk.lang.Process.launchMechanism=FORK")
            addAll(javaArgs)
        }
        return ProcessBuilder(args).directory(workDir).redirectErrorStream(true).apply {
            environment().apply {
                put("HOSTLET_JLI", runtime.libJli.absolutePath)
                put("JAVA_HOME", runtime.home.absolutePath)
                put("LD_LIBRARY_PATH", runtime.libraryPath + ":" + context.applicationInfo.nativeLibraryDir)
                put("HOME", workDir.absolutePath)
                put("TMPDIR", tmp.absolutePath)
            }
        }
    }
}
