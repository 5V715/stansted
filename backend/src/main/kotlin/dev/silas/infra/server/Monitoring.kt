package dev.silas.infra.server

import dev.silas.Config
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

context(config: Config)
fun Application.configureMonitoring() {
    install(MicrometerMetrics) {
        registry = config.appMicrometerRegistry
    }
    routing {
        get("/metrics") {
            call.respond(config.appMicrometerRegistry.scrape())
        }
    }
}
