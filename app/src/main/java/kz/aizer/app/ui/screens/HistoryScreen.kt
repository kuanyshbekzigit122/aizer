package kz.aizer.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kz.aizer.app.asr.FileJobState
import kz.aizer.app.data.TranscriptItem
import kz.aizer.app.data.TranscriptSource
import kz.aizer.app.ui.components.M3GroupedRow
import kz.aizer.app.ui.components.M3TonalBadge
import kz.aizer.app.ui.components.groupedItemShape
import kz.aizer.app.ui.theme.AizerCorners
import kz.aizer.app.ui.theme.AizerStatusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    items: List<TranscriptItem>,
    fileJobState: FileJobState,
    onPickFile: (Uri) -> Unit,
    onDismissFileState: () -> Unit,
    onShareText: suspend (TranscriptItem) -> Unit,
    onShareFile: suspend (TranscriptItem, Boolean) -> Unit,
    onDeleteItem: (String) -> Unit,
    onClearAll: () -> Unit,
    contentPadding: PaddingValues
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var selectedSource by remember { mutableStateOf<TranscriptSource?>(null) }
    var selectedItem by remember { mutableStateOf<TranscriptItem?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickFile(uri)
    }

    val filtered = remember(items, query, selectedSource) {
        val q = query.trim().lowercase(Locale.ROOT)
        items.filter { item ->
            val matchSource = selectedSource == null || item.source == selectedSource
            val matchQuery = q.isEmpty() ||
                item.title.lowercase(Locale.ROOT).contains(q) ||
                item.text.lowercase(Locale.ROOT).contains(q)
            matchSource && matchQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Тарих",
                    style = MaterialTheme.typography.headlineLarge,
                    color = cs.onSurface
                )
                if (items.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text("Тазалау")
                    }
                }
            }
        }

        // File transcribe CTA card
        item(key = "file_cta") {
            Card(
                shape = RoundedCornerShape(AizerCorners.HeroCard),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(cs.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Файл немесе Telegram дауыстық", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "«Бөлісу → aizer» арқылы .txt және .srt субтитр жасау",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { picker.launch(arrayOf("audio/*", "video/*")) },
                        enabled = fileJobState !is FileJobState.Running,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Аудио / видео таңдау")
                    }
                }
            }
        }

        // Active file job state banner
        if (fileJobState !is FileJobState.Idle) {
            item(key = "job_state") {
                FileJobBanner(
                    state = fileJobState,
                    onOpenDone = { item ->
                        selectedItem = item
                        onDismissFileState()
                    },
                    onDismiss = onDismissFileState
                )
            }
        }

        // Search input
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Сөз бойынша іздеу…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Тазалау")
                        }
                    }
                } else null,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Source filter chips
        item(key = "filters") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSource == null,
                    onClick = { selectedSource = null },
                    label = { Text("Барлығы (${items.size})") }
                )
                TranscriptSource.entries.forEach { src ->
                    val count = items.count { it.source == src }
                    FilterChip(
                        selected = selectedSource == src,
                        onClick = { selectedSource = if (selectedSource == src) null else src },
                        label = { Text("${src.labelKk} ($count)") }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty") {
                Card(
                    shape = RoundedCornerShape(AizerCorners.GroupedOuter),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (items.isEmpty()) "Әзірге жазба жоқ" else "Іздеу бойынша табылмады",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Text(
                            text = if (items.isEmpty())
                                "Көпіршік жабылғанда немесе файл өңделгенде субтитр осында сақталады."
                            else
                                "Басқа сөз енгізіп немесе сүзгіні ауыстырып көріңіз.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            itemsIndexed(filtered, key = { _, item -> item.id }) { idx, item ->
                val shape = groupedItemShape(idx, filtered.size)
                M3GroupedRow(
                    shape = shape,
                    onClick = { selectedItem = item }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                M3TonalBadge(
                                    text = item.source.labelKk,
                                    containerColor = when (item.source) {
                                        TranscriptSource.FILE -> cs.tertiaryContainer
                                        TranscriptSource.VIDEO -> cs.secondaryContainer
                                        TranscriptSource.MIC -> cs.primaryContainer
                                    },
                                    contentColor = when (item.source) {
                                        TranscriptSource.FILE -> cs.onTertiaryContainer
                                        TranscriptSource.VIDEO -> cs.onSecondaryContainer
                                        TranscriptSource.MIC -> cs.onPrimaryContainer
                                    }
                                )
                                M3TonalBadge(text = item.langCode)
                                if (!item.srtContent.isNullOrBlank()) {
                                    M3TonalBadge(
                                        text = "SRT",
                                        containerColor = cs.surfaceContainerHighest,
                                        contentColor = cs.primary
                                    )
                                }
                            }
                            Text(
                                text = formatTimestamp(item.createdAtMs, item.durationSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    val currentItem = selectedItem
    if (currentItem != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedItem = null },
            sheetState = sheetState,
            containerColor = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = currentItem.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        Text(
                            text = "${currentItem.source.labelKk} · ${currentItem.langCode} · ${formatTimestamp(currentItem.createdAtMs, currentItem.durationSec)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        onDeleteItem(currentItem.id)
                        selectedItem = null
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Жою",
                            tint = cs.error
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(AizerCorners.ExpressiveLarge),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHighest),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = currentItem.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurface,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(currentItem.text))
                            Toast.makeText(ctx, "Көшірілді", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Көшіру")
                    }
                    Button(
                        onClick = { scope.launch { onShareText(currentItem) } },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Бөлісу")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { scope.launch { onShareFile(currentItem, false) } },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(".txt экспорт")
                    }
                    if (!currentItem.srtContent.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { scope.launch { onShareFile(currentItem, true) } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(".srt экспорт")
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Тарихты тазалау") },
            text = { Text("Сақталған барлық транскрипттер құрылғыдан өшіріледі.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearAll()
                    confirmClear = false
                }) {
                    Text("Өшіру", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Болдырмау")
                }
            }
        )
    }
}

@Composable
private fun FileJobBanner(
    state: FileJobState,
    onOpenDone: (TranscriptItem) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(AizerCorners.GroupedOuter),
        colors = CardDefaults.cardColors(
            containerColor = when (state) {
                is FileJobState.Error -> cs.errorContainer
                is FileJobState.Done -> cs.primaryContainer
                else -> cs.secondaryContainer
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (state) {
                is FileJobState.Running -> {
                    Text(state.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        strokeCap = StrokeCap.Round
                    )
                    Text(state.statusKk, style = MaterialTheme.typography.labelSmall)
                }
                is FileJobState.Done -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Дайын: ${state.item.title}", style = MaterialTheme.typography.titleSmall, color = cs.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(".txt және .srt сақталды", style = MaterialTheme.typography.labelSmall, color = AizerStatusColors.ActiveMint)
                        }
                        TextButton(onClick = { onOpenDone(state.item) }) {
                            Text("Ашу")
                        }
                    }
                }
                is FileJobState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = cs.onErrorContainer, modifier = Modifier.size(18.dp))
                        Text(state.message, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("Жабу") }
                    }
                }
                FileJobState.Idle -> Unit
            }
        }
    }
}

private fun formatTimestamp(epochMs: Long, durationSec: Int): String {
    val sdf = SimpleDateFormat("dd.MM · HH:mm", Locale.US)
    val base = if (epochMs > 0L) sdf.format(Date(epochMs)) else ""
    if (durationSec <= 0) return base
    val m = durationSec / 60
    val s = durationSec % 60
    val dur = if (m > 0) "${m}м ${s}с" else "${s}с"
    return if (base.isEmpty()) dur else "$base · $dur"
}
