package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.data.ScheduleAction
import dev.xcrafttm.hostlet.data.ScheduleDao
import dev.xcrafttm.hostlet.data.ScheduleEntity
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutomationViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val dao: ServerDao,
    private val schedules: ScheduleDao,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    val tasks = schedules.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun server(change: (ServerEntity) -> ServerEntity) = viewModelScope.launch { dao.get(id)?.let { dao.update(change(it)) } }
    fun setAutoRestart(on: Boolean) = server { it.copy(autoRestart = on) }
    fun setSleep(minutes: Int) = server { it.copy(sleepMinutes = minutes) }
    fun setNotifyJoins(on: Boolean) = server { it.copy(notifyJoins = on) }
    fun setStartOnBoot(on: Boolean) = server { it.copy(startOnBoot = on) }

    fun add(task: ScheduleEntity) = viewModelScope.launch { schedules.insert(task.copy(serverId = id)) }
    fun setEnabled(task: ScheduleEntity, on: Boolean) = viewModelScope.launch { schedules.update(task.copy(enabled = on)) }
    fun delete(task: ScheduleEntity) = viewModelScope.launch { schedules.delete(task.id) }
}

private val INTERVALS = listOf(15, 30, 60, 120, 180, 360, 720)
private val SLEEP_AFTER = listOf(5, 10, 15, 30, 60)

@Composable
private fun minutes(m: Int): String = if (m < 60) stringResource(R.string.minutes_short, m) else stringResource(R.string.hours_short, m / 60)

@Composable
private fun actionLabel(a: ScheduleAction) = stringResource(
    when (a) {
        ScheduleAction.Restart -> R.string.task_restart
        ScheduleAction.Save -> R.string.task_save
        ScheduleAction.Backup -> R.string.task_backup
        ScheduleAction.Announce -> R.string.task_announce
        ScheduleAction.Command -> R.string.task_command
    },
)

@Composable
private fun SwitchRow(title: String, help: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** What the server does on its own: restart after a crash, sleep, notifications, scheduled tasks. */
@Composable
internal fun AutomationTab(s: ServerEntity, vm: AutomationViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    var add by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val sleepOptions: @Composable () -> Unit = {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SLEEP_AFTER.forEach { m -> FilterChip(selected = s.sleepMinutes == m, onClick = { vm.setSleep(m) }, label = { Text(stringResource(R.string.sleep_after, minutes(m))) }) }
            }
        }
        dev.xcrafttm.hostlet.ui.common.Grouped {
            row { SwitchRow(stringResource(R.string.auto_restart), stringResource(R.string.auto_restart_help), s.autoRestart, vm::setAutoRestart) }
            row { SwitchRow(stringResource(R.string.boot_title), stringResource(R.string.boot_help), s.startOnBoot, vm::setStartOnBoot) }
            if (!s.proxy) {
                row { SwitchRow(stringResource(R.string.sleep_title), stringResource(R.string.sleep_help), s.sleepMinutes > 0) { vm.setSleep(if (it) 10 else 0) } }
                if (s.sleepMinutes > 0) row { sleepOptions() }
                row { SwitchRow(stringResource(R.string.notify_joins_title), stringResource(R.string.notify_joins_help), s.notifyJoins, vm::setNotifyJoins) }
            }
        }
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.tasks_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.tasks_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                tasks.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(actionLabel(t.action) + if (t.text.isNotBlank()) ": ${t.text}" else "", style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                            Text(
                                (if (t.everyMinutes > 0) stringResource(R.string.task_every, minutes(t.everyMinutes)) else stringResource(R.string.task_daily, "%02d:%02d".format(t.atMinute / 60, t.atMinute % 60))) +
                                    if (t.skipEmpty) " · " + stringResource(R.string.task_skip_empty_short) else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = t.enabled, onCheckedChange = { vm.setEnabled(t, it) })
                        IconButton(onClick = { vm.delete(t) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    }
                }
                TextButton(onClick = { add = true }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.task_add)) }
            }
        }
    }
    if (add) TaskDialog(proxy = s.proxy, onDismiss = { add = false }) { vm.add(it); add = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDialog(proxy: Boolean, onDismiss: () -> Unit, onAdd: (ScheduleEntity) -> Unit) {
    // A proxy has no world to save and no chat of its own.
    val actions = if (proxy) listOf(ScheduleAction.Restart, ScheduleAction.Backup, ScheduleAction.Command) else ScheduleAction.entries
    var action by remember { mutableStateOf(ScheduleAction.Restart) }
    var text by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf(true) }
    var every by remember { mutableStateOf(360) }
    var skipEmpty by remember { mutableStateOf(false) }
    val time = rememberTimePickerState(initialHour = 4, initialMinute = 0, is24Hour = true)
    val needsText = action == ScheduleAction.Announce || action == ScheduleAction.Command
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.task_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { a -> FilterChip(selected = action == a, onClick = { action = a }, label = { Text(actionLabel(a)) }) }
                }
                if (needsText) OutlinedTextField(
                    value = text, onValueChange = { text = it.take(200) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(if (action == ScheduleAction.Announce) R.string.task_text_announce else R.string.task_text_command)) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = daily, onClick = { daily = true }, label = { Text(stringResource(R.string.task_when_daily)) })
                    FilterChip(selected = !daily, onClick = { daily = false }, label = { Text(stringResource(R.string.task_when_interval)) })
                }
                if (daily) TimeInput(state = time)
                else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    INTERVALS.forEach { m -> FilterChip(selected = every == m, onClick = { every = m }, label = { Text(minutes(m)) }) }
                }
                Row(Modifier.fillMaxWidth().clickable { skipEmpty = !skipEmpty }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = skipEmpty, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.task_skip_empty))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !needsText || text.isNotBlank(),
                onClick = {
                    onAdd(ScheduleEntity(serverId = 0, action = action, text = if (needsText) text.trim() else "", everyMinutes = if (daily) 0 else every, atMinute = time.hour * 60 + time.minute, skipEmpty = skipEmpty))
                },
            ) { Text(stringResource(R.string.task_add_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
