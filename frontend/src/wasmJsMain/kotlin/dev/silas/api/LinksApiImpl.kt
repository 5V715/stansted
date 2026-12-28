package dev.silas.api

import dev.silas.ApiException
import dev.silas.LinksApi
import dev.silas.model.ApiError
import dev.silas.model.Link
import dev.silas.model.NewLink
import dev.silas.model.SessionInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess

class LinksApiImpl(
    private val httpClient: HttpClient,
) : LinksApi {
    override suspend fun getAllLink(): List<Link> = httpClient.get("/").bodyOrThrow()

    override suspend fun createLink(newLink: NewLink): Link =
        httpClient
            .post("/") {
                contentType(ContentType.Application.Json)
                setBody(newLink)
            }.bodyOrThrow()

    override suspend fun session(): SessionInfo = httpClient.get("/admin/session").bodyOrThrow()

    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T =
        when {
            status.isSuccess() -> body()
            else -> throw ApiException(status.value, runCatching { body<ApiError>().message }.getOrDefault("request failed: $status"))
        }
}
