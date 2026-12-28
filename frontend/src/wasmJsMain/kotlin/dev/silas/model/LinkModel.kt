@file:OptIn(ExperimentalSerializationApi::class)

package dev.silas.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
data class Link(
    val id: String,
    @JsonNames("short_url")
    val shortUrl: String,
    @JsonNames("full_url")
    val fullUrl: String,
    @JsonNames("created_at")
    val createdAt: String,
    val hits: List<Hit> = emptyList(),
)

@Serializable
data class Hit(
    val createdAt: String,
    val data: Map<String, List<String>>,
)

@Serializable
data class NewLink(
    val shortUrl: String? = null,
    val fullUrl: String,
)

/** Who is signed in to the console and where to sign in or out, as far as the server offers that. */
@Serializable
data class SessionInfo(
    val user: String? = null,
    val loginUrl: String? = null,
    val logoutUrl: String? = null,
)

@Serializable
data class ApiError(
    val message: String,
)
