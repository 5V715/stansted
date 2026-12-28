package dev.silas.api

import kotlinx.serialization.Serializable
import java.net.URI

@Serializable
data class CreateLinkRequest(
    val shortUrl: String? = null,
    val fullUrl: String,
)

@Serializable
data class ErrorResponse(
    val message: String,
)

/** Answer of `/admin/session`. */
@Serializable
data class SessionResponse(
    val user: String? = null,
    val loginUrl: String? = null,
    val logoutUrl: String? = null,
)

private const val MAX_FULL_URL_LENGTH = 2048
private val shortUrlPattern = Regex("[A-Za-z0-9_-]{1,20}")

/** Paths the application serves itself, a link with one of these names could never be reached. */
private val reservedShortUrls = setOf("admin", "metrics", "update")

/** Returns what is wrong with the request, or `null` if it is fine. */
fun CreateLinkRequest.validate(): String? =
    when {
        fullUrl.length > MAX_FULL_URL_LENGTH -> "fullUrl must not be longer than $MAX_FULL_URL_LENGTH characters"
        !fullUrl.isHttpUrl() -> "fullUrl must be an absolute http or https url"
        shortUrl == null -> null
        !shortUrlPattern.matches(shortUrl) -> "shortUrl must be 1 to 20 characters of a-z, A-Z, 0-9, '-' or '_'"
        shortUrl.lowercase() in reservedShortUrls -> "shortUrl '$shortUrl' is reserved"
        else -> null
    }

private fun String.isHttpUrl(): Boolean =
    runCatching { URI(this) }
        .map { it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrBlank() }
        .getOrDefault(false)
