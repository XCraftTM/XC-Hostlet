package dev.xcrafttm.hostlet

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.xcrafttm.hostlet.web.Dashboard
import javax.inject.Inject

@HiltAndroidApp
class HostletApp : Application() {
    @Inject lateinit var dashboard: Dashboard

    override fun onCreate() {
        super.onCreate()
        dashboard.restore()
    }
}
