package com.mileflow.pro

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * Maps timestamps and dates to California EDD Sunday–Saturday benefit weeks.
 */
object BenefitWeekHelper {

    val CALIFORNIA_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    data class BenefitWeek(
        val startDate: LocalDate,
        val endDate: LocalDate,
        val startEpochMillis: Long,
        val endEpochMillisExclusive: Long
    ) {
        val startDateIso: String get() = startDate.format(ISO_DATE_FORMATTER)
        val endDateIso: String get() = endDate.format(ISO_DATE_FORMATTER)

        fun contains(timestampMillis: Long): Boolean {
            return timestampMillis >= startEpochMillis && timestampMillis < endEpochMillisExclusive
        }
    }

    /**
     * Returns the Sunday starting the EDD benefit week containing [date].
     */
    fun getSundayStartDate(date: LocalDate): LocalDate {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    }

    /**
     * Maps a [timestampMillis] epoch value to its Sunday–Saturday EDD benefit week
     * in the given [zoneId] (defaults to America/Los_Angeles).
     */
    fun getBenefitWeek(
        timestampMillis: Long,
        zoneId: ZoneId = CALIFORNIA_ZONE
    ): BenefitWeek {
        val localDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
        return getBenefitWeek(localDate, zoneId)
    }

    /**
     * Maps a [date] to its Sunday–Saturday EDD benefit week in the given [zoneId].
     */
    fun getBenefitWeek(
        date: LocalDate,
        zoneId: ZoneId = CALIFORNIA_ZONE
    ): BenefitWeek {
        val sunday = getSundayStartDate(date)
        val saturday = sunday.plusDays(6)
        val startEpochMillis = sunday.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endEpochMillisExclusive = sunday.plusDays(7).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return BenefitWeek(
            startDate = sunday,
            endDate = saturday,
            startEpochMillis = startEpochMillis,
            endEpochMillisExclusive = endEpochMillisExclusive
        )
    }

    /**
     * Returns the ISO-8601 date string (`yyyy-MM-dd`) for the Sunday starting the
     * benefit week containing [timestampMillis].
     */
    fun getBenefitWeekStartIso(
        timestampMillis: Long,
        zoneId: ZoneId = CALIFORNIA_ZONE
    ): String {
        return getBenefitWeek(timestampMillis, zoneId).startDateIso
    }
}
