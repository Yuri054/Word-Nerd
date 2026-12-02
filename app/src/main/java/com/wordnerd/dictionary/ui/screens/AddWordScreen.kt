package com.wordnerd.dictionary.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.wordnerd.dictionary.WordViewModel
import com.wordnerd.dictionary.data.Word
import com.wordnerd.dictionary.data.wordById
import kotlinx.coroutines.launch

/** Review and save a word, typed in here or sent from another app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddWordScreen(
    vm: WordViewModel,
    onClose: () -> Unit,
    onSaved: (Word) -> Unit,
) {
    val draft by vm.draft.collectAsState()
    val scope = rememberCoroutineScope()
    var duplicateOf by remember { mutableStateOf<Word?>(null) }
    val existing = remember(draft.word) { wordById(draft.word.trim().lowercase()) }
    val canSave = draft.word.isNotBlank() && draft.definition.isNotBlank()

    fun save() = scope.launch {
        when (val r = vm.saveDraft()) {
            is WordViewModel.SaveResult.Saved -> onSaved(r.word)
            is WordViewModel.SaveResult.AlreadyBuiltIn -> duplicateOf = wordById(r.id)
            WordViewModel.SaveResult.Invalid -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing?.isUserAdded == true) "Update word" else "Add a word") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = canSave) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (draft.source.isNotBlank()) {
                AssistChip(
                    onClick = {},
                    label = { Text("Found in ${draft.source}") },
                    leadingIcon = { Icon(Icons.Outlined.AutoStories, contentDescription = null) },
                )
            }
            Field("Word", draft.word, capitalize = true) { vm.updateDraft(draft.copy(word = it)) }
            if (existing != null && !existing.isUserAdded) {
                Text(
                    "${existing.word} is already in Word Nerd.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Field("Pronunciation", draft.pronunciation, supporting = "e.g. sib-uh-RIT-ik") {
                vm.updateDraft(draft.copy(pronunciation = it))
            }
            Field("Part of speech", draft.partOfSpeech, supporting = "noun, verb, adjective…") {
                vm.updateDraft(draft.copy(partOfSpeech = it))
            }
            Field("Definition", draft.definition, capitalize = true, minLines = 2) {
                vm.updateDraft(draft.copy(definition = it))
            }
            Field("Example sentence", draft.example, capitalize = true, minLines = 2) {
                vm.updateDraft(draft.copy(example = it))
            }
            Field("Origin", draft.origin, capitalize = true, minLines = 2) {
                vm.updateDraft(draft.copy(origin = it))
            }
            Text(
                "Saved words appear under My Words in Browse.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    duplicateOf?.let { word ->
        AlertDialog(
            onDismissRequest = { duplicateOf = null },
            title = { Text("Already in Word Nerd") },
            text = { Text("${word.word} is one of Word Nerd's own words, so there's no need to add it.") },
            confirmButton = {
                TextButton(onClick = { duplicateOf = null; onSaved(word) }) { Text("Open it") }
            },
            dismissButton = { TextButton(onClick = { duplicateOf = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    supporting: String? = null,
    capitalize: Boolean = false,
    minLines: Int = 1,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = if (supporting != null) { { Text(supporting) } } else null,
        singleLine = minLines == 1,
        minLines = minLines,
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
