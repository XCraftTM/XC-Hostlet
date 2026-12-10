package dev.xcrafttm.hostlet.mcjars

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftwareInfoTest {
    @Test
    fun classifiesRolesForksAndCompatibility() {
        val paper = Software.info(
            "PAPER",
            SoftwareType(name = "Paper", categories = listOf("plugins"), compatibility = listOf("paper", "spigot")),
        )
        assertEquals(SoftwareRole.Server, paper.role)
        assertEquals("Spigot", paper.fork)
        assertEquals(listOf("Paper", "Spigot"), paper.plugins)
        assertTrue(paper.mods.isEmpty())
        assertTrue(SoftwareTag.Performance in paper.tags)

        val hybrid = Software.info(
            "MOHIST",
            SoftwareType(name = "Mohist", categories = listOf("modded", "plugins"), compatibility = listOf("forge", "spigot")),
        )
        assertEquals(listOf("Forge"), hybrid.mods)
        assertEquals(listOf("Spigot"), hybrid.plugins)

        val sponge = Software.info(
            "SPONGEVANILLA",
            SoftwareType(name = "SpongeVanilla", categories = listOf("modded"), compatibility = listOf("sponge")),
        )
        assertTrue(sponge.mods.isEmpty())
        assertEquals(listOf("Sponge"), sponge.plugins)
    }

    @Test
    fun detectsProxiesWithOrWithoutTypeMetadata() {
        assertTrue(Software.isProxy("VELOCITY", null))
        assertTrue(Software.isProxy("bungeecord", null))
        assertFalse(Software.isProxy("PAPER", null))
        assertTrue(Software.isProxy("CUSTOM", SoftwareType(name = "Custom", categories = listOf("proxy"))))
        assertEquals(
            SoftwareRole.Limbo,
            Software.info("NANOLIMBO", SoftwareType(name = "NanoLimbo", categories = listOf("limbo"))).role,
        )
        assertTrue(Software.isLimbo("NANOLIMBO"))
        assertTrue(Software.isLimbo("LOOHP_LIMBO"))
        assertFalse(Software.isLimbo("LEAF"))
    }
}
