package com.wordnerd.dictionary

import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.wordnerd.dictionary.data.Category
import com.wordnerd.dictionary.data.UserWordsRepository
import com.wordnerd.dictionary.data.Word
import com.wordnerd.dictionary.data.WordDraft
import com.wordnerd.dictionary.data.isBuiltInWord
import com.wordnerd.dictionary.data.mergeLexicon
import com.wordnerd.dictionary.data.wordById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class UserWordsTest {
    @get:Rule(order = 0) val offline = FakeGitHubRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private val mine = Word(
        "Hornswoggler", "HORN-swog-ler", "noun", "One who swindles.",
        "From hornswoggle.", "The hornswoggler sold us a bridge.", Category.MY_WORDS,
        source = "Endurance by Alfred Lansing",
    )

    @Test fun encodesAndDecodesUserWords() {
        val back = UserWordsRepository.decode(UserWordsRepository.encode(listOf(mine)))
        assertEquals(listOf(mine), back)
        assertTrue(back.single().isUserAdded)
    }

    @Test fun badStoredDataIsIgnored() {
        assertTrue(UserWordsRepository.decode("not json").isEmpty())
        assertTrue(UserWordsRepository.decode(null).isEmpty())
    }

    @Test fun userWordsJoinTheLexiconButNeverReplaceBuiltIns() {
        val clash = mine.copy(word = "Petrichor")
        val merged = mergeLexicon(listOf(mine, clash))
        assertTrue(mine in merged)
        assertFalse(clash in merged)
        assertTrue(isBuiltInWord("petrichor"))
        assertEquals(merged.sortedBy { it.word.lowercase() }, merged)
    }

    @Test fun draftCleansUpFields() {
        val w = WordDraft(word = "  Sybaritic ", pronunciation = "/ˌsɪbəˈrɪtɪk/", partOfSpeech = "Adjective",
            definition = "Fond of luxury.").toWord()
        assertEquals("Sybaritic", w.word)
        assertEquals("ˌsɪbəˈrɪtɪk", w.pronunciation)
        assertEquals("adjective", w.partOfSpeech)
        assertEquals(Category.MY_WORDS, w.category)
    }

    @Test fun addWordIntentOpensReviewAndSaves() {
        val intent = Intent(WordDraft.ACTION_ADD_WORD)
            .setClass(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(WordDraft.EXTRA_WORD, "Quiddity")
            .putExtra(WordDraft.EXTRA_DEFINITION, "The essential nature of a thing.")
            .putExtra(WordDraft.EXTRA_SOURCE, "Endurance by Alfred Lansing")
        rule.activityRule.scenario.onActivity { it.onNewIntent(intent) }
        rule.waitForIdle()
        rule.onNodeWithText("Found in Endurance by Alfred Lansing").assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(5_000) { wordById("quiddity") != null }
        assertNotNull(wordById("quiddity"))
        rule.onNodeWithText("The essential nature of a thing.").assertExists()
    }
}
