package com.wordnerd.dictionary

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wordnerd.dictionary.data.BackupFormatException
import com.wordnerd.dictionary.data.BackupRepository
import com.wordnerd.dictionary.data.Category
import com.wordnerd.dictionary.data.FavoritesRepository
import com.wordnerd.dictionary.data.HistoryEntry
import com.wordnerd.dictionary.data.HistoryRepository
import com.wordnerd.dictionary.data.DailyNotificationSettings
import com.wordnerd.dictionary.data.SettingsRepository
import com.wordnerd.dictionary.data.UserLexicon
import com.wordnerd.dictionary.data.UserWordsRepository
import com.wordnerd.dictionary.data.Word
import com.wordnerd.dictionary.data.WordDraft
import com.wordnerd.dictionary.data.isBuiltInWord
import com.wordnerd.dictionary.data.lexicon
import com.wordnerd.dictionary.data.mergeLexicon
import com.wordnerd.dictionary.data.wordOfTheDay
import com.wordnerd.dictionary.notifications.DailyWordNotifier
import com.wordnerd.dictionary.update.GildroidManager
import com.wordnerd.dictionary.update.UpdateChecker
import com.wordnerd.dictionary.update.UpdateInstaller
import com.wordnerd.dictionary.update.UpdateState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

private const val AUTO_CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L

class WordViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = FavoritesRepository(app)

    val favorites: StateFlow<Set<String>> =
        repo.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val wordOfTheDay: Word = wordOfTheDay()

    // ── Words the user added ──
    private val userRepo = UserWordsRepository(app)
    val userWords: StateFlow<List<Word>> = UserLexicon.words

    init {
        viewModelScope.launch { userRepo.words.collect { UserLexicon.set(it) } }
    }

    /** The word being reviewed on the Add word screen. */
    private val _draft = MutableStateFlow(WordDraft())
    val draft: StateFlow<WordDraft> = _draft.asStateFlow()
    fun startDraft(draft: WordDraft) { _draft.value = draft }
    fun updateDraft(draft: WordDraft) { _draft.value = draft }

    sealed interface SaveResult {
        data class Saved(val word: Word) : SaveResult
        data class AlreadyBuiltIn(val id: String) : SaveResult
        data object Invalid : SaveResult
    }

    /**
     * Saves the current draft as one of the user's words. [onResult] runs on
     * the main thread, so it can navigate.
     */
    fun saveDraft(onResult: (SaveResult) -> Unit) {
        viewModelScope.launch {
            val word = _draft.value.toWord()
            val result = when {
                word.word.isEmpty() || word.definition.isEmpty() -> SaveResult.Invalid
                isBuiltInWord(word.id) -> SaveResult.AlreadyBuiltIn(word.id)
                else -> {
                    userRepo.save(word)
                    // Make it visible to wordById() straight away, before DataStore re-emits.
                    UserLexicon.set(UserLexicon.words.value.filter { it.id != word.id } + word)
                    _draft.value = WordDraft()
                    SaveResult.Saved(word)
                }
            }
            onResult(result)
        }
    }

    fun removeUserWord(id: String) = viewModelScope.launch {
        userRepo.remove(id)
        UserLexicon.set(UserLexicon.words.value.filter { it.id != id })
        if (id in favorites.value) repo.toggle(id)
    }

    // ── Backup ──
    private val backupRepo = BackupRepository(app)

    /** Writes a backup to [uri] (from the system file picker). [onDone] gets a message to show. */
    fun exportBackup(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        val message = runCatching {
            val json = backupRepo.export()
            withContext(Dispatchers.IO) {
                val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    ?: error("no stream")
                out.use { it.write(json.toByteArray()) }
            }
            "Backup saved"
        }.getOrElse { "Couldn't save the backup" }
        onDone(message)
    }

    /** Merges the backup at [uri] into the app's data. [onDone] gets a message to show. */
    fun restoreBackup(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        val message = try {
            val json = withContext(Dispatchers.IO) {
                val input = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: error("no stream")
                // A real backup is a few hundred KB at most; don't read anything huge.
                input.use { String(it.readNBytesCompat(MAX_BACKUP_BYTES)) }
            }
            val s = backupRepo.restore(json)
            if (s.nothingNew) "Everything in that backup is already here"
            else listOfNotNull(
                s.saved.takeIf { it > 0 }?.let { "$it saved" },
                s.myWords.takeIf { it > 0 }?.let { "$it of your words" },
                s.historyDays.takeIf { it > 0 }?.let { "$it days of history" },
            ).joinToString(", ", prefix = "Restored ")
        } catch (e: BackupFormatException) {
            e.message ?: "That file isn't a Word Nerd backup"
        } catch (e: Exception) {
            "Couldn't read that file"
        }
        onDone(message)
    }

    private val historyRepo = HistoryRepository(app)

    /** Past days only (today is shown in the hero card), newest first. */
    val history: StateFlow<List<HistoryEntry>> = historyRepo.entries
        .map { list -> list.filter { it.date.isBefore(LocalDate.now()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch { historyRepo.recordThrough() }
    }

    // ── Pronunciation (engine is created lazily on first use) ──
    private val speaker = Speaker(app)
    fun speak(word: Word) = speaker.speak(word)
    override fun onCleared() = speaker.shutdown()

    // ── Daily notification ──
    private val settingsRepo = SettingsRepository(app)
    val daily: StateFlow<DailyNotificationSettings> =
        settingsRepo.daily.stateIn(viewModelScope, SharingStarted.Eagerly, DailyNotificationSettings())

    init {
        // Make sure the next reminder is queued (e.g. after an app update cleared jobs),
        // without pushing back one that is already pending.
        viewModelScope.launch {
            val s = settingsRepo.current()
            if (s.enabled) DailyWordNotifier.schedule(app, s.hour, s.minute, replace = false)
        }
    }

    fun setDailyEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.setEnabled(enabled)
        val s = settingsRepo.current()
        if (enabled) DailyWordNotifier.schedule(getApplication(), s.hour, s.minute)
        else DailyWordNotifier.cancel(getApplication())
    }

    fun setDailyTime(hour: Int, minute: Int) = viewModelScope.launch {
        settingsRepo.setTime(hour, minute)
        if (settingsRepo.current().enabled) DailyWordNotifier.schedule(getApplication(), hour, minute)
    }

    fun previewNotification() = DailyWordNotifier.show(getApplication(), wordOfTheDay)

    // ── App updates (GitHub Releases) ──
    val currentVersion: String = BuildConfig.VERSION_NAME
    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    val autoUpdateCheck: StateFlow<Boolean> =
        settingsRepo.autoUpdateCheck.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Whether the Today banner was dismissed for this session. */
    private val _updateBannerDismissed = MutableStateFlow(false)
    val updateBannerDismissed: StateFlow<Boolean> = _updateBannerDismissed.asStateFlow()
    fun dismissUpdateBanner() { _updateBannerDismissed.value = true }

    init {
        UpdateInstaller.cleanUp(app)
        viewModelScope.launch {
            val due = System.currentTimeMillis() - settingsRepo.lastUpdateCheck() > AUTO_CHECK_INTERVAL_MS
            if (settingsRepo.autoUpdateCheck.first() && due && !GildroidManager.isInstalled(app)) checkForUpdates(manual = false)
        }
    }

    fun setAutoUpdateCheck(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAutoUpdateCheck(enabled) }

    /** A manual check reports errors; an automatic one fails silently. */
    fun checkForUpdates(manual: Boolean = true) {
        if (_update.value is UpdateState.Checking || _update.value is UpdateState.Downloading) return
        viewModelScope.launch {
            _update.value = UpdateState.Checking
            _update.value = try {
                val release = UpdateChecker.newerRelease(currentVersion)
                settingsRepo.setLastUpdateCheck(System.currentTimeMillis())
                if (release != null) UpdateState.Available(release) else UpdateState.UpToDate
            } catch (e: Exception) {
                if (manual) UpdateState.Failed("Couldn't reach GitHub. Check your connection and try again.")
                else UpdateState.Idle
            }
        }
    }

    fun downloadUpdate() {
        val release = when (val s = _update.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        } ?: return
        val url = release.apkUrl
        if (url == null) {
            UpdateInstaller.openInBrowser(getApplication(), release.pageUrl)
            return
        }
        viewModelScope.launch {
            _update.value = UpdateState.Downloading(release, 0f)
            _update.value = try {
                val apk = UpdateInstaller.download(getApplication(), url, release.apkSize) { p ->
                    _update.value = UpdateState.Downloading(release, p)
                }
                UpdateState.ReadyToInstall(release, apk).also { installUpdate() }
            } catch (e: Exception) {
                UpdateState.Failed("The download didn't finish. Try again.", release)
            }
        }
    }

    /** Opens the system installer, first asking for permission to install updates if needed. */
    fun installUpdate() {
        val state = _update.value as? UpdateState.ReadyToInstall ?: return
        val app = getApplication<Application>()
        if (UpdateInstaller.canInstall(app)) {
            UpdateInstaller.install(app, state.apk)
        } else {
            awaitingInstallPermission = true
            UpdateInstaller.openInstallPermissionSettings(app)
        }
    }

    private var awaitingInstallPermission = false

    /** Called when the app returns to the foreground: finish an install that was waiting on permission. */
    fun onAppResumed() {
        // A day you opened Word Nerd, for your streak on Gildroid Home.
        viewModelScope.launch { runCatching { com.wordnerd.dictionary.data.Visits.record(getApplication()) } }
        if (awaitingInstallPermission && UpdateInstaller.canInstall(getApplication())) {
            awaitingInstallPermission = false
            installUpdate()
        }
    }

    private val _discover = MutableStateFlow(pickRandom(exclude = wordOfTheDay))
    val discover: StateFlow<Word> = _discover.asStateFlow()

    fun shuffle() { _discover.value = pickRandom(exclude = _discover.value) }

    private fun pickRandom(exclude: Word): Word = lexicon().filter { it != exclude }.random()

    // ── Browse ──
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _category = MutableStateFlow<Category?>(null)
    val category: StateFlow<Category?> = _category.asStateFlow()

    fun setQuery(q: String) { _query.value = q }
    fun setCategory(c: Category?) { _category.value = c }

    val results: StateFlow<List<Word>> = combine(_query, _category, UserLexicon.words) { q, c, mine ->
        val needle = q.trim()
        val inCategory = mergeLexicon(mine).filter { c == null || it.category == c }
        if (needle.isEmpty()) return@combine inCategory
        // Rank: headword prefix, headword substring, definition, then origin
        // (so "Yiddish" or "Greek" finds words by where they come from).
        inCategory.mapNotNull { w ->
            when {
                w.word.startsWith(needle, ignoreCase = true) -> 0
                w.word.contains(needle, ignoreCase = true) -> 1
                w.definition.contains(needle, ignoreCase = true) -> 2
                w.origin.contains(needle, ignoreCase = true) -> 3
                else -> null
            }?.let { rank -> rank to w }
        }.sortedBy { it.first }.map { it.second }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, lexicon())

    fun toggleFavorite(id: String) = viewModelScope.launch { repo.toggle(id) }
}

private const val MAX_BACKUP_BYTES = 8 * 1024 * 1024

/** InputStream.readNBytes needs API 33; minSdk is 26. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
