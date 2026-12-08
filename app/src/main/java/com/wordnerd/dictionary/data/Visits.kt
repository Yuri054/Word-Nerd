package com.wordnerd.dictionary.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * The days you opened Word Nerd (and so saw the word of the day), for your streak
 * on Gildroid Home's progress page. Unlike the word history, missed days aren't
 * filled in. Kept for a little over a year.
 */
object Visits {
    private val KEY = stringSetPreferencesKey("visits")
    private const val KEEP_DAYS = 400L

    suspend fun record(context: Context, today: LocalDate = LocalDate.now()) {
        val day = today.toString()
        context.dataStore.edit { prefs ->
            val now = prefs[KEY].orEmpty()
            if (day in now) return@edit
            val cutoff = today.minusDays(KEEP_DAYS)
            prefs[KEY] = now.filter { runCatching { LocalDate.parse(it) }.getOrNull()?.isAfter(cutoff) == true }.toSet() + day
        }
    }

    suspend fun days(context: Context): Set<LocalDate> =
        context.dataStore.data.first()[KEY].orEmpty().mapNotNullTo(HashSet()) { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Days in a row up to today, or up to yesterday if not yet today. */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }

    /** The most days in a row ever. */
    fun longest(days: Set<LocalDate>): Int = days.filter { it.minusDays(1) !in days }.maxOfOrNull { start ->
        var n = 0
        while (start.plusDays(n.toLong()) in days) n++
        n
    } ?: 0
}
