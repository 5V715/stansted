package dev.silas.infra.server

import dev.silas.Config
import dev.silas.api.CreateLinkRequest
import dev.silas.api.ErrorResponse
import dev.silas.api.toResponse
import dev.silas.api.validate
import dev.silas.domain.Link
import dev.silas.infra.database.LinkRepository
import dev.silas.infra.database.LinkRepository.ShortUrlTakenException
import dev.silas.util.RandomAlphaNumeric
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.auth.AuthenticationStrategy
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.util.getOrFail
import io.ktor.util.toMap

/** How often a randomly generated short url is re-rolled when it collides with an existing one. */
private const val RANDOM_SHORT_URL_ATTEMPTS = 5

/** Request headers that are never stored with a hit, as they carry the visitor's credentials. */
private val sensitiveHeaders =
    setOf(HttpHeaders.Authorization, HttpHeaders.ProxyAuthorization, HttpHeaders.Cookie).map { it.lowercase() }

context(config: Config)
fun Application.configureApiRouting() {
    routing {
        authenticate(
            AUTHENTICATION_CONFIG_NAME,
            strategy =
                when (config.auth.isEnabled()) {
                    true -> AuthenticationStrategy.Required
                    else -> AuthenticationStrategy.Optional
                },
        ) {
            post("/") {
                val request = call.receive<CreateLinkRequest>()
                when (val problem = request.validate()) {
                    null -> {
                        when (val link = createLink(request)) {
                            null -> call.respond(HttpStatusCode.Conflict, ErrorResponse("short url is already taken"))
                            else -> call.respond(HttpStatusCode.Accepted, link.toResponse())
                        }
                    }

                    else -> {
                        call.respond(HttpStatusCode.BadRequest, ErrorResponse(problem))
                    }
                }
            }
            get("/") {
                call.respond(config.linkRepository.getAll().map { it.toResponse() })
            }
        }
        get("/{shortUrl}") {
            val headers =
                call.request.headers
                    .toMap()
                    .filterKeys { it.lowercase() !in sensitiveHeaders }
            when (val target = config.linkRepository.findAndHit(call.parameters.getOrFail("shortUrl"), headers)) {
                null -> {
                    call.respond(HttpStatusCode.NotFound)
                }

                else -> {
                    call.response.header(HttpHeaders.Location, target)
                    call.respond(HttpStatusCode.TemporaryRedirect)
                }
            }
        }
    }
}

/** Creates the requested link, or returns `null` if its short url is taken. */
context(config: Config)
private suspend fun createLink(request: CreateLinkRequest): Link? {
    val requested = request.shortUrl
    repeat(if (requested == null) RANDOM_SHORT_URL_ATTEMPTS else 1) {
        val shortUrl = requested ?: RandomAlphaNumeric(config.shortLinkLength)
        try {
            return config.linkRepository.insert(LinkRepository.NewLink(shortUrl = shortUrl, fullUrl = request.fullUrl))
        } catch (_: ShortUrlTakenException) {
            // custom short url: conflict, generated one: roll again
        }
    }
    return null
}
