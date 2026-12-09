package dev.xcrafttm.hostlet.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Markdown

/** Something the app contains or relies on: what it is, its license, and where it comes from. */
private data class Credit(val name: String, val what: Int, val license: String, val url: String, /** License text in assets/licenses, if the app ships one. */ val text: String? = null)

private const val APACHE = "Apache-2.0.txt"

/** Parts that are inside the app package. Their license texts ship with the app. */
private val INCLUDED = listOf(
    Credit("libdatachannel · libdatachannel-java", R.string.credit_datachannel, "MPL-2.0", "https://github.com/opencollab-incubator/libdatachannel-java", "MPL-2.0.txt"),
    Credit("Kotlin · kotlinx.coroutines · kotlinx.serialization", R.string.credit_library, "Apache-2.0", "https://kotlinlang.org", APACHE),
    Credit("AndroidX · Jetpack Compose · Material 3 · Room · Navigation", R.string.credit_library, "Apache-2.0", "https://developer.android.com/jetpack", APACHE),
    Credit("Hilt (Dagger)", R.string.credit_library, "Apache-2.0", "https://dagger.dev/hilt", APACHE),
    Credit("Ktor · OkHttp", R.string.credit_library, "Apache-2.0", "https://ktor.io", APACHE),
    Credit("Coil", R.string.credit_library, "Apache-2.0", "https://coil-kt.github.io/coil", APACHE),
    Credit("Apache Commons Compress", R.string.credit_library, "Apache-2.0", "https://commons.apache.org/proper/commons-compress", APACHE),
    Credit("XZ for Java", R.string.credit_library, "0BSD", "https://tukaani.org/xz/java.html"),
    Credit("Material Symbols", R.string.credit_icons, "Apache-2.0", "https://fonts.google.com/icons", APACHE),
)

/** Parts the app fetches for the user when a server needs them. */
private val FETCHED = listOf(
    Credit("Pumpkin", R.string.credit_pumpkin, "GPL-3.0", "https://github.com/Pumpkin-MC/Pumpkin", "GPL-3.0.txt"),
    Credit("OpenJDK", R.string.credit_openjdk, "GPL-2.0 + Classpath Exception", "https://github.com/AngelAuraMC/angelauramc-openjdk-build", "GPL-2.0-with-classpath-exception.txt"),
    Credit("Node.js · npm", R.string.credit_node, "MIT · Artistic-2.0", "https://nodejs.org"),
    Credit("Python · pip", R.string.credit_python, "PSF-2.0 · MIT", "https://www.python.org"),
    Credit("Termux packages", R.string.credit_termux, "Apache-2.0 / various", "https://github.com/termux/termux-packages"),
    Credit("Java Native Access (JNA)", R.string.credit_jna, "Apache-2.0 / LGPL-2.1", "https://github.com/java-native-access/jna", APACHE),
    Credit("Geyser · Floodgate", R.string.credit_geyser, "MIT", "https://geysermc.org"),
    Credit("Simple Voice Chat", R.string.credit_voice, "LGPL-3.0", "https://modrinth.com/plugin/simple-voice-chat"),
    Credit("BlueMap", R.string.credit_bluemap, "MIT", "https://bluemap.bluecolored.de"),
    Credit("ViaVersion · ViaBackwards", R.string.credit_via, "GPL-3.0", "https://viaversion.com", "GPL-3.0.txt"),
    Credit("Chunky", R.string.credit_chunky, "GPL-3.0", "https://modrinth.com/plugin/chunky", "GPL-3.0.txt"),
)

/** Services the app talks to. */
private val SERVICES = listOf(
    Credit("mcjars.app", R.string.credit_mcjars, "", "https://mcjars.app"),
    Credit("Modrinth", R.string.credit_modrinth, "", "https://modrinth.com"),
    Credit("Pumpkin Market", R.string.credit_market, "", "https://market.pumpkinmc.org"),
    Credit("MC Heads", R.string.credit_heads, "", "https://mc-heads.net"),
    Credit("minecraft-assets", R.string.credit_item_pictures, "", "https://github.com/InventivetalentDev/minecraft-assets"),
)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) { Column { content() } }
    }
}

@Composable
private fun Line(title: String, text: String? = null, trailing: String? = null, link: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 10.dp))
        if (link) Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(start = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The entries of [list] as rows of a connected block. */
private fun dev.xcrafttm.hostlet.ui.common.GroupScope.credits(list: List<Credit>, open: (Credit) -> Unit) {
    list.forEach { c -> row(onClick = { open(c) }) { Line(c.name, c.what.let { stringResource(it) }, trailing = c.license.ifEmpty { null }, link = c.license.isEmpty()) } }
}

/**
 * About the app: version, who made it, the privacy policy, and credits with the licenses of
 * everything the app contains or fetches. A full-screen page over the settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val info = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() }
    val german = remember { context.resources.configuration.locales[0].language == "de" }
    // A text shown on top of the page: its title, its content, and whether it is Markdown.
    var reading by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    fun asset(path: String) = runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }.getOrDefault("")
    val privacyTitle = stringResource(R.string.about_privacy)
    val licenseTitle = stringResource(R.string.about_license)

    Dialog(onDismissRequest = { if (reading != null) reading = null else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(enabled = reading != null) { reading = null }
        val text = reading
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(text?.first ?: stringResource(R.string.about_title), maxLines = 1) },
                    navigationIcon = { IconButton(onClick = { if (text != null) reading = null else onClose() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                )
            },
        ) { pad ->
            if (text != null) {
                Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    if (text.third) Markdown(text.second)
                    else Text(text.second, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.horizontalScroll(rememberScrollState()))
                }
                return@Scaffold
            }
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.app_name)) {
                    row { Line(stringResource(R.string.about_version), "${info?.versionName ?: "?"} (${info?.let { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it) } ?: "?"})") }
                    row(onClick = { uri.openUri("https://github.com/XCraftTM/XC-Hostlet/releases") }) { Line(stringResource(R.string.about_updates), stringResource(R.string.about_updates_help), link = true) }
                    row(onClick = { uri.openUri("https://github.com/XCraftTM") }) { Line(stringResource(R.string.about_creator), "XCraftTM", link = true) }
                    row(onClick = { reading = Triple("XC Hostlet · GPL-3.0", "https://github.com/XCraftTM/XC-Hostlet\n\n" + asset("licenses/GPL-3.0.txt"), false) }) { Line(licenseTitle, stringResource(R.string.about_license_help), trailing = "GPL-3.0") }
                    row(onClick = { reading = Triple(privacyTitle, asset(if (german) "about/privacy-de.md" else "about/privacy-en.md"), true) }) { Line(privacyTitle, stringResource(R.string.about_privacy_help)) }
                }
                Text(stringResource(R.string.about_trademark), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                val open = { c: Credit -> if (c.text != null) reading = Triple("${c.name} · ${c.license}", "${c.url}\n\n" + asset("licenses/${c.text}"), false) else uri.openUri(c.url) }
                dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.about_included)) { credits(INCLUDED, open) }
                dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.about_fetched)) { credits(FETCHED, open) }
                dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.about_services)) { credits(SERVICES, open) }
                Text(stringResource(R.string.about_thanks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
