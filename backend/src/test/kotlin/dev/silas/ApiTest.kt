package dev.silas

import assertk.all
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsNone
import assertk.assertions.isEqualTo
import assertk.assertions.prop
import dev.silas.api.CreateLinkRequest
import dev.silas.api.LinkResponse
import dev.silas.infra.database.LinkRepository
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.mockk.coEvery
import io.mockk.slot
import kotlin.test.Test
import kotlin.test.assertEquals

class ApiTest {
    @Test
    fun testGetAll() =
        runWithTestApplication {
            val response: HttpResponse = client.get("/")
            assertEquals(HttpStatusCode.OK, response.status)
            val entries = response.body<List<LinkResponse>>()
            assertEquals(1, entries.size)
        }

    @Test
    fun testCreate() =
        runWithTestApplication {
            val response: HttpResponse =
                client.post("/") {
                    contentType(ContentType.Application.Json)
                    setBody(SomeCreateRequest)
                }
            assertEquals(HttpStatusCode.Accepted, response.status)
            assertThat(response.body<LinkResponse>()).all {
                prop(LinkResponse::shortUrl).isEqualTo(SomeCreateRequest.shortUrl)
                prop(LinkResponse::fullUrl).isEqualTo(SomeCreateRequest.fullUrl)
            }
        }

    @Test
    fun testGet() =
        runWithTestApplication {
            val response = client.get("/short")
            assertThat(response.status).isEqualTo(HttpStatusCode.TemporaryRedirect)
            assertThat(response.headers[HttpHeaders.Location]).isEqualTo("https://www.silas.dev")
        }

    @Test
    fun `unknown short url is not found`() =
        runWithTestApplication(testConfig { coEvery { findAndHit(any(), any()) } returns null }) {
            assertThat(client.get("/nope").status).isEqualTo(HttpStatusCode.NotFound)
        }

    @Test
    fun `credentials of the visitor are not stored with the hit`() {
        val stored = slot<Map<String, List<String>>>()
        runWithTestApplication(testConfig { coEvery { findAndHit(any(), capture(stored)) } returns SomeLink.fullUrl }) {
            client.get("/short") {
                header(HttpHeaders.Cookie, "session=secret")
                header(HttpHeaders.Authorization, "Bearer secret")
                header(HttpHeaders.Referrer, "https://example.org/")
            }
        }
        assertThat(stored.captured.keys).contains(HttpHeaders.Referrer)
        assertThat(stored.captured.keys).containsNone(HttpHeaders.Cookie, HttpHeaders.Authorization)
    }

    @Test
    fun `taken short url is a conflict`() =
        runWithTestApplication(
            testConfig { coEvery { insert(any()) } throws LinkRepository.ShortUrlTakenException("test", RuntimeException()) },
        ) {
            val response =
                client.post("/") {
                    contentType(ContentType.Application.Json)
                    setBody(SomeCreateRequest)
                }
            assertThat(response.status).isEqualTo(HttpStatusCode.Conflict)
        }

    @Test
    fun `generated short url is rolled again when it collides`() {
        var attempts = 0
        val config =
            testConfig {
                coEvery { insert(any()) } coAnswers {
                    if (attempts++ < 2) throw LinkRepository.ShortUrlTakenException("taken", RuntimeException())
                    SomeLink
                }
            }
        runWithTestApplication(config) {
            val response =
                client.post("/") {
                    contentType(ContentType.Application.Json)
                    setBody(CreateLinkRequest(fullUrl = "https://www.silas.dev"))
                }
            assertThat(response.status).isEqualTo(HttpStatusCode.Accepted)
        }
        assertThat(attempts).isEqualTo(3)
    }

    @Test
    fun `invalid requests are rejected`() =
        runWithTestApplication {
            listOf(
                CreateLinkRequest(fullUrl = "javascript:alert(1)"),
                CreateLinkRequest(fullUrl = "not a url"),
                CreateLinkRequest(fullUrl = "https://www.silas.dev/" + "a".repeat(2048)),
                CreateLinkRequest(shortUrl = "has/slash", fullUrl = "https://www.silas.dev"),
                CreateLinkRequest(shortUrl = "a".repeat(21), fullUrl = "https://www.silas.dev"),
                CreateLinkRequest(shortUrl = "admin", fullUrl = "https://www.silas.dev"),
            ).forEach { request ->
                val response =
                    client.post("/") {
                        contentType(ContentType.Application.Json)
                        setBody(request)
                    }
                assertThat(response.status, name = request.toString()).isEqualTo(HttpStatusCode.BadRequest)
            }
        }
}
