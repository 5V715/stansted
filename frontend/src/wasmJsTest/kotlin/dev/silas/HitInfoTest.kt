package dev.silas

import dev.silas.model.Hit
import dev.silas.model.HitInfo
import dev.silas.model.Location
import dev.silas.model.UserAgent
import dev.silas.model.UserAgent.Device
import dev.silas.model.header
import dev.silas.model.ranked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HitInfoTest {
    private fun hit(vararg headers: Pair<String, String>) =
        Hit(
            "2026-12-28T16:07:23+01:00",
            headers.associate {
                it.first to
                    listOf(it.second)
            },
        )

    @Test
    fun recognisesBrowsers() {
        val agents =
            mapOf(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36" to
                    UserAgent("Chrome 143", "Windows", Device.DESKTOP),
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0" to
                    UserAgent("Edge 143", "Windows", Device.DESKTOP),
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.1 Safari/605.1.15" to
                    UserAgent("Safari 19", "macOS", Device.DESKTOP),
                "Mozilla/5.0 (X11; Linux x86_64; rv:146.0) Gecko/20100101 Firefox/146.0" to
                    UserAgent("Firefox 146", "Linux", Device.DESKTOP),
                "Mozilla/5.0 (Linux; Android 16; Pixel 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36" to
                    UserAgent("Chrome 143", "Android", Device.MOBILE),
                "Mozilla/5.0 (iPhone; CPU iPhone OS 19_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.1 Mobile/15E148 Safari/604.1" to
                    UserAgent("Safari 19", "iOS", Device.MOBILE),
                "Mozilla/5.0 (iPad; CPU OS 19_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/143.0.0.0 Mobile/15E148 Safari/604.1" to
                    UserAgent("Chrome 143", "iOS", Device.TABLET),
            )

        agents.forEach { (header, expected) -> assertEquals(expected, UserAgent.parse(header), header) }
    }

    @Test
    fun recognisesBotsAndTools() {
        assertEquals(
            UserAgent("Googlebot", "Unknown", Device.BOT),
            UserAgent.parse("Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"),
        )
        assertEquals(UserAgent("curl", "Unknown", Device.TOOL), UserAgent.parse("curl/8.11.0"))
        assertEquals(UserAgent.Unknown, UserAgent.parse(null))
        assertEquals(UserAgent.Unknown, UserAgent.parse(" "))
    }

    @Test
    fun readsHeadersWhateverTheirCase() {
        val hit = hit("user-agent" to "curl/8.11.0", "REFERER" to "https://news.ycombinator.com/item?id=1")

        assertEquals("curl/8.11.0", hit.header("User-Agent"))
        assertEquals("news.ycombinator.com", HitInfo(hit).referrer)
        assertNull(hit.header("Accept"))
    }

    @Test
    fun derivesAddressAndLanguage() {
        val proxied = HitInfo(hit("X-Forwarded-For" to "203.0.113.7, 10.0.0.2", "Accept-Language" to "de-DE,de;q=0.9,en;q=0.8"))
        val direct = HitInfo(hit("X-Real-Ip" to "198.51.100.23"))

        assertEquals("203.0.113.7", proxied.address)
        assertEquals("de-DE", proxied.language)
        assertEquals("198.51.100.23", direct.address)
        assertNull(direct.language)
        assertNull(direct.referrer)
    }

    @Test
    fun ranksByFrequency() {
        assertEquals(listOf("a" to 3, "b" to 2), listOf("a", "b", "a", "c", "b", "a").ranked(limit = 2))
    }

    @Test
    fun namesThePlaceAsFarAsItIsKnown() {
        assertEquals("Berlin, Germany", Location(countryCode = "DE", country = "Germany", city = "Berlin").place)
        assertEquals("Germany", Location(countryCode = "DE", country = "Germany").place)
        assertEquals("DE", Location(countryCode = "DE").place)
        assertNull(Location(network = "Bredband2 AB").place)
    }
}
