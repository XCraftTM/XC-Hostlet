package dev.xcrafttm.hostlet

import dev.xcrafttm.hostlet.content.PackIndex
import dev.xcrafttm.hostlet.servers.Diagnosis
import dev.xcrafttm.hostlet.servers.Platform
import dev.xcrafttm.hostlet.servers.Problem
import dev.xcrafttm.hostlet.ui.detail.Suggest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Logic that needs no device. */
class LogicTest {
    @Test
    fun diagnosisFindsTheNewestKnownProblem() {
        val console = listOf(
            "[12:00:00 INFO]: Starting minecraft server version 1.21",
            "[12:00:01 ERROR]: Could not load 'plugins/Broken-1.0.jar' in folder 'plugins'",
            "[12:00:02 WARN]: **** FAILED TO BIND TO PORT!",
            "[12:00:02 INFO]: Stopping server",
        )
        val p = Diagnosis.find(console)!!
        assertEquals(R.string.problem_port, p.text)
        assertEquals(Problem.Fix.Settings, p.fix)
        assertEquals("Broken-1.0.jar", Diagnosis.find(console.take(2))!!.detail)
        assertNull(Diagnosis.find(listOf("[12:00:00 INFO]: Done (5.1s)! For help, type \"help\"")))
    }

    @Test
    fun suggestionsCompleteCommandsArgumentsAndPlayers() {
        val online = setOf("Alice", "Bob")
        assertTrue(Suggest.complete("whi", online).any { it.second == "whitelist " })
        assertEquals(listOf("add" to "whitelist add "), Suggest.complete("whitelist a", online))
        assertEquals(listOf("Alice" to "whitelist add Alice "), Suggest.complete("whitelist add A", online))
        assertEquals(listOf("Bob" to "kick Bob "), Suggest.complete("kick B", online))
        assertTrue(Suggest.complete("", online).isEmpty())
        assertTrue(Suggest.complete("say hello w", online).isEmpty())
    }

    @Test
    fun packIndexNamesSoftwareAndVersion() {
        val json = Json { ignoreUnknownKeys = true }
        val index = json.decodeFromString<PackIndex>(
            """{"formatVersion":1,"game":"minecraft","name":"Pack","files":[{"path":"mods/a.jar","downloads":["https://cdn.modrinth.com/a.jar"],"env":{"client":"required","server":"unsupported"},"fileSize":3}],"dependencies":{"minecraft":"1.20.1","forge":"47.4.10"}}""",
        )
        assertEquals("1.20.1", index.minecraft)
        assertEquals("FORGE" to "47.4.10", index.loader)
        assertEquals("unsupported", index.files.single().env["server"])
    }

    @Test
    fun joinLinesOfDifferentServersAreRecognized() {
        val join = dev.xcrafttm.hostlet.servers.Automation.JOIN
        assertEquals("XCraftTM", join.find("[15:08:08 INFO]: System chat: XCraftTM joined the game")!!.groupValues[1])
        assertEquals("Bob", join.find("[12:00:00] [Server thread/INFO]: Bob joined the game")!!.groupValues[1])
        assertEquals(".Steve", join.find("[12:00:00 INFO]: .Steve joined the game")!!.groupValues[1])
        // Pumpkin
        assertEquals("Bob", join.find("17:14:30  INFO Bob joined the game")!!.groupValues[1])
        assertNull(join.find("17:14:30  INFO <Bob> Alice joined the game"))
        assertNull(join.find("[12:00:00 INFO]: <Bob> Alice joined the game"))
        assertNull(join.find("[12:00:00 INFO]: [Not Secure] <Bob> System chat: Alice joined the game"))
    }

    @Test
    fun pumpkinConfigKeepsTheRestOfTheFile() {
        val file = java.io.File.createTempFile("pumpkin", ".toml")
        file.writeText("seed = \"1\"\n[networking.java]\nenabled = true\naddress = \"0.0.0.0:25565\"\nmotd = \"x\"\n[networking.bedrock]\nenabled = true\n")
        dev.xcrafttm.hostlet.servers.Pumpkin.configure(file, mapOf(
            "networking.java" to mapOf("address" to "\"0.0.0.0:25570\""),
            "networking.bedrock.nethernet" to mapOf("external_ip" to "\"1.2.3.4\""),
        ))
        assertEquals("0.0.0.0:25570", dev.xcrafttm.hostlet.servers.Pumpkin.read(file, "networking.java", "address"))
        assertEquals("x", dev.xcrafttm.hostlet.servers.Pumpkin.read(file, "networking.java", "motd"))
        assertEquals("true", dev.xcrafttm.hostlet.servers.Pumpkin.read(file, "networking.bedrock", "enabled"))
        assertEquals("1.2.3.4", dev.xcrafttm.hostlet.servers.Pumpkin.read(file, "networking.bedrock.nethernet", "external_ip"))
        assertTrue(file.readText().startsWith("seed = \"1\""))
        file.delete()
    }

    @Test
    fun pumpkinPermissionRequestsAreRead() {
        val console = listOf(
            "17:21:17  INFO Starting Pumpkin 0.2.2",
            "Plugin \"PumpkinTAB\" (0.2.6) requests the following permissions:",
            "  - fs.read.data: Allows the plugin to read files within its own data folder.",
            "  - network.outbound: Allows connections.",
            "17:21:17  WARN Console readline is not available; cannot prompt for plugin \"PumpkinTAB\" permissions",
            "17:21:17  WARN Permission denied for plugin \"PumpkinTAB\", skipping loading.",
        )
        val r = dev.xcrafttm.hostlet.servers.Pumpkin.permissionRequests(console).single()
        assertEquals("PumpkinTAB", r.plugin)
        assertEquals(listOf("fs.read.data", "network.outbound"), r.permissions.map { it.first })
        val file = java.io.File.createTempFile("pumpkin", ".toml")
        dev.xcrafttm.hostlet.servers.Pumpkin.allow(file, "PumpkinTAB", r.permissions.map { it.first })
        assertTrue(file.readText().contains("[plugins.overrides.PumpkinTAB]\nallowed_permissions = [\"fs.read.data\", \"network.outbound\"]"))
        file.delete()
    }

    @Test
    fun syntaxHighlightingKeepsTheTextAndColoursIt() {
        val c = dev.xcrafttm.hostlet.ui.detail.SyntaxColors(
            androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.graphics.Color.Blue, androidx.compose.ui.graphics.Color.Green,
            androidx.compose.ui.graphics.Color.Magenta, androidx.compose.ui.graphics.Color.Red,
        )
        val yaml = "# comment\nsettings:\n  name: \"a # b\"\n  port: 25565\n"
        val out = dev.xcrafttm.hostlet.ui.detail.Syntax.highlight(yaml, "config.yml", c)
        assertEquals(yaml, out.text)
        val coloured = out.spanStyles.map { yaml.substring(it.start, it.end) to it.item.color }
        assertTrue(coloured.contains("# comment" to c.comment))
        assertTrue(coloured.contains("\"a # b\"" to c.string))
        assertTrue(coloured.contains("port" to c.key))
        assertTrue(coloured.contains("25565" to c.literal))
        assertEquals("plain", dev.xcrafttm.hostlet.ui.detail.Syntax.highlight("plain", "notes.txt", c).text)
    }

    @Test
    fun markdownBlocksAreRecognized() {
        val md = "# Title\n\nSome **bold** text\nwith a second line.\n\n<center><img src=\"https://x/y.png\" width=\"300\"></center>\n\n- one\n- two\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n```\ncode\n```\n[![badge](https://b/i.png)](https://link)"
        val blocks = dev.xcrafttm.hostlet.ui.common.MarkdownParser.parse(md)
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Heading(1, "Title"), blocks[0])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Paragraph("Some **bold** text with a second line."), blocks[1])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Image("https://x/y.png", maxWidthDp = 300), blocks[2])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Item(0, "•", "one"), blocks[3])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Table(listOf("A", "B"), listOf(listOf("1", "2"))), blocks[5])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Code("code"), blocks[6])
        assertEquals(dev.xcrafttm.hostlet.ui.common.MdBlock.Image("https://b/i.png", linkUrl = "https://link"), blocks[7])
    }

    @Test
    fun aPaperServerGetsThePaperBuild() {
        fun v(number: String, vararg loaders: String) = dev.xcrafttm.hostlet.content.ProjectVersion(id = number, projectId = "p", number = number, loaders = loaders.toList())
        val versions = listOf(v("5.30-spigot", "spigot", "bukkit"), v("5.30-paper", "paper", "purpur", "folia"), v("5.29-spigot", "spigot"), v("5.29-paper", "paper"))
        val paper = listOf("paper", "spigot", "bukkit")
        assertEquals("5.30-paper", dev.xcrafttm.hostlet.content.Modrinth.preferred(versions, paper)!!.number)
        assertEquals("5.30-spigot", dev.xcrafttm.hostlet.content.Modrinth.preferred(versions, listOf("spigot", "bukkit"))!!.number)
        assertEquals(listOf("5.30-paper", "5.30-spigot", "5.29-paper", "5.29-spigot"), dev.xcrafttm.hostlet.content.Modrinth.ordered(versions, paper).map { it.number })
        assertEquals("1.2.0", dev.xcrafttm.hostlet.content.Modrinth.preferred(listOf(v("1.2.0", "bukkit"), v("1.1.0", "paper")), paper)!!.number)
    }

    @Test
    fun platformsFollowTheSoftware() {
        assertEquals(Platform.Bukkit, Platform.of("LEAF"))
        assertEquals(Platform.Velocity, Platform.of("VELOCITY"))
        assertEquals(Platform.Fabric, Platform.of("FABRIC"))
        assertEquals(Platform.Other, Platform.of("VANILLA"))
    }

    @Test
    fun playerSavesSurviveAnEdit() {
        val file = java.io.File.createTempFile("player", ".dat")
        val data = mapOf<String, Any?>(
            "Health" to 7.5f, "foodLevel" to 12, "playerGameType" to 0, "Dimension" to "minecraft:the_nether",
            "Pos" to listOf(1.5, 64.0, -3.25), "UUID" to intArrayOf(1, 2, 3, 4), "OnGround" to 1.toByte(), "Score" to 9L,
            "Inventory" to listOf(mapOf("Slot" to 0.toByte(), "id" to "minecraft:stone", "count" to 64)),
            "EnderItems" to emptyList<Any?>(),
        )
        dev.xcrafttm.hostlet.servers.Nbt.write(file, data)
        @Suppress("UNCHECKED_CAST")
        val back = dev.xcrafttm.hostlet.servers.Nbt.read(file)!! as MutableMap<String, Any?>
        assertEquals(7.5f, back["Health"]); assertEquals(12, back["foodLevel"]); assertEquals(9L, back["Score"])
        assertEquals(listOf(1.5, 64.0, -3.25), back["Pos"])
        assertTrue((back["UUID"] as IntArray).contentEquals(intArrayOf(1, 2, 3, 4)))
        assertEquals(1.toByte(), back["OnGround"])
        // The same edits the player page makes while the server is stopped.
        back["playerGameType"] = 1; back["Health"] = 20f; back["Inventory"] = emptyList<Any?>()
        dev.xcrafttm.hostlet.servers.Nbt.write(file, back)
        val again = dev.xcrafttm.hostlet.servers.Nbt.read(file)!!
        assertEquals(1, again["playerGameType"]); assertEquals(20f, again["Health"]); assertEquals(emptyList<Any?>(), again["Inventory"])
        assertEquals("minecraft:the_nether", again["Dimension"])
        assertEquals("minecraft:stone", ((dev.xcrafttm.hostlet.servers.Nbt.read(java.io.File(file.path + ".bak"))!!["Inventory"] as List<*>)[0] as Map<*, *>)["id"])
    }

    @Test
    fun appStartCommands() {
        val apps = dev.xcrafttm.hostlet.servers.Apps
        val dir = java.nio.file.Files.createTempDirectory("app").toFile()
        // An empty folder: the usual entry file.
        assertEquals("node index.js", apps.presets(apps.NODE, dir).first().command)
        assertEquals("python main.py", apps.presets(apps.PYTHON, dir).first().command)
        assertNull(apps.installCommand(apps.NODE, dir))
        java.io.File(dir, "package.json").writeText("""{"main":"src/bot.js","scripts":{"start":"node src/bot.js","dev":"nodemon src/bot.js"}}""")
        java.io.File(dir, "src").mkdirs(); java.io.File(dir, "src/bot.js").writeText("")
        val node = apps.presets(apps.NODE, dir).map { it.command }
        assertEquals(listOf("npm run start", "node src/bot.js", "npm run dev"), node)
        assertEquals("package.json", apps.installCommand(apps.NODE, dir)!!.second)
        java.io.File(dir, "bot.py").writeText(""); java.io.File(dir, "requirements.txt").writeText("discord.py")
        assertEquals("python bot.py", apps.presets(apps.PYTHON, dir).first().command)
        assertEquals("pip install -r requirements.txt", apps.installCommand(apps.PYTHON, dir)!!.first)

        assertEquals(mapOf("TOKEN" to "a=b", "PREFIX" to "!"), apps.parseEnv("# secret\nTOKEN=a=b\n\nPREFIX = \"!\"\nbroken"))
        val server = dev.xcrafttm.hostlet.data.ServerEntity(name = "x", software = apps.PYTHON, version = "", buildName = "", buildUuid = "python", requiredJava = 0, memoryMb = 256, port = 3000, jvmPreset = "None", serverArgs = "python bot.py")
        val script = apps.script(server, dir)
        assertTrue(script.endsWith("exec python bot.py"))
        assertTrue(script.contains("pip install -r requirements.txt && touch .hostlet-deps"))
        // A command with shell syntax is not handed to exec.
        assertTrue(apps.script(server.copy(serverArgs = "cd bot && python main.py", appInstall = false), dir) == "cd bot && python main.py")
    }

    @Test
    fun gamemodeParsingAndLiveConsoleTracking() {
        val vm = dev.xcrafttm.hostlet.ui.detail.PlayersViewModel
        assertEquals(0, vm.parseGamemode("survival"))
        assertEquals(1, vm.parseGamemode("CREATIVE"))
        assertEquals(2, vm.parseGamemode("2"))
        assertEquals(3, vm.parseGamemode("Spectator"))
        assertNull(vm.parseGamemode("unknown"))

        val log = listOf(
            "[09:10:01 INFO]: Alex joined the game",
            "[09:10:05 INFO]: Set Alex's game mode to Creative Mode",
            "[09:10:08 INFO]: [Steve: Set own game mode to Spectator Mode]",
            "[09:10:12 INFO]: [Alex: Set own game mode to Adventure Mode]",
        )
        assertEquals(2, vm.liveGamemodeFrom(log, "Alex"))
        assertEquals(3, vm.liveGamemodeFrom(log, "steve"))
        assertNull(vm.liveGamemodeFrom(log, "Notch"))
    }
}
