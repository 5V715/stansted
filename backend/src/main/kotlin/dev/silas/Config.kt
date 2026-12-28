package dev.silas

import com.sksamuel.hoplite.ConfigLoaderBuilder
import com.sksamuel.hoplite.sources.EnvironmentVariablesPropertySource
import com.sksamuel.hoplite.sources.SystemPropertiesPropertySource
import dev.silas.infra.database.LinkRepository
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionFactory
import io.r2dbc.postgresql.api.Notification
import io.r2dbc.postgresql.api.PostgresqlResult
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.reactive.asFlow
import kotlinx.serialization.json.Json
import org.flywaydb.core.Flyway
import org.jooq.DSLContext
import org.jooq.impl.DSL
import java.time.Duration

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
    val postgres: DatabaseSettings = DatabaseSettings(),
    val auth: AuthenticationSettings = AuthenticationSettings(),
    val shortLinkLength: Int = 6,
) : DatabaseMigration,
    JooqDslAccess,
    LinkRepositoryAccess,
    JsonSerializationAccess,
    PrometheusMeterRegistryAccess {
    override val flyway: Flyway by lazy {
        with(postgres) {
            println(jdbcUrl)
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
                    .maxIdleTime(Duration.ofMillis(1000))
                    .maxSize(poolSize)
                    .build()
            ConnectionPool(configuration)
        }
    }

    val eventNotification =
        connectionFactory
            .create()
            .flatMapMany { connection ->
                connection
                    .createStatement("LISTEN link_event_notification")
                    .execute()
                    .flatMap(PostgresqlResult::getRowsUpdated)
                    .thenMany(connection.notifications.mapNotNull(Notification::getParameter))
                    .cast(String::class.java)
            }.asFlow()
            .buffer(1)

    override val dslContext by lazy {
        DSL.using(connectionPool)
    }

    override val json: Json by lazy {
        Json {
            prettyPrint = true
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

    override val linkRepository: LinkRepository by lazy {
        LinkRepository()
    }

    data class AuthenticationSettings(
        val username: String = "stansted",
        val password: String? = null,
    ) {
        fun isEnabled(): Boolean = password != null
    }
}
