package com.shadowflow.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.VoiceSnippet
import com.shadowflow.app.ui.theme.CoralError
import com.shadowflow.app.ui.theme.CyanGlow
import com.shadowflow.app.ui.theme.IndigoPulse
import com.shadowflow.app.ui.theme.ObsidianBg
import com.shadowflow.app.ui.theme.ObsidianCard
import com.shadowflow.app.ui.theme.SubtleBorder
import com.shadowflow.app.ui.theme.TextPrimary
import com.shadowflow.app.ui.theme.TextSecondary

@Composable
fun LibraryScreen(
    dictionaryEntries: List<DictionaryEntry>,
    snippets: List<VoiceSnippet>,
    onAddDictionary: (String, String) -> Unit,
    onDeleteDictionary: (DictionaryEntry) -> Unit,
    onAddSnippet: (String, String) -> Unit,
    onDeleteSnippet: (VoiceSnippet) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = ObsidianCard,
            contentColor = TextPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Dictionary (${dictionaryEntries.size})") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Voice Snippets (${snippets.size})") }
            )
        }

        if (selectedTab == 0) {
            DictionaryTab(
                entries = dictionaryEntries,
                onAdd = onAddDictionary,
                onDelete = onDeleteDictionary
            )
        } else {
            SnippetsTab(
                snippets = snippets,
                onAdd = onAddSnippet,
                onDelete = onDeleteSnippet
            )
        }
    }
}

@Composable
private fun DictionaryTab(
    entries: List<DictionaryEntry>,
    onAdd: (String, String) -> Unit,
    onDelete: (DictionaryEntry) -> Unit
) {
    var term by remember { mutableStateOf("") }
    var aliases by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianCard)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Add Custom Word or Name",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Helps Whisper & AI cleanup spell names, brand terms, or Hinglish slang accurately.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = term,
                    onValueChange = { term = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Preferred spelling (e.g., Shadow Flow)") }
                )
                OutlinedTextField(
                    value = aliases,
                    onValueChange = { aliases = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Common misheard forms (optional, comma-separated)") }
                )
                Button(
                    onClick = {
                        if (term.isNotBlank()) {
                            onAdd(term, aliases)
                            term = ""
                            aliases = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(" Add to Dictionary")
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "No personal dictionary terms yet. Add names, project titles, or Hinglish words you use often.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        } else {
            items(entries, key = { it.id }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianCard)
                        .border(1.dp, SubtleBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.term, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        if (entry.spokenAliases.isNotBlank()) {
                            Text(
                                text = "Aliases: ${entry.spokenAliases}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = { onDelete(entry) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CoralError)
                    }
                }
            }
        }
    }
}

@Composable
private fun SnippetsTab(
    snippets: List<VoiceSnippet>,
    onAdd: (String, String) -> Unit,
    onDelete: (VoiceSnippet) -> Unit
) {
    var trigger by remember { mutableStateOf("") }
    var expansion by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianCard)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Create Voice Snippet",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Say a short trigger phrase (e.g., \"my email\" or \"zoom link\") to expand into full text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Spoken trigger phrase") }
                )
                OutlinedTextField(
                    value = expansion,
                    onValueChange = { expansion = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    label = { Text("Expanded text") }
                )
                Button(
                    onClick = {
                        if (trigger.isNotBlank() && expansion.isNotBlank()) {
                            onAdd(trigger, expansion)
                            trigger = ""
                            expansion = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(" Add Voice Snippet")
                }
            }
        }

        if (snippets.isEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "No voice snippets yet. Create shortcuts for email addresses, Calendly links, or standard replies.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        } else {
            items(snippets, key = { it.id }) { snippet ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianCard)
                        .border(1.dp, SubtleBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "\"${snippet.triggerPhrase}\"",
                            fontWeight = FontWeight.SemiBold,
                            color = CyanGlow
                        )
                        Text(
                            text = snippet.expansionText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                    IconButton(onClick = { onDelete(snippet) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CoralError)
                    }
                }
            }
        }
    }
}
