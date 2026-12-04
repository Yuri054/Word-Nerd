package com.wordnerd.dictionary.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import java.time.LocalDate

/**
 * Shares today's word and your saved words, read-only, with the other Gildroid apps
 * (Scribidib suggests one to use in your writing). Only apps signed with the
 * Gildroid release key may read it; anyone else gets nothing.
 *
 * content://io.github.yuri054.wordnerd.words/words — one row for the word of the
 * day (kind "today"), then one per saved word (kind "saved").
 */
class WordsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val context = context ?: return null
        if (!callerIsGildroid(context)) throw SecurityException("Only Gildroid apps can read Word Nerd's words.")
        if (uri.pathSegments.firstOrNull() != PATH) return null
        val prefs = runBlocking { context.dataStore.data.first() }
        val favorites = prefs[stringSetPreferencesKey("favorites")].orEmpty()
        val mine = UserWordsRepository.decode(prefs[stringPreferencesKey("user_words")])
        return rows(wordOfTheDay(LocalDate.now()), savedWords(favorites, mine))
    }

    private fun callerIsGildroid(context: Context): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == android.os.Process.myUid()) return true
        val pm = context.packageManager
        return pm.getPackagesForUid(uid).orEmpty().any { pkg ->
            certificates(pm, pkg).any { it in GILDROID_KEYS }
        }
    }

    @Suppress("DEPRECATION")
    private fun certificates(pm: PackageManager, pkg: String): List<String> = runCatching {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.let {
                if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
            }
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        }
        signatures.orEmpty().map { sha256(it.toByteArray()) }
    }.getOrDefault(emptyList())

    override fun getType(uri: Uri) = "vnd.android.cursor.dir/vnd.$AUTHORITY.word"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "io.github.yuri054.wordnerd.words"
        const val PATH = "words"
        val COLUMNS = arrayOf("word", "part_of_speech", "definition", "example", "kind")

        /** SHA-256 of the certificate the Gildroid apps (Gildroid Manager, Scribidib) are signed with. */
        private val GILDROID_KEYS = setOf(
            "26dbc4dcac6dcecabcb4f47668291bf9043058f9beebeff8f770b162bd5f7c99",
        )

        /** Saved words, in the order Word Nerd's Saved tab shows them. */
        fun savedWords(favorites: Set<String>, mine: List<Word>): List<Word> =
            mergeLexicon(mine).filter { it.id in favorites }

        fun rows(today: Word, saved: List<Word>): MatrixCursor = MatrixCursor(COLUMNS).apply {
            addRow(arrayOf(today.word, today.partOfSpeech, today.definition, today.example, "today"))
            saved.forEach { addRow(arrayOf(it.word, it.partOfSpeech, it.definition, it.example, "saved")) }
        }

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
