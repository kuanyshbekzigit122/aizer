package kz.aizer.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kz.aizer.app.asr.DownloadState
import kz.aizer.app.asr.LanguagePack
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.asr.PackRegion
import kz.aizer.app.ui.components.M3GeometricWatermark
import kz.aizer.app.ui.components.M3GroupedSection
import kz.aizer.app.ui.components.M3LanguageCard
import kz.aizer.app.ui.components.M3TonalBadge
import kz.aizer.app.ui.components.groupedItemShape
import kz.aizer.app.ui.theme.AizerCorners

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagesScreen(
    installedIds: Set<String>,
    activePackId: String,
    downloads: Map<String, DownloadState>,
    initialDetailPackId: String?,
    onClearInitialDetail: () -> Unit,
    onDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDelete: (String) -> Unit,
    onSetActive: (String) -> Unit,
    contentPadding: PaddingValues
) {
    val cs = MaterialTheme.colorScheme
    var selectedRegion by remember { mutableStateOf(PackRegion.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var detailPackId by remember(initialDetailPackId) { mutableStateOf(initialDetailPackId) }

    val detailPack = detailPackId?.let { ModelCatalog.findById(it) }
    if (detailPack != null) {
        LanguageDetailView(
            pack = detailPack,
            isInstalled = detailPack.id in installedIds,
            isActive = detailPack.id == activePackId,
            downloadState = downloads[detailPack.id] ?: DownloadState.Idle,
            onBack = {
                detailPackId = null
                onClearInitialDetail()
            },
            onDownload = { onDownload(detailPack.id) },
            onCancel = { onCancelDownload(detailPack.id) },
            onDelete = { onDelete(detailPack.id) },
            onSetActive = { onSetActive(detailPack.id) },
            contentPadding = contentPadding
        )
        return
    }

    val filtered = remember(selectedRegion, query, installedIds) {
        ModelCatalog.packs.filter { pack ->
            val regionOk = when (selectedRegion) {
                PackRegion.ALL -> true
                PackRegion.INSTALLED -> pack.id in installedIds
                else -> pack.region == selectedRegion
            }
            val q = query.trim().lowercase()
            val queryOk = q.isEmpty() ||
                pack.titleKk.lowercase().contains(q) ||
                pack.id.lowercase().contains(q) ||
                pack.languages.any { it.contains(q) }
            regionOk && queryOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Тіл іздеу (ru, tr, ko…)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { searchOpen = false; query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Жабу")
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHigh,
                        unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text(
                    text = "Тілдер",
                    style = MaterialTheme.typography.headlineLarge,
                    color = cs.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                FilledTonalIconButton(onClick = { searchOpen = true }) {
                    Icon(Icons.Rounded.Search, contentDescription = "Іздеу")
                }
            }
        }

        // Standard Material 3 FilterChip row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PackRegion.entries.forEach { region ->
                val selected = region == selectedRegion
                FilterChip(
                    selected = selected,
                    onClick = { selectedRegion = region },
                    label = { Text(region.labelKk) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = cs.secondaryContainer,
                        selectedLabelColor = cs.onSecondaryContainer,
                        selectedLeadingIconColor = cs.onSecondaryContainer
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { pack ->
                val isInstalled = pack.id in installedIds
                val isActive = pack.id == activePackId
                val dl = downloads[pack.id]
                val badge = when {
                    isActive -> "Белсенді"
                    dl is DownloadState.Downloading -> "${(dl.progress * 100).toInt()}%"
                    pack.bundled -> "Кірістірілген"
                    pack.recommended && !isInstalled -> "Ұсынылатын"
                    else -> null
                }
                M3LanguageCard(
                    pack = pack,
                    isInstalled = isInstalled,
                    isActive = isActive,
                    statusBadge = badge,
                    onClick = { detailPackId = pack.id }
                )
            }
        }
    }
}

@Composable
private fun LanguageDetailView(
    pack: LanguagePack,
    isInstalled: Boolean,
    isActive: Boolean,
    downloadState: DownloadState,
    onBack: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSetActive: () -> Unit,
    contentPadding: PaddingValues
) {
    val cs = MaterialTheme.colorScheme
    val (headerBg, headerFg) = when (pack.cardPalette % 3) {
        0 -> cs.secondaryContainer to cs.onSecondaryContainer
        1 -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(headerBg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = contentPadding.calculateTopPadding() + 6.dp)
                .height(206.dp)
        ) {
            M3GeometricWatermark(
                palette = pack.cardPalette,
                tint = headerFg.copy(alpha = 0.10f),
                cutoutColor = headerBg,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Артқа")
                    }
                    if (isInstalled && !pack.bundled) {
                        FilledTonalIconButton(onClick = onDelete) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Өшіру",
                                tint = cs.error
                            )
                        }
                    }
                }
                Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        M3TonalBadge(
                            text = "${pack.sizeMb} MB",
                            containerColor = cs.surface.copy(alpha = 0.72f),
                            contentColor = cs.onSurface
                        )
                        M3TonalBadge(
                            text = if (pack.bundled) "Кірістірілген" else if (isInstalled) "Орнатылған" else "TinyASR INT4",
                            containerColor = cs.surface.copy(alpha = 0.72f),
                            contentColor = cs.onSurface
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = pack.titleKk,
                        style = MaterialTheme.typography.headlineMedium,
                        color = headerFg
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = cs.surface
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                        .padding(bottom = contentPadding.calculateBottomPadding() + 74.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    M3GroupedSection(title = "Сипаттамалар") {
                        SpecListItem(0, 3, Icons.Rounded.Storage, "Файл көлемі", "${pack.sizeMb} MB (.tzf.gz)")
                        SpecListItem(1, 3, Icons.Rounded.Translate, "Тіл кодтары", pack.languages.joinToString(", ").uppercase())
                        SpecListItem(2, 3, Icons.Rounded.Memory, "Жад (RAM)", "~46 MB (бір модель)")
                    }

                    Text(
                        text = pack.subtitleKk,
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (pack.id == "en-ru-uk") {
                        Surface(
                            shape = RoundedCornerShape(AizerCorners.ExpressiveLarge),
                            color = cs.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "TinyASR репосында орыс тілі бөлек емес — en-ru-uk пакетінде бірге келеді. TikTok/Instagram-да орысша видео басталғанда tinylid оны өзі іске қосады.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    when (downloadState) {
                        is DownloadState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { downloadState.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = "Жүктелуде: ${(downloadState.progress * 100).toInt()}% (${downloadState.downloadedBytes / 1_048_576} / ${downloadState.totalBytes / 1_048_576} MB)",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        is DownloadState.Error -> Text(
                            text = "Қате: ${downloadState.message}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.error,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        DownloadState.Idle -> Unit
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = contentPadding.calculateBottomPadding() + 14.dp)
                ) {
                    when {
                        downloadState is DownloadState.Downloading -> FilledTonalButton(
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) { Text("Бас тарту") }
                        !isInstalled -> Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) { Text("Жүктеп алу · ${pack.sizeMb} MB") }
                        isActive -> FilledTonalButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) { Text("Белсенді модель ✓") }
                        else -> Button(
                            onClick = onSetActive,
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) { Text("Белсенді ету") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecListItem(index: Int, count: Int, icon: ImageVector, label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingContent = { Icon(icon, contentDescription = null, tint = cs.primary) },
        trailingContent = { Text(value, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant) },
        colors = ListItemDefaults.colors(containerColor = cs.surfaceContainerLow),
        modifier = Modifier.clip(groupedItemShape(index, count))
    )
}
