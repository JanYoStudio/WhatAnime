package pw.janyo.whatanime.utils

import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TimeUtilTest {
    private val english = mapOf(TimeUnit.MILLISECOND to "ms", TimeUnit.SECOND to "s", TimeUnit.MINUTE to "m", TimeUnit.HOUR to "h", TimeUnit.DAY to "d")

    @Test fun timeUnitsCanBeLocalizedWithoutChangingDecomposition() {
        assertEquals("1m3s", 63000L.formatTime(minTimeUnit = TimeUnit.SECOND, unitLabel = { english.getValue(it) }))
        assertEquals("1h1m3s", 3663000L.formatTime(minTimeUnit = TimeUnit.SECOND, unitLabel = { english.getValue(it) }))
    }

    @Test fun zeroAndMillisecondOnlyAlsoUseSuppliedLabels() {
        assertEquals("0s", 0L.formatTime(minTimeUnit = TimeUnit.SECOND, unitLabel = { english.getValue(it) }))
        assertEquals("123ms", 123L.formatTime(maxTimeUnit = TimeUnit.MILLISECOND, unitLabel = { english.getValue(it) }))
    }

    @Test fun relativeTimeUsesExactMinuteHourDayBoundaries() {
        assertEquals(RelativeTimeKind.JustNow, relativeTimeParts(0, 59999).kind)
        assertEquals(RelativeTimeParts(RelativeTimeKind.Minutes, 1), relativeTimeParts(0, 60000))
        assertEquals(RelativeTimeParts(RelativeTimeKind.Minutes, 59), relativeTimeParts(0, 3599999))
        assertEquals(RelativeTimeParts(RelativeTimeKind.Hours, 1), relativeTimeParts(0, 3600000))
        assertEquals(RelativeTimeParts(RelativeTimeKind.Days, 1), relativeTimeParts(0, 86400000))
    }

    @Test fun futureTimeCannotProduceNegativeRelativeLabels() {
        assertEquals(RelativeTimeParts(RelativeTimeKind.JustNow, 0), relativeTimeParts(1001, 1000))
    }

    @Test fun traditionalChineseUnitsAreNotReplacedWithSimplifiedDefaults() {
        assertEquals("1小時", 3600000L.formatTime(minTimeUnit = TimeUnit.SECOND, unitLabel = { if (it == TimeUnit.HOUR) "小時" else it.unit }))
    }

    @Test fun millisecondFieldIsAlwaysThreeDigits() {
        for ((ms, expected) in mapOf(0 to "000", 1 to "001", 12 to "012", 123 to "123", 999 to "999")) {
            val date = LocalDateTime(2026, 10, 5, 1, 2, 3, ms * 1_000_000)
            assertEquals("01:02:03.$expected", date.formatWithFormatter("HH:mm:ss.SSS"))
        }
    }

    @Test fun millisecondFieldTruncatesSubMillisecondRemainder() {
        for ((ns, expected) in mapOf(999_999 to "000", 1_999_999 to "001", 999_999_999 to "999")) {
            val date = LocalDateTime(2026, 10, 5, 1, 2, 3, ns)
            assertEquals(expected, date.formatWithFormatter("SSS"))
            assertEquals("2026-10-05 01:02:03", date.formatDateTime())
        }
    }
}
