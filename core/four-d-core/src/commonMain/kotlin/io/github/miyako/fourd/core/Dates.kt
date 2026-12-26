package io.github.miyako.fourd.core

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Central conversion helpers for the wire date formats used by 4D. */
object FourDDates {
    /** 4D JSON dates are ISO-8601 instants; date-only values also occur. */
    fun parseInstant(raw: String): Instant? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        runCatching { return Instant.parse(value) }
        runCatching { return LocalDateTime.parse(value).toInstant(TimeZone.UTC) }
        runCatching { return LocalDate.parse(value).atStartOfDayIn(TimeZone.UTC) }
        return null
    }

    fun parseDate(raw: String): LocalDate? = parseInstant(raw)?.toLocalDateTime(TimeZone.UTC)?.date

    fun formatInstant(instant: Instant): String = instant.toString()

    fun formatDate(date: LocalDate): String = date.toString()

    /** 4D accepts dd!mm!yyyy for Date-only attributes. */
    fun formatFourDDate(date: LocalDate): String {
        val dd = date.dayOfMonth.toString().padStart(2, '0')
        val mm = date.monthNumber.toString().padStart(2, '0')
        return "$dd!$mm!${date.year}"
    }

    fun parseFourDDate(raw: String): LocalDate? {
        val parts = raw.split('!')
        if (parts.size != 3) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val year = parts[2].toIntOrNull() ?: return null
        return runCatching { LocalDate(year, month, day) }.getOrNull()
    }

    @Suppress("unused")
    fun startOfDayUtc(date: LocalDate): Instant = date.atStartOfDayIn(TimeZone.UTC)
}
