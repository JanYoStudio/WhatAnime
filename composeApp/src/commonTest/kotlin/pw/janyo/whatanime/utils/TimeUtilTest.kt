package pw.janyo.whatanime.utils

import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.TimeZone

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

    @Test fun compactTimestampFormatsMinutesAndHours() {
        assertEquals("00:00", formatCompactTimestamp(0.0))
        assertEquals("07:18", formatCompactTimestamp(438.0))
        assertEquals("59:59", formatCompactTimestamp(3599.0))
        assertEquals("1:00:00", formatCompactTimestamp(3600.0))
        assertEquals("1:05:09", formatCompactTimestamp(3909.0))
    }

    @Test fun compactTimestampTruncatesAndClamps() {
        assertEquals("00:00", formatCompactTimestamp(-3601.9))
        assertEquals("07:18", formatCompactTimestamp(438.999))
        assertEquals("59:59", formatCompactTimestamp(3599.999))
    }

    @Test fun compactTimestampRejectsNonFiniteValues() {
        for (invalid in listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            assertNull(formatCompactTimestamp(invalid))
        }
    }

    @Test fun compactRangeOmitsMissingAndZeroPairs() {
        assertNull(formatCompactTimeRange(null, null))
        assertNull(formatCompactTimeRange(0.0, 0.0))
        assertEquals(CompactTimeRange("07:18", null), formatCompactTimeRange(null, 438.0))
        assertEquals(CompactTimeRange("07:18", null), formatCompactTimeRange(438.0, null))
        assertEquals(CompactTimeRange("00:00", "00:01"), formatCompactTimeRange(0.0, 1.0))
    }

    @Test fun compactRangeMergesSameSecondAndReversedBounds() {
        val point = assertNotNull(formatCompactTimeRange(359.01, 359.99))
        assertEquals("05:59", point.inlineText())
        assertNull(point.endText)
        assertNull(point.secondLineText)
        assertEquals(CompactTimeRange("07:18", null), formatCompactTimeRange(438.0, 59.0))
        assertEquals(CompactTimeRange("00:00", null), formatCompactTimeRange(-5.0, -1.0))
    }

    @Test fun compactRangeUsesEnDashAndRejectsInvalidBounds() {
        val range = assertNotNull(formatCompactTimeRange(438.1, 439.8))
        assertEquals("07:18–07:19", range.inlineText())
        assertEquals("–07:19", range.secondLineText)
        for (invalid in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNull(formatCompactTimeRange(invalid, 1.0))
            assertNull(formatCompactTimeRange(1.0, invalid))
        }
    }

    private fun savedParts(saved: String, now: String, zone: TimeZone = TimeZone.UTC) = savedTimeParts(
        Instant.parse(saved).toEpochMilliseconds(), Instant.parse(now).toEpochMilliseconds(), zone,
    )

    @Test fun savedTimeUsesCalendarDaysAcrossMidnight() {
        val midnight = "2026-01-01T00:00:00Z"
        assertEquals(SavedTimeKind.Today, savedParts(midnight, "2026-01-01T23:59:59Z").kind)
        assertEquals(SavedTimeKind.Yesterday, savedParts("2025-12-31T23:59:00Z", midnight).kind)
        assertEquals(SavedTimeKind.Yesterday, savedParts("2026-01-04T23:59:00Z", "2026-01-05T00:00:00Z").kind)
    }

    @Test fun savedTimeFormatsSameYearAndOtherYearParts() {
        val saved = "2026-02-03T04:05:59Z"
        val parts = savedParts(saved, "2026-12-24T12:00:00Z")
        assertEquals(SavedTimeParts(SavedTimeKind.SameYear, 2026, 2, 3, 4, 5), parts)
        assertEquals("2", parts.monthText)
        assertEquals("3", parts.dayText)
        assertEquals("02", parts.monthPadded)
        assertEquals("03", parts.dayPadded)
        assertEquals("04:05", parts.timeText)
        assertEquals(SavedTimeKind.OtherYear, savedParts(saved, "2027-01-01T00:00:00Z").kind)
    }

    @Test fun savedTimeHandlesFutureDatesWithoutTreatingThemAsYesterday() {
        val now = "2026-12-24T01:00:00Z"
        assertEquals(SavedTimeKind.Today, savedParts("2026-12-24T01:01:00Z", now).kind)
        assertEquals(SavedTimeKind.SameYear, savedParts("2026-12-25T01:00:00Z", now).kind)
        assertEquals(SavedTimeKind.OtherYear, savedParts("2027-01-01T00:00:00Z", now).kind)
    }

    @Test fun savedTimeRespectsExplicitZoneAndDstTransitions() {
        val saved = "2026-06-01T15:59:00Z"
        val now = "2026-06-01T16:01:00Z"
        assertEquals(SavedTimeKind.Today, savedParts(saved, now).kind)
        val shanghai = savedParts(saved, now, TimeZone.of("Asia/Shanghai"))
        assertEquals(SavedTimeKind.Yesterday, shanghai.kind)
        assertEquals("23:59", shanghai.timeText)

        val zone = TimeZone.of("America/New_York")
        // 春季两个当地午夜只隔 23 小时，秋季同一天的首尾相隔近 25 小时。
        assertEquals(SavedTimeKind.Yesterday, savedParts("2026-03-08T05:00:00Z", "2026-03-09T04:00:00Z", zone).kind)
        assertEquals(SavedTimeKind.Today, savedParts("2026-11-01T04:00:00Z", "2026-11-02T04:59:00Z", zone).kind)
        assertEquals(SavedTimeKind.Yesterday, savedParts("2026-11-01T04:00:00Z", "2026-11-02T05:00:00Z", zone).kind)
    }

    @Test fun formatClipTimeReturnsZeroForInvalidSeconds() {
        for (seconds in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals("00:00", formatClipTime(seconds), "输入秒数 $seconds")
        }
    }

    @Test fun formatClipTimeTruncatesFractionalSeconds() {
        assertEquals("00:00", formatClipTime(0.99f))
        assertEquals("00:59", formatClipTime(59.99f))
        assertEquals("01:00", formatClipTime(60f))
        assertEquals("07:18", formatClipTime(438.7f))
    }

    @Test fun formatClipTimeSupportsHourBoundaryAndLongClips() {
        assertEquals("59:59", formatClipTime(3599f))
        assertEquals("1:00:00", formatClipTime(3600f))
        assertEquals("1:05:09", formatClipTime(3909f))
        assertEquals("100:01:02", formatClipTime(360_062f))
    }
}
