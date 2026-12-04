package com.wordnerd.dictionary

import android.net.Uri
import org.robolectric.RuntimeEnvironment
import com.wordnerd.dictionary.data.Category
import com.wordnerd.dictionary.data.Word
import com.wordnerd.dictionary.data.WordsProvider
import com.wordnerd.dictionary.data.wordOfTheDay
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WordsProviderTest {
    private val mine = Word("Hornswoggler", "", "noun", "One who swindles.", "", "", Category.MY_WORDS)

    @Test fun savedWordsAreFavouritesIncludingTheUsersOwn() {
        val saved = WordsProvider.savedWords(setOf("petrichor", "hornswoggler", "not-a-word"), listOf(mine))
        assertEquals(listOf("Hornswoggler", "Petrichor"), saved.map { it.word })
    }

    @Test fun listsTodaysWordFirst() {
        Robolectric.setupContentProvider(WordsProvider::class.java, WordsProvider.AUTHORITY)
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        val uri = Uri.parse("content://${WordsProvider.AUTHORITY}/${WordsProvider.PATH}")
        resolver.query(uri, null, null, null, null)!!.use { c ->
            assertEquals(WordsProvider.COLUMNS.toList(), c.columnNames.toList())
            assertEquals(1, c.count) // nothing saved yet
            c.moveToFirst()
            assertEquals(wordOfTheDay(LocalDate.now()).word, c.getString(0))
            assertEquals("today", c.getString(4))
        }
    }
}
