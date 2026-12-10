package dev.xcrafttm.hostlet.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.formatMb

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServerSettingsScreen(onBack: () -> Unit, vm: ServerSettingsViewModel = hiltViewModel()) {
    val f by vm.form.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val savedText = stringResource(if (vm.running) R.string.saved_restart else R.string.saved)
    LaunchedEffect(f.saved) { if (f.saved) snackbar.showSnackbar(savedText) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.server_settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            )
        },
        floatingActionButton = {
            if (f.changed && f.valid) ExtendedFloatingActionButton(onClick = vm::save, icon = { Icon(Icons.Rounded.Save, null) }, text = { Text(stringResource(R.string.save)) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        val isJava = f.original?.let { !dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(it.software) && !dev.xcrafttm.hostlet.servers.Apps.isApp(it.software) } != false
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Grouped(title = stringResource(R.string.step_basics)) {
                row {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = f.name, onValueChange = { v -> vm.update { it.copy(name = v.take(64)) } }, singleLine = true,
                            label = { Text(stringResource(R.string.server_name)) }, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (isJava) row {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(stringResource(R.string.memory, formatMb(f.memoryMb)), style = MaterialTheme.typography.titleSmall)
                        Slider(
                            value = f.memoryMb.toFloat().coerceAtMost(vm.maxMemoryMb.toFloat()),
                            onValueChange = { v -> vm.update { it.copy(memoryMb = (v / 256).toInt() * 256) } },
                            valueRange = 512f..vm.maxMemoryMb.toFloat().coerceAtLeast(513f), enabled = vm.maxMemoryMb > 512,
                        )
                        Text(stringResource(R.string.memory_help, formatMb(vm.availableMb), formatMb(vm.deviceMb)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                row {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = f.port, onValueChange = { v -> vm.update { it.copy(port = v.filter(Char::isDigit).take(5)) } }, singleLine = true,
                            label = { Text(stringResource(R.string.port)) },
                            isError = f.portValue == null || f.portTaken,
                            supportingText = when {
                                f.portValue == null -> ({ Text(stringResource(R.string.port_invalid)) })
                                f.portTaken -> ({ Text(stringResource(R.string.port_taken)) })
                                else -> null
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (isJava) Grouped(title = stringResource(R.string.advanced)) {
                row {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.jvm_flags), style = MaterialTheme.typography.titleSmall)
                        Choice(
                            JvmFlagPreset.entries, f.preset,
                            label = { p ->
                                stringResource(
                                    when (p) {
                                        JvmFlagPreset.None -> R.string.jvm_none
                                        JvmFlagPreset.Aikar -> R.string.jvm_aikar
                                        JvmFlagPreset.Velocity -> R.string.jvm_velocity
                                    },
                                )
                            },
                        ) { p -> vm.update { it.copy(preset = p) } }
                    }
                }
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = f.customFlags, onValueChange = { v -> vm.update { it.copy(customFlags = v) } },
                            label = { Text(stringResource(R.string.custom_jvm_flags)) },
                            isError = f.flagsError != null, supportingText = f.flagsError?.let { { Text(it) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = f.serverArgs, onValueChange = { v -> vm.update { it.copy(serverArgs = v) } }, singleLine = true,
                            label = { Text(stringResource(R.string.server_args)) }, modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = f.stopCommand, onValueChange = { v -> vm.update { it.copy(stopCommand = v) } }, singleLine = true,
                            label = { Text(stringResource(R.string.stop_command)) }, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Grouped {
                row { GroupSwitch(stringResource(R.string.auto_restart), null, f.autoRestart) { v -> vm.update { it.copy(autoRestart = v) } } }
                if (isJava) {
                    row { GroupSwitch(stringResource(R.string.auto_update), stringResource(R.string.auto_update_help), f.autoUpdate) { v -> vm.update { it.copy(autoUpdate = v) } } }
                }
                if (f.original?.let { !it.proxy && !dev.xcrafttm.hostlet.servers.Apps.isApp(it.software) } == true) {
                    row { GroupSwitch(stringResource(R.string.eula_accept), stringResource(R.string.eula_help), f.eula) { v -> vm.update { it.copy(eula = v) } } }
                }
            }
            Spacer(Modifier.height(72.dp))
        }
    }
}
