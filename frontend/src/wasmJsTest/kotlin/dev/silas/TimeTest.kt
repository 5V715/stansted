package dev.silas

import dev.silas.util.epochMillis
import dev.silas.util.relativeTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimeTest {
    @Test
    fun describesDistances() {
        val expected =
            mapOf(
                0L to "just now",
                42L to "42 seconds ago",
                60L to "1 minute ago",
                59 * 60L to "59 minutes ago",
                60 * 60L to "1 hour ago",
                23 * 60 * 60L to "23 hours ago",
                3 * 24 * 60 * 60L to "3 days ago",
                65 * 24 * 60 * 60L to "2 months ago",
                800 * 24 * 60 * 60L to "2 years ago",
            )

        expected.forEach { (seconds, text) -> assertEquals(text, relativeTime(seconds)) }
    }

    @Test
    fun parsesTheServersTimestamps() {
        assertEquals(1_798_470_443_015.0, epochMillis("2026-12-28T16:07:23.015692+01:00"))
        assertNull(epochMillis("not a timestamp"))
    }

    @Test
    fun describesDistanceBetweenTimestamps() {
        val now = epochMillis("2026-12-28T18:07:23+01:00")!!

        assertEquals("2 hours ago", relativeTime("2026-12-28T16:07:23+01:00", now))
        assertEquals("", relativeTime("not a timestamp", now))
    }
}
