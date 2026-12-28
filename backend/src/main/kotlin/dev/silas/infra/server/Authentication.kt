package dev.silas.infra.server

import dev.silas.Config
import dev.silas.OIDC_CALLBACK_PATH
import dev.silas.api.SessionResponse
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.AuthenticationStrategy
import io.ktor.server.auth.OAuthAccessTokenResponse
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.authentication
import io.ktor.server.auth.basic
import io.ktor.server.auth.oauth
import io.ktor.server.auth.principal
import io.ktor.server.auth.session
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.sessions.SessionTransportTransformerMessageAuthentication
import io.ktor.server.sessions.Sessions
import io.ktor.server.sessions.clear
import io.ktor.server.sessions.cookie
import io.ktor.server.sessions.get
import io.ktor.server.sessions.sessions
import io.ktor.server.sessions.set

const val AUTHENTICATION_CONFIG_NAME = "basic-auth"

/** Session of a user who signed in through OpenID Connect. Without one the request is answered with `401`. */
const val SESSION_AUTHENTICATION = "session"

/** The same session, but without one the browser is sent to the sign in. */
const val SESSION_OR_LOGIN_AUTHENTICATION = "session-or-login"
private const val OIDC_AUTHENTICATION = "oidc"

const val LOGIN_PATH = "/admin/login"
const val LOGOUT_PATH = "/admin/logout"
const val SESSION_PATH = "/admin/session"
private const val SESSION_COOKIE = "stansted_session"

private val logger = KotlinLogging.logger {}

context(config: Config)
fun Application.configureAuthentication(oidcHttpClient: HttpClient? = null) {
    val oidcSettings = config.auth.oidc
    val oidc = oidcSettings?.let { OidcClient(it, oidcHttpClient ?: config.oidcHttpClient) }

    if (oidcSettings != null && oidc != null) {
        install(Sessions) {
            cookie<AdminSession>(SESSION_COOKIE) {
                cookie.path = "/"
                cookie.httpOnly = true
                cookie.secure = oidcSettings.publicUrl.startsWith("https://")
                cookie.extensions["SameSite"] = "Lax"
                cookie.maxAgeInSeconds = oidcSettings.sessionHours * 3600
                transform(SessionTransportTransformerMessageAuthentication(oidc.sessionSigningKey))
            }
        }
    }

    authentication {
        basic(name = AUTHENTICATION_CONFIG_NAME) {
            realm = "Admin"
            validate { credentials ->
                if (credentials.name == config.auth.username &&
                    credentials.password == config.auth.password
                ) {
                    UserIdPrincipal(credentials.name)
                } else {
                    null
                }
            }
        }
        if (oidcSettings != null && oidc != null) {
            session<AdminSession>(SESSION_AUTHENTICATION) {
                validate { session -> session.takeIf { it.isValid() } }
                challenge { call.respond(HttpStatusCode.Unauthorized) }
            }
            session<AdminSession>(SESSION_OR_LOGIN_AUTHENTICATION) {
                validate { session -> session.takeIf { it.isValid() } }
                challenge { call.respondRedirect(LOGIN_PATH) }
            }
            oauth(OIDC_AUTHENTICATION) {
                client = oidcHttpClient ?: config.oidcHttpClient
                urlProvider = { oidcSettings.redirectUri }
                providerLookup = { oidc.serverSettings() }
            }
        }
    }

    routing {
        // tells the console who is signed in and where to sign in or out, it is the one admin route that is always open
        get(SESSION_PATH) {
            val session = if (oidc != null) call.sessions.get<AdminSession>()?.takeIf { it.isValid() } else null
            call.respond(
                SessionResponse(
                    user = session?.user,
                    loginUrl = LOGIN_PATH.takeIf { oidc != null },
                    logoutUrl = LOGOUT_PATH.takeIf { session != null },
                ),
            )
        }
        if (oidc != null) {
            authenticate(OIDC_AUTHENTICATION) {
                // the oauth provider answers this one itself, with the redirect to the provider
                get(LOGIN_PATH) {}
                get(OIDC_CALLBACK_PATH) {
                    val tokens = call.principal<OAuthAccessTokenResponse.OAuth2>()
                    if (tokens == null) {
                        call.respond(HttpStatusCode.Unauthorized)
                        return@get
                    }
                    try {
                        val user = oidc.userInfo(tokens.accessToken)
                        call.sessions.set(oidc.newSession(user))
                        logger.info { "${user.name} signed in" }
                        call.respondRedirect("/admin/")
                    } catch (e: OidcException) {
                        logger.warn { "sign in refused: ${e.message}" }
                        call.respondText(signedOutPage("Sign in failed", e.message ?: ""), ContentType.Text.Html, HttpStatusCode.Forbidden)
                    }
                }
            }
            get(LOGOUT_PATH) {
                call.sessions.clear<AdminSession>()
                call.respondText(signedOutPage("Signed out", "You are signed out of the stansted console."), ContentType.Text.Html)
            }
        }
    }
}

/**
 * Routes that need an administrator:
 * a console session when OpenID Connect is configured, basic auth when a password is set, either of them when both are.
 * Without any of the two the routes are open, as they always were.
 */
context(config: Config)
fun Route.administrative(build: Route.() -> Unit) {
    // the session goes first: its challenge is a plain 401, so browsers do not pop up the basic auth dialog
    val providers =
        listOfNotNull(
            SESSION_AUTHENTICATION.takeIf { config.auth.isOidcEnabled() },
            AUTHENTICATION_CONFIG_NAME.takeIf { config.auth.isEnabled() },
        )
    when {
        providers.isEmpty() -> build()
        else -> authenticate(*providers.toTypedArray(), strategy = AuthenticationStrategy.FirstSuccessful, build = build)
    }
}

private fun signedOutPage(
    title: String,
    message: String,
): String =
    """
    <!DOCTYPE html>
    <html lang="en">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>$title · stansted</title>
        <style>
            body { font-family: system-ui, sans-serif; display: grid; place-items: center; height: 100vh; margin: 0; background: #f7f8fb; color: #1a1c1e; }
            main { text-align: center; }
            a { color: #1f5fa8; }
            @media (prefers-color-scheme: dark) { body { background: #111318; color: #e2e2e6; } a { color: #a9c7ff; } }
        </style>
    </head>
    <body>
    <main>
        <h1>$title</h1>
        <p>${message.escapeHtml()}</p>
        <p><a href="$LOGIN_PATH">Sign in</a></p>
    </main>
    </body>
    </html>
    """.trimIndent()

private fun String.escapeHtml(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
