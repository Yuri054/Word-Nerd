package com.wordnerd.dictionary

import android.content.Context
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wordnerd.dictionary.data.BackupFormatException
import com.wordnerd.dictionary.data.BackupRepository
import com.wordnerd.dictionary.data.Category
import com.wordnerd.dictionary.data.PrefKeys
import com.wordnerd.dictionary.data.UserWordsRepository
import com.wordnerd.dictionary.data.Word
import com.wordnerd.dictionary.data.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BackupTest {
    @get:Rule(order = 0) val offline = FakeGitHubRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val backup get() = BackupRepository(context)

    /** A word as Buchmory sends it: with the book it was found in. */
    private val fromBuchmory = Word(
        "Hornswoggler", "HORN-swog-ler", "noun", "One who swindles.",
        "From hornswoggle.", "The hornswoggler sold us a bridge.", Category.MY_WORDS,
        source = "Endurance by Alfred Lansing",
    )

    private suspend fun prefs() = context.dataStore.data.first()

    private suspend fun clearAll() = context.dataStore.edit {
        it.remove(PrefKeys.FAVORITES); it.remove(PrefKeys.USER_WORDS); it.remove(PrefKeys.HISTORY)
    }

    @Test fun exportThenRestoreBringsEverythingBack() = runBlocking {
        context.dataStore.edit {
            it[PrefKeys.FAVORITES] = setOf("petrichor", "hornswoggler")
            it[PrefKeys.USER_WORDS] = UserWordsRepository.encode(listOf(fromBuchmory))
            it[PrefKeys.HISTORY] = setOf("2026-11-01|petrichor", "2026-11-02|lustrum")
        }
        val file = backup.export()
        clearAll()

        val summary = backup.restore(file)

        assertEquals(2, summary.saved)
        assertEquals(1, summary.myWords)
        assertEquals(2, summary.historyDays)
        val p = prefs()
        assertEquals(setOf("petrichor", "hornswoggler"), p[PrefKeys.FAVORITES])
        // The Buchmory word keeps every field, including the book it came from.
        assertEquals(listOf(fromBuchmory), UserWordsRepository.decode(p[PrefKeys.USER_WORDS]))
        assertEquals(setOf("2026-11-01|petrichor", "2026-11-02|lustrum"), p[PrefKeys.HISTORY])
    }

    @Test fun restoreMergesAndNeverDeletes() = runBlocking {
        val mine = fromBuchmory.copy(word = "Snollygoster", source = "")
        context.dataStore.edit {
            it[PrefKeys.FAVORITES] = setOf("petrichor")
            it[PrefKeys.USER_WORDS] = UserWordsRepository.encode(listOf(mine))
            it[PrefKeys.HISTORY] = setOf("2026-11-01|petrichor")
        }
        val file = """
            {"kind":"word-nerd-backup","format":1,
             "saved":["petrichor","hornswoggler","no-such-word"],
             "myWords":[${UserWordsRepository.encode(listOf(fromBuchmory)).removeSurrounding("[", "]")},
                        {"word":"Petrichor","definition":"A built-in word"}],
             "history":["2026-11-01|lustrum","2026-11-03|lustrum"]}
        """.trimIndent()

        val summary = backup.restore(file)

        val p = prefs()
        // Existing saved word kept; the backup's added; unknown ids dropped.
        assertEquals(setOf("petrichor", "hornswoggler"), p[PrefKeys.FAVORITES])
        // Your own words merged; a backup can't replace a built-in word.
        assertEquals(
            setOf("snollygoster", "hornswoggler"),
            UserWordsRepository.decode(p[PrefKeys.USER_WORDS]).map { it.id }.toSet(),
        )
        // A day already recorded keeps its word.
        assertEquals(setOf("2026-11-01|petrichor", "2026-11-03|lustrum"), p[PrefKeys.HISTORY])
        assertEquals(1, summary.saved)
        assertEquals(1, summary.myWords)
        assertEquals(1, summary.historyDays)

        assertTrue(backup.restore(file).nothingNew)
    }

    @Test fun rejectsFilesThatArentBackups() = runBlocking {
        for (bad in listOf("", "not json", "[]", """{"kind":"something-else"}""")) {
            try {
                backup.restore(bad); fail("accepted: $bad")
            } catch (e: BackupFormatException) { /* expected */ }
        }
        try {
            backup.restore("""{"kind":"word-nerd-backup","format":99}"""); fail("accepted a newer format")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.contains("newer"))
        }
    }

    @Test fun settingsShowsBackup() {
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Restore from backup"))
        rule.onNodeWithText("Export backup").fetchSemanticsNode()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/13_settings_backup.png")
    }
}
