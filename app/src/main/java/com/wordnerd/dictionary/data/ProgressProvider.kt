package com.wordnerd.dictionary.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/**
 * Shares your word-of-the-day streak with Gildroid Home's progress page.
 * content://io.github.yuri054.wordnerd.progress/today
 */
class ProgressProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val context = context ?: return MatrixCursor(COLUMNS)
        if (!GildroidCallers.isGildroid(context)) throw SecurityException("Only Gildroid apps can read this.")
        val today = LocalDate.now()
        val days = runCatching { runBlocking { Visits.days(context) } }.getOrDefault(emptySet())
        val seen = today in days
        val word = wordOfTheDay(today).word
        return MatrixCursor(COLUMNS).apply {
            addRow(
                arrayOf<Any?>(
                    "Days with the word of the day",
                    Visits.streak(days, today),
                    Visits.longest(days),
                    if (seen) 1 else 0,
                    if (seen) "Today's word: $word" else "Today's word is waiting",
                    if (seen) 1.0 else 0.0,
                ),
            )
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.gildroid.progress"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    private companion object {
        /** The Gildroid progress columns: see Gildroid Home's Progress.kt. */
        val COLUMNS = arrayOf("name", "streak", "best", "done_today", "summary", "progress")
    }
}
