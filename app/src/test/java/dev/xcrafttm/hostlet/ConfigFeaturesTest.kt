package dev.xcrafttm.hostlet

import dev.xcrafttm.hostlet.data.ScheduleEntity
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.servers.Gamerules
import dev.xcrafttm.hostlet.servers.Nbt
import dev.xcrafttm.hostlet.servers.PerformanceProfile
import dev.xcrafttm.hostlet.servers.PerformanceTuner
import dev.xcrafttm.hostlet.servers.ScheduleMatcher
import dev.xcrafttm.hostlet.servers.ServerProperties
import java.util.Calendar
import dev.xcrafttm.hostlet.ui.create.prioritizeSoftwareCategories
import dev.xcrafttm.hostlet.ui.detail.ConfigDocument
import dev.xcrafttm.hostlet.ui.detail.ConfigValueKind
import dev.xcrafttm.hostlet.ui.detail.FileSearchMode
import dev.xcrafttm.hostlet.ui.detail.FileSearcher
import dev.xcrafttm.hostlet.ui.settings.PropertiesViewModel
import dev.xcrafttm.hostlet.ui.settings.PropertyCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ConfigFeaturesTest {

    @Test
    fun `ConfigDocument parses and updates YAML while preserving comments`() {
        val yaml = """
            # Main toggle
            enabled: true
            limits:
              # Max blocks per vein
              max-chain: 64
              allowed-tools:
                - diamond_pickaxe
                - netherite_pickaxe
        """.trimIndent()

        val fields = ConfigDocument.parse(yaml, "config.yml")
        assertEquals(3, fields.size)
        assertEquals("Main toggle", fields[0].comment)
        assertEquals(ConfigValueKind.Bool(true), fields[0].kind)
        assertEquals("Limits", fields[1].section)
        assertEquals("Max blocks per vein", fields[1].comment)
        assertEquals(ConfigValueKind.Number("64", decimal = false), fields[1].kind)
        assertEquals(ConfigValueKind.ListItems(listOf("diamond_pickaxe", "netherite_pickaxe")), fields[2].kind)

        val updatedBool = ConfigDocument.update(yaml, "config.yml", fields[0], ConfigValueKind.Bool(false))
        assertTrue("# Main toggle" in updatedBool)
        assertTrue("enabled: false" in updatedBool)

        val updatedList = ConfigDocument.update(yaml, "config.yml", fields[2], ConfigValueKind.ListItems(listOf("iron_pickaxe")))
        assertTrue("    - iron_pickaxe" in updatedList)
        assertFalse("netherite_pickaxe" in updatedList)
    }

    @Test
    fun `ConfigDocument validates YAML tabs, JSON syntax, and TOML headers`() {
        assertNotNull(ConfigDocument.validate("settings:\n\tport: 25565\n", "config.yml"))
        assertNull(ConfigDocument.validate("settings:\n  port: 25565\n", "config.yml"))
        assertNotNull(ConfigDocument.validate("""{"broken": }""", "config.json"))
        assertNull(ConfigDocument.validate("""{"ok": true, "n": 42}""", "config.json"))
        assertNotNull(ConfigDocument.validate("[unclosed\na = 1\n", "config.toml"))
        assertNull(ConfigDocument.validate("[section]\na = \"hello\"\n", "config.toml"))
    }

    @Test
    fun `ConfigDocument parses and updates JSON cleanly`() {
        val json = """{"debug": false, "nested": {"limit": 10, "tags": ["a", "b"]}}"""
        val fields = ConfigDocument.parse(json, "settings.json")
        assertEquals(3, fields.size)
        val updated = ConfigDocument.update(json, "settings.json", fields[0], ConfigValueKind.Bool(true))
        assertTrue("\"debug\": true" in updated)
        assertNull(ConfigDocument.validate(updated, "settings.json"))
    }

    @Test
    fun `PerformanceTuner updates properties, bukkit, and spigot YAML safely`() {
        val dir = Files.createTempDirectory("perf").toFile()
        File(dir, "server.properties").writeText("view-distance=10\nsimulation-distance=10\n")
        File(dir, "bukkit.yml").writeText(
            """
            # Keep this comment
            spawn-limits:
              monsters: 70
              animals: 10
              water-animals: 5
            """.trimIndent() + "\n",
        )
        File(dir, "spigot.yml").writeText(
            """
            world-settings:
              default:
                entity-activation-range:
                  animals: 32
                  monsters: 32
            """.trimIndent() + "\n",
        )

        PerformanceTuner.apply(dir, "LEAF", PerformanceProfile.Cool)

        val props = ServerProperties.read(File(dir, "server.properties"))
        assertEquals("6", props["view-distance"])
        assertEquals("4", props["simulation-distance"])

        val bukkit = File(dir, "bukkit.yml").readText()
        assertTrue("# Keep this comment" in bukkit)
        assertTrue("  monsters: 35" in bukkit)
        assertTrue("  animals: 6" in bukkit)
        assertTrue("  water-animals: 5" in bukkit)

        val spigot = File(dir, "spigot.yml").readText()
        assertTrue("      animals: 16" in spigot)
        assertTrue("      monsters: 24" in spigot)
    }

    @Test
    fun `Gamerules reads and writes level_dat offline`() {
        val dir = Files.createTempDirectory("gamerules").toFile()
        val world = File(dir, "world").apply { mkdirs() }
        val levelDat = File(world, "level.dat")
        Nbt.write(
            levelDat,
            linkedMapOf(
                "Data" to linkedMapOf(
                    "GameRules" to linkedMapOf(
                        "keepInventory" to "false",
                        "mobGriefing" to "true",
                        "playersSleepingPercentage" to "100",
                    ),
                ),
            ),
        )

        val before = Gamerules.read(dir)
        assertTrue(before.available)
        assertFalse(before.keepInventory)
        assertTrue(before.mobGriefing)
        assertEquals(100, before.playersSleepingPercentage)

        assertTrue(Gamerules.writeOffline(dir, mapOf("keepInventory" to "true", "playersSleepingPercentage" to "0")))
        val after = Gamerules.read(dir)
        assertTrue(after.keepInventory)
        assertEquals(0, after.playersSleepingPercentage)
    }

    @Test
    fun `prioritizeSoftwareCategories puts Leaf and Paper first without duplicates`() {
        fun t(name: String) = SoftwareType(name = name)
        val raw = linkedMapOf(
            "recommended" to linkedMapOf("VANILLA" to t("Vanilla"), "PAPER" to t("Paper"), "FABRIC" to t("Fabric"), "FORGE" to t("Forge")),
            "established" to linkedMapOf("PURPUR" to t("Purpur"), "LEAF" to t("Leaf"), "SPIGOT" to t("Spigot")),
            "experimental" to linkedMapOf("FOLIA" to t("Folia")),
        )
        val ordered = prioritizeSoftwareCategories(raw)
        assertEquals("recommended", ordered.first().first)
        assertEquals(listOf("LEAF", "PAPER", "PURPUR", "FABRIC", "VANILLA"), ordered.first().second.keys.toList())
        val allIds = ordered.flatMap { it.second.keys }
        assertEquals(allIds.distinct().size, allIds.size)
        assertTrue("FORGE" in allIds)
        assertTrue("SPIGOT" in allIds)
        assertTrue("FOLIA" in allIds)
    }

    @Test
    fun `PropertiesViewModel categorizes common server properties`() {
        assertEquals(PropertyCategory.Gameplay, PropertiesViewModel.categorize("difficulty"))
        assertEquals(PropertyCategory.World, PropertiesViewModel.categorize("spawn-protection"))
        assertEquals(PropertyCategory.Access, PropertiesViewModel.categorize("online-mode"))
        assertEquals(PropertyCategory.Performance, PropertiesViewModel.categorize("view-distance"))
        assertEquals(PropertyCategory.Advanced, PropertiesViewModel.categorize("rcon.port"))
    }

    @Test
    fun `ConfigDocument parses, updates, and validates BlueMap HOCON conf files`() {
        val hocon = """
            # BlueMap core configuration
            accept-download: true
            data: "bluemap"
            // Render thread count
            render-thread-count: -1
            resource-extensions: [
              "zip"
              "jar"
            ]
            log: {
              file: "bluemap/logs/debug.log"
              append: false
            }
        """.trimIndent() + "\n"

        assertNull(ConfigDocument.validate(hocon, "core.conf"))
        val fields = ConfigDocument.parse(hocon, "core.conf")
        val byPath = fields.associateBy { it.path }

        assertEquals(ConfigValueKind.Bool(true), byPath.getValue("accept-download").kind)
        assertEquals("BlueMap core configuration", byPath.getValue("accept-download").comment)
        assertEquals(ConfigValueKind.Text("bluemap"), byPath.getValue("data").kind)
        assertEquals(ConfigValueKind.Number("-1", decimal = false), byPath.getValue("render-thread-count").kind)
        assertEquals("Render thread count", byPath.getValue("render-thread-count").comment)
        assertEquals(ConfigValueKind.ListItems(listOf("zip", "jar")), byPath.getValue("resource-extensions").kind)
        assertEquals("Log", byPath.getValue("log.file").section)
        assertEquals(ConfigValueKind.Text("bluemap/logs/debug.log"), byPath.getValue("log.file").kind)
        assertEquals(ConfigValueKind.Bool(false), byPath.getValue("log.append").kind)

        val updated1 = ConfigDocument.update(hocon, "core.conf", byPath.getValue("render-thread-count"), ConfigValueKind.Number("2", decimal = false))
        assertTrue("render-thread-count: 2" in updated1)
        assertTrue("# BlueMap core configuration" in updated1)

        val fields2 = ConfigDocument.parse(updated1, "core.conf").associateBy { it.path }
        val updated2 = ConfigDocument.update(updated1, "core.conf", fields2.getValue("log.append"), ConfigValueKind.Bool(true))
        assertTrue("  append: true" in updated2)

        val fields3 = ConfigDocument.parse(updated2, "core.conf").associateBy { it.path }
        val updated3 = ConfigDocument.update(updated2, "core.conf", fields3.getValue("resource-extensions"), ConfigValueKind.ListItems(listOf("zip", "jar", "mrpack")))
        assertTrue("\"mrpack\"" in updated3)
        assertNull(ConfigDocument.validate(updated3, "core.conf"))
        assertNotNull(ConfigDocument.validate("log: {\n  append: false\n", "core.conf"))
    }

    @Test
    fun `ConfigDocument filterFields matches label, key, section, comment, and value`() {
        val hocon = """
            # How many render threads to use
            render-thread-count: 2
            log: {
              file: "bluemap/logs/debug.log"
              append: false
            }
        """.trimIndent() + "\n"
        val fields = ConfigDocument.parse(hocon, "core.conf")

        assertEquals(listOf("render-thread-count"), ConfigDocument.filterFields(fields, "threads").map { it.path })
        assertEquals(listOf("log.file"), ConfigDocument.filterFields(fields, "debug.log").map { it.path })
        assertEquals(listOf("log.file", "log.append"), ConfigDocument.filterFields(fields, "log").map { it.path })
        assertEquals(listOf("log.append"), ConfigDocument.filterFields(fields, "false").map { it.path })
    }

    @Test
    fun `FileSearcher searches current folder by filename, key-value content, or both`() {
        val root = Files.createTempDirectory("file-search").toFile()
        try {
            val bm = File(root, "plugins/BlueMap").apply { mkdirs() }
            File(bm, "core.conf").writeText("accept-download: true\nrender-thread-count: 1\n")
            File(bm, "webserver.conf").writeText("port: 8100\nwebroot: \"bluemap/web\"\n")
            File(root, "server.properties").writeText("server-port=25565\n")

            val exts = setOf("conf", "properties", "yml")
            val byName = FileSearcher.search(bm, root, "webserver", FileSearchMode.Name, exts)
            assertEquals(listOf("plugins/BlueMap/webserver.conf"), byName.map { it.relativePath })
            assertTrue(byName.first().snippets.isEmpty())

            val byKey = FileSearcher.search(bm, root, "8100", FileSearchMode.Content, exts)
            assertEquals(listOf("plugins/BlueMap/webserver.conf"), byKey.map { it.relativePath })
            assertEquals(1, byKey.first().snippets.first().line)
            assertTrue("port: 8100" in byKey.first().snippets.first().text)

            // Scoped to plugins/BlueMap -> must not include server.properties from root
            val byBoth = FileSearcher.search(bm, root, "port", FileSearchMode.Both, exts)
            assertEquals(listOf("plugins/BlueMap/webserver.conf"), byBoth.map { it.relativePath })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `ScheduleMatcher evaluates weekday bitmasks and countdown steps`() {
        assertTrue(ScheduleMatcher.matchesDay(ScheduleEntity.ALL_DAYS, Calendar.MONDAY))
        assertTrue(ScheduleMatcher.matchesDay(ScheduleEntity.WEEKDAYS, Calendar.FRIDAY))
        assertFalse(ScheduleMatcher.matchesDay(ScheduleEntity.WEEKDAYS, Calendar.SATURDAY))
        assertTrue(ScheduleMatcher.matchesDay(ScheduleEntity.WEEKEND, Calendar.SUNDAY))
        assertFalse(ScheduleMatcher.matchesDay(ScheduleEntity.WEEKEND, Calendar.WEDNESDAY))

        assertTrue(ScheduleMatcher.countdownSteps(0).isEmpty())
        assertEquals(listOf(30 to 20_000L, 10 to 10_000L), ScheduleMatcher.countdownSteps(30))
        assertEquals(listOf(60 to 30_000L, 30 to 20_000L, 10 to 10_000L), ScheduleMatcher.countdownSteps(60))
        assertEquals(listOf(300 to 240_000L, 60 to 30_000L, 30 to 20_000L, 10 to 10_000L), ScheduleMatcher.countdownSteps(300))
    }
}
