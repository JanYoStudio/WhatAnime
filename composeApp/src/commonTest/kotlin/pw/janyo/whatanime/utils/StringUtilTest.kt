package pw.janyo.whatanime.utils

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StringUtilTest {
    @Test
    fun missingEpisodeDoesNotProduceLiteralNull() {
        assertNull(formatEpisode(null))
        assertNull(formatEpisode(JsonNull))
    }

    @Test
    fun numericAndSpecialEpisodesKeepTheirDisplayValue() {
        assertEquals("12", formatEpisode(JsonPrimitive(12)))
        assertEquals("OVA", formatEpisode(JsonPrimitive("OVA")))
    }

    @Test
    fun episodeArrayPreservesOrderAndUsesReadableSeparators() {
        assertEquals("1, 2, SP", formatEpisode(Json.parseToJsonElement("""[1,2,"SP"]""")))
    }

    @Test
    fun emptyArrayAndUnsupportedObjectHaveNoEpisode() {
        assertNull(formatEpisode(Json.parseToJsonElement("[]")))
        assertNull(formatEpisode(Json.parseToJsonElement("""{"episode":1}""")))
    }

    @Test fun similarityRoundsToOneFixedDecimal() {
        assertEquals("94.8", formatDecimal(0.948 * 100, 1))
        assertEquals("100.0", formatDecimal(100.0))
        assertEquals("100.0", formatDecimal(99.96))
        assertEquals("0.04", formatDecimal(0.04, 2))
        assertEquals("1.200000000", formatDecimal(1.2, 9))
    }

    @Test fun decimalRoundsTiesTowardPositiveInfinity() {
        assertEquals("1.3", formatDecimal(1.25))
        assertEquals("-1.2", formatDecimal(-1.25))
        assertEquals("-0.1", formatDecimal(-0.06))
        assertEquals("0.0", formatDecimal(-0.04))
        assertEquals("0.0", formatDecimal(-0.0))
    }

    @Test fun decimalClampsPrecisionAndNonFiniteValues() {
        assertEquals("2", formatDecimal(1.5, -3))
        assertEquals("0.125000000", formatDecimal(0.125, Int.MAX_VALUE))
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertEquals("0", formatDecimal(value, 0))
            assertEquals("0.00", formatDecimal(value, 2))
            assertEquals("0.000000000", formatDecimal(value, 10))
        }
    }

    @Test fun scaledLongLimitsDoNotOverflowOnFormatting() {
        assertEquals("9223372036854775807", formatDecimal(Double.MAX_VALUE, 0))
        assertEquals("-9223372036854775808", formatDecimal(-Double.MAX_VALUE, 0))
        assertEquals("922337203685477580.7", formatDecimal(Double.MAX_VALUE, 1))
        assertEquals("-922337203685477580.8", formatDecimal(-Double.MAX_VALUE, 1))
    }
}
