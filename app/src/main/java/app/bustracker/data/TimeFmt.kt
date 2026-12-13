package app.bustracker.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * All timestamps are stored internally as epoch milliseconds (UTC).
 * CSV uses ISO-8601 with the local UTC offset, e.g. 2026-12-09T13:11:05+05:30.
 */
object TimeFmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val clockFmt get() = DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())
    private val clockSecFmt get() = DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.getDefault())
    private val dateTimeFmt get() = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.getDefault())

    private fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)

    fun iso(ms: Long): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(ms), zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    fun date(ms: Long): String = at(ms).toLocalDate().toString()
    fun clock(ms: Long): String = at(ms).format(clockFmt)
    fun clockSeconds(ms: Long): String = at(ms).format(clockSecFmt)
    fun dateTime(ms: Long): String = at(ms).format(dateTimeFmt)
    fun fileStamp(ms: Long): String =
        at(ms).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.ROOT))

    private val patterns = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm",
        "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm",
        "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm"
    ).map { DateTimeFormatter.ofPattern(it, Locale.ROOT) }

    /** Parses ISO date-times (with or without offset) and a few common local formats. */
    fun parse(text: String): Long? {
        val s = text.trim()
        if (s.isEmpty()) return null
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
        }
        try {
            return LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
        }
        for (p in patterns) {
            try {
                return LocalDateTime.parse(s, p).atZone(zone).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
            }
        }
        return null
    }

    /** [time] may be a full date-time, or just a clock time to be combined with [date]. */
    fun parseDateAndTime(date: String, time: String): Long? {
        parse(time)?.let { return it }
        if (date.isBlank() || time.isBlank()) return null
        return parse("${date.trim()} ${time.trim()}")
    }

    fun localDate(ms: Long): LocalDate = at(ms).toLocalDate()
}
