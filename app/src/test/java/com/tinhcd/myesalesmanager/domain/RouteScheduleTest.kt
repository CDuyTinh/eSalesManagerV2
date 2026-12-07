package com.tinhcd.myesalesmanager.domain

import com.tinhcd.myesalesmanager.domain.model.formatSchedule
import com.tinhcd.myesalesmanager.domain.model.mclWeek
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class RouteScheduleTest {

    private val appLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(appLocale)

    /**
     * The database's mcl_week() decides which week of the 4-week cycle a rep is
     * shown; the app's mclWeek() only labels the picker, and must agree. These
     * pairs were read from the database (select d, mcl_week(d)), around the
     * cycle's origin (Monday 2024-01-01), on Sundays, and across new year.
     */
    @Test
    fun `the cycle week agrees with the database's mcl_week`() {
        val fromDatabase = mapOf(
            "2023-12-24" to 3,
            "2023-12-25" to 4,
            "2023-12-31" to 4,
            "2024-01-01" to 1,
            "2024-01-07" to 1,
            "2024-01-08" to 2,
            "2024-01-22" to 4,
            "2024-01-29" to 1,
            "2024-12-30" to 1,
            "2026-12-06" to 1,
            "2026-12-07" to 2,
            "2027-01-03" to 1,
            "2027-01-04" to 2,
        )

        fromDatabase.forEach { (day, week) ->
            assertEquals(day, week, mclWeek(LocalDate.parse(day)))
        }
    }

    @Test
    fun `a schedule reads its weekdays in order, in Vietnamese`() {
        Locale.setDefault(Locale.forLanguageTag("vi"))

        assertEquals("T2, T4, T6", formatSchedule(listOf(5, 1, 3), emptyList()))
        assertEquals("T7, CN · Tuần 1, 3", formatSchedule(listOf(7, 6), listOf(3, 1)))
    }

    @Test
    fun `a schedule reads in English when the app speaks English`() {
        Locale.setDefault(Locale.ENGLISH)

        assertEquals("Mon, Fri · Week 2", formatSchedule(listOf(1, 5), listOf(2)))
    }

    @Test
    fun `a weekday outside 1 to 7 is left out`() {
        Locale.setDefault(Locale.ENGLISH)

        assertEquals("Tue", formatSchedule(listOf(0, 2, 8), emptyList()))
    }
}
