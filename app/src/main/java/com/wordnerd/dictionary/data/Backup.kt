package com.wordnerd.dictionary.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** What a restore added, for the confirmation message. */
data class RestoreSummary(val saved: Int, val myWords: Int, val historyDays: Int) {
    val nothingNew: Boolean get() = saved == 0 && myWords == 0 && historyDays == 0
}

class BackupFormatException(message: String) : Exception(message)

/**
 * Exports and restores the user's own data as one JSON file: saved words, words they
 * added (by hand or sent from Buchmory, with where they found them), and the word of
 * the day history. Restoring merges into what is already there and never deletes.
 */
class BackupRepository(private val context: Context) {

    suspend fun export(now: Instant = Instant.now()): String =
        toJson(context.dataStore.data.first(), now)

    /** Merges [json] into the app's data. Throws [BackupFormatException] if it isn't a backup. */
    suspend fun restore(json: String): RestoreSummary {
        val backup = parse(json)
        var summary = RestoreSummary(0, 0, 0)
        context.dataStore.edit { prefs ->
            // Your own words first, so saved ids that point at them are recognised.
            val mine = UserWordsRepository.decode(prefs[PrefKeys.USER_WORDS])
            val mineIds = mine.map { it.id }.toSet()
            val incoming = backup.myWords
                .filter { !isBuiltInWord(it.id) }
                .associateBy { it.id } // last copy wins if the file repeats a word
            val addedWords = incoming.keys.count { it !in mineIds }
            if (incoming.isNotEmpty()) {
                // The backup's copy replaces an older one of the same word.
                prefs[PrefKeys.USER_WORDS] =
                    UserWordsRepository.encode(mine.filter { it.id !in incoming } + incoming.values)
            }
            val allMine = mineIds + incoming.keys

            val saved = prefs[PrefKeys.FAVORITES] ?: emptySet()
            val newSaved = backup.saved
                .filter { isBuiltInWord(it) || it in allMine }
                .toSet() - saved
            if (newSaved.isNotEmpty()) prefs[PrefKeys.FAVORITES] = saved + newSaved

            val history = prefs[PrefKeys.HISTORY] ?: emptySet()
            val knownDays = HistoryRepository.parse(history).keys
            // One word per day: days already recorded on this phone keep theirs.
            val newHistory = HistoryRepository.parse(backup.history.toSet())
                .filterKeys { it !in knownDays }
                .map { (date, id) -> "$date|$id" }
            if (newHistory.isNotEmpty()) prefs[PrefKeys.HISTORY] = history + newHistory

            summary = RestoreSummary(newSaved.size, addedWords, newHistory.size)
        }
        return summary
    }

    /** The contents of a backup file. */
    data class Contents(val saved: List<String>, val myWords: List<Word>, val history: List<String>)

    companion object {
        const val KIND = "word-nerd-backup"
        const val FORMAT = 1

        fun fileName(date: java.time.LocalDate = java.time.LocalDate.now()) = "word-nerd-backup-$date.json"

        internal fun toJson(prefs: Preferences, now: Instant): String = JSONObject()
            .put("kind", KIND)
            .put("format", FORMAT)
            .put("exportedAt", now.toString())
            .put("saved", JSONArray((prefs[PrefKeys.FAVORITES] ?: emptySet()).sorted()))
            .put("myWords", JSONArray(UserWordsRepository.encode(UserWordsRepository.decode(prefs[PrefKeys.USER_WORDS]))))
            .put("history", JSONArray((prefs[PrefKeys.HISTORY] ?: emptySet()).sorted()))
            .toString(2)

        fun parse(json: String): Contents {
            val root = runCatching { JSONObject(json) }.getOrNull()
                ?: throw BackupFormatException("That file isn't a Word Nerd backup")
            if (root.optString("kind") != KIND) throw BackupFormatException("That file isn't a Word Nerd backup")
            if (root.optInt("format", 0) > FORMAT) {
                throw BackupFormatException("This backup is from a newer Word Nerd. Update the app, then try again")
            }
            fun strings(name: String): List<String> {
                val arr = root.optJSONArray(name) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }
            val words = root.optJSONArray("myWords")?.toString()
            return Contents(
                saved = strings("saved").map { it.lowercase() },
                myWords = UserWordsRepository.decode(words),
                history = strings("history"),
            )
        }
    }
}
