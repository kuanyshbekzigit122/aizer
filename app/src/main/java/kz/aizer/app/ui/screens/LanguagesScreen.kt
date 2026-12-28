package kz.aizer.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.aizer.app.asr.DownloadState
import kz.aizer.app.asr.LanguagePack
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.asr.PackRegion
import kz.aizer.app.ui.components.CircleIconButton
import kz.aizer.app.ui.components.PastelLanguageCard
import kz.aizer.app.ui.components.PastelMotifWatermark
import kz.aizer.app.ui.components.PillBadge
import kz.aizer.app.ui.theme.AizerColors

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
    var selectedRegion by remember { mutableStateOf(PackRegion.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var detailPackId by remember(initialDetailPackId) {
        mutableStateOf(initialDetailPackId)
    }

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
        // Header mirroring reference "Courses" screen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (searchOpen) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(AizerColors.GlassFillStrong)
                        .border(1.dp, Color.White, CircleShape)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = AizerColors.InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = AizerColors.Ink),
                        cursorBrush = SolidColor(AizerColors.Ink),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                Text("Тіл іздеу (мыс: ru, tr, ko)", style = MaterialTheme.typography.bodyMedium)
                            }
                            inner()
                        }
                    )
                }
                Spacer(Modifier.size(8.dp))
                CircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Жабу",
                    onClick = { searchOpen = false; query = "" }
                )
            } else {
                Text(
                    text = "Тілдер",
                    style = MaterialTheme.typography.headlineMedium,
                    color = AizerColors.Ink
                )
                CircleIconButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Іздеу",
                    onClick = { searchOpen = true }
                )
            }
        }

        // Filter pills row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PackRegion.entries.forEach { region ->
                val selected = region == selectedRegion
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) AizerColors.Ink else Color(0xD6FFFFFF))
                        .border(1.dp, if (selected) AizerColors.Ink else Color.White, CircleShape)
                        .clickable { selectedRegion = region }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = region.labelKk,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (selected) Color.White else AizerColors.InkSoft
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 10.dp,
                bottom = contentPadding.calculateBottomPadding() + 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                PastelLanguageCard(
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

/** Detail sheet mirroring the middle-right "Design Basics" screen from the reference image! */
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AizerColors.cardGradient(pack.cardPalette))
    ) {
        // Top pastel header with watermark & back button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = contentPadding.calculateTopPadding() + 8.dp)
                .height(210.dp)
        ) {
            PastelMotifWatermark(
                palette = pack.cardPalette,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Артқа",
                        onClick = onBack
                    )
                    if (isInstalled && !pack.bundled) {
                        CircleIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "Өшіру",
                            iconTint = AizerColors.RoseError,
                            onClick = onDelete
                        )
                    }
                }
                Column(modifier = Modifier.padding(bottom = 22.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillBadge(text = "${pack.sizeMb} MB")
                        PillBadge(text = if (pack.bundled) "Кірістірілген" else if (isInstalled) "Орнатылған" else "TinyASR INT4")
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = pack.titleKk,
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 27.sp),
                        color = AizerColors.Ink
                    )
                }
            }
        }

        // Crisp white rounded sheet matching reference Design Basics screen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .background(Color.White)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .padding(bottom = contentPadding.calculateBottomPadding() + 72.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SpecRow(Icons.Rounded.Storage, "Файл көлемі", "${pack.sizeMb} MB (.tzf.gz)")
                SpecRow(Icons.Rounded.Translate, "Қамтылған тілдер", pack.languages.joinToString(", ").uppercase())
                SpecRow(Icons.Rounded.Memory, "Жад (RAM)", "~46 MB (бір модель)")

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Сипаттама",
                    style = MaterialTheme.typography.titleMedium,
                    color = AizerColors.Ink
                )
                Text(
                    text = pack.subtitleKk,
                    style = MaterialTheme.typography.bodyLarge,
                    color = AizerColors.InkSoft
                )
                if (pack.id == "en-ru-uk") {
                    Text(
                        text = "Ескерту: TinyASR репосында орыс тілі бөлек емес — en-ru-uk пакетінде бірге келеді. TikTok/Instagram-да орысша видео басталғанда tinylid оны өзі іске қосады.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AizerColors.InkMuted
                    )
                }

                when (downloadState) {
                    is DownloadState.Downloading -> {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { downloadState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(CircleShape),
                            color = AizerColors.Ink,
                            trackColor = Color(0xFFECEEF4)
                        )
                        Text(
                            text = "Жүктелуде: ${(downloadState.progress * 100).toInt()}% (${downloadState.downloadedBytes / 1_048_576} / ${downloadState.totalBytes / 1_048_576} MB)",
                            style = MaterialTheme.typography.labelMedium,
                            color = AizerColors.InkMuted
                        )
                    }
                    is DownloadState.Error -> {
                        Text(
                            text = "Қате: ${downloadState.message}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AizerColors.RoseError
                        )
                    }
                    DownloadState.Idle -> Unit
                }
            }

            // Floating dark pill CTA at bottom of detail sheet
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = contentPadding.calculateBottomPadding() + 14.dp)
            ) {
                val (label, action) = when {
                    downloadState is DownloadState.Downloading -> "Бас тарту" to onCancel
                    !isInstalled -> "Жүктеп алу · ${pack.sizeMb} MB" to onDownload
                    isActive -> "Белсенді модель ✓" to {}
                    else -> "Белсенді ету" to onSetActive
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(CircleShape)
                        .background(if (isActive && isInstalled) AizerColors.MintOk else AizerColors.Ink)
                        .clickable(onClick = action),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun SpecRow(icon: ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AizerColors.Ink,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = AizerColors.Ink
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = AizerColors.InkMuted
        )
    }
}
