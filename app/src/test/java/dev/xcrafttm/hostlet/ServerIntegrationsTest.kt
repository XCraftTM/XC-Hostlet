package dev.xcrafttm.hostlet

import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.servers.Connector
import dev.xcrafttm.hostlet.servers.HelperMods
import dev.xcrafttm.hostlet.servers.LimboConfig
import dev.xcrafttm.hostlet.servers.Platform
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.servers.ServerProperties
import dev.xcrafttm.hostlet.servers.Software
import dev.xcrafttm.hostlet.servers.SoftwareConfigs
import dev.xcrafttm.hostlet.ui.detail.ProxyConfigCodec
import dev.xcrafttm.hostlet.ui.detail.ProxyKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ServerIntegrationsTest {
    private fun srv(id: Long, name: String, software: String, port: Int = 25565, proxy: Boolean = false) =
        ServerEntity(
            id = id,
            name = name,
            software = software,
            version = "1.21.4",
            buildName = "1",
            buildUuid = "u",
            requiredJava = 21,
            memoryMb = 2048,
            port = port,
            jvmPreset = "Aikar",
            proxy = proxy,
        )

    @Test
    fun helperModsMatchVersionsAndExistInAssets() {
        assertEquals("helper/mods/fabric-1.21.1.jar", HelperMods.find(Platform.Fabric, "1.21")?.assetPath)
        assertEquals("helper/mods/fabric-1.21.4.jar", HelperMods.find(Platform.Fabric, "1.21.4")?.assetPath)
        assertEquals("helper/mods/fabric-26.3.jar", HelperMods.find(Platform.Fabric, "26.3.1")?.assetPath)
        assertEquals("helper/mods/neoforge-1.21.8.jar", HelperMods.find(Platform.NeoForge, "1.21.7")?.assetPath)
        assertEquals("helper/mods/forge-1.20.1.jar", HelperMods.find(Platform.Forge, "1.20.1")?.assetPath)
        assertEquals("helper/mods/forge-26.2.jar", HelperMods.find(Platform.Forge, "26.2-rc1")?.assetPath)
        assertNull(HelperMods.find(Platform.Bukkit, "1.21.4"))
        assertNull(HelperMods.find(Platform.Fabric, "1.12.2"))

        // Every declared entry must correspond to a bundled jar in app/src/main/assets
        val assetsRoot = File("src/main/assets")
        if (assetsRoot.isDirectory) {
            for (entry in HelperMods.ENTRIES) {
                assertTrue("Missing asset ${entry.assetPath}", File(assetsRoot, entry.assetPath).isFile)
            }
        }
    }

    @Test
    fun platformClassifiesBungeeSpongeAndHybrids() {
        assertEquals(Platform.Bungee, Platform.of("BUNGEECORD"))
        assertEquals(Platform.Bungee, Platform.of("WATERFALL"))
        assertEquals(Platform.Sponge, Platform.of("SPONGE"))
        assertEquals(Platform.Sponge, Platform.of("SPONGEVANILLA"))
        assertEquals(Platform.Bukkit, Platform.of("ARCLIGHT"))
        assertTrue("forge" in Software.modLoaders("ARCLIGHT"))
        assertTrue("spigot" in Software.pluginLoaders("ARCLIGHT"))
        assertTrue("sponge" in Software.pluginLoaders("SPONGE"))
    }

    @Test
    fun connectorCompatibilityAndNonPaperForwarding() {
        val velocity = srv(1, "Vel", "VELOCITY", 25577, proxy = true)
        val bungee = srv(2, "Bungee", "WATERFALL", 25578, proxy = true)
        val leaf = srv(3, "SMP", "LEAF", 25565)
        val fabric = srv(4, "Modded", "FABRIC", 25566)
        val pumpkin = srv(5, "Rusty", "PUMPKIN", 25567)
        val spigot = srv(6, "Legacy", "SPIGOT", 25568)

        assertTrue(Connector.isProxy(velocity))
        assertTrue(Connector.isProxy(bungee))
        assertTrue(Connector.isCompatible(velocity, leaf))
        assertTrue(Connector.isCompatible(velocity, fabric))
        assertTrue(Connector.isCompatible(velocity, pumpkin))
        assertFalse(Connector.isCompatible(velocity, spigot))

        assertTrue(Connector.isCompatible(bungee, leaf))
        assertTrue(Connector.isCompatible(bungee, spigot))
        assertFalse(Connector.isCompatible(bungee, fabric))
        assertFalse(Connector.isCompatible(bungee, pumpkin))

        val proxyDir = Files.createTempDirectory("vel-proxy").toFile()
        val fabricDir = Files.createTempDirectory("fabric-back").toFile()
        val pumpkinDir = Files.createTempDirectory("pumpkin-back").toFile()
        try {
            Connector.applyBackend(fabric, fabricDir, velocity, proxyDir)
            val fpl = File(fabricDir, "config/FabricProxy-Lite.toml")
            assertTrue(fpl.isFile)
            assertTrue(fpl.readText().contains(Connector.secret(proxyDir)))
            assertEquals("false", ServerProperties.read(File(fabricDir, "server.properties"))["online-mode"])

            Connector.detachBackend(fabric, fabricDir)
            assertFalse(fpl.exists())
            assertEquals("true", ServerProperties.read(File(fabricDir, "server.properties"))["online-mode"])

            Connector.applyBackend(pumpkin, pumpkinDir, velocity, proxyDir)
            val pToml = File(pumpkinDir, "pumpkin.toml")
            assertEquals("false", Pumpkin.read(pToml, "networking", "online_mode"))
            assertEquals("true", Pumpkin.read(pToml, "proxy", "enabled"))
            assertEquals("true", Pumpkin.read(pToml, "proxy.velocity", "enabled"))
            assertEquals(Connector.secret(proxyDir), Pumpkin.read(pToml, "proxy.velocity", "secret"))

            Connector.detachBackend(pumpkin, pumpkinDir)
            assertEquals("true", Pumpkin.read(pToml, "networking", "online_mode"))
            assertEquals("false", Pumpkin.read(pToml, "proxy", "enabled"))
        } finally {
            proxyDir.deleteRecursively()
            fabricDir.deleteRecursively()
            pumpkinDir.deleteRecursively()
        }
    }

    @Test
    fun bungeeProxyConnectorAndCodecRoundTrip() {
        val dir = Files.createTempDirectory("bungee").toFile()
        val backendDir = Files.createTempDirectory("spigot").toFile()
        try {
            val cfg = File(dir, "config.yml")
            cfg.writeText(
                """
                ip_forward: false
                online_mode: true
                log_pings: true
                listeners:
                - query_port: 25577
                  motd: '&1Another Bungee server'
                  max_players: 100
                  host: 0.0.0.0:25577
                  priorities:
                  - lobby
                servers:
                  lobby:
                    motd: '&1Just another Waterfall'
                    address: localhost:25565
                    restricted: false
                """.trimIndent() + "\n",
            )
            val bungee = srv(10, "Net", "WATERFALL", 25577, proxy = true)
            val smp = srv(11, "Friends SMP", "LEAF", 25565)
            val creative = srv(12, "Build", "SPIGOT", 25566)

            assertTrue(Connector.applyProxy(bungee, dir, listOf(smp, creative)))
            val loaded = ProxyConfigCodec.loadBungee(cfg)
            assertTrue(loaded.exists)
            assertEquals(ProxyKind.Bungee, loaded.kind)
            assertTrue(loaded.ipForward)
            assertEquals(listOf("friends-smp-11" to "127.0.0.1:25565", "build-12" to "127.0.0.1:25566"), loaded.servers)
            assertEquals(listOf("friends-smp-11", "build-12"), loaded.order)

            ProxyConfigCodec.saveBungee(cfg, loaded.copy(motd = "My Network", maxPlayers = "42", onlineMode = false, logAddresses = false))
            val reloaded = ProxyConfigCodec.loadBungee(cfg)
            assertEquals("My Network", reloaded.motd)
            assertEquals("42", reloaded.maxPlayers)
            assertFalse(reloaded.onlineMode)
            assertFalse(reloaded.logAddresses)

            Connector.applyBackend(creative, backendDir, bungee, dir)
            assertTrue(File(backendDir, "spigot.yml").readText().contains("bungeecord: true"))
            assertEquals("false", ServerProperties.read(File(backendDir, "server.properties"))["online-mode"])
        } finally {
            dir.deleteRecursively()
            backendDir.deleteRecursively()
        }
    }

    @Test
    fun softwareConfigsPatchYamlAndTomlPreservingComments() {
        val dir = Files.createTempDirectory("sw-cfg").toFile()
        try {
            // Existing Leaf config with comments
            val leafFile = File(dir, "config/leaf-global.yml").apply { parentFile?.mkdirs() }
            leafFile.writeText(
                """
                # Leaf configuration
                async:
                  # Offload pathfinding
                  async-pathfinding:
                    enabled: false
                    max-threads: 2
                """.trimIndent() + "\n",
            )
            val leafOpts = SoftwareConfigs.optionsFor("LEAF")
            val pathOpt = leafOpts.first { it.id == "leaf_async_pathfinding" }
            val mobOpt = leafOpts.first { it.id == "leaf_async_mob_spawning" }
            assertFalse(SoftwareConfigs.read(dir, pathOpt))

            SoftwareConfigs.write(dir, pathOpt, true)
            SoftwareConfigs.write(dir, mobOpt, true)
            assertTrue(SoftwareConfigs.read(dir, pathOpt))
            assertTrue(SoftwareConfigs.read(dir, mobOpt))
            val leafText = leafFile.readText()
            assertTrue(leafText.contains("# Offload pathfinding"))
            assertTrue(leafText.contains("max-threads: 2"))

            // Paper Alternate Current redstone toggle on fresh file
            val paperRedstone = leafOpts.first { it.id == "paper_fast_redstone" }
            SoftwareConfigs.write(dir, paperRedstone, true)
            assertTrue(SoftwareConfigs.read(dir, paperRedstone))
            assertEquals("ALTERNATE_CURRENT", SoftwareConfigs.readYamlPath(File(dir, "config/paper-world-defaults.yml"), "misc.redstone-implementation"))

            // Purpur deeply nested toggle
            val purpurSilk = SoftwareConfigs.optionsFor("PURPUR").first { it.id == "purpur_silk_spawners" }
            SoftwareConfigs.write(dir, purpurSilk, true)
            assertTrue(SoftwareConfigs.read(dir, purpurSilk))

            // Pumpkin TOML toggle
            val pumpkinRcon = SoftwareConfigs.optionsFor("PUMPKIN").first { it.id == "pumpkin_rcon" }
            assertFalse(SoftwareConfigs.read(dir, pumpkinRcon))
            SoftwareConfigs.write(dir, pumpkinRcon, true)
            assertTrue(SoftwareConfigs.read(dir, pumpkinRcon))

            // NanoLimbo port patching
            val limboYaml = File(dir, "settings.yml")
            limboYaml.writeText("bind:\n  ip: '0.0.0.0'\n  port: 25565\n")
            LimboConfig.setPort(dir, "NANOLIMBO", 25599)
            assertEquals("25599", SoftwareConfigs.readYamlPath(limboYaml, "bind.port"))
            assertNotNull(SoftwareConfigs.readYamlPath(limboYaml, "bind.ip"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
