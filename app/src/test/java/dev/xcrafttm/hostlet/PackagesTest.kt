package dev.xcrafttm.hostlet

import dev.xcrafttm.hostlet.runtime.PackagedRuntimes
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Installs a real runtime from the package repository into a temp folder (needs the network). */
class PackagesTest {
    @Test
    fun installsPython() = runBlocking {
        assumeTrue(System.getenv("HOSTLET_NET_TESTS") == "1")
        val root = File(System.getProperty("java.io.tmpdir"), "hostlet-pkg-test").apply { deleteRecursively(); mkdirs() }
        val runtime = PackagedRuntimes(File(root, "runtimes"), File(root, "cache").apply { mkdirs() }).ensure("python", listOf("python-pip"))
        println("python ${runtime.version}: " + runtime.bin.list().orEmpty().sorted())
        check(File(runtime.bin, "pip").exists() || File(runtime.bin, "pip3").exists())
        check(File(runtime.lib, "libpython3.so").exists() || runtime.lib.list().orEmpty().any { it.startsWith("libpython") })
        check(File(runtime.prefix, "etc/tls/cert.pem").exists())
    }
}
