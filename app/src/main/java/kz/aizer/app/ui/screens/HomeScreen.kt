package kz.aizer.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AudioSourceMode
import kz.aizer.app.overlay.DotGridPreview
import kz.aizer.app.ui.components.M3TonalBadge
import kz.aizer.app.ui.theme.AizerCorners
import kz.aizer.app.ui.theme.AizerStatusColors
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    settings: AizerSettings,
    installedCount: Int,
    storageMb: Int,
    overlayRunning: Boolean,
    readyPermissions: Int,
    totalPermissions: Int,
    liveBands: FloatArray,
    updateAvailableVersion: String? = null,
    historyCount: Int = 0,
    onToggleOverlay: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenLanguages: () -> Unit,
    onOpenVisual: () -> Unit,
    onOpenUpdate: () -> Unit = {},
    onToggleSource: (AudioSourceMode) -> Unit,
    contentPadding: PaddingValues
) {
    val cs = MaterialTheme.colorScheme
    val activePack = ModelCatalog.findById(settings.activePackId)
        ?: ModelCatalog.findById(ModelCatalog.DEFAULT_PACK_ID)

    val inf = rememberInfiniteTransition(label = "idleWave")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val previewBands = remember(phase, overlayRunning, liveBands) {
        if (overlayRunning && liveBands.any { it > 0.03f }) {
            liveBands
        } else {
            FloatArray(18) { i ->
                val base = 0.22f + 0.34f * ((sin(phase + i * 0.45f) + 1f) * 0.5f)
                val envelope = 0.55f + 0.45f * sin(i * Math.PI.toFloat() / 17f)
                (base * envelope).coerceIn(0.12f, 0.92f)
            }
        }
    }

    val dynamicDotColors = remember(cs.primary, cs.secondary, cs.tertiary) {
        intArrayOf(cs.primary.toArgb(), cs.secondary.toArgb(), cs.tertiary.toArgb())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))

        // Clean M3 header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "aizer",
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (overlayRunning) AizerStatusColors.ActiveMint else cs.primary)
                        )
                        Text(
                            text = if (overlayRunning) "Көпіршік белсенді" else "Оффлайн дайын",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            if (updateAvailableVersion != null) {
                M3TonalBadge(
                    text = "v$updateAvailableVersion ↑",
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                    modifier = Modifier.clickable(onClick = onOpenUpdate)
                )
            } else {
                M3TonalBadge(
                    text = "$storageMb MB",
                    containerColor = cs.surfaceContainerHigh,
                    contentColor = cs.onSurfaceVariant
                )
            }
        }

        Text(
            text = "Тікелей субтитр",
            style = MaterialTheme.typography.headlineLarge,
            color = cs.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )

        // Hero M3 Card: Dot-Grid live preview + SegmentedButton source switch
        Card(
            onClick = onOpenVisual,
            shape = RoundedCornerShape(AizerCorners.HeroCard),
            colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (settings.defaultAudioSource == AudioSourceMode.MIC)
                                Icons.Rounded.Mic else Icons.Rounded.SmartDisplay,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = activePack?.titleKk ?: "Қазақша",
                            style = MaterialTheme.typography.titleSmall,
                            color = cs.onSurface
                        )
                    }
                    M3TonalBadge(
                        text = if (overlayRunning) "Тірі ағын" else if (settings.visualizerEnabled) "Dot-grid" else "Ықшам",
                        containerColor = cs.surfaceContainerHighest,
                        contentColor = cs.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(16.dp))

                DotGridPreview(
                    levels = previewBands,
                    palette = settings.visualizerPalette,
                    columns = 20,
                    rows = 6,
                    onDark = false,
                    symmetric = true,
                    dynamicStops = dynamicDotColors,
                    idleColor = cs.onSurface.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(108.dp)
                )

                Spacer(Modifier.height(16.dp))

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    AudioSourceMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = AudioSourceMode.entries.size
                            ),
                            selected = settings.defaultAudioSource == mode,
                            onClick = { onToggleSource(mode) },
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = cs.secondaryContainer,
                                activeContentColor = cs.onSecondaryContainer,
                                inactiveContainerColor = cs.surfaceContainerLowest,
                                inactiveContentColor = cs.onSurfaceVariant
                            ),
                            label = {
                                Text(
                                    text = if (mode == AudioSourceMode.MIC) "Микрофон" else "Ішкі дыбыс",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                    }
                }
            }
        }

        // Two tonal summary cards (Permissions + Languages)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                onClick = onOpenPermissions,
                shape = RoundedCornerShape(AizerCorners.GroupedOuter),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (readyPermissions == totalPermissions) cs.primaryContainer
                                else cs.tertiaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (readyPermissions == totalPermissions) cs.onPrimaryContainer
                            else cs.onTertiaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Рұқсаттар", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$readyPermissions/$totalPermissions",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onSurface
                    )
                }
            }

            Card(
                onClick = onOpenLanguages,
                shape = RoundedCornerShape(AizerCorners.GroupedOuter),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(cs.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = cs.onSecondaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Тілдер", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$installedCount тіл",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onSurface
                    )
                }
            }
        }

        // Primary CTA tonal container card (Launch / Stop floating bubble)
        Card(
            onClick = onToggleOverlay,
            shape = RoundedCornerShape(AizerCorners.HeroCard),
            colors = CardDefaults.cardColors(
                containerColor = if (overlayRunning) cs.secondaryContainer else cs.primaryContainer,
                contentColor = if (overlayRunning) cs.onSecondaryContainer else cs.onPrimaryContainer
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (overlayRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                        Column {
                            Text(
                                text = if (overlayRunning) "Көпіршікті тоқтату" else "Көпіршікті қосу",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (settings.autoLanguageSwitch) "Авто-тіл қосулы · TikTok / IG" else "Қолмен тіл таңдау · TikTok / IG",
                                style = MaterialTheme.typography.bodySmall,
                                color = (if (overlayRunning) cs.onSecondaryContainer else cs.onPrimaryContainer).copy(alpha = 0.78f)
                            )
                        }
                    }
                    FilledIconButton(
                        onClick = onToggleOverlay,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        ),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                val progress = if (overlayRunning) 1f else (readyPermissions.toFloat() / totalPermissions.toFloat()).coerceIn(0.15f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = cs.primary,
                    trackColor = cs.surface.copy(alpha = 0.55f),
                    strokeCap = StrokeCap.Round
                )
            }
        }

        // Quick File Transcribe / History shortcut card
        Card(
            onClick = onOpenHistory,
            shape = RoundedCornerShape(AizerCorners.GroupedOuter),
            colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(cs.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = cs.onTertiaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Файлды субтитрлау және тарих", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                    Text(
                        text = if (historyCount > 0) "Сақталған: $historyCount жазба · .txt / .srt экспорт"
                        else "Telegram дауыстық / видео → .txt, .srt",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Ашу",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}
