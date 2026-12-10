package dev.xcrafttm.hostlet.tunnel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayTest {
    @Test
    fun cleanNameNormalizesFreeText() {
        assertEquals("my-cool-server", Gateway.cleanName("  My Cool_Server!!  "))
        assertEquals("a-b", Gateway.cleanName("---A---B---"))
        assertEquals(32, Gateway.cleanName("a".repeat(50)).length)
    }

    @Test
    fun validNameEnforcesLengthAndCharacters() {
        assertTrue(Gateway.validName("erik"))
        assertTrue(Gateway.validName("srv-01"))
        assertFalse(Gateway.validName("ab"))
        assertFalse(Gateway.validName("a".repeat(33)))
        assertFalse(Gateway.validName("Upper"))
        assertFalse(Gateway.validName("-leading"))
        assertFalse(Gateway.validName("trailing-"))
        assertFalse(Gateway.validName("double--dash"))
    }

    @Test
    fun gatewayTunnelPrefersSharedBedrockPortAndStripsPortFromHost() {
        val withShared = GatewayTunnel(
            name = "smp",
            connected = true,
            address = "smp.srv.example.dev:25565",
            forwards = mapOf(Gateway.BEDROCK to 26004),
            sharedBedrockPort = 19132,
        )
        assertEquals("smp.srv.example.dev", withShared.host)
        assertEquals(19132, withShared.bedrockPort)

        val withoutShared = withShared.copy(sharedBedrockPort = 0)
        assertEquals(26004, withoutShared.bedrockPort)
    }
}
