package com.wordnerd.dictionary

import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertNull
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

    @Test fun readsAddWordIntents() {
        val intent = Intent(WordDraft.ACTION_ADD_WORD)
            .putExtra(WordDraft.EXTRA_WORD, "Quiddity")
            .putExtra(WordDraft.EXTRA_DEFINITION, "The essential nature of a thing.")
            .putExtra(WordDraft.EXTRA_SOURCE, "Endurance by Alfred Lansing")
        val draft = WordDraft.fromIntent(intent)!!
        assertEquals("Quiddity", draft.word)
        assertEquals("Endurance by Alfred Lansing", draft.source)
        assertEquals("", draft.origin)
        assertNull(WordDraft.fromIntent(Intent(Intent.ACTION_MAIN)))
        assertNull(WordDraft.fromIntent(Intent(WordDraft.ACTION_ADD_WORD)))
    }

    @Test fun addsAWordFromTheSavedTab() {
        rule.onNodeWithText("Saved").performClick()
        rule.onNodeWithContentDescription("Add a word").performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Word") and hasSetTextAction()).performTextInput("Quiddity")
        rule.onNode(hasText("Definition") and hasSetTextAction()).performTextInput("The essential nature of a thing.")
        rule.onNode(hasText("Word") and hasSetTextAction()).assertTextContains("Quiddity")
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("The essential nature of a thing.").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty()
        }
        assertNotNull(wordById("quiddity"))
    }
}
