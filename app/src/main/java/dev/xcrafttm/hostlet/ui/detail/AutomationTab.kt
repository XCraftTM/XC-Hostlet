package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.Automation
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.GroupRow
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.IconBadge
import dev.xcrafttm.hostlet.ui.common.Tone
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AutomationViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val dao: ServerDao,
    private val schedules: ScheduleDao,
    private val manager: ServerManager,
    private val automation: Automation,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    val tasks = schedules.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val running = manager.process(id).state.map { it == ServerState.Running }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private fun server(change: (ServerEntity) -> ServerEntity) = viewModelScope.launch { dao.get(id)?.let { dao.update(change(it)) } }
    fun setAutoRestart(on: Boolean) = server { it.copy(autoRestart = on) }
    fun setAutoUpdate(on: Boolean) = server { it.copy(autoUpdate = on) }
    fun setSleep(minutes: Int) = server { it.copy(sleepMinutes = minutes) }
    fun setNotifyJoins(on: Boolean) = server { it.copy(notifyJoins = on) }
    fun setStartOnBoot(on: Boolean) = server { it.copy(startOnBoot = on) }

    fun save(task: ScheduleEntity) = viewModelScope.launch {
        val withServer = task.copy(serverId = id)
        if (withServer.id == 0L) schedules.insert(withServer) else schedules.update(withServer)
    }

    fun setEnabled(task: ScheduleEntity, on: Boolean) = viewModelScope.launch { schedules.update(task.copy(enabled = on)) }
    fun delete(task: ScheduleEntity) = viewModelScope.launch { schedules.delete(task.id) }
    fun runNow(task: ScheduleEntity) = automation.runNow(id, task)
}

private val INTERVALS = listOf(5, 15, 30, 60, 120, 240, 360, 720, 1440)
private val SLEEP_AFTER = listOf(5, 10, 15, 30, 60)
private val WARN_CHOICES = listOf(0, 30, 60, 300)
private val KEEP_CHOICES = listOf(3, 5, 10, 20, 0)
private val QUICK_TIMES = listOf(0, 240, 720, 1080, 1320) // 00:00, 04:00, 12:00, 18:00, 22:00

@Composable
private fun minutes(m: Int): String = when {
    m < 60 -> stringResource(R.string.minutes_short, m)
    m % 60 == 0 -> stringResource(R.string.hours_short, m / 60)
    else -> "${m / 60}h ${m % 60}m"
}

private data class ActionMeta(val labelRes: Int, val descRes: Int, val icon: ImageVector, val tone: Tone)

private fun actionMeta(a: ScheduleAction): ActionMeta = when (a) {
    ScheduleAction.Restart -> ActionMeta(R.string.task_restart, R.string.task_desc_restart, Icons.Rounded.RestartAlt, Tone.Primary)
    ScheduleAction.Stop -> ActionMeta(R.string.task_stop, R.string.task_desc_stop, Icons.Rounded.StopCircle, Tone.Danger)
    ScheduleAction.Backup -> ActionMeta(R.string.task_backup, R.string.task_desc_backup, Icons.Rounded.Backup, Tone.Tertiary)
    ScheduleAction.Save -> ActionMeta(R.string.task_save, R.string.task_desc_save, Icons.Rounded.Save, Tone.Secondary)
    ScheduleAction.Announce -> ActionMeta(R.string.task_announce, R.string.task_desc_announce, Icons.Rounded.Campaign, Tone.Primary)
    ScheduleAction.Command -> ActionMeta(R.string.task_command, R.string.task_desc_command, Icons.Rounded.Terminal, Tone.Secondary)
}

@Composable
private fun daysSummary(mask: Int): String {
    val effective = if (mask <= 0) ScheduleEntity.ALL_DAYS else mask
    return when (effective) {
        ScheduleEntity.ALL_DAYS -> stringResource(R.string.task_days_every)
        ScheduleEntity.WEEKDAYS -> stringResource(R.string.task_days_weekdays)
        ScheduleEntity.WEEKEND -> stringResource(R.string.task_days_weekend)
        else -> {
            val shorts = listOf(
                R.string.day_mon_short, R.string.day_tue_short, R.string.day_wed_short,
                R.string.day_thu_short, R.string.day_fri_short, R.string.day_sat_short, R.string.day_sun_short,
            ).map { stringResource(it) }
            (0..6).filter { (effective and (1 shl it)) != 0 }.joinToString(", ") { shorts[it] }
        }
    }
}

private data class TaskPreset(
    val titleRes: Int,
    val subRes: Int,
    val template: ScheduleEntity,
)

/** What the server does on its own: crash recovery, sleep, notifications, and scheduled tasks. */
@Composable
internal fun AutomationTab(s: ServerEntity, vm: AutomationViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ScheduleEntity?>(null) }

    val presets = remember(s.proxy) {
        buildList {
            add(TaskPreset(R.string.task_preset_restart, R.string.task_preset_restart_sub, ScheduleEntity(serverId = s.id, action = ScheduleAction.Restart, everyMinutes = 0, atMinute = 240, warnSeconds = 60)))
            add(TaskPreset(R.string.task_preset_backup, R.string.task_preset_backup_sub, ScheduleEntity(serverId = s.id, action = ScheduleAction.Backup, everyMinutes = 360, keepBackups = 10, skipEmpty = true)))
            if (!s.proxy) {
                add(TaskPreset(R.string.task_preset_save, R.string.task_preset_save_sub, ScheduleEntity(serverId = s.id, action = ScheduleAction.Save, everyMinutes = 30, skipEmpty = true)))
            }
            add(TaskPreset(R.string.task_preset_stop, R.string.task_preset_stop_sub, ScheduleEntity(serverId = s.id, action = ScheduleAction.Stop, everyMinutes = 0, atMinute = 1380, warnSeconds = 60)))
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Grouped(title = stringResource(R.string.auto_behavior_title)) {
            row { GroupSwitch(stringResource(R.string.auto_restart), stringResource(R.string.auto_restart_help), s.autoRestart, icon = Icons.Rounded.RestartAlt, tone = Tone.Primary, onCheckedChange = vm::setAutoRestart) }
            row { GroupSwitch(stringResource(R.string.boot_title), stringResource(R.string.boot_help), s.startOnBoot, icon = Icons.Rounded.PowerSettingsNew, tone = Tone.Secondary, onCheckedChange = vm::setStartOnBoot) }
            if (!Pumpkin.isPumpkin(s.software) && !Apps.isApp(s.software)) {
                row { GroupSwitch(stringResource(R.string.auto_update), stringResource(R.string.auto_update_help), s.autoUpdate, icon = Icons.Rounded.SystemUpdate, tone = Tone.Tertiary, onCheckedChange = vm::setAutoUpdate) }
            }
            if (!s.proxy) {
                row { GroupSwitch(stringResource(R.string.sleep_title), stringResource(R.string.sleep_help), s.sleepMinutes > 0, icon = Icons.Rounded.Bedtime, tone = Tone.Tertiary) { vm.setSleep(if (it) 10 else 0) } }
                if (s.sleepMinutes > 0) row {
                    Choice(
                        SLEEP_AFTER, s.sleepMinutes,
                        label = { stringResource(R.string.sleep_after, minutes(it)) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        onSelect = vm::setSleep,
                    )
                }
                row { GroupSwitch(stringResource(R.string.notify_joins_title), stringResource(R.string.notify_joins_help), s.notifyJoins, icon = Icons.Rounded.NotificationsActive, tone = Tone.Secondary, onCheckedChange = vm::setNotifyJoins) }
            }
        }

        // Quick-add starter templates
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.task_presets_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                presets.forEach { preset ->
                    val meta = actionMeta(preset.template.action)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.width(172.dp).clip(RoundedCornerShape(18.dp)).clickable { editing = preset.template },
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconBadge(meta.icon, tone = meta.tone, size = 34.dp)
                            Text(stringResource(preset.titleRes), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(preset.subRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Grouped(title = stringResource(R.string.tasks_title)) {
            if (tasks.isEmpty()) row {
                Text(stringResource(R.string.tasks_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            tasks.forEach { t ->
                val meta = actionMeta(t.action)
                row(onClick = { editing = t }) {
                    val title = t.name.ifBlank { stringResource(meta.labelRes) }
                    val scheduleText = if (t.everyMinutes > 0) {
                        stringResource(R.string.task_every, minutes(t.everyMinutes))
                    } else {
                        "%02d:%02d · %s".format(t.atMinute / 60, t.atMinute % 60, daysSummary(t.daysMask))
                    }
                    val extras = buildList {
                        if ((t.action == ScheduleAction.Restart || t.action == ScheduleAction.Stop) && t.warnSeconds > 0) {
                            add(stringResource(R.string.task_warn_short, t.warnSeconds))
                        }
                        if (t.action == ScheduleAction.Backup && t.keepBackups > 0) {
                            add(stringResource(R.string.task_keep_short, t.keepBackups))
                        }
                        if (t.skipEmpty) add(stringResource(R.string.task_skip_empty_short))
                    }
                    val subtitle = (listOf(scheduleText) + extras).joinToString(" · ")
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        IconBadge(meta.icon, tone = meta.tone, size = 40.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.text.isNotBlank()) {
                                Text(
                                    t.text.lineSequence().firstOrNull().orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = if (t.action == ScheduleAction.Command) FontFamily.Monospace else FontFamily.Default,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (t.lastRunAt > 0L) {
                                Text(
                                    stringResource(R.string.task_last_run, formatTime(t.lastRunAt)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                        if (running) {
                            FilledTonalIconButton(onClick = { vm.runNow(t) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.PlayArrow, stringResource(R.string.task_run_now), modifier = Modifier.size(20.dp))
                            }
                        }
                        Switch(checked = t.enabled, onCheckedChange = { vm.setEnabled(t, it) })
                    }
                }
            }
            row(onClick = { editing = ScheduleEntity(serverId = s.id, action = ScheduleAction.Restart, atMinute = 240) }) {
                GroupRow(Icons.Rounded.Add, stringResource(R.string.task_add), stringResource(R.string.task_add_sub), tone = Tone.Primary)
            }
        }
    }

    editing?.let { task ->
        TaskEditorSheet(
            initial = task,
            proxy = s.proxy,
            onDismiss = { editing = null },
            onSave = { updated -> vm.save(updated); editing = null },
            onDelete = if (task.id > 0L) { { vm.delete(task); editing = null } } else null,
        )
    }
}

/** Spacious full-width Material 3 Expressive bottom sheet to create or edit a scheduled task. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskEditorSheet(
    initial: ScheduleEntity,
    proxy: Boolean,
    onDismiss: () -> Unit,
    onSave: (ScheduleEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val actions = remember(proxy) {
        if (proxy) listOf(ScheduleAction.Restart, ScheduleAction.Stop, ScheduleAction.Backup, ScheduleAction.Command)
        else ScheduleAction.entries
    }
    var action by remember(initial) { mutableStateOf(if (initial.action in actions) initial.action else actions.first()) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var text by remember(initial) { mutableStateOf(initial.text) }
    var daily by remember(initial) { mutableStateOf(initial.everyMinutes <= 0) }
    var everyText by remember(initial) { mutableStateOf((if (initial.everyMinutes > 0) initial.everyMinutes else 360).toString()) }
    var atMinute by remember(initial) { mutableIntStateOf(initial.atMinute.coerceIn(0, 1439)) }
    var daysMask by remember(initial) { mutableIntStateOf(if (initial.daysMask <= 0) ScheduleEntity.ALL_DAYS else initial.daysMask) }
    var warnSeconds by remember(initial) { mutableIntStateOf(initial.warnSeconds) }
    var keepBackups by remember(initial) { mutableIntStateOf(initial.keepBackups) }
    var skipEmpty by remember(initial) { mutableStateOf(initial.skipEmpty) }
    var timeVersion by remember { mutableIntStateOf(0) }

    val needsText = action == ScheduleAction.Announce || action == ScheduleAction.Command
    val everyMinutesVal = everyText.toIntOrNull()?.coerceIn(1, 10_080)
    val canSave = (!needsText || text.isNotBlank()) && (daily || everyMinutesVal != null) && (!daily || daysMask != 0)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Sheet header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (initial.id == 0L) R.string.task_add else R.string.task_edit),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Action picker: spacious 2-column grid of tonal cards
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.task_section_action), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    actions.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { a ->
                                val meta = actionMeta(a)
                                val selected = a == action
                                val shape = RoundedCornerShape(16.dp)
                                Surface(
                                    shape = shape,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.weight(1f)
                                        .border(if (selected) 2.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                                        .clip(shape)
                                        .clickable { action = a },
                                ) {
                                    Row(
                                        Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        IconBadge(meta.icon, tone = meta.tone, size = 34.dp)
                                        Column(Modifier.weight(1f)) {
                                            Text(stringResource(meta.labelRes), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(stringResource(meta.descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // Optional friendly name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.task_name_label)) },
                    placeholder = { Text(stringResource(actionMeta(action).labelRes)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                // Action-specific options
                if (needsText) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(500) },
                        minLines = 2,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (action == ScheduleAction.Command) FontFamily.Monospace else FontFamily.Default,
                        ),
                        label = { Text(stringResource(if (action == ScheduleAction.Announce) R.string.task_text_announce else R.string.task_text_command)) },
                        supportingText = {
                            if (action == ScheduleAction.Command) Text(stringResource(R.string.task_command_multiline_help))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (action == ScheduleAction.Restart || action == ScheduleAction.Stop) {
                    Grouped(title = stringResource(R.string.task_warn_title)) {
                        row {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Choice(
                                    WARN_CHOICES,
                                    WARN_CHOICES.minBy { kotlin.math.abs(it - warnSeconds) },
                                    label = { sec ->
                                        when (sec) {
                                            0 -> stringResource(R.string.gameplay_spawn_off)
                                            60 -> "1 m"
                                            300 -> "5 m"
                                            else -> "${sec} s"
                                        }
                                    },
                                ) { warnSeconds = it }
                                Text(stringResource(R.string.task_warn_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (action == ScheduleAction.Backup) {
                    Grouped(title = stringResource(R.string.task_keep_title)) {
                        row {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Choice(
                                    KEEP_CHOICES,
                                    if (keepBackups in KEEP_CHOICES) keepBackups else 10,
                                    label = { k -> if (k == 0) stringResource(R.string.task_keep_all) else k.toString() },
                                ) { keepBackups = it }
                                Text(stringResource(R.string.task_keep_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // Schedule timing section
                Grouped(title = stringResource(R.string.task_section_schedule)) {
                    row {
                        Box(Modifier.fillMaxWidth().padding(16.dp)) {
                            Choice(
                                listOf(true, false),
                                daily,
                                label = { stringResource(if (it) R.string.task_when_daily else R.string.task_when_interval) },
                            ) { daily = it }
                        }
                    }
                    if (daily) {
                        row {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                key(timeVersion) {
                                    val timeState = rememberTimePickerState(
                                        initialHour = atMinute / 60,
                                        initialMinute = atMinute % 60,
                                        is24Hour = true,
                                    )
                                    atMinute = timeState.hour * 60 + timeState.minute
                                    TimeInput(state = timeState)
                                }
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    QUICK_TIMES.forEach { m ->
                                        FilterChip(
                                            selected = atMinute == m,
                                            onClick = { atMinute = m; timeVersion++ },
                                            label = { Text("%02d:%02d".format(m / 60, m % 60)) },
                                        )
                                    }
                                }
                            }
                        }
                        row {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(stringResource(R.string.task_days_title), style = MaterialTheme.typography.titleSmall)
                                val dayLabels = listOf(
                                    R.string.day_mon_letter, R.string.day_tue_letter, R.string.day_wed_letter,
                                    R.string.day_thu_letter, R.string.day_fri_letter, R.string.day_sat_letter, R.string.day_sun_letter,
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    dayLabels.forEachIndexed { idx, res ->
                                        val bit = 1 shl idx
                                        val on = (daysMask and bit) != 0
                                        Box(
                                            Modifier.size(40.dp)
                                                .clip(CircleShape)
                                                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                                                .clickable {
                                                    val next = daysMask xor bit
                                                    if (next != 0) daysMask = next
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                stringResource(res),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        ScheduleEntity.ALL_DAYS to R.string.task_days_every,
                                        ScheduleEntity.WEEKDAYS to R.string.task_days_weekdays,
                                        ScheduleEntity.WEEKEND to R.string.task_days_weekend,
                                    ).forEach { (presetMask, labelRes) ->
                                        FilterChip(
                                            selected = daysMask == presetMask,
                                            onClick = { daysMask = presetMask },
                                            label = { Text(stringResource(labelRes)) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        row {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    INTERVALS.forEach { m ->
                                        FilterChip(
                                            selected = everyMinutesVal == m,
                                            onClick = { everyText = m.toString() },
                                            label = { Text(minutes(m)) },
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = everyText,
                                    onValueChange = { everyText = it.filter(Char::isDigit).take(5) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    label = { Text(stringResource(R.string.task_custom_minutes)) },
                                    suffix = { Text(stringResource(R.string.minutes_unit)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                // Conditions
                Grouped(title = stringResource(R.string.task_section_conditions)) {
                    row {
                        GroupSwitch(
                            stringResource(R.string.task_skip_empty),
                            stringResource(R.string.task_skip_empty_help),
                            skipEmpty,
                            icon = Icons.Rounded.PersonOff,
                            tone = Tone.Secondary,
                            onCheckedChange = { skipEmpty = it },
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Button(
                enabled = canSave,
                onClick = {
                    onSave(
                        initial.copy(
                            action = action,
                            name = name.trim(),
                            text = if (needsText) text.trim() else "",
                            everyMinutes = if (daily) 0 else (everyMinutesVal ?: 60),
                            atMinute = atMinute,
                            daysMask = if (daily) daysMask else ScheduleEntity.ALL_DAYS,
                            warnSeconds = warnSeconds,
                            keepBackups = keepBackups,
                            skipEmpty = skipEmpty,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(if (initial.id == 0L) R.string.task_add_confirm else R.string.save))
            }
        }
    }
}
