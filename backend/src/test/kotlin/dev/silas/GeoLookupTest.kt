package dev.silas

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import dev.silas.infra.geo.GeoLookup
import dev.silas.infra.geo.Location
import java.io.File
import kotlin.test.Test

class GeoLookupTest {
    private fun resource(name: String) = File(javaClass.getResource("/geo/$name")!!.toURI())

    private val lookup = GeoLookup.open(resource("GeoIP2-City-Test.mmdb"), resource("GeoLite2-ASN-Test.mmdb"))

    @Test
    fun `resolves place and network of an address`() {
        assertThat(lookup.isAvailable).isTrue()
        assertThat(lookup.locate("89.160.20.112")).isEqualTo(
            Location(
                countryCode = "SE",
                country = "Sweden",
                continent = "Europe",
                region = "Östergötland County",
                city = "Linköping",
                latitude = 58.4167,
                longitude = 15.6167,
                network = "Bredband2 AB",
                asn = 29518,
            ),
        )
    }

    @Test
    fun `resolves ipv6 addresses`() {
        val location = lookup.locate("2001:218::1")!!

        assertThat(location.countryCode).isEqualTo("JP")
        assertThat(location.country).isEqualTo("Japan")
        assertThat(location.city).isNull()
    }

    @Test
    fun `accepts addresses with a port`() {
        assertThat(lookup.locate("81.2.69.160:51234")?.city).isEqualTo("London")
        assertThat(lookup.locate("[2001:218::1]:443")?.countryCode).isEqualTo("JP")
    }

    @Test
    fun `knows nothing about private, unknown and malformed addresses`() {
        assertThat(lookup.locate("192.168.1.20")).isNull()
        assertThat(lookup.locate("10.0.0.1")).isNull()
        assertThat(lookup.locate("999.1.1.1")).isNull()
        assertThat(lookup.locate("")).isNull()
        assertThat(lookup.locate(null as String?)).isNull()
    }

    @Test
    fun `never resolves host names`() {
        assertThat(GeoLookup.parseAddress("example.org")).isNull()
        assertThat(GeoLookup.parseAddress("localhost")).isNull()
        assertThat(GeoLookup.parseAddress("81.2.69.160")).isNotNull()
    }

    @Test
    fun `takes the visitor from the proxy headers`() {
        assertThat(lookup.locate(mapOf("x-forwarded-for" to listOf("81.2.69.160, 10.0.0.2")))?.countryCode).isEqualTo("GB")
        assertThat(lookup.locate(mapOf("X-Real-Ip" to listOf("89.160.20.112")))?.countryCode).isEqualTo("SE")
        assertThat(lookup.locate(mapOf("User-Agent" to listOf("curl/8.11.0")))).isNull()
    }

    @Test
    fun `each database is optional`() {
        val placesOnly = GeoLookup.open(resource("GeoIP2-City-Test.mmdb"), File("/does/not/exist.mmdb"))
        val networksOnly = GeoLookup.open(null, resource("GeoLite2-ASN-Test.mmdb"))
        val nothing = GeoLookup.open(File("/does/not/exist.mmdb"), null)

        assertThat(placesOnly.locate("89.160.20.112")?.network).isNull()
        assertThat(placesOnly.locate("89.160.20.112")?.city).isEqualTo("Linköping")
        assertThat(networksOnly.locate("89.160.20.112")).isEqualTo(Location(network = "Bredband2 AB", asn = 29518))
        assertThat(nothing.isAvailable).isFalse()
        assertThat(nothing.locate("89.160.20.112")).isNull()
    }
}
