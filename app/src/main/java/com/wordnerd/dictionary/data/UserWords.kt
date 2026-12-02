package com.wordnerd.dictionary.data

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/** In-memory copy of the user's own words, so lookups like [wordById] can see them. */
object UserLexicon {
    private val _words = MutableStateFlow<List<Word>>(emptyList())
    val words: StateFlow<List<Word>> = _words.asStateFlow()

    internal fun set(words: List<Word>) { _words.value = words }

    fun byId(id: String): Word? = _words.value.firstOrNull { it.id == id }
}

/** Stores words the user added (by hand or from Buchmory) in DataStore as JSON. */
class UserWordsRepository(private val context: Context) {
    private val key = stringPreferencesKey("user_words")

    val words: Flow<List<Word>> = context.dataStore.data.map { decode(it[key]) }

    /** Adds [word], replacing an earlier version of the same word. */
    suspend fun save(word: Word) {
        context.dataStore.edit { prefs ->
            val list = decode(prefs[key]).filter { it.id != word.id } + word
            prefs[key] = encode(list)
        }
    }

    suspend fun remove(id: String) {
        context.dataStore.edit { prefs ->
            prefs[key] = encode(decode(prefs[key]).filter { it.id != id })
        }
    }

    companion object {
        fun encode(words: List<Word>): String = JSONArray().apply {
            words.forEach { w ->
                put(
                    JSONObject()
                        .put("word", w.word)
                        .put("pronunciation", w.pronunciation)
                        .put("partOfSpeech", w.partOfSpeech)
                        .put("definition", w.definition)
                        .put("origin", w.origin)
                        .put("example", w.example)
                        .put("source", w.source),
                )
            }
        }.toString()

        fun decode(json: String?): List<Word> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    val word = o.optString("word").trim()
                    if (word.isEmpty()) null else Word(
                        word = word,
                        pronunciation = o.optString("pronunciation"),
                        partOfSpeech = o.optString("partOfSpeech"),
                        definition = o.optString("definition"),
                        origin = o.optString("origin"),
                        example = o.optString("example"),
                        category = Category.MY_WORDS,
                        source = o.optString("source"),
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * A word being added, before it is saved. Other apps send these with
 * [ACTION_ADD_WORD]; the user reviews the fields and confirms.
 */
data class WordDraft(
    val word: String = "",
    val pronunciation: String = "",
    val partOfSpeech: String = "",
    val definition: String = "",
    val origin: String = "",
    val example: String = "",
    val source: String = "",
) {
    fun toWord() = Word(
        word = word.trim(),
        pronunciation = pronunciation.trim().removePrefix("/").removeSuffix("/").trim(),
        partOfSpeech = partOfSpeech.trim().lowercase(),
        definition = definition.trim(),
        origin = origin.trim(),
        example = example.trim(),
        category = Category.MY_WORDS,
        source = source.trim(),
    )

    companion object {
        /** Intent action other apps use to offer Word Nerd a word. */
        const val ACTION_ADD_WORD = "io.github.yuri054.wordnerd.ADD_WORD"
        const val EXTRA_WORD = "word"
        const val EXTRA_PRONUNCIATION = "pronunciation"
        const val EXTRA_PART_OF_SPEECH = "part_of_speech"
        const val EXTRA_DEFINITION = "definition"
        const val EXTRA_ORIGIN = "origin"
        const val EXTRA_EXAMPLE = "example"
        const val EXTRA_SOURCE = "source"

        /** The word in an [ACTION_ADD_WORD] intent, or null for any other intent. */
        fun fromIntent(intent: Intent): WordDraft? {
            if (intent.action != ACTION_ADD_WORD) return null
            fun s(key: String) = intent.getStringExtra(key).orEmpty()
            return WordDraft(
                word = s(EXTRA_WORD),
                pronunciation = s(EXTRA_PRONUNCIATION),
                partOfSpeech = s(EXTRA_PART_OF_SPEECH),
                definition = s(EXTRA_DEFINITION),
                origin = s(EXTRA_ORIGIN),
                example = s(EXTRA_EXAMPLE),
                source = s(EXTRA_SOURCE),
            ).takeIf { it.word.isNotBlank() }
        }

        fun fromWord(w: Word) = WordDraft(w.word, w.pronunciation, w.partOfSpeech, w.definition, w.origin, w.example, w.source)
    }
}
