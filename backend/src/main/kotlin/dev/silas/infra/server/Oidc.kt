package dev.silas.infra.server

import dev.silas.Config.OidcSettings
import dev.silas.OIDC_CALLBACK_PATH
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.http.Cookie
import io.ktor.http.CookieEncoding
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import io.ktor.server.auth.OAuthServerSettings
import io.ktor.util.StatelessHmacNonceManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The signed in user of the admin console, kept in a signed cookie. */
@Serializable
data class AdminSession(
    val user: String,
    val expiresAtEpochSeconds: Long,
) {
    fun isValid(nowEpochSeconds: Long = System.currentTimeMillis() / 1000): Boolean = nowEpochSeconds < expiresAtEpochSeconds
}

/** The part of `/.well-known/openid-configuration` that is needed for the authorization code flow. */
@Serializable
data class OidcDiscovery(
    @SerialName("authorization_endpoint") val authorizationEndpoint: String,
    @SerialName("token_endpoint") val tokenEndpoint: String,
    @SerialName("userinfo_endpoint") val userinfoEndpoint: String,
)

@Serializable
data class OidcUserInfo(
    val sub: String,
    @SerialName("preferred_username") val preferredUsername: String? = null,
    val email: String? = null,
) {
    val name: String get() = preferredUsername ?: email ?: sub
}

class OidcException(
    message: String,
) : RuntimeException(message)

/**
 * OpenID Connect authorization code flow against the configured provider.
 *
 * Nothing is kept on the server: the `state` is an hmac signed nonce that the browser also holds in a cookie,
 * and the PKCE verifier is derived from that state. A login therefore survives a restart and works with more than one instance.
 */
class OidcClient(
    private val settings: OidcSettings,
    private val httpClient: HttpClient,
) {
    private val key = MessageDigest.getInstance("SHA-256").digest("stansted:${settings.clientSecret}".toByteArray())
    private val nonceManager = StatelessHmacNonceManager(SecretKeySpec(key, HMAC), timeoutMillis = STATE_TIMEOUT_MILLIS)
    private val discoveryLock = Mutex()
    private var discovery: OidcDiscovery? = null

    /** Key the session cookie is signed with. Derived from the client secret, so there is nothing extra to configure. */
    val sessionSigningKey: ByteArray = hmac("session")

    /** The provider is asked once, on the first sign in, so the service starts even while the provider is down. */
    private suspend fun discover(): OidcDiscovery =
        discoveryLock.withLock {
            discovery ?: run {
                val response = httpClient.get("${settings.issuer.trimEnd('/')}/.well-known/openid-configuration")
                if (!response.status.isSuccess()) throw OidcException("discovery at ${settings.issuer} failed: ${response.status}")
                response.body<OidcDiscovery>().also { discovery = it }
            }
        }

    suspend fun serverSettings(): OAuthServerSettings.OAuth2ServerSettings {
        val endpoints = discover()
        return OAuthServerSettings.OAuth2ServerSettings(
            name = "oidc",
            authorizeUrl = endpoints.authorizationEndpoint,
            accessTokenUrl = endpoints.tokenEndpoint,
            requestMethod = HttpMethod.Post,
            clientId = settings.clientId,
            clientSecret = settings.clientSecret,
            defaultScopes = settings.scopes,
            accessTokenRequiresBasicAuth = true,
            nonceManager = nonceManager,
            authorizeUrlInterceptor = {
                parameters["state"]?.let { state ->
                    parameters["code_challenge"] = challengeFor(state)
                    parameters["code_challenge_method"] = "S256"
                }
            },
            extraTokenParametersProvider = { _, callback -> listOf("code_verifier" to verifierFor(callback.state)) },
            // the state is tied to the browser that started the sign in, so a callback cannot be planted in another one
            onStateCreated = { call, state ->
                call.response.cookies.append(
                    Cookie(
                        name = STATE_COOKIE,
                        value = state,
                        encoding = CookieEncoding.BASE64_ENCODING,
                        maxAge = (STATE_TIMEOUT_MILLIS / 1000).toInt(),
                        path = OIDC_CALLBACK_PATH,
                        secure = settings.publicUrl.startsWith("https://"),
                        httpOnly = true,
                        extensions = mapOf("SameSite" to "Lax"),
                    ),
                )
            },
            verifyState = { call, state -> call.request.cookies[STATE_COOKIE, CookieEncoding.BASE64_ENCODING] == state },
        )
    }

    /** Who the access token belongs to, as told by the provider. Fails if that user may not use the console. */
    suspend fun userInfo(accessToken: String): OidcUserInfo {
        val response = httpClient.get(discover().userinfoEndpoint) { bearerAuth(accessToken) }
        if (!response.status.isSuccess()) throw OidcException("userinfo request failed: ${response.status}")
        val user = response.body<OidcUserInfo>()
        if (settings.allowedUsers.isNotEmpty() && user.preferredUsername !in settings.allowedUsers) {
            throw OidcException("user '${user.name}' is not allowed to sign in")
        }
        return user
    }

    fun newSession(user: OidcUserInfo): AdminSession =
        AdminSession(user.name, System.currentTimeMillis() / 1000 + settings.sessionHours * SECONDS_PER_HOUR)

    internal fun verifierFor(state: String): String = base64Url(hmac("pkce:$state"))

    internal fun challengeFor(state: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifierFor(state).toByteArray(Charsets.US_ASCII)))

    private fun hmac(value: String): ByteArray = Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }.doFinal(value.toByteArray())

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private companion object {
        const val HMAC = "HmacSHA256"
        const val STATE_COOKIE = "stansted_login_state"
        const val STATE_TIMEOUT_MILLIS = 10 * 60 * 1000L
        const val SECONDS_PER_HOUR = 3600L
    }
}
