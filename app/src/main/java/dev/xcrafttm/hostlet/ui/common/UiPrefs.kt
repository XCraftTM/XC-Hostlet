package dev.xcrafttm.hostlet.ui.common

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** App-wide UI choices (not per server). */
@Singleton
class UiPrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    private val _barTabs = MutableStateFlow((prefs.getString("bar2", null) ?: DEFAULT_BAR).split(',').filter { it.isNotBlank() })
    /** Names of the tabs between Console and More in the server screen's bottom bar. */
    val barTabs: StateFlow<List<String>> = _barTabs

    fun setBarTabs(tabs: List<String>) {
        val clean = tabs.distinct().take(MAX_BAR)
        prefs.edit().putString("bar2", clean.joinToString(",")).apply()
        _barTabs.value = clean
    }

    private val _scale = MutableStateFlow(prefs.getFloat("scale", DEFAULT_SCALE))
    /** Size of the whole interface relative to Material's defaults. */
    val scale: StateFlow<Float> = _scale

    fun setScale(scale: Float) {
        prefs.edit().putFloat("scale", scale).apply()
        _scale.value = scale
    }

    private val _language = MutableStateFlow(prefs.getString("language", "") ?: "")
    /** Language tag of the app ("de", "en"), or "" to follow the phone. */
    val language: StateFlow<String> = _language

    fun setLanguage(tag: String) {
        prefs.edit().putString("language", tag).apply()
        _language.value = tag
    }

    // Installations that already have servers never see the first-start pages.
    private val _onboarded = MutableStateFlow(
        prefs.getBoolean("onboarded", false) || java.io.File(context.filesDir, "servers").list()?.isNotEmpty() == true,
    )
    /** Whether the first-start pages were seen (or skipped). */
    val onboarded: StateFlow<Boolean> = _onboarded

    fun setOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply()
        _onboarded.value = true
    }

    companion object {
        const val DEFAULT_SCALE = 0.9f
        /** Selectable sizes, smallest first. */
        val SCALES = listOf(0.82f, 0.86f, 0.9f, 0.95f, 1f)

        /** The stored language without the injected instance (the activity needs it before Hilt is ready). */
        fun language(context: Context): String = context.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("language", "") ?: ""

        const val DEFAULT_BAR = "Players,Content,Files,Worlds,Map,Gameplay,Stats,Network,Automation,Backups"
        const val MAX_BAR = 10
    }
}
