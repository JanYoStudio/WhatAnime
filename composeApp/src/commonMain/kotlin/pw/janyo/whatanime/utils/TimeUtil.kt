package pw.janyo.whatanime.utils

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

enum class TimeUnit(val level: Int, val unit: String, val interval: Int) {
    MILLISECOND(0, "毫秒", 1000),
    SECOND(1, "秒", 60),
    MINUTE(2, "分", 60),
    HOUR(3, "小时", 24),
    DAY(4, "天", 1)
}

private fun getTimeUnitByLevel(level: Int): TimeUnit? = when (level) {
    0 -> TimeUnit.MILLISECOND
    1 -> TimeUnit.SECOND
    2 -> TimeUnit.MINUTE
    3 -> TimeUnit.HOUR
    4 -> TimeUnit.DAY
    else -> null
}

fun Long.formatTime(
    minTimeUnit: TimeUnit = TimeUnit.MILLISECOND,
    maxTimeUnit: TimeUnit = TimeUnit.DAY,
    unitLabel: (TimeUnit) -> String = { it.unit },
): String {
    if (minTimeUnit.level > maxTimeUnit.level) {
        //等级不正确，抛出异常
        throw NumberFormatException("level error")
    }
    val ss = 1000
    val mi = ss * 60
    val hh = mi * 60
    val dd = hh * 24

    if (this <= 0) return "0${unitLabel(minTimeUnit)}"
    if (maxTimeUnit == TimeUnit.MILLISECOND) return "$this${unitLabel(TimeUnit.MILLISECOND)}"

    val day = this / dd
    val hour = (this - day * dd) / hh
    val minute = (this - day * dd - hour * hh) / mi
    val second = (this - day * dd - hour * hh - minute * mi) / ss
    val milliSecond = this % ss
    val array = arrayOf(day, hour, minute, second, milliSecond)
    val sb = StringBuilder()
    for (index in array.indices) {
        val unit = getTimeUnitByLevel(array.size - index - 1)!!
        val nextUnit = getTimeUnitByLevel(array.size - index - 2)
        if (array[index] > 0) {
            if (maxTimeUnit.level < unit.level) {
                if (nextUnit != null)
                    array[index + 1] += array[index] * nextUnit.interval
            } else {
                sb.append(array[index]).append(unitLabel(unit))
            }
        }
        if (minTimeUnit == unit) {
            if (sb.isEmpty()) sb.append(0).append(unitLabel(minTimeUnit))
            return sb.toString()
        }
    }
    return sb.toString()
}

enum class RelativeTimeKind { JustNow, Minutes, Hours, Days }
data class RelativeTimeParts(val kind: RelativeTimeKind, val count: Long)

fun relativeTimeParts(savedAt: Long, now: Long): RelativeTimeParts {
    val elapsed = if (now <= savedAt) 0 else (now - savedAt).takeIf { it >= 0 } ?: Long.MAX_VALUE
    return when {
        elapsed < 60000 -> RelativeTimeParts(RelativeTimeKind.JustNow, 0)
        elapsed < 3600000 -> RelativeTimeParts(RelativeTimeKind.Minutes, elapsed / 60000)
        elapsed < 86400000 -> RelativeTimeParts(RelativeTimeKind.Hours, elapsed / 3600000)
        else -> RelativeTimeParts(RelativeTimeKind.Days, elapsed / 86400000)
    }
}

fun LocalDateTime.formatDateTime(): String = formatWithFormatter("yyyy-MM-dd HH:mm:ss")

internal fun LocalDateTime.formatWithFormatter(format: String): String {
    return format.replace("yyyy", year.toString())
        .replace("MM", month.number.pad2())
        .replace("M", month.number.toString())
        .replace("dd", day.pad2())
        .replace("d", day.toString())
        .replace("HH", hour.pad2())
        .replace("H", hour.toString())
        .replace("hh", if (hour > 12) (hour - 12).pad2() else hour.pad2())
        .replace("h", if (hour > 12) (hour - 12).toString() else hour.toString())
        .replace("mm", minute.pad2())
        .replace("m", minute.toString())
        .replace("ss", second.pad2())
        .replace("s", second.toString())
        .replace("SSS", (nanosecond / 1_000_000).pad3())
        .replace("S", nanosecond.toString())
}

private fun Int.pad2(): String = toString().padStart(2, '0')
private fun Int.pad3(): String = toString().padStart(3, '0')
data class CompactTimeRange(val startText: String, val endText: String?) {
    fun inlineText(): String = startText + secondLineText.orEmpty()
    val secondLineText: String? get() = endText?.let { "–$it" }
}

fun formatCompactTimestamp(seconds: Double): String? {
    if (!seconds.isFinite()) return null
    return formatElapsedTime(seconds.toLong().coerceAtLeast(0L))
}

fun formatClipTime(seconds: Float): String {
    if (!seconds.isFinite() || seconds <= 0f) return "00:00"
    return formatElapsedTime(seconds.toLong())
}

private fun formatElapsedTime(total: Long): String {
    val minutes = (total / 60 % 60).toInt().pad2()
    val rest = (total % 60).toInt().pad2()
    return if (total < 3600) "$minutes:$rest" else "${total / 3600}:$minutes:$rest"
}

fun formatCompactTimeRange(from: Double?, to: Double?): CompactTimeRange? {
    if (from == 0.0 && to == 0.0) return null
    if (from?.isFinite() == false || to?.isFinite() == false) return null
    val start = formatCompactTimestamp(from ?: to ?: return null) ?: return null
    val end = to?.takeIf { from != null && it > from }?.let(::formatCompactTimestamp)
    return CompactTimeRange(start, end?.takeUnless { it == start })
}

enum class SavedTimeKind { Today, Yesterday, SameYear, OtherYear }

data class SavedTimeParts(
    val kind: SavedTimeKind,
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
) {
    val timeText: String get() = "${hour.pad2()}:${minute.pad2()}"
    val monthText: String get() = month.toString()
    val dayText: String get() = day.toString()
    val monthPadded: String get() = month.pad2()
    val dayPadded: String get() = day.pad2()
}

fun savedTimeParts(
    savedAtMs: Long,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): SavedTimeParts {
    val saved = Instant.fromEpochMilliseconds(savedAtMs).toLocalDateTime(timeZone)
    val now = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(timeZone)
    val kind = when (now.date.toEpochDays() - saved.date.toEpochDays()) {
        0L -> SavedTimeKind.Today
        1L -> SavedTimeKind.Yesterday
        else -> if (saved.year == now.year) SavedTimeKind.SameYear else SavedTimeKind.OtherYear
    }
    return SavedTimeParts(kind, saved.year, saved.month.number, saved.day, saved.hour, saved.minute)
}
