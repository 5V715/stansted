package dev.silas

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import dev.silas.infra.database.LinkRepository
import dev.silas.infra.database.LinkRepository.NewLink
import dev.silas.infra.database.LinkRepository.ShortUrlTakenException
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import java.util.UUID
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Runs the repository against a real (embedded) postgres with the flyway migrations applied. */
class LinkRepositoryTest {
    companion object {
        private lateinit var postgres: EmbeddedPostgres
        private lateinit var config: Config

        @BeforeAll
        @JvmStatic
        fun `start postgres and migrate`() {
            postgres = EmbeddedPostgres.builder().start()
            config = Config(postgres = Config.DatabaseSettings(port = postgres.port))
            config.flyway.migrate()
        }

        @AfterAll
        @JvmStatic
        fun `stop postgres`() {
            postgres.close()
        }
    }

    private val repository = LinkRepository()

    private fun unique() = UUID.randomUUID().toString().take(12)

    @Test
    fun `inserted link is listed without hits`() =
        runBlocking {
            with(config) {
                val created = repository.insert(NewLink(unique(), "https://www.silas.dev"))

                val listed = repository.getAll().single { it.id == created.id }
                assertThat(listed.shortUrl).isEqualTo(created.shortUrl)
                assertThat(listed.fullUrl).isEqualTo("https://www.silas.dev")
                assertThat(listed.hits).isEmpty()
            }
        }

    @Test
    fun `short url can only be used once`() =
        runBlocking {
            with(config) {
                val shortUrl = unique()
                repository.insert(NewLink(shortUrl, "https://www.silas.dev"))

                assertFailure { repository.insert(NewLink(shortUrl, "https://example.org")) }
                    .isInstanceOf(ShortUrlTakenException::class)
            }
        }

    @Test
    fun `hit returns the target and is stored newest first`() =
        runBlocking {
            with(config) {
                val created = repository.insert(NewLink(unique(), "https://www.silas.dev"))

                val first = repository.findAndHit(created.shortUrl, mapOf("User-Agent" to listOf("first")))
                val second = repository.findAndHit(created.shortUrl, mapOf("User-Agent" to listOf("second"), "Accept" to listOf("a", "b")))

                assertThat(first).isEqualTo("https://www.silas.dev")
                assertThat(second).isEqualTo("https://www.silas.dev")
                val hits = repository.getAll().single { it.id == created.id }.hits
                assertThat(hits).hasSize(2)
                assertThat(hits.map { it.data["User-Agent"] }).containsExactly(listOf("second"), listOf("first"))
                assertThat(hits.first().data["Accept"]).isEqualTo(listOf("a", "b"))
            }
        }

    @Test
    fun `unknown short url records nothing`() =
        runBlocking {
            with(config) {
                assertThat(repository.findAndHit(unique(), emptyMap())).isNull()
            }
        }

    @Test
    fun `links are listed newest first`() =
        runBlocking {
            with(config) {
                val older = repository.insert(NewLink(unique(), "https://www.silas.dev/older"))
                val newer = repository.insert(NewLink(unique(), "https://www.silas.dev/newer"))

                val ids = repository.getAll().map { it.id }
                assertThat(ids.indexOf(newer.id) < ids.indexOf(older.id)).isEqualTo(true)
            }
        }

    @Test
    fun `a hit is announced with the id of its link`() =
        runBlocking {
            with(config) {
                val created = repository.insert(NewLink(unique(), "https://www.silas.dev"))

                val announced =
                    async {
                        withTimeout(20.seconds) {
                            eventNotification.first { it.contains("hits") && it.contains(created.id.toString()) }
                        }
                    }
                // the listener connects asynchronously, so keep hitting until it has seen one
                while (!announced.isCompleted) {
                    repository.findAndHit(created.shortUrl, emptyMap())
                    delay(200.milliseconds)
                }

                val event = json.parseToJsonElement(announced.await()).jsonObject
                assertThat(event["type"]?.jsonPrimitive?.content).isEqualTo("INSERT")
                assertThat(event["table"]?.jsonPrimitive?.content).isEqualTo("hits")
                assertThat(event["id"]?.jsonPrimitive?.content).isNotNull().isEqualTo(created.id.toString())
            }
        }
}
