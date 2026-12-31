package com.mileflow.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class EntryInputTest {

    private val zone = BenefitWeekHelper.CALIFORNIA_ZONE
    private val jan2 = ZonedDateTime.of(2027, 1, 2, 0, 30, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun readsNumbersWithThousandsCommas() {
        assertEquals(1200.0, parseNumber("1200")!!, 0.0)
        assertEquals(1200.0, parseNumber("1,200")!!, 0.0)
        assertEquals(1234567.5, parseNumber(" 1,234,567.50 ")!!, 0.0)
        assertEquals(0.5, parseNumber(".5")!!, 0.0)
    }

    @Test
    fun rejectsAnythingElseInsteadOfGuessing() {
        listOf("", ".", "1,5", "12,00", "-5", "1.2.3", "abc", "NaN", "1e5").forEach {
            assertNull(it, parseNumber(it))
        }
    }

    @Test
    fun backdatedEntryLandsInItsOwnYearAndBenefitWeek() {
        val dec26 = entryTimestamp(LocalDate.of(2026, 12, 26), jan2)

        assertEquals(true, TaxEngine.isIn2026(dec26))
        assertEquals("2026-12-20", BenefitWeekHelper.getBenefitWeekStartIso(dec26))
    }

    @Test
    fun todaysEntryKeepsTheCurrentTime() {
        assertEquals(jan2, entryTimestamp(entryToday(jan2), jan2))
    }
}
