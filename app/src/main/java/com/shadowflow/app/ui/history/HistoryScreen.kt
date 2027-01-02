package com.shadowflow.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.res.painterResource
import com.shadowflow.app.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictationStatus
import com.shadowflow.app.ui.theme.AmberWarn
import com.shadowflow.app.ui.theme.CoralError
import com.shadowflow.app.ui.theme.CyanGlow
import com.shadowflow.app.ui.theme.EmeraldReady
import com.shadowflow.app.ui.theme.ObsidianBg
import com.shadowflow.app.ui.theme.ObsidianCard
import com.shadowflow.app.ui.theme.SubtleBorder
import com.shadowflow.app.ui.theme.TextPrimary
import com.shadowflow.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    items: List<DictationHistoryItem>,
    onCopy: (String) -> Unit,
    onDelete: (DictationHistoryItem) -> Unit,
    onRetry: (DictationHistoryItem) -> Unit,
    onClearAll: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf<Long?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice != null) {
            delay(2000L)
            copiedNotice = null
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = ObsidianCard,
            title = { Text("Clear all history?", color = TextPrimary) },
            text = {
                Text(
                    "This removes all saved transcripts and pending audio recordings permanently.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    }
                ) {
                    Text("Clear All", color = CoralError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = TextPrimary)
                }
            }
        )
    }

    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else {
            val q = query.trim().lowercase()
            items.filter {
                it.finalText.lowercase().contains(q) ||
                    it.rawTranscript.lowercase().contains(q) ||
                    it.targetAppLabel.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Dictation History",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            if (items.isNotEmpty()) {
                TextButton(onClick = { showClearConfirm = true }) {
                    Text("Clear All", color = CoralError)
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Search transcripts or apps...") }
        )

        if (filtered.isEmpty()) {
            Text(
                text = if (items.isEmpty()) {
                    "No dictations yet. Tap or hold the floating bubble in any app to get started."
                } else {
                    "No transcripts match \"$query\"."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    HistoryCard(
                        item = item,
                        justCopied = copiedNotice == item.id,
                        onCopy = {
                            onCopy(item.finalText.ifBlank { item.rawTranscript })
                            copiedNotice = item.id
                        },
                        onDelete = { onDelete(item) },
                        onRetry = { onRetry(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    item: DictationHistoryItem,
    justCopied: Boolean,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    val timeLabel = formatter.format(Date(item.createdAt))
    val isPending = item.status == DictationStatus.FAILED_PENDING.name

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianCard)
            .border(
                1.dp,
                if (isPending) CoralError.copy(alpha = 0.55f) else SubtleBorder,
                RoundedCornerShape(14.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${item.targetAppLabel} • ${item.mode} • ${item.detectedLanguage}",
                style = MaterialTheme.typography.labelMedium,
                color = CyanGlow
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }

        if (isPending) {
            Text(
                text = item.errorMessage ?: "Saved audio waiting for retry",
                style = MaterialTheme.typography.bodyMedium,
                color = AmberWarn
            )
        } else {
            Text(
                text = item.finalText,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            if (item.rawTranscript.isNotBlank() && item.rawTranscript.trim() != item.finalText.trim()) {
                Text(
                    text = "Raw: ${item.rawTranscript}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusLabel = when (item.status) {
                DictationStatus.COPIED_ONLY.name -> "Copied only • ${item.wordCount} words"
                DictationStatus.FAILED_PENDING.name -> "Audio saved (${item.durationMs / 1000}s)"
                else -> "Inserted • ${item.wordCount} words"
            }
            Text(
                text = if (justCopied) "Copied to clipboard!" else statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (justCopied) EmeraldReady else TextSecondary
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isPending && item.audioFilePath != null) {
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Retry", tint = CyanGlow)
                    }
                } else {
                    IconButton(onClick = onCopy) {
                        Icon(painterResource(R.drawable.ic_copy), contentDescription = "Copy", tint = CyanGlow, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(2.dp))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CoralError, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
