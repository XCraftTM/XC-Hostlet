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

    private val _barTabs = MutableStateFlow((prefs.getString("bar", null) ?: DEFAULT_BAR).split(',').filter { it.isNotBlank() })
    /** Names of the tabs between Console and More in the server screen's bottom bar. */
    val barTabs: StateFlow<List<String>> = _barTabs

    fun setBarTabs(tabs: List<String>) {
        val clean = tabs.distinct().take(MAX_BAR)
        prefs.edit().putString("bar", clean.joinToString(",")).apply()
        _barTabs.value = clean
    }

    companion object {
        const val DEFAULT_BAR = "Players,Content,Files"
        const val MAX_BAR = 3
    }
}
