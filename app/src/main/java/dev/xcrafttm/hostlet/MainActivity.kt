package dev.xcrafttm.hostlet

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.ui.common.UiPrefs
import dev.xcrafttm.hostlet.ui.theme.HostletTheme
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var manager: ServerManager
    @Inject lateinit var uiPrefs: UiPrefs

    /** Before Android 13 the app's own language is applied here; newer versions do it themselves. */
    override fun attachBaseContext(base: Context) {
        val tag = UiPrefs.language(base)
        if (Build.VERSION.SDK_INT >= 33 || tag.isEmpty()) return super.attachBaseContext(base)
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            val scale by uiPrefs.scale.collectAsStateWithLifecycle()
            val onboarded by uiPrefs.onboarded.collectAsStateWithLifecycle()
            var createFirst by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            HostletTheme(scale) {
                if (onboarded) HostletNavHost(openCreate = createFirst)
                else dev.xcrafttm.hostlet.ui.onboarding.OnboardingScreen { create -> createFirst = create; uiPrefs.setOnboarded() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** App shortcuts ("Start <server>") arrive here. */
    private fun handle(intent: Intent?) {
        if (intent?.action != ACTION_START) return
        val id = intent.getLongExtra(EXTRA_SERVER, -1)
        if (id >= 0) manager.requestStart(id)
        intent.action = null
    }

    companion object {
        const val ACTION_START = "dev.xcrafttm.hostlet.START"
        const val EXTRA_SERVER = "server"

        /** Switches the app's language ("" follows the phone) and shows it at once. */
        fun applyLanguage(activity: android.app.Activity, tag: String) {
            if (Build.VERSION.SDK_INT >= 33) {
                activity.getSystemService(LocaleManager::class.java).applicationLocales =
                    if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            } else activity.recreate()
        }
    }
}
