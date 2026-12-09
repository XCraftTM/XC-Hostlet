package dev.xcrafttm.hostlet.ui.onboarding

import androidx.compose.animation.core.animateFloat
import dev.xcrafttm.hostlet.ui.common.popIn
import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.graphicsLayer
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.BackgroundStatus
import kotlinx.coroutines.launch

/** The text for phones whose maker adds its own background limits on top of Android's; null for the others. */
fun vendorHint(): Int? = when (Build.MANUFACTURER.lowercase()) {
    "samsung" -> R.string.check_vendor_samsung
    "xiaomi", "redmi", "poco" -> R.string.check_vendor_xiaomi
    "huawei", "honor" -> R.string.check_vendor_huawei
    "oppo", "oneplus", "realme", "vivo" -> R.string.check_vendor_oppo
    else -> null
}

@Composable
private fun CheckRow(ok: Boolean?, title: String, help: String, action: String?, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (ok) {
                    true -> Icon(Icons.Rounded.CheckCircle, stringResource(R.string.check_done), tint = MaterialTheme.colorScheme.primary)
                    false -> Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
                    null -> Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            }
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null && ok != true) FilledTonalButton(onClick = onAction) { Text(action) }
        }
    }
}

/**
 * What Android (and the phone's maker) must allow for servers to keep running, each with its
 * state and the button that fixes it. Used by the first-start pages and from the settings.
 */
@SuppressLint("BatteryLife") // hosting servers is the app's core function
@Composable
fun BackgroundChecklist(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val status = remember(refresh) { BackgroundStatus.of(context) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val appSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }; Unit }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CheckRow(status.notifications, stringResource(R.string.check_notifications), stringResource(R.string.check_notifications_help), stringResource(R.string.check_allow)) {
            if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        CheckRow(status.battery, stringResource(R.string.check_battery), stringResource(R.string.check_battery_help), stringResource(R.string.check_allow)) {
            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))) }
        }
        // Makers' own limits cannot be read by an app: shown as a step to do, never as "done".
        vendorHint()?.let { CheckRow(null, stringResource(R.string.check_vendor), stringResource(it), stringResource(R.string.check_open), appSettings) }
        if (status.dataSaver) CheckRow(false, stringResource(R.string.setup_data_saver).substringBefore(':'), stringResource(R.string.check_data_saver), null) {}
    }
}

/** The checklist as a dialog, for the settings. */
@Composable
fun BackgroundDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.background_title)) },
        text = { BackgroundChecklist(Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Page(icon: ImageVector, shape: androidx.graphics.shapes.RoundedPolygon, title: String, text: String?, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(16.dp))
        // The picture sits in one of Material's soft shapes, which turns slowly: a little life on a still page.
        val turn by androidx.compose.animation.core.rememberInfiniteTransition(label = "turn").animateFloat(
            0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(40_000, easing = androidx.compose.animation.core.LinearEasing)), label = "angle",
        )
        Box(contentAlignment = Alignment.Center, modifier = Modifier.popIn()) {
            Box(Modifier.size(168.dp).graphicsLayer { rotationZ = turn }.background(MaterialTheme.colorScheme.primaryContainer, shape.toShape()))
            Icon(icon, null, Modifier.size(76.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
        if (text != null) {
            Spacer(Modifier.height(10.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(28.dp))
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) { content() }
    }
}

/**
 * Shown once, before the first server exists: what the app is, what Android has to allow, and
 * what hosting on a phone means. [onDone] gets whether the user wants to create a server now.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingScreen(onDone: (create: Boolean) -> Unit) {
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onDone(false) }) { Text(stringResource(R.string.welcome_skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> Page(Icons.Rounded.Dns, androidx.compose.material3.MaterialShapes.Cookie9Sided, stringResource(R.string.welcome_title), stringResource(R.string.welcome_text)) {
                        Point(Icons.Rounded.Extension, stringResource(R.string.welcome_point_servers))
                        Point(Icons.Rounded.Public, stringResource(R.string.welcome_point_friends))
                        Point(Icons.Rounded.Backup, stringResource(R.string.welcome_point_care))
                    }
                    1 -> Page(Icons.Rounded.BatteryChargingFull, androidx.compose.material3.MaterialShapes.Clover4Leaf, stringResource(R.string.welcome_background_title), stringResource(R.string.welcome_background_text)) {
                        BackgroundChecklist()
                    }
                    else -> Page(Icons.Rounded.Thermostat, androidx.compose.material3.MaterialShapes.Sunny, stringResource(R.string.welcome_ready_title), null) {
                        Point(Icons.Rounded.BatteryChargingFull, stringResource(R.string.welcome_tip_power))
                        Point(Icons.Rounded.Thermostat, stringResource(R.string.welcome_tip_heat))
                        Point(Icons.Rounded.Memory, stringResource(R.string.welcome_tip_memory))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
                repeat(3) { i ->
                    Box(
                        Modifier.padding(horizontal = 4.dp).size(if (i == pager.currentPage) 10.dp else 8.dp)
                            .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (pager.currentPage < 2) {
                    Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                        Text(stringResource(R.string.next))
                    }
                } else {
                    Button(onClick = { onDone(true) }, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) { Text(stringResource(R.string.welcome_create)) }
                    TextButton(onClick = { onDone(false) }) { Text(stringResource(R.string.welcome_later)) }
                }
            }
        }
    }
}
