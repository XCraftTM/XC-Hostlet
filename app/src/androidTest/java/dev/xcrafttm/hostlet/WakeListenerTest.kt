package dev.xcrafttm.hostlet

import androidx.test.platform.app.InstrumentationRegistry
import dev.xcrafttm.hostlet.servers.WakeListener
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Manual check of the sleeping server's stand-in: listens on port 25599 for `seconds` (default 40)
 * so a status ping and a login can be sent from outside; passes when a login woke it.
 *
 * am instrument -w -e class dev.xcrafttm.hostlet.WakeListenerTest dev.xcrafttm.hostlet.test/androidx.test.runner.AndroidJUnitRunner
 */
class WakeListenerTest {
    @Test
    fun loginWakes() {
        val seconds = InstrumentationRegistry.getArguments().getString("seconds")?.toLongOrNull() ?: 40
        val woke = CountDownLatch(1)
        val listener = WakeListener(25599, "Test is asleep. Join to wake it up.", "Waking up, join again in a minute.") { woke.countDown() }
        listener.start()
        try {
            assertTrue("nobody tried to join", woke.await(seconds, TimeUnit.SECONDS))
            Thread.sleep(1500)
        } finally {
            listener.close()
        }
    }
}
