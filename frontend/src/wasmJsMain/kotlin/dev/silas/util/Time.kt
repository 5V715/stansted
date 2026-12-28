@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.silas.util

import kotlin.js.ExperimentalWasmJsInterop

private fun jsEpochMillis(iso: String): Double = js("Date.parse(iso)")

private fun jsNow(): Double = js("Date.now()")

private fun jsFormat(epochMillis: Double): String =
    js("new Date(epochMillis).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'medium' })")

/** Milliseconds since the epoch of an ISO-8601 timestamp, `null` if it cannot be parsed. */
fun epochMillis(iso: String): Double? = jsEpochMillis(iso).takeUnless { it.isNaN() }

fun nowMillis(): Double = jsNow()

/** The timestamp in the browser's locale and time zone, the raw text if it cannot be parsed. */
fun formatTimestamp(iso: String): String = epochMillis(iso)?.let(::jsFormat) ?: iso

/** `3 hours ago` style description of the distance between [iso] and [now]. */
fun relativeTime(
    iso: String,
    now: Double = nowMillis(),
): String {
    val then = epochMillis(iso) ?: return ""
    return relativeTime(((now - then) / MILLIS_PER_SECOND).toLong())
}

fun relativeTime(secondsAgo: Long): String =
    when {
        secondsAgo < 5 -> "just now"
        secondsAgo < SECONDS_PER_MINUTE -> "$secondsAgo seconds ago"
        secondsAgo < SECONDS_PER_HOUR -> plural(secondsAgo / SECONDS_PER_MINUTE, "minute")
        secondsAgo < SECONDS_PER_DAY -> plural(secondsAgo / SECONDS_PER_HOUR, "hour")
        secondsAgo < 30 * SECONDS_PER_DAY -> plural(secondsAgo / SECONDS_PER_DAY, "day")
        secondsAgo < 365 * SECONDS_PER_DAY -> plural(secondsAgo / (30 * SECONDS_PER_DAY), "month")
        else -> plural(secondsAgo / (365 * SECONDS_PER_DAY), "year")
    }

private fun plural(
    amount: Long,
    unit: String,
): String = if (amount == 1L) "1 $unit ago" else "$amount ${unit}s ago"

private const val MILLIS_PER_SECOND = 1000.0
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 60 * SECONDS_PER_MINUTE
private const val SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR
