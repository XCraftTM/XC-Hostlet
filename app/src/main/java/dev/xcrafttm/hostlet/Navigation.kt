package dev.xcrafttm.hostlet

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.xcrafttm.hostlet.ui.connector.ConnectorScreen
import dev.xcrafttm.hostlet.ui.create.CreateServerScreen
import dev.xcrafttm.hostlet.ui.detail.ServerDetailScreen
import dev.xcrafttm.hostlet.ui.servers.ServersScreen
import dev.xcrafttm.hostlet.ui.settings.PropertiesScreen
import dev.xcrafttm.hostlet.ui.settings.ServerSettingsScreen
import kotlinx.serialization.Serializable

@Serializable object ServersRoute
@Serializable object CreateRoute
@Serializable object ConnectorRoute
@Serializable object SystemRoute
@Serializable object AppSettingsRoute
@Serializable data class ServerRoute(val id: Long)
@Serializable data class ServerSettingsRoute(val id: Long)
@Serializable data class PropertiesRoute(val id: Long)

@Composable
fun HostletNavHost(openCreate: Boolean = false) {
    val nav = rememberNavController()
    // Coming from the first-start pages with "create my first server".
    androidx.compose.runtime.LaunchedEffect(Unit) { if (openCreate) nav.navigate(CreateRoute) }
    // Opening something lets it grow out of the screen before it with a small overshoot, and the
    // screen before it steps back; going back plays the same in reverse. Both are springs, so a
    // quick tap and a quick back never fight a fixed duration.
    val grow = dev.xcrafttm.hostlet.ui.common.jellySpring<Float>()
    val settle = dev.xcrafttm.hostlet.ui.common.softSpring<Float>()
    val rise = dev.xcrafttm.hostlet.ui.common.softSpring(androidx.compose.ui.unit.IntOffset(1, 1))
    val fade = androidx.compose.animation.core.tween<Float>(180)
    NavHost(
        nav, startDestination = ServersRoute,
        enterTransition = {
            androidx.compose.animation.scaleIn(grow, initialScale = 0.86f) + androidx.compose.animation.slideInVertically(rise) { it / 10 } + androidx.compose.animation.fadeIn(fade)
        },
        exitTransition = { androidx.compose.animation.scaleOut(settle, targetScale = 0.94f) + androidx.compose.animation.fadeOut(fade) },
        popEnterTransition = { androidx.compose.animation.scaleIn(settle, initialScale = 0.94f) + androidx.compose.animation.fadeIn(fade) },
        popExitTransition = {
            androidx.compose.animation.scaleOut(settle, targetScale = 0.86f) + androidx.compose.animation.slideOutVertically(rise) { it / 10 } + androidx.compose.animation.fadeOut(fade)
        },
    ) {
        composable<ServersRoute> {
            ServersScreen(onCreate = { nav.navigate(CreateRoute) }, onOpen = { nav.navigate(ServerRoute(it)) }, onConnector = { nav.navigate(ConnectorRoute) }, onSystem = { nav.navigate(SystemRoute) }, onAppSettings = { nav.navigate(AppSettingsRoute) })
        }
        composable<SystemRoute> { dev.xcrafttm.hostlet.ui.system.SystemScreen(onBack = { nav.popBackStack() }) }
        composable<AppSettingsRoute> { dev.xcrafttm.hostlet.ui.settings.AppSettingsScreen(onBack = { nav.popBackStack() }, onSystem = { nav.navigate(SystemRoute) }) }
        composable<ConnectorRoute> { ConnectorScreen(onBack = { nav.popBackStack() }) }
        composable<CreateRoute> {
            CreateServerScreen(
                onClose = { nav.popBackStack() },
                onCreated = { id -> nav.navigate(ServerRoute(id)) { popUpTo(ServersRoute) } },
            )
        }
        composable<ServerRoute> {
            ServerDetailScreen(
                onBack = { nav.popBackStack() },
                onSettings = { nav.navigate(ServerSettingsRoute(it)) },
                onProperties = { nav.navigate(PropertiesRoute(it)) },
            )
        }
        composable<ServerSettingsRoute> { ServerSettingsScreen(onBack = { nav.popBackStack() }) }
        composable<PropertiesRoute> { PropertiesScreen(onBack = { nav.popBackStack() }) }
    }
}
