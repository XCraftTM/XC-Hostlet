package dev.xcrafttm.hostlet.ui.settings

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerSettingsRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.server.JvmArgs
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.ServerProcess
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsForm(
    val original: ServerEntity? = null,
    val name: String = "",
    val memoryMb: Int = 1024,
    val port: String = "",
    val preset: JvmFlagPreset = JvmFlagPreset.Aikar,
    val customFlags: String = "",
    val serverArgs: String = "",
    val stopCommand: String = ServerProcess.DEFAULT_STOP,
    val autoRestart: Boolean = true,
    val autoUpdate: Boolean = false,
    val eula: Boolean = false,
    val portTaken: Boolean = false,
    val saved: Boolean = false,
) {
    val portValue get() = port.toIntOrNull()?.takeIf { it in 1024..65535 }
    val flagsError get() = JvmArgs.validateCustom(JvmArgs.split(customFlags))
    val valid get() = original != null && name.isNotBlank() && portValue != null && !portTaken && flagsError == null
    val changed get() = original != null && apply(original) != original

    fun apply(s: ServerEntity) = s.copy(
        name = name.trim(), memoryMb = memoryMb, port = portValue ?: s.port, jvmPreset = preset.name,
        customJvmFlags = customFlags.trim(), serverArgs = serverArgs.trim(),
        stopCommand = stopCommand.ifBlank { ServerProcess.DEFAULT_STOP }, autoRestart = autoRestart, autoUpdate = autoUpdate,
        eulaAccepted = eula,
    )
}

@HiltViewModel
class ServerSettingsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
    system: dev.xcrafttm.hostlet.servers.SystemMonitor,
) : ViewModel() {
    val id = savedState.toRoute<ServerSettingsRoute>().id
    private val _form = MutableStateFlow(SettingsForm())
    val form: StateFlow<SettingsForm> = _form
    val running get() = manager.isRunning(id)

    val deviceMb: Int = system.totalMb
    val availableMb: Int = system.availableMb
    /** What is free right now; the value the server already has stays selectable. */
    val maxMemoryMb: Int get() = maxOf(freeMaxMb, _form.value.original?.memoryMb ?: 0)
    private val freeMaxMb = system.maxServerMemoryMb()

    init {
        viewModelScope.launch {
            val s = dao.get(id) ?: return@launch
            _form.value = SettingsForm(
                original = s, name = s.name, memoryMb = s.memoryMb, port = s.port.toString(),
                preset = runCatching { JvmFlagPreset.valueOf(s.jvmPreset) }.getOrDefault(JvmFlagPreset.Aikar),
                customFlags = s.customJvmFlags, serverArgs = s.serverArgs, stopCommand = s.stopCommand,
                autoRestart = s.autoRestart, autoUpdate = s.autoUpdate, eula = s.eulaAccepted,
            )
        }
    }

    fun update(f: (SettingsForm) -> SettingsForm) {
        _form.update { f(it).copy(saved = false) }
        viewModelScope.launch {
            val port = _form.value.portValue
            val taken = port != null && dao.all().any { it.id != id && it.port == port }
            _form.update { it.copy(portTaken = taken) }
        }
    }

    fun save() = viewModelScope.launch {
        val f = _form.value
        val original = f.original ?: return@launch
        if (!f.valid) return@launch
        val updated = f.apply(original)
        dao.update(updated)
        _form.update { it.copy(original = updated, saved = true) }
    }
}
