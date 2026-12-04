package dev.xcrafttm.hostlet

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.xcrafttm.hostlet.ui.create.CreateServerScreen
import dev.xcrafttm.hostlet.ui.detail.ServerDetailScreen
import dev.xcrafttm.hostlet.ui.servers.ServersScreen
import kotlinx.serialization.Serializable

@Serializable object ServersRoute
@Serializable object CreateRoute
@Serializable data class ServerRoute(val id: Long)

@Composable
fun HostletNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = ServersRoute) {
        composable<ServersRoute> {
            ServersScreen(onCreate = { nav.navigate(CreateRoute) }, onOpen = { nav.navigate(ServerRoute(it)) })
        }
        composable<CreateRoute> {
            CreateServerScreen(
                onClose = { nav.popBackStack() },
                onCreated = { id -> nav.navigate(ServerRoute(id)) { popUpTo(ServersRoute) } },
            )
        }
        composable<ServerRoute> { ServerDetailScreen(onBack = { nav.popBackStack() }) }
    }
}
