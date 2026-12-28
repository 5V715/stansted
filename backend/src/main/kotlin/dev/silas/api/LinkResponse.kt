package dev.silas.api

import dev.silas.domain.Link
import dev.silas.infra.geo.GeoLookup
import dev.silas.infra.geo.Location
import kotlinx.serialization.Serializable

@Serializable
data class LinkResponse(
    val id: String,
    val shortUrl: String,
    val fullUrl: String,
    val hits: List<HitResponse>,
    val createdAt: String,
)

@Serializable
data class HitResponse(
    val createdAt: String,
    val data: Map<String, List<String>>,
    /** Where the visitor came from, if the address the reverse proxy reported is in the geolocation databases. */
    val location: Location? = null,
)

fun Link.toResponse(geo: GeoLookup) =
    LinkResponse(
        id = id.toString(),
        shortUrl = shortUrl,
        fullUrl = fullUrl,
        hits = hits.map { HitResponse(it.createdAt.toString(), it.data, geo.locate(it.data)) },
        createdAt = createdAt.toString(),
    )
