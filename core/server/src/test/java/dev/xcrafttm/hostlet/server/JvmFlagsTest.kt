package dev.xcrafttm.hostlet.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JvmFlagsTest {
    @Test
    fun presetsOmitAlwaysPreTouchAndScaleRegionSize() {
        val smallAikar = JvmFlagPreset.Aikar.flags(2048)
        assertFalse(smallAikar.any { "AlwaysPreTouch" in it })
        assertTrue("-XX:G1HeapRegionSize=4M" in smallAikar)

        val largeAikar = JvmFlagPreset.Aikar.flags(4096)
        assertTrue("-XX:G1HeapRegionSize=8M" in largeAikar)

        val velocity = JvmFlagPreset.Velocity.flags(1024)
        assertFalse(velocity.any { "AlwaysPreTouch" in it })
        assertTrue("-XX:+UseG1GC" in velocity)
        assertTrue(JvmFlagPreset.None.flags(2048).isEmpty())
    }

    @Test
    fun defaultPresetMatchesSoftwareRole() {
        assertEquals(JvmFlagPreset.Velocity, JvmFlagPreset.defaultFor("velocity"))
        assertEquals(JvmFlagPreset.Velocity, JvmFlagPreset.defaultFor("BUNGEECORD"))
        assertEquals(JvmFlagPreset.Velocity, JvmFlagPreset.defaultFor("Waterfall"))
        assertEquals(JvmFlagPreset.Aikar, JvmFlagPreset.defaultFor("PAPER"))
        assertEquals(JvmFlagPreset.Aikar, JvmFlagPreset.defaultFor("FABRIC"))
    }

    @Test
    fun splitRespectsQuotesAndWhitespace() {
        assertEquals(
            listOf("-Dname=hello world", "-Dother=single quoted", "-XX:+UseZGC"),
            JvmArgs.split("  -Dname=\"hello world\"  -Dother='single quoted'  -XX:+UseZGC "),
        )
        assertTrue(JvmArgs.split("   ").isEmpty())
    }

    @Test
    fun validateCustomRejectsManagedAndNonFlagTokens() {
        assertNull(JvmArgs.validateCustom(listOf("-XX:+UseZGC", "-Dfoo=bar")))
        assertNotNull(JvmArgs.validateCustom(listOf("-Xmx4G")))
        assertNotNull(JvmArgs.validateCustom(listOf("-Xms1G")))
        assertNotNull(JvmArgs.validateCustom(listOf("-jar")))
        assertNotNull(JvmArgs.validateCustom(listOf("-Djavax.net.ssl.trustStore=/tmp/x")))
        assertNotNull(JvmArgs.validateCustom(listOf("server.jar")))
    }

    @Test
    fun jvmBuildsMemoryBasePresetAndCustomFlags() {
        val args = JvmArgs.jvm(JvmSettings(memoryMb = 2048, preset = JvmFlagPreset.None, customJvmFlags = "-Dfoo=1"))
        assertEquals("-Xms512M", args[0])
        assertEquals("-Xmx2048M", args[1])
        assertTrue(args.containsAll(JvmArgs.base))
        assertEquals("-Dfoo=1", args.last())

        val tiny = JvmArgs.jvm(JvmSettings(memoryMb = 256, preset = JvmFlagPreset.None))
        assertEquals("-Xms256M", tiny[0])
        assertEquals("-Xmx256M", tiny[1])
    }
}
