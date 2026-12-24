package pw.janyo.whatanime.utils

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToLong

fun formatDecimal(value: Double, digits: Int = 1): String {
    val safeDigits = digits.coerceIn(0, 9)
    if (!value.isFinite()) return if (safeDigits == 0) "0" else "0.${"0".repeat(safeDigits)}"
    var factor = 1L
    repeat(safeDigits) { factor *= 10L }
    val scaled = (value * factor).roundToLong()
    if (safeDigits == 0) return scaled.toString()
    // 先拆位再取绝对值，避免对 Long.MIN_VALUE 直接取反溢出。
    val sign = if (scaled < 0) "-" else ""
    val whole = kotlin.math.abs(scaled / factor)
    val fraction = kotlin.math.abs(scaled % factor).toString().padStart(safeDigits, '0')
    return "$sign$whole.$fraction"
}

fun formatEpisode(episodeElement: JsonElement?): String? {
    return when (episodeElement) {
        null, is JsonNull -> null
        is JsonPrimitive -> {
            if (episodeElement.isString) {
                episodeElement.content
            } else {
                episodeElement.content
            }
        }
        is JsonArray -> {
            episodeElement.joinToString(", ") {
                if (it is JsonPrimitive) {
                    it.content
                } else {
                    ""
                }
            }.ifEmpty { null }
        }
        else -> null
    }
}