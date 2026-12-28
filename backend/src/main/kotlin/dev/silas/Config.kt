package dev.silas

import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource
import com.sksamuel.hoplite.sources.SystemPropertiesPropertySource
import dev.silas.infra.database.LinkRepository
import dev.silas.infra.geo.GeoLookup
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionFactory
import io.r2dbc.postgresql.api.Notification
import io.r2dbc.postgresql.api.PostgresqlConnection
import io.r2dbc.postgresql.api.PostgresqlResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.reactive.asFlow
import kotlinx.serialization.json.Json
import org.flywaydb.core.Flyway
import org.jooq.DSLContext
import org.jooq.impl.DSL
import reactor.core.publisher.Flux
import java.io.File
import java.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Loads the [Config]: defaults, overridden by environment variables (`AUTH__PASSWORD`),
 * overridden by system properties (`-Dconfig.override.auth.password`).
 */
fun loadConfig(
    environment: () -> Map<String, String> = System::getenv,
    systemProperties: () -> Map<String, String> = {
        System.getProperties().stringPropertyNames().associateWith(System::getProperty)
    },
): Config =
    ConfigLoaderBuilder
        .defaultWithoutPropertySources()
        .addPropertySource(SystemPropertiesPropertySource(systemProperties))
        .addPropertySource(EnvironmentVariablesPropertySource({ environment().mapKeys { (name, _) -> name.toHoplitePath() } }))
        .build()
        .loadConfigOrThrow<Config>()

/**
 * Environment variables nest with two underscores (`POSTGRES__POOL_SIZE` is `postgres.poolSize`).
 * Hoplite itself nests on a single underscore, so `__` becomes `_` and the underscores inside a name are dropped.
 */
private fun String.toHoplitePath(): String = split("__").joinToString("_") { it.replace("_", "") }

const val OIDC_CALLBACK_PATH = "/admin/login/callback"

interface DatabaseMigration {
    val flyway: Flyway
}

interface JooqDslAccess {
    val dslContext: DSLContext
}

interface LinkRepositoryAccess {
    val linkRepository: LinkRepository
}

interface JsonSerializationAccess {
    val json: Json
}

interface PrometheusMeterRegistryAccess {
    val appMicrometerRegistry: PrometheusMeterRegistry
}

data class Config(
    val port: Int = 8080,
    val postgres: DatabaseSettings = DatabaseSettings(),
    val auth: AuthenticationSettings = AuthenticationSettings(),
    val geo: GeoSettings = GeoSettings(),
    val shortLinkLength: Int = 6,
) : DatabaseMigration,
    JooqDslAccess,
    LinkRepositoryAccess,
    JsonSerializationAccess,
    PrometheusMeterRegistryAccess {
    override val flyway: Flyway by lazy {
        with(postgres) {
            Flyway
                .configure()
                .dataSource(
                    jdbcUrl,
                    username,
                    password,
                ).load()
        }
    }

    private val connectionFactory by lazy {
        with(postgres) {
            PostgresqlConnectionFactory(
                PostgresqlConnectionConfiguration
                    .builder()
                    .host(hostname)
                    .port(port)
                    .username(username)
                    .password(password)
                    .database(database) // optional
                    .build(),
            )
        }
    }

    private val connectionPool by lazy {
        with(postgres) {
            val configuration =
                ConnectionPoolConfiguration
                    .builder(connectionFactory)
                    .maxIdleTime(Duration.ofMinutes(10))
                    .maxSize(poolSize)
                    .build()
            ConnectionPool(configuration)
        }
    }

    private val notificationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Change notifications published by the database triggers.
     *
     * All subscribers share a single `LISTEN` connection. It is opened with the first subscriber,
     * closed shortly after the last one left and re-established when it breaks.
     */
    val eventNotification: SharedFlow<String> by lazy {
        Flux
            .usingWhen(
                connectionFactory.create(),
                { connection ->
                    connection
                        .createStatement("LISTEN link_event_notification")
                        .execute()
                        .flatMap(PostgresqlResult::getRowsUpdated)
                        .thenMany(connection.notifications.mapNotNull<String>(Notification::getParameter))
                },
                PostgresqlConnection::close,
            ).asFlow()
            .retryWhen { _, attempt ->
                delay(minOf(attempt + 1, 30).seconds)
                true
            }.shareIn(notificationScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000))
    }

    override val dslContext by lazy {
        DSL.using(connectionPool)
    }

    override val json: Json by lazy {
        Json {
            isLenient = true
        }
    }

    override val appMicrometerRegistry: PrometheusMeterRegistry by lazy {
        PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
    }

    data class DatabaseSettings(
        val hostname: String = "localhost",
        val port: Int = 5432,
        val username: String = "postgres",
        val password: String = "postgres",
        val database: String = "postgres",
        val poolSize: Int = 5,
    ) {
        val jdbcUrl by lazy {
            "jdbc:postgresql://$hostname:$port/$database?user=$username"
        }
    }

    /** Tells where a visitor comes from. Knows nothing if the database files are not there. */
    val geoLookup: GeoLookup by lazy { GeoLookup.open(File(geo.database), File(geo.asnDatabase)) }

    /** Talks to the OpenID Connect provider (discovery, token exchange, userinfo). */
    val oidcHttpClient: HttpClient by lazy {
        HttpClient(Java) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
    }

    override val linkRepository: LinkRepository by lazy {
        LinkRepository()
    }

    data class AuthenticationSettings(
        val username: String = "stansted",
        val password: String? = null,
        val oidc: OidcSettings? = null,
    ) {
        /** Basic auth, meant for scripts that talk to the api. */
        fun isEnabled(): Boolean = password != null

        fun isOidcEnabled(): Boolean = oidc != null
    }

    /** MaxMind DB (`.mmdb`) files the visitors are located with. The image ships the DB-IP Lite ones at these paths. */
    data class GeoSettings(
        /** Country, region, city and coordinates: DB-IP City / Country Lite, GeoLite2 City / Country. */
        val database: String = "/data/geo/city.mmdb",
        /** Network the address belongs to: DB-IP ASN Lite, GeoLite2 ASN. */
        val asnDatabase: String = "/data/geo/asn.mmdb",
    )

    /** Sign in to the admin console through an OpenID Connect provider such as Authelia. */
    data class OidcSettings(
        /** Base url of the provider, `<issuer>/.well-known/openid-configuration` has to exist. */
        val issuer: String,
        val clientId: String,
        val clientSecret: String,
        /** Url this service is reached at by browsers, e.g. `https://l.example.org`. The redirect uri is derived from it. */
        val publicUrl: String,
        val scopes: List<String> = listOf("openid", "profile", "email"),
        /** `preferred_username`s that may sign in. Empty: everybody the provider lets through. */
        val allowedUsers: List<String> = emptyList(),
        val sessionHours: Long = 12,
    ) {
        val redirectUri: String = "${publicUrl.trimEnd('/')}$OIDC_CALLBACK_PATH"
    }
}
