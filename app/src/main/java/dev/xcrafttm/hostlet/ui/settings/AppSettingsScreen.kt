package dev.xcrafttm.hostlet.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.MainActivity
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.UiPrefs
import dev.xcrafttm.hostlet.ui.detail.BarDialog
import dev.xcrafttm.hostlet.ui.detail.Tab
import javax.inject.Inject

@HiltViewModel
class AppSettingsViewModel @Inject constructor(val prefs: UiPrefs) : ViewModel()

/** A titled group of rows in one container. */
@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) { Column { content() } }
    }
}

/** Settings that apply to the whole app, not to one server. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreen(onBack: () -> Unit, onSystem: () -> Unit, vm: AppSettingsViewModel = hiltViewModel()) {
    val language by vm.prefs.language.collectAsStateWithLifecycle()
    val scale by vm.prefs.scale.collectAsStateWithLifecycle()
    val bar by vm.prefs.barTabs.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? android.app.Activity
    var editBar by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    if (about) AboutScreen { about = false }
    var background by remember { mutableStateOf(false) }
    if (background) dev.xcrafttm.hostlet.ui.onboarding.BackgroundDialog { background = false }
    var runtimes by remember { mutableStateOf(false) }
    if (runtimes) RuntimesScreen({ runtimes = false })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Group(stringResource(R.string.app_language)) {
                listOf("" to ("🌐" to stringResource(R.string.app_language_system)), "de" to ("🇩🇪" to "Deutsch"), "en" to ("🇬🇧" to "English")).forEachIndexed { i, (tag, label) ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            vm.prefs.setLanguage(tag)
                            activity?.let { MainActivity.applyLanguage(it, tag) }
                        }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label.first, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 14.dp))
                        Text(label.second, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (language == tag) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Group(stringResource(R.string.app_size)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.app_size_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val labels = listOf(R.string.size_xs, R.string.size_s, R.string.size_m, R.string.size_l, R.string.size_xl)
                        UiPrefs.SCALES.forEachIndexed { i, value ->
                            FilterChip(selected = scale == value, onClick = { vm.prefs.setScale(value) }, label = { Text(stringResource(labels[i])) })
                        }
                    }
                }
            }
            Group(stringResource(R.string.app_more)) {
                Row(Modifier.fillMaxWidth().clickable { editBar = true }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MoreHoriz, null, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.bar_edit), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.bar_edit_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().clickable(onClick = onSystem).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, null, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.system_title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.app_system_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().clickable { background = true }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BatteryChargingFull, null, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.background_title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.background_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().clickable { runtimes = true }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Download, null, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.runtimes_title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.runtimes_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().clickable { about = true }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, null, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.about_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (editBar) {
        BarDialog(bar.mapNotNull { n -> Tab.pinnable.firstOrNull { it.name == n } }, onSave = { vm.prefs.setBarTabs(it.map(Tab::name)); editBar = false }, onDismiss = { editBar = false })
    }
}
