package com.wordnerd.dictionary.widget

import android.content.Context
import android.content.Intent
import com.wordnerd.dictionary.MainActivity
import com.wordnerd.dictionary.data.Visits
import com.wordnerd.dictionary.data.wordOfTheDay
import com.wordnerd.dictionary.notifications.DailyWordNotifier
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/** The word of the day with its pronunciation and meaning; a tap opens it. */
class WordNerdWidget : GildroidWidget() {
    override fun content(context: Context): WidgetContent {
        val today = LocalDate.now()
        val word = wordOfTheDay(today)
        val days = runCatching { runBlocking { Visits.days(context) } }.getOrDefault(emptySet())
        return WidgetContent(
            headline = word.word,
            detail = listOf(word.pronunciation, word.partOfSpeech).filter { it.isNotBlank() }.joinToString(" · ") +
                "\n" + word.definition,
            streak = Visits.streak(days, today),
        )
    }

    override fun tapIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(DailyWordNotifier.EXTRA_WORD_ID, wordOfTheDay().id)
}
