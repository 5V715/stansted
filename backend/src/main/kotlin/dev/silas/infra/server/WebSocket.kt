package dev.silas.infra.server

import dev.silas.Config
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import kotlin.time.Duration.Companion.seconds

context(config: Config)
fun Application.configureWebSockets() {
    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 15.seconds
    }

    routing {
        // pushes the (identifier only) change notifications of the database to the admin console
        val updates: Route.() -> Unit = {
            webSocket("/update") {
                config.eventNotification.collect {
                    send(Frame.Text(it))
                }
            }
        }
        // browsers send the session cookie with the handshake, but not basic auth credentials
        if (config.auth.isOidcEnabled()) administrative(updates) else updates()
    }
}
