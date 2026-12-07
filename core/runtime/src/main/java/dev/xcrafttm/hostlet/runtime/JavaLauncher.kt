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

    /**
     * @param inheritedFlags flags (without spaces) that also reach JVMs the server starts itself,
     *   via JAVA_TOOL_OPTIONS (e.g. the trust store).
     */
    fun processBuilder(
        runtime: JavaRuntime,
        workDir: File,
        javaArgs: List<String>,
        inheritedFlags: List<String> = emptyList(),
    ): ProcessBuilder {
        val tmp = File(context.cacheDir, "java-tmp").apply { mkdirs() }
        val system = listOf(
            "-Djava.io.tmpdir=${tmp.absolutePath}",
            "-Duser.home=${workDir.absolutePath}",
            // posix_spawn goes through the jspawnhelper executable, which Android won't execute
            // from app storage; fork/exec of system binaries still works.
            "-Djdk.lang.Process.launchMechanism=FORK",
            // The runtime cannot read Android's time zone setting and would log in UTC.
            "-Duser.timezone=${java.util.TimeZone.getDefault().id}",
        ) + inheritedFlags
        val args = buildList {
            add(launcher.absolutePath)
            addAll(system)
            addAll(javaArgs)
        }
        return ProcessBuilder(args).directory(workDir).redirectErrorStream(true).apply {
            environment().apply {
                put("HOSTLET_JLI", runtime.libJli.absolutePath)
                put("JAVA_HOME", runtime.home.absolutePath)
                put("LD_LIBRARY_PATH", runtime.libraryPath + ":" + context.applicationInfo.nativeLibraryDir)
                put("HOME", workDir.absolutePath)
                put("TMPDIR", tmp.absolutePath)
                put("TZ", java.util.TimeZone.getDefault().id)
                // Stand-ins for system files Android hides (see AndroidCompat and the launcher).
                put("HOSTLET_SYSROOT", File(context.filesDir, AndroidCompat.SYSROOT).absolutePath)
                // Child JVMs (started through bin/java -> launcher) get the same system flags.
                put("JAVA_TOOL_OPTIONS", system.joinToString(" "))
            }
        }
    }
}
