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
        assertNull(join.find("[12:00:00 INFO]: <Bob> Alice joined the game"))
        assertNull(join.find("[12:00:00 INFO]: [Not Secure] <Bob> System chat: Alice joined the game"))
    }

    @Test
    fun platformsFollowTheSoftware() {
        assertEquals(Platform.Bukkit, Platform.of("LEAF"))
        assertEquals(Platform.Velocity, Platform.of("VELOCITY"))
        assertEquals(Platform.Fabric, Platform.of("FABRIC"))
        assertEquals(Platform.Other, Platform.of("VANILLA"))
    }
}
