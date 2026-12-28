package dev.silas.model

/** What a `User-Agent` header says about the client, as far as it can be told without a full parser. */
data class UserAgent(
    val browser: String,
    val os: String,
    val device: Device,
) {
    enum class Device(
        val label: String,
    ) {
        DESKTOP("Desktop"),
        MOBILE("Mobile"),
        TABLET("Tablet"),
        BOT("Bot"),
        TOOL("Tool"),
        UNKNOWN("Unknown"),
    }

    companion object {
        val Unknown = UserAgent("Unknown", "Unknown", Device.UNKNOWN)

        private val bot =
            Regex("""([\w-]*(?:bot|crawler|spider|slurp)[\w-]*|facebookexternalhit|WhatsApp|Twitterbot)""", RegexOption.IGNORE_CASE)
        private val tool =
            Regex("""^(curl|Wget|HTTPie|python-requests|Go-http-client|okhttp|ktor-client|PostmanRuntime|Java|axios|node)\b""")

        // the order matters: Edge and Opera also claim to be Chrome, and Chrome claims to be Safari
        private val browsers =
            listOf(
                "Edge" to Regex("""Edg(?:e|A|iOS)?/(\d+)"""),
                "Opera" to Regex("""(?:OPR|Opera)/(\d+)"""),
                "Samsung Internet" to Regex("""SamsungBrowser/(\d+)"""),
                "Firefox" to Regex("""(?:Firefox|FxiOS)/(\d+)"""),
                "Chrome" to Regex("""(?:Chrome|CriOS)/(\d+)"""),
                "Safari" to Regex("""Version/(\d+)[\d.]* .*Safari/"""),
            )

        fun parse(userAgent: String?): UserAgent {
            if (userAgent.isNullOrBlank()) return Unknown
            bot.find(userAgent)?.let { return UserAgent(it.value, os(userAgent), Device.BOT) }
            tool.find(userAgent)?.let { return UserAgent(it.value, os(userAgent), Device.TOOL) }
            val browser =
                browsers.firstNotNullOfOrNull { (name, pattern) -> pattern.find(userAgent)?.let { "$name ${it.groupValues[1]}" } }
            return UserAgent(browser ?: "Unknown", os(userAgent), device(userAgent))
        }

        private fun os(userAgent: String): String =
            when {
                "Windows" in userAgent -> "Windows"
                "Android" in userAgent -> "Android"
                "iPhone" in userAgent || "iPad" in userAgent || "iPod" in userAgent -> "iOS"
                "Mac OS X" in userAgent || "Macintosh" in userAgent -> "macOS"
                "CrOS" in userAgent -> "ChromeOS"
                "Linux" in userAgent || "X11" in userAgent -> "Linux"
                else -> "Unknown"
            }

        private fun device(userAgent: String): Device =
            when {
                "iPad" in userAgent || "Tablet" in userAgent -> Device.TABLET
                "Android" in userAgent && "Mobile" !in userAgent -> Device.TABLET
                "Mobi" in userAgent || "iPhone" in userAgent || "Android" in userAgent -> Device.MOBILE
                else -> Device.DESKTOP
            }
    }
}

/** The request headers of a hit, read the way a person would want to see them. */
class HitInfo(
    hit: Hit,
) {
    val userAgent: UserAgent = UserAgent.parse(hit.header("User-Agent"))

    /** Host of the page that linked here, `null` for direct visits. */
    val referrer: String? = hit.header("Referer")?.let(::hostOf)

    /** The visitor's address as reported by the reverse proxy in front of the service, if there is one. */
    val address: String? =
        hit
            .header("X-Forwarded-For")
            ?.substringBefore(',')
            ?.trim()
            ?.ifBlank { null }
            ?: hit.header("X-Real-Ip")

    /** Preferred language, e.g. `de-DE`. */
    val language: String? =
        hit
            .header("Accept-Language")
            ?.substringBefore(',')
            ?.substringBefore(';')
            ?.trim()
            ?.ifBlank { null }

    private companion object {
        fun hostOf(url: String): String =
            url
                .substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
                .ifBlank { url }
    }
}

/** First value of the header called [name], whatever its case. */
fun Hit.header(name: String): String? =
    data.entries
        .firstOrNull { it.key.equals(name, ignoreCase = true) }
        ?.value
        ?.firstOrNull()

/** Counts how often each value occurs, most frequent first. */
fun <T> List<T>.ranked(limit: Int = 5): List<Pair<T, Int>> =
    groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .take(limit)
        .map { it.key to it.value }
