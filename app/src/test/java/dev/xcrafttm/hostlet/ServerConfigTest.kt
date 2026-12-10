package dev.xcrafttm.hostlet

import dev.xcrafttm.hostlet.servers.ProxyConfig
import dev.xcrafttm.hostlet.servers.ServerProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ServerConfigTest {
    @Test
    fun serverPropertiesKeepsCommentsOrderAndUnicodeEscaping() {
        val dir = Files.createTempDirectory("props-test").toFile()
        try {
            val file = File(dir, "server.properties")
            file.writeText("# header\nserver-port=25565\n# keep me\nmotd=Old\n")
            ServerProperties.update(file, mapOf("server-port" to "25570", "motd" to "Grüß Gott §a!", "pvp" to "false"))

            val lines = file.readLines()
            assertEquals("# header", lines[0])
            assertEquals("server-port=25570", lines[1])
            assertEquals("# keep me", lines[2])
            assertTrue(lines[3].startsWith("motd=Gr\\u00fc\\u00df"))
            assertEquals("pvp=false", lines[4])

            val read = ServerProperties.read(file)
            assertEquals("25570", read["server-port"])
            assertEquals("Grüß Gott §a!", read["motd"])
            assertEquals("false", read["pvp"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun proxyConfigUpdatesVelocityAndBungeePorts() {
        val dir = Files.createTempDirectory("proxy-test").toFile()
        try {
            val velocity = File(dir, "velocity.toml")
            velocity.writeText("bind = \"0.0.0.0:25577\"\nmotd = \"hi\"\n")
            ProxyConfig.setPort(dir, "VELOCITY", 25565)
            assertEquals("bind = \"0.0.0.0:25565\"\nmotd = \"hi\"\n", velocity.readText())

            val bungeeDir = File(dir, "bungee").apply { mkdirs() }
            ProxyConfig.setPort(bungeeDir, "BUNGEECORD", 25566)
            val cfg = File(bungeeDir, "config.yml")
            assertTrue("host: 0.0.0.0:25566" in cfg.readText())
            ProxyConfig.setPort(bungeeDir, "WATERFALL", 25567)
            assertTrue("host: 0.0.0.0:25567" in cfg.readText())
            assertTrue("query_port: 25567" in cfg.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
