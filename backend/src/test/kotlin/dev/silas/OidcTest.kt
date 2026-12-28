package dev.silas

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.startsWith
import dev.silas.Config.AuthenticationSettings
import dev.silas.Config.OidcSettings
import dev.silas.api.SessionResponse
import dev.silas.infra.server.configureAdminRouting
import dev.silas.infra.server.configureApiRouting
import dev.silas.infra.server.configureAuthentication
import dev.silas.infra.server.configureContentNegotiation
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.basicAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.every
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test

private const val ISSUER = "https://auth.example.org"

/** Signs in to the console against a fake OpenID Connect provider. */
class OidcTest {
    private val oidc =
        OidcSettings(
            issuer = ISSUER,
            clientId = "stansted",
            clientSecret = "client-secret",
            publicUrl = "http://localhost",
        )

    /** What the fake provider was asked at its token endpoint. */
    private class Provider {
        var tokenRequest: Parameters? = null
        var tokenAuthorization: String? = null
        var userinfoAuthorization: String? = null
    }

    private fun runWithOidc(
        auth: AuthenticationSettings = AuthenticationSettings(oidc = oidc),
        block: suspend ApplicationTestBuilder.(provider: Provider, browser: HttpClient) -> Unit,
    ) {
        val config = testConfig().also { every { it.auth } returns auth }
        val provider = Provider()
        with(config) {
            testApplication {
                externalServices {
                    hosts(ISSUER) {
                        routing {
                            get("/.well-known/openid-configuration") {
                                call.respondText(
                                    """
                                    {
                                      "issuer": "$ISSUER",
                                      "authorization_endpoint": "$ISSUER/api/oidc/authorization",
                                      "token_endpoint": "$ISSUER/api/oidc/token",
                                      "userinfo_endpoint": "$ISSUER/api/oidc/userinfo",
                                      "jwks_uri": "$ISSUER/jwks.json"
                                    }
                                    """.trimIndent(),
                                    ContentType.Application.Json,
                                )
                            }
                            post("/api/oidc/token") {
                                provider.tokenRequest = call.receiveParameters()
                                provider.tokenAuthorization = call.request.headers[HttpHeaders.Authorization]
                                call.respondText(
                                    """{"access_token": "the-access-token", "token_type": "bearer", "expires_in": 3600}""",
                                    ContentType.Application.Json,
                                )
                            }
                            get("/api/oidc/userinfo") {
                                provider.userinfoAuthorization = call.request.headers[HttpHeaders.Authorization]
                                call.respondText(
                                    """{"sub": "5f1c", "preferred_username": "silas", "email": "silas@example.org", "groups": ["admins"]}""",
                                    ContentType.Application.Json,
                                )
                            }
                        }
                    }
                }
                val backChannel = createClient { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }
                application {
                    configureAuthentication(backChannel)
                    configureContentNegotiation()
                    configureApiRouting()
                    configureAdminRouting()
                }
                val browser =
                    createClient {
                        followRedirects = false
                        install(HttpCookies)
                        install(ContentNegotiation) { json(DefaultJsonConfig) }
                    }
                block(provider, browser)
            }
        }
    }

    private suspend fun HttpClient.callback(state: String): HttpResponse =
        get("/admin/login/callback") {
            parameter("code", "the-code")
            parameter("state", state)
        }

    private suspend fun HttpClient.signIn(): HttpResponse {
        val authorization = Url(get("/admin/login").headers[HttpHeaders.Location]!!)
        return callback(authorization.parameters["state"]!!)
    }

    @Test
    fun `console and api are closed without a session`() =
        runWithOidc { _, browser ->
            val console = browser.get("/admin/")
            assertThat(console.status).isEqualTo(HttpStatusCode.Found)
            assertThat(console.headers[HttpHeaders.Location]).isEqualTo("/admin/login")

            val api = browser.get("/")
            assertThat(api.status).isEqualTo(HttpStatusCode.Unauthorized)
            // no basic auth challenge, a browser would answer it with a password dialog
            assertThat(api.headers[HttpHeaders.WWWAuthenticate]).isNull()

            assertThat(browser.get("/admin/session").body<SessionResponse>())
                .isEqualTo(SessionResponse(user = null, loginUrl = "/admin/login", logoutUrl = null))
        }

    @Test
    fun `admin without the trailing slash leads to the console`() =
        runWithOidc(AuthenticationSettings()) { _, browser ->
            val response = browser.get("/admin")
            assertThat(response.status).isEqualTo(HttpStatusCode.Found)
            assertThat(response.headers[HttpHeaders.Location]).isEqualTo("/admin/")

            assertThat(browser.get("/admin/").status).isEqualTo(HttpStatusCode.OK)
        }

    @Test
    fun `short links stay public`() =
        runWithOidc { _, browser ->
            assertThat(browser.get("/short").status).isEqualTo(HttpStatusCode.TemporaryRedirect)
        }

    @Test
    fun `login sends the browser to the provider`() =
        runWithOidc { _, browser ->
            val response = browser.get("/admin/login")

            assertThat(response.status).isEqualTo(HttpStatusCode.Found)
            val location = response.headers[HttpHeaders.Location]!!
            assertThat(location).startsWith("$ISSUER/api/oidc/authorization?")
            val parameters = Url(location).parameters
            assertThat(parameters["client_id"]).isEqualTo("stansted")
            assertThat(parameters["response_type"]).isEqualTo("code")
            assertThat(parameters["redirect_uri"]).isEqualTo("http://localhost/admin/login/callback")
            assertThat(parameters["scope"]).isEqualTo("openid profile email")
            assertThat(parameters["code_challenge_method"]).isEqualTo("S256")
            assertThat(parameters["state"]).isNotNull()
            assertThat(parameters["code_challenge"]).isNotNull()
        }

    @Test
    fun `callback exchanges the code and opens a session`() =
        runWithOidc { provider, browser ->
            val authorization = Url(browser.get("/admin/login").headers[HttpHeaders.Location]!!)
            val state = authorization.parameters["state"]!!

            val callback = browser.callback(state)

            assertThat(callback.status).isEqualTo(HttpStatusCode.Found)
            assertThat(callback.headers[HttpHeaders.Location]).isEqualTo("/admin/")
            // the code was redeemed with the client credentials and the pkce verifier that belongs to the challenge
            val tokenRequest = provider.tokenRequest!!
            assertThat(tokenRequest["grant_type"]).isEqualTo("authorization_code")
            assertThat(tokenRequest["code"]).isEqualTo("the-code")
            assertThat(tokenRequest["redirect_uri"]).isEqualTo("http://localhost/admin/login/callback")
            assertThat(provider.tokenAuthorization!!).startsWith("Basic ")
            val challenge =
                Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(tokenRequest["code_verifier"]!!.toByteArray()),
                )
            assertThat(challenge).isEqualTo(authorization.parameters["code_challenge"])
            assertThat(provider.userinfoAuthorization).isEqualTo("Bearer the-access-token")

            // the session opens the api and the console
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.OK)
            assertThat(browser.get("/admin/index.html").status).isEqualTo(HttpStatusCode.OK)
            assertThat(browser.get("/admin/session").body<SessionResponse>())
                .isEqualTo(SessionResponse(user = "silas", loginUrl = "/admin/login", logoutUrl = "/admin/logout"))
        }

    @Test
    fun `callback with a forged state opens no session`() =
        runWithOidc { provider, browser ->
            browser.callback("forged")

            assertThat(provider.tokenRequest).isNull()
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.Unauthorized)
        }

    @Test
    fun `callback in another browser than the one that started the sign in opens no session`() =
        runWithOidc { provider, browser ->
            val state = Url(browser.get("/admin/login").headers[HttpHeaders.Location]!!).parameters["state"]!!
            val otherBrowser =
                createClient {
                    followRedirects = false
                    install(HttpCookies)
                }

            otherBrowser.callback(state)

            assertThat(provider.tokenRequest).isNull()
            assertThat(otherBrowser.get("/").status).isEqualTo(HttpStatusCode.Unauthorized)
        }

    @Test
    fun `users that are not on the list are refused`() =
        runWithOidc(AuthenticationSettings(oidc = oidc.copy(allowedUsers = listOf("somebody-else")))) { _, browser ->
            val callback = browser.signIn()

            assertThat(callback.status).isEqualTo(HttpStatusCode.Forbidden)
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.Unauthorized)
        }

    @Test
    fun `listed users may sign in`() =
        runWithOidc(AuthenticationSettings(oidc = oidc.copy(allowedUsers = listOf("silas")))) { _, browser ->
            assertThat(browser.signIn().headers[HttpHeaders.Location]).isEqualTo("/admin/")
        }

    @Test
    fun `logout closes the session`() =
        runWithOidc { _, browser ->
            browser.signIn()
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.OK)

            val logout = browser.get("/admin/logout")

            assertThat(logout.status).isEqualTo(HttpStatusCode.OK)
            assertThat(logout.body<String>()).contains("Signed out")
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.Unauthorized)
        }

    @Test
    fun `basic auth keeps working for scripts next to the sign in`() =
        runWithOidc(AuthenticationSettings(password = "secret", oidc = oidc)) { _, browser ->
            assertThat(browser.get("/") { basicAuth("stansted", "secret") }.status).isEqualTo(HttpStatusCode.OK)
            assertThat(browser.get("/") { basicAuth("stansted", "wrong") }.status).isEqualTo(HttpStatusCode.Unauthorized)
            assertThat(browser.get("/").status).isEqualTo(HttpStatusCode.Unauthorized)
        }
}
