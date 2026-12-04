package com.example.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateTimeUtils {
    private val ukDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.UK)
    private val ukShortDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE dd/MM", Locale.UK)
    private val ukDateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.UK)
    private val time24Formatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

    private val ukPostcodeRegex = Regex(
        "\\b([A-Z]{1,2}[0-9][A-Z0-9]?\\s?[0-9][A-Z]{2})\\b",
        RegexOption.IGNORE_CASE
    )

    fun formatDateUk(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(ukDateFormatter)

    fun formatShortDateUk(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(ukShortDateFormatter)

    fun formatDateTimeUk(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(ukDateTimeFormatter)

    fun formatTime24(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).format(time24Formatter)

    fun toLocalDate(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()

    fun toLocalTime(epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalTime =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalTime()

    fun combineDateAndTime(
        date: LocalDate,
        time: LocalTime,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long = ZonedDateTime.of(date, time, zoneId).toInstant().toEpochMilli()

    fun isToday(epochMillis: Long, nowMillis: Long = System.currentTimeMillis(), zoneId: ZoneId = ZoneId.systemDefault()): Boolean =
        toLocalDate(epochMillis, zoneId) == toLocalDate(nowMillis, zoneId)

    fun isWithinNextDays(
        epochMillis: Long,
        days: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val jobDate = toLocalDate(epochMillis, zoneId)
        val today = toLocalDate(nowMillis, zoneId)
        return !jobDate.isBefore(today) && !jobDate.isAfter(today.plusDays(days))
    }

    /**
     * Returns a short countdown badge text like "Leave in 42 min" or "Leave in 2h 15m"
     * if departure is within the next 3 hours (and not already more than 15 min past).
     */
    fun leaveCountdownLabel(departureMillis: Long, nowMillis: Long = System.currentTimeMillis()): String? {
        val diffMillis = departureMillis - nowMillis
        val diffMinutes = diffMillis / 60_000L
        return when {
            diffMillis in 1..(3 * 60 * 60_000L) -> {
                val mins = ((diffMillis + 59_999L) / 60_000L).toInt()
                if (mins < 60) {
                    "Leave in $mins min"
                } else {
                    val h = mins / 60
                    val m = mins % 60
                    if (m == 0) "Leave in ${h}h" else "Leave in ${h}h ${m}m"
                }
            }
            diffMinutes in -15..0 -> "Leave now"
            else -> null
        }
    }

    fun extractUkPostcodeOrShort(address: String?): String {
        val trimmed = address?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        val match = ukPostcodeRegex.find(trimmed)
        if (match != null) {
            return match.value.uppercase(Locale.UK).replace(Regex("\\s+"), " ")
        }
        return trimmed.substringBefore(",").take(22)
    }

    fun formatRouteShort(pickupAddress: String, dropoffAddress: String?): String {
        val p = extractUkPostcodeOrShort(pickupAddress)
        val d = extractUkPostcodeOrShort(dropoffAddress)
        return if (d.isNotBlank()) "$p → $d" else p
    }
}
