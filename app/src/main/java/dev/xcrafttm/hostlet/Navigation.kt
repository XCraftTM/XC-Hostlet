package dev.xcrafttm.hostlet

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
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
@Serializable data class ServerRoute(val id: Long)
@Serializable data class ServerSettingsRoute(val id: Long)
@Serializable data class PropertiesRoute(val id: Long)

@Composable
fun HostletNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = ServersRoute) {
        composable<ServersRoute> {
            ServersScreen(onCreate = { nav.navigate(CreateRoute) }, onOpen = { nav.navigate(ServerRoute(it)) }, onConnector = { nav.navigate(ConnectorRoute) }, onSystem = { nav.navigate(SystemRoute) })
        }
        composable<SystemRoute> { dev.xcrafttm.hostlet.ui.system.SystemScreen(onBack = { nav.popBackStack() }) }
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
