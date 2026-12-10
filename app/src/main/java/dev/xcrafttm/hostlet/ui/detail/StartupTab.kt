package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.Tone

/** An app's start: its command with suggestions, dependencies, environment and runtime. */
@Composable
internal fun StartupTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val presets = remember(s.id, running) { vm.appPresets() }
    var command by rememberSaveable(s.id) { mutableStateOf(s.serverArgs) }
    var env by rememberSaveable(s.id) { mutableStateOf(s.appEnv) }
    val envError = env.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.firstOrNull { it.indexOf('=') <= 0 || !Apps.validEnvName(it.substringBefore('=').trim()) }
    val changed = command.trim() != s.serverArgs || env.trim() != s.appEnv
    val mono = FontFamily.Monospace
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Grouped(title = stringResource(R.string.app_command)) {
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = command, onValueChange = { command = it.take(300) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(presets.firstOrNull()?.command.orEmpty(), fontFamily = mono) }, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = mono),
                        )
                        // What fits the files that are there now: a tap fills the field.
                        if (presets.isNotEmpty()) {
                            Choice(presets.map { it.command }, command.trim(), { it }) { command = it }
                        }
                        presets.firstOrNull { it.command == command.trim() && it.note.isNotBlank() }?.let {
                            Text(stringResource(R.string.app_script_runs, it.note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = mono)
                        }
                    }
                }
            }
            Grouped(title = stringResource(R.string.app_install)) {
                row {
                    GroupSwitch(
                        stringResource(R.string.app_install),
                        stringResource(if (s.software.uppercase() == Apps.NODE) R.string.app_install_node else R.string.app_install_python),
                        s.appInstall, icon = Icons.Rounded.Download, tone = Tone.Primary, onCheckedChange = vm::setAppInstall,
                    )
                }
                row {
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        TextButton(enabled = !running, onClick = { vm.forgetDependencies() }) { Text(stringResource(R.string.app_install_again)) }
                    }
                }
            }
            Grouped(title = stringResource(R.string.app_env)) {
                row {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = env, onValueChange = { env = it.take(4000) }, minLines = 3, maxLines = 10, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("TOKEN=…", fontFamily = mono) }, isError = envError != null,
                            supportingText = { Text(envError?.let { stringResource(R.string.app_env_error, it.take(30)) } ?: stringResource(R.string.app_env_help)) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = mono),
                        )
                    }
                }
            }
            if (running) Text(stringResource(R.string.app_restart_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val channels = Apps.channels(s.software)
            Grouped(title = stringResource(R.string.app_runtime)) {
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${Apps.name(s.software)} ${s.version}", style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.app_runtime_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (channels.size > 1) {
                            Choice(
                                channels.map { it.pkg }, Apps.runtimePackage(s),
                                label = { pkg -> channels.first { it.pkg == pkg }.label },
                                enabled = !running,
                            ) { pkg ->
                                val c = channels.first { it.pkg == pkg }
                                vm.setAppRuntime(c.pkg, c.label)
                            }
                        }
                    }
                }
            }
        }
        // Always in reach, also with the keyboard open: unsaved changes are easy to miss otherwise.
        if (changed) Button(enabled = envError == null, onClick = { vm.saveApp(command.trim(), env.trim()) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text(stringResource(R.string.save)) }
    }
}
