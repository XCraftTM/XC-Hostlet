package dev.xcrafttm.hostlet

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.xcrafttm.hostlet.web.Dashboard
import javax.inject.Inject

@HiltAndroidApp
class HostletApp : Application(), coil3.SingletonImageLoader.Factory {
    @Inject lateinit var dashboard: Dashboard
    /** Created with the app, so the software list and its icons are refreshed in the background. */
    @Inject lateinit var catalog: dev.xcrafttm.hostlet.servers.SoftwareCatalog

    /**
     * Pictures (software icons, plugin icons, player heads) are kept in the app's files rather
     * than its cache, which Android may empty at any time: what was shown once is there again
     * at once and without a connection.
     */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context)
            .diskCache { coil3.disk.DiskCache.Builder().directory(java.io.File(filesDir, "images").apply { mkdirs() }.absolutePath.let { okio.Path.Companion.run { it.toPath() } }).maxSizeBytes(200L * 1024 * 1024).build() }
            .build()

    override fun onCreate() {
        super.onCreate()
        dashboard.restore()
    }
}
