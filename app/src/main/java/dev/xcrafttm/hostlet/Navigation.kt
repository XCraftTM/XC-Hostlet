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
@Serializable data class MapRoute(val port: Int)
@Serializable data class ServerRoute(val id: Long)
@Serializable data class ServerSettingsRoute(val id: Long)
@Serializable data class PropertiesRoute(val id: Long)

@Composable
fun HostletNavHost() {
    val nav = rememberNavController()
    // Short, directional transitions: a new screen comes in from the right and leaves the same
    // way. The library's default is a slow cross-fade of both screens, which looks wrong on back.
    val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(260)
    val fade = androidx.compose.animation.core.tween<Float>(200)
    NavHost(
        nav, startDestination = ServersRoute,
        enterTransition = { androidx.compose.animation.slideInHorizontally(spec) { it / 6 } + androidx.compose.animation.fadeIn(fade) },
        exitTransition = { androidx.compose.animation.fadeOut(fade) },
        popEnterTransition = { androidx.compose.animation.fadeIn(fade) },
        popExitTransition = { androidx.compose.animation.slideOutHorizontally(spec) { it / 6 } + androidx.compose.animation.fadeOut(fade) },
    ) {
        composable<ServersRoute> {
            ServersScreen(onCreate = { nav.navigate(CreateRoute) }, onOpen = { nav.navigate(ServerRoute(it)) }, onConnector = { nav.navigate(ConnectorRoute) }, onSystem = { nav.navigate(SystemRoute) }, onAppSettings = { nav.navigate(AppSettingsRoute) })
        }
        composable<SystemRoute> { dev.xcrafttm.hostlet.ui.system.SystemScreen(onBack = { nav.popBackStack() }) }
        composable<AppSettingsRoute> { dev.xcrafttm.hostlet.ui.settings.AppSettingsScreen(onBack = { nav.popBackStack() }, onSystem = { nav.navigate(SystemRoute) }) }
        composable<MapRoute> { entry -> dev.xcrafttm.hostlet.ui.detail.MapScreen(entry.toRoute<MapRoute>().port, onBack = { nav.popBackStack() }) }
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
                onMap = { nav.navigate(MapRoute(it)) },
            )
        }
        composable<ServerSettingsRoute> { ServerSettingsScreen(onBack = { nav.popBackStack() }) }
        composable<PropertiesRoute> { PropertiesScreen(onBack = { nav.popBackStack() }) }
    }
}
