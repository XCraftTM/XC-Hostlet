package dev.xcrafttm.hostlet.ui.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.SoftwareCatalog
import dev.xcrafttm.hostlet.ui.common.Choice as ExpressiveChoice
import dev.xcrafttm.hostlet.ui.common.EulaSection
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.Tone
import dev.xcrafttm.hostlet.ui.common.formatMb

private typealias Update = ((Settings) -> Settings) -> Unit

/** A step's frame: its fields scroll, the button to go on stays in reach at the bottom. */
@Composable
private fun StepPage(next: String, enabled: Boolean, onNext: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
        Button(onClick = onNext, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding()) { Text(next) }
    }
}

/** One of a few choices inside a [Grouped] row, as a connected Expressive button bar. */
@Composable
private fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T, help: String? = null, pick: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        ExpressiveChoice(options.map { it.first }, selected, { v -> options.first { it.first == v }.second }, onSelect = pick)
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What is being created, in one line under the step's title. */
@Composable
private fun Header(ui: CreateUi, action: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SoftwareIcon(ui.software ?: "", ui.type, 40.dp)
        Spacer(Modifier.width(12.dp))
        val name = SoftwareCatalog.name(ui.software ?: "", ui.type)
        Text(
            when {
                ui.app -> listOf(name, Apps.channels(ui.software ?: "").firstOrNull { it.pkg == ui.settings.runtime }?.label.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
                ui.pumpkin -> if (ui.settings.pumpkinBuild.isEmpty()) stringResource(R.string.summary_pumpkin, name) else "$name · ${ui.settings.pumpkinBuild}"
                ui.pack != null -> "${ui.pack.title} · $name ${ui.version?.id.orEmpty()}"
                else -> stringResource(R.string.summary, name, ui.version?.id ?: "", ui.build?.name ?: "", ui.build?.java ?: ui.version?.java ?: 0)
            },
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        action?.invoke()
    }
}

// --------------------------------------------------------------------------------------- basics

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BasicsStep(ui: CreateUi, maxMemoryMb: Int, availableMb: Int, deviceMb: Int, update: Update, next: () -> Unit) {
    val s = ui.settings
    var advanced by remember { mutableStateOf(false) }
    StepPage(stringResource(R.string.next), ui.stepValid(Step.Basics), next) {
        Header(ui)
        Grouped {
            row {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = s.name, onValueChange = { v -> update { it.copy(name = v.take(64)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.server_name)) }, isError = s.name.isBlank(), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            row {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(stringResource(R.string.memory, formatMb(s.memoryMb)), style = MaterialTheme.typography.titleSmall)
                    val low = if (ui.app) 128f else 512f
                    Slider(
                        value = s.memoryMb.toFloat(),
                        onValueChange = { v -> update { it.copy(memoryMb = if (ui.app) (v / 64).toInt() * 64 else (v / 256).toInt() * 256) } },
                        valueRange = low..maxMemoryMb.toFloat().coerceAtLeast(low + 1), enabled = maxMemoryMb > low,
                    )
                    Text(
                        stringResource(if (ui.app) R.string.memory_help_app else R.string.memory_help, formatMb(availableMb), formatMb(deviceMb)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            row {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = s.port, onValueChange = { v -> update { it.copy(port = v.filter(Char::isDigit).take(5)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.port)) },
                        isError = ui.portValue == null,
                        supportingText = { Text(stringResource(if (ui.portValue == null) R.string.port_invalid else if (ui.app) R.string.port_help_app else R.string.port_help)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (ui.pumpkin) Grouped {
            row {
                ChoiceRow(
                    stringResource(R.string.pumpkin_build),
                    listOf("" to stringResource(R.string.pumpkin_stable), "nightly" to "Nightly", "canary" to "Canary"), s.pumpkinBuild,
                    help = stringResource(R.string.pumpkin_build_help),
                ) { v -> update { it.copy(pumpkinBuild = v) } }
            }
        }
        Grouped {
            row { GroupSwitch(stringResource(R.string.auto_restart), stringResource(R.string.auto_restart_help), s.autoRestart, icon = Icons.Rounded.RestartAlt, tone = Tone.Primary) { v -> update { it.copy(autoRestart = v) } } }
            if (!ui.app && !ui.pumpkin && ui.pack == null) row { GroupSwitch(stringResource(R.string.auto_update), stringResource(R.string.auto_update_help), s.autoUpdate, icon = Icons.Rounded.SystemUpdate, tone = Tone.Tertiary) { v -> update { it.copy(autoUpdate = v) } } }
        }
        // Java servers only: how the program itself is started.
        if (!ui.app && !ui.pumpkin) {
            TextButton(onClick = { advanced = !advanced }) {
                Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.advanced))
            }
            AnimatedVisibility(advanced) {
                Grouped {
                    row {
                        ChoiceRow(
                            stringResource(R.string.jvm_flags),
                            listOf(JvmFlagPreset.None to stringResource(R.string.jvm_none), JvmFlagPreset.Aikar to stringResource(R.string.jvm_aikar), JvmFlagPreset.Velocity to stringResource(R.string.jvm_velocity)),
                            s.preset,
                        ) { p -> update { it.copy(preset = p) } }
                    }
                    row {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = s.customFlags, onValueChange = { v -> update { it.copy(customFlags = v) } },
                                label = { Text(stringResource(R.string.custom_jvm_flags)) },
                                isError = ui.flagsError != null, supportingText = ui.flagsError?.let { { Text(it) } }, modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = s.serverArgs, onValueChange = { v -> update { it.copy(serverArgs = v) } }, singleLine = true,
                                label = { Text(stringResource(R.string.server_args)) }, modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = s.stopCommand, onValueChange = { v -> update { it.copy(stopCommand = v) } }, singleLine = true,
                                label = { Text(stringResource(R.string.stop_command)) }, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------------------- game

@Composable
internal fun GameStep(ui: CreateUi, update: Update, next: () -> Unit) {
    val s = ui.settings
    StepPage(stringResource(R.string.next), ui.stepValid(Step.Game), next) {
        Text(stringResource(R.string.game_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Grouped(title = stringResource(R.string.game_rules)) {
            row {
                ChoiceRow(
                    stringResource(R.string.players_mode),
                    listOf("survival" to stringResource(R.string.gamemode_survival), "creative" to stringResource(R.string.gamemode_creative), "adventure" to stringResource(R.string.gamemode_adventure)),
                    s.gamemode,
                ) { v -> update { it.copy(gamemode = v) } }
            }
            row {
                ChoiceRow(
                    stringResource(R.string.gameplay_difficulty),
                    listOf("peaceful" to stringResource(R.string.difficulty_peaceful), "easy" to stringResource(R.string.difficulty_easy), "normal" to stringResource(R.string.difficulty_normal), "hard" to stringResource(R.string.difficulty_hard)),
                    s.difficulty,
                ) { v -> update { it.copy(difficulty = v) } }
            }
            row { GroupSwitch(stringResource(R.string.game_pvp), stringResource(R.string.game_pvp_help), s.pvp, icon = Icons.Rounded.Shield, tone = Tone.Primary) { v -> update { it.copy(pvp = v) } } }
            row { GroupSwitch(stringResource(R.string.game_hardcore), stringResource(R.string.game_hardcore_help), s.hardcore, icon = Icons.Rounded.Warning, tone = Tone.Danger) { v -> update { it.copy(hardcore = v) } } }
            row { GroupSwitch(stringResource(R.string.game_flight), stringResource(R.string.game_flight_help), s.allowFlight, icon = Icons.Rounded.Flight, tone = Tone.Tertiary) { v -> update { it.copy(allowFlight = v) } } }
            row { GroupSwitch(stringResource(R.string.game_command_blocks), null, s.commandBlocks, icon = Icons.Rounded.Terminal, tone = Tone.Secondary) { v -> update { it.copy(commandBlocks = v) } } }
        }
        Grouped(title = stringResource(R.string.game_who)) {
            row {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = s.adminName,
                        onValueChange = { v -> update { it.copy(adminName = v.filter { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '*' }.take(17)) } },
                        singleLine = true,
                        label = { Text(stringResource(R.string.wizard_admin_name)) },
                        supportingText = { Text(stringResource(R.string.wizard_admin_name_help)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = s.maxPlayers, onValueChange = { v -> update { it.copy(maxPlayers = v.filter(Char::isDigit).take(4)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.game_max_players)) }, isError = ui.maxPlayersValue == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            row { GroupSwitch(stringResource(R.string.game_whitelist), stringResource(R.string.game_whitelist_help), s.whitelist, icon = Icons.AutoMirrored.Rounded.PlaylistAddCheck, tone = Tone.Primary) { v -> update { it.copy(whitelist = v) } } }
            row { GroupSwitch(stringResource(R.string.game_online), stringResource(R.string.game_online_help), s.onlineMode, icon = Icons.Rounded.VerifiedUser, tone = Tone.Primary) { v -> update { it.copy(onlineMode = v) } } }
            row { GroupSwitch(stringResource(R.string.wizard_spawn_protection), stringResource(R.string.wizard_spawn_protection_help), s.spawnProtection, icon = Icons.Rounded.Security, tone = Tone.Secondary) { v -> update { it.copy(spawnProtection = v) } } }
        }
        Grouped(title = stringResource(R.string.game_world)) {
            row {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = s.motd, onValueChange = { v -> update { it.copy(motd = v.take(59)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.game_motd)) }, supportingText = { Text(stringResource(R.string.game_motd_help)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // A modpack brings its world settings; a seed still applies to the world it creates.
                    OutlinedTextField(
                        value = s.seed, onValueChange = { v -> update { it.copy(seed = v.take(64)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.game_seed)) }, supportingText = { Text(stringResource(R.string.game_seed_help)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            row {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(stringResource(R.string.game_view_distance, s.viewDistance), style = MaterialTheme.typography.titleSmall)
                    Slider(value = s.viewDistance.toFloat(), onValueChange = { v -> update { it.copy(viewDistance = v.toInt()) } }, valueRange = 4f..16f, steps = 11)
                    Text(stringResource(R.string.game_view_distance_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- features

@Composable
internal fun FeaturesStep(ui: CreateUi, bedrock: Boolean, voice: Boolean, via: Boolean, map: Boolean, update: Update, next: () -> Unit) {
    val s = ui.settings
    StepPage(stringResource(R.string.next), true, next) {
        Text(stringResource(R.string.features_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Grouped(title = stringResource(R.string.features_reach)) {
            row { GroupSwitch(stringResource(R.string.feature_share), stringResource(R.string.feature_share_help), s.share, icon = Icons.Rounded.Public, tone = Tone.Primary) { v -> update { it.copy(share = v) } } }
            if (bedrock) row { GroupSwitch(stringResource(R.string.bedrock_title), stringResource(R.string.extras_bedrock), s.bedrock, icon = Icons.Rounded.Devices, tone = Tone.Tertiary) { v -> update { it.copy(bedrock = v) } } }
            if (via) row { GroupSwitch(stringResource(R.string.via_title), stringResource(R.string.via_help), s.via, icon = Icons.Rounded.SwapHoriz, tone = Tone.Secondary) { v -> update { it.copy(via = v) } } }
        }
        if (voice || map) Grouped(title = stringResource(R.string.features_title)) {
            if (voice) row { GroupSwitch(stringResource(R.string.voice_title), stringResource(R.string.extras_voice), s.voiceChat, icon = Icons.Rounded.Mic, tone = Tone.Tertiary) { v -> update { it.copy(voiceChat = v) } } }
            if (map) row { GroupSwitch(stringResource(R.string.map_title), stringResource(R.string.map_help), s.map, icon = Icons.Rounded.Map, tone = Tone.Primary) { v -> update { it.copy(map = v) } } }
        }
        if (!ui.proxy) Grouped(title = stringResource(R.string.features_comfort)) {
            row { GroupSwitch(stringResource(R.string.sleep_title), stringResource(R.string.feature_sleep_help), s.sleepMinutes > 0, icon = Icons.Rounded.Bedtime, tone = Tone.Tertiary) { v -> update { it.copy(sleepMinutes = if (v) 10 else 0) } } }
            row { GroupSwitch(stringResource(R.string.notify_joins_title), null, s.notifyJoins, icon = Icons.Rounded.NotificationsActive, tone = Tone.Secondary) { v -> update { it.copy(notifyJoins = v) } } }
        }
    }
}

// ------------------------------------------------------------------------------------------ app

/** Node.js and Python: which runtime, the project's files, how it starts, and its environment. */
@Composable
internal fun AppStep(ui: CreateUi, update: Update, pickSource: (android.net.Uri) -> Unit, clearSource: () -> Unit, next: () -> Unit) {
    val s = ui.settings
    val software = ui.software ?: return
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(pickSource) }
    StepPage(stringResource(R.string.next), ui.stepValid(Step.App), next) {
        Header(ui)
        val channels = Apps.channels(software)
        if (channels.size > 1) Grouped(title = stringResource(R.string.app_runtime)) {
            row {
                ChoiceRow(Apps.name(software), channels.map { it.pkg to it.label }, s.runtime, help = stringResource(R.string.app_runtime_help)) { v -> update { it.copy(runtime = v) } }
            }
        }
        Grouped(title = stringResource(R.string.app_files)) {
            row {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ui.sourceName == null) {
                        Text(stringResource(R.string.app_files_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                            Icon(Icons.Rounded.FolderZip, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.app_files_pick))
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FolderZip, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ui.sourceName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val found = Apps.installCommand(software, ui.source ?: java.io.File("/nonexistent"))?.second
                                Text(stringResource(if (found != null) R.string.app_files_found else R.string.app_files_plain, found.orEmpty()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = clearSource) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
                        }
                    }
                    ui.sourceError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Grouped(title = stringResource(R.string.app_start)) {
            row {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = s.command, onValueChange = { v -> update { it.copy(command = v.take(300)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.app_command)) },
                        placeholder = { Text(ui.presets.firstOrNull()?.command.orEmpty(), fontFamily = FontFamily.Monospace) },
                        supportingText = { Text(stringResource(R.string.app_command_help)) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth(),
                    )
                    // Commands that fit the project; a tap fills the field.
                    if (ui.presets.isNotEmpty()) {
                        val active = s.command.ifBlank { ui.presets.first().command }
                        ExpressiveChoice(ui.presets.map { it.command }, active, { it }) { cmd -> update { it.copy(command = cmd) } }
                    }
                }
            }
            row {
                GroupSwitch(
                    stringResource(R.string.app_install), stringResource(if (software == Apps.NODE) R.string.app_install_node else R.string.app_install_python),
                    s.installDeps, icon = Icons.Rounded.Download, tone = Tone.Primary,
                ) { v -> update { it.copy(installDeps = v) } }
            }
        }
        Grouped(title = stringResource(R.string.app_env)) {
            row {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = s.env, onValueChange = { v -> update { it.copy(env = v.take(4000)) } }, minLines = 3, maxLines = 8,
                        placeholder = { Text("TOKEN=…\nPREFIX=!", fontFamily = FontFamily.Monospace) },
                        isError = ui.envError != null,
                        supportingText = { Text(ui.envError?.let { stringResource(R.string.app_env_error, it.take(30)) } ?: stringResource(R.string.app_env_help)) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------------- review

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(128.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** A clickable review block with a clear edit icon cue. */
@Composable
private fun ReviewBlock(title: String, onEdit: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Grouped(title = title) {
        row(onClick = onEdit) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), content = content)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Everything chosen on one page, the EULA, and the button that creates the server. */
@Composable
internal fun ReviewStep(ui: CreateUi, bedrock: Boolean, voice: Boolean, via: Boolean, map: Boolean, chooseBuild: () -> Unit, goTo: (Step) -> Unit, update: Update, create: () -> Unit) {
    val s = ui.settings
    StepPage(stringResource(R.string.create_install), ui.canCreate, create) {
        Header(ui) { if (!ui.app && !ui.pumpkin && ui.pack == null) TextButton(onClick = chooseBuild) { Text(stringResource(R.string.build_change)) } }
        ReviewBlock(stringResource(R.string.step_basics), { goTo(Step.Basics) }) {
            Fact(stringResource(R.string.server_name), s.name)
            Fact(stringResource(R.string.review_memory), formatMb(s.memoryMb))
            Fact(stringResource(R.string.port), s.port)
        }
        if (ui.app) ReviewBlock(stringResource(R.string.app_start), { goTo(Step.App) }) {
            Fact(stringResource(R.string.app_command), s.command.ifBlank { ui.presets.firstOrNull()?.command.orEmpty() })
            Fact(stringResource(R.string.app_files), ui.sourceName ?: stringResource(R.string.app_files_none))
            val names = Apps.parseEnv(s.env).keys
            if (names.isNotEmpty()) Fact(stringResource(R.string.app_env), names.joinToString(", "))
        }
        if (Step.Game in ui.flow) ReviewBlock(stringResource(R.string.step_game), { goTo(Step.Game) }) {
            val mode = stringResource(when (s.gamemode) { "creative" -> R.string.gamemode_creative; "adventure" -> R.string.gamemode_adventure; else -> R.string.gamemode_survival })
            val difficulty = stringResource(when (s.difficulty) { "peaceful" -> R.string.difficulty_peaceful; "normal" -> R.string.difficulty_normal; "hard" -> R.string.difficulty_hard; else -> R.string.difficulty_easy })
            Fact(stringResource(R.string.game_rules), listOfNotNull(mode, difficulty, if (s.hardcore) stringResource(R.string.game_hardcore) else null, if (!s.pvp) stringResource(R.string.review_no_pvp) else null).joinToString(" · "))
            Fact(stringResource(R.string.game_who), listOfNotNull(stringResource(R.string.review_players, s.maxPlayers), if (s.whitelist) stringResource(R.string.game_whitelist) else null, if (!s.onlineMode) stringResource(R.string.review_offline) else null).joinToString(" · "))
        }
        if (Step.Features in ui.flow) ReviewBlock(stringResource(R.string.features_title), { goTo(Step.Features) }) {
            val on = listOfNotNull(
                if (s.share) stringResource(R.string.feature_share) else null,
                if (bedrock && s.bedrock) stringResource(R.string.bedrock_title) else null,
                if (via && s.via) stringResource(R.string.via_title) else null,
                if (voice && s.voiceChat) stringResource(R.string.voice_title) else null,
                if (map && s.map) stringResource(R.string.map_title) else null,
                if (!ui.proxy && s.sleepMinutes > 0) stringResource(R.string.sleep_title) else null,
            )
            Text(if (on.isEmpty()) stringResource(R.string.review_no_features) else on.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.review_change_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!ui.proxy && !ui.app && !ui.limbo) EulaSection(s.eula) { v -> update { it.copy(eula = v) } }
    }
}
