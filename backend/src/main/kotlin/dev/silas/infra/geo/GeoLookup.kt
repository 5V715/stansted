package dev.silas.infra.geo

import com.maxmind.db.CHMCache
import com.maxmind.db.Reader
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.Serializable
import java.io.File
import java.net.InetAddress

/** Where an ip address is registered, as far as the databases know. Everything below the country is an estimate. */
@Serializable
data class Location(
    /** ISO 3166-1 alpha-2, e.g. `DE`. */
    val countryCode: String? = null,
    val country: String? = null,
    val continent: String? = null,
    val region: String? = null,
    val city: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Organization the address range is assigned to, usually the internet provider or hoster. */
    val network: String? = null,
    /** Number of that organization's autonomous system. */
    val asn: Long? = null,
)

/**
 * Looks up ip addresses in MaxMind DB files: one with `country` / `city` / `location` records
 * (DB-IP City or Country Lite, GeoLite2 City or Country) and one with autonomous systems (DB-IP ASN Lite, GeoLite2 ASN).
 * Each of them is optional.
 */
class GeoLookup private constructor(
    private val places: Reader?,
    private val networks: Reader?,
) : AutoCloseable {
    /** `false` if there is no database at all, every lookup then answers `null`. */
    val isAvailable: Boolean get() = places != null || networks != null

    fun locate(address: String?): Location? {
        if (!isAvailable) return null
        val inetAddress = address?.let(::parseAddress) ?: return null
        val place = places.record(inetAddress)
        val network = networks.record(inetAddress)
        if (place == null && network == null) return null
        val coordinates = place.map("location")
        return Location(
            countryCode = (place.map("country")?.get("iso_code") as? String)?.uppercase(),
            country = place.map("country").englishName(),
            continent = place.map("continent").englishName(),
            region = (place?.get("subdivisions") as? List<*>)?.firstOrNull().let { it as? Map<*, *> }.englishName(),
            city = place.map("city").englishName(),
            latitude = (coordinates?.get("latitude") as? Number)?.toDouble(),
            longitude = (coordinates?.get("longitude") as? Number)?.toDouble(),
            network = network?.get("autonomous_system_organization") as? String,
            asn = (network?.get("autonomous_system_number") as? Number)?.toLong(),
        )
    }

    /** Location of the visitor behind a hit, going by the address the reverse proxy put into the request headers. */
    fun locate(headers: Map<String, List<String>>): Location? = locate(visitorAddress(headers))

    override fun close() {
        places?.close()
        networks?.close()
    }

    private fun Reader?.record(address: InetAddress): Map<*, *>? =
        this?.let { runCatching { it.get(address, Map::class.java) }.getOrNull() }

    private fun Map<*, *>?.map(key: String): Map<*, *>? = this?.get(key) as? Map<*, *>

    private fun Map<*, *>?.englishName(): String? = map("names")?.get("en") as? String

    companion object {
        private val logger = KotlinLogging.logger {}

        // only literals are accepted: a header is under the control of the visitor and must never cause a dns lookup
        private val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val ipv6 = Regex("""[0-9a-fA-F:]*:[0-9a-fA-F:.]*""")

        fun open(
            places: File?,
            networks: File?,
        ): GeoLookup = GeoLookup(places?.let(::openDatabase), networks?.let(::openDatabase))

        /** A lookup that knows nothing. */
        fun unavailable(): GeoLookup = GeoLookup(null, null)

        private fun openDatabase(file: File): Reader? =
            when {
                file.isFile -> {
                    Reader(file, CHMCache()).also {
                        logger.info { "geolocation: ${it.metadata.databaseType()} built ${it.metadata.buildTime()} ($file)" }
                    }
                }

                else -> {
                    logger.info { "geolocation: no database at $file" }
                    null
                }
            }

        /** The left-most `X-Forwarded-For` entry is the client the first proxy saw, `X-Real-Ip` is the fallback. */
        fun visitorAddress(headers: Map<String, List<String>>): String? {
            fun header(name: String) =
                headers.entries
                    .firstOrNull { it.key.equals(name, ignoreCase = true) }
                    ?.value
                    ?.firstOrNull()
            return header("X-Forwarded-For")?.substringBefore(',')?.trim()?.ifBlank { null } ?: header("X-Real-Ip")?.trim()
        }

        internal fun parseAddress(value: String): InetAddress? {
            // "[2001:db8::1]:443" and "203.0.113.7:443" carry a port
            val bare =
                when {
                    value.startsWith("[") -> value.substringAfter('[').substringBefore(']')
                    value.count { it == ':' } == 1 -> value.substringBefore(':')
                    else -> value
                }
            return when {
                ipv4.matches(bare) || ipv6.matches(bare) -> runCatching { InetAddress.getByName(bare) }.getOrNull()
                else -> null
            }
        }
    }
}
