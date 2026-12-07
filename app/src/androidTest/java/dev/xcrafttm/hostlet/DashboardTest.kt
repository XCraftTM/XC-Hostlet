package dev.xcrafttm.hostlet

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import dev.xcrafttm.hostlet.web.DashboardAccess
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Manual check of the web dashboard: switches it on for `seconds` (default 60) and reports its
 * port and code as instrumentation status (run with -r), so it can be opened from a computer.
 * Leaves it as it was.
 *
 * am instrument -w -r -e class dev.xcrafttm.hostlet.DashboardTest dev.xcrafttm.hostlet.test/androidx.test.runner.AndroidJUnitRunner
 */
class DashboardTest {
    @Test
    fun serves() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val seconds = InstrumentationRegistry.getArguments().getString("seconds")?.toLongOrNull() ?: 60
        val dashboard = EntryPointAccessors.fromApplication(instrumentation.targetContext.applicationContext, DashboardAccess::class.java).dashboard()
        val was = dashboard.state.value.enabled
        dashboard.setEnabled(true)
        try {
            val state = dashboard.state.value
            assertTrue("dashboard did not start", state.enabled)
            instrumentation.sendStatus(0, Bundle().apply { putString("dashboard", "${state.port} ${state.code}") })
            Thread.sleep(seconds * 1000)
        } finally {
            dashboard.setEnabled(was)
        }
    }
}
