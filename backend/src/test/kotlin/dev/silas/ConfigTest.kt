package dev.silas

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.Test

class ConfigTest {
    @Test
    fun `uses defaults when nothing is set`() {
        val config = loadConfig(environment = { emptyMap() }, systemProperties = { emptyMap() })

        assertThat(config.postgres.hostname).isEqualTo("localhost")
        assertThat(config.shortLinkLength).isEqualTo(6)
        assertThat(config.auth.isEnabled()).isFalse()
    }

    @Test
    fun `environment variables override defaults`() {
        val config =
            loadConfig(systemProperties = { emptyMap() }, environment = {
                mapOf(
                    "AUTH__PASSWORD" to "secret",
                    "POSTGRES__HOSTNAME" to "db",
                    "POSTGRES__PORT" to "6543",
                    "POSTGRES__POOL_SIZE" to "9",
                    "SHORT_LINK_LENGTH" to "8",
                )
            })

        assertThat(config.auth.isEnabled()).isTrue()
        assertThat(config.auth.password).isEqualTo("secret")
        assertThat(config.postgres.hostname).isEqualTo("db")
        assertThat(config.postgres.port).isEqualTo(6543)
        assertThat(config.postgres.poolSize).isEqualTo(9)
        assertThat(config.shortLinkLength).isEqualTo(8)
    }

    @Test
    fun `system properties win over environment variables`() {
        val config =
            loadConfig(
                environment = { mapOf("POSTGRES__PORT" to "6543") },
                systemProperties = { mapOf("config.override.postgres.port" to "7654") },
            )

        assertThat(config.postgres.port).isEqualTo(7654)
    }

    @Test
    fun `oidc is configured through the environment`() {
        val config =
            loadConfig(
                systemProperties = { emptyMap() },
                environment = {
                    mapOf(
                        "AUTH__OIDC__ISSUER" to "https://auth.example.org",
                        "AUTH__OIDC__CLIENT_ID" to "stansted",
                        "AUTH__OIDC__CLIENT_SECRET" to "secret",
                        "AUTH__OIDC__PUBLIC_URL" to "https://l.example.org/",
                        "AUTH__OIDC__ALLOWED_USERS" to "silas,admin",
                    )
                },
            )

        val oidc = config.auth.oidc!!
        assertThat(config.auth.isOidcEnabled()).isTrue()
        assertThat(oidc.issuer).isEqualTo("https://auth.example.org")
        assertThat(oidc.clientId).isEqualTo("stansted")
        assertThat(oidc.redirectUri).isEqualTo("https://l.example.org/admin/login/callback")
        assertThat(oidc.allowedUsers).isEqualTo(listOf("silas", "admin"))
        assertThat(oidc.scopes).isEqualTo(listOf("openid", "profile", "email"))
        assertThat(oidc.sessionHours).isEqualTo(12L)
    }
}
