package com.wordnerd.dictionary

import com.wordnerd.dictionary.data.Visits
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class VisitsTest {
    private val d = LocalDate.of(2026, 12, 1)
    private val days = setOf(d, d.plusDays(1), d.plusDays(2), d.plusDays(6), d.plusDays(7))

    @Test
    fun streakCountsUpToTodayOrYesterday() {
        assertEquals(2, Visits.streak(days, d.plusDays(7)))
        assertEquals(2, Visits.streak(days, d.plusDays(8)))
        assertEquals(0, Visits.streak(days, d.plusDays(9)))
    }

    @Test
    fun longestRun() {
        assertEquals(3, Visits.longest(days))
        assertEquals(0, Visits.longest(emptySet()))
    }
}
