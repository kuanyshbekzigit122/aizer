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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AudioSourceMode
import kz.aizer.app.overlay.DotGridPreview
import kz.aizer.app.ui.components.FrostedCard
import kz.aizer.app.ui.components.PillBadge
import kz.aizer.app.ui.theme.AizerColors
import kotlin.math.sin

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
    onToggleOverlay: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenVisual: () -> Unit,
    onOpenUpdate: () -> Unit = {},
    onToggleSource: (AudioSourceMode) -> Unit,
    contentPadding: PaddingValues
) {
    val activePack = ModelCatalog.findById(settings.activePackId)
        ?: ModelCatalog.findById(ModelCatalog.DEFAULT_PACK_ID)

    // Gentle ambient wave on Home when bubble is idle so the card feels alive like the reference dot chart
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        // Top bar matching reference screenshot: brand wordmark + status left, pill metric right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(AizerColors.Ink),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column {
                    Text(
                        text = "aizer",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        color = AizerColors.Ink
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (overlayRunning) AizerColors.MintOk else AizerColors.SkyActive)
                        )
                        Text(
                            text = if (overlayRunning) "Көпіршік белсенді" else "Оффлайн дайын",
                            style = MaterialTheme.typography.labelSmall,
                            color = AizerColors.InkMuted
                        )
                    }
                }
            }
            if (updateAvailableVersion != null) {
                Box(modifier = Modifier.clickable(onClick = onOpenUpdate)) {
                    PillBadge(
                        text = "v$updateAvailableVersion ↑",
                        backgroundColor = AizerColors.Ink,
                        contentColor = Color.White
                    )
                }
            } else {
                PillBadge(
                    text = "$storageMb MB",
                    backgroundColor = AizerColors.GlassFillStrong
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        // Hero title
        Text(
            text = "Тікелей субтитр",
            style = MaterialTheme.typography.displaySmall,
            color = AizerColors.Ink
        )

        // Hero Frosted Card with Dot-Grid Visualizer (echoes reference "Learning time" dot matrix card!)
        FrostedCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenVisual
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
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = if (settings.defaultAudioSource == AudioSourceMode.MIC)
                                Icons.Rounded.Mic else Icons.Rounded.SmartDisplay,
                            contentDescription = null,
                            tint = AizerColors.InkSoft,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = activePack?.titleKk ?: "Қазақша",
                            style = MaterialTheme.typography.labelLarge,
                            color = AizerColors.InkSoft
                        )
                    }
                    Text(
                        text = if (overlayRunning) "Тірі ағын" else if (settings.visualizerEnabled) "Dot-grid" else "Ықшам",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AizerColors.Ink
                    )
                }

                Spacer(Modifier.height(18.dp))

                DotGridPreview(
                    levels = previewBands,
                    palette = settings.visualizerPalette,
                    columns = 18,
                    rows = 6,
                    onDark = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                )

                Spacer(Modifier.height(14.dp))

                // Compact source switcher row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x99FFFFFF))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SourceChip(
                            label = "Микрофон",
                            selected = settings.defaultAudioSource == AudioSourceMode.MIC,
                            onClick = { onToggleSource(AudioSourceMode.MIC) }
                        )
                        SourceChip(
                            label = "Ішкі дыбыс",
                            selected = settings.defaultAudioSource == AudioSourceMode.INTERNAL,
                            onClick = { onToggleSource(AudioSourceMode.INTERNAL) }
                        )
                    }
                    Text(
                        text = if (settings.autoLanguageSwitch) "Авто-тіл ✓" else "Қолмен",
                        style = MaterialTheme.typography.labelSmall,
                        color = AizerColors.InkMuted
                    )
                }
            }
        }

        // Two square-ish mini-cards (echoing Streak & Lessons done)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FrostedCard(
                modifier = Modifier.weight(1f),
                onClick = onOpenPermissions
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (readyPermissions == totalPermissions) AizerColors.MintOk else AizerColors.AmberWait,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Рұқсаттар",
                            style = MaterialTheme.typography.labelLarge,
                            color = AizerColors.InkSoft
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$readyPermissions/$totalPermissions",
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                            color = AizerColors.Ink
                        )
                        Text(
                            text = if (readyPermissions == totalPermissions) "дайын" else "баптау",
                            style = MaterialTheme.typography.labelSmall,
                            color = AizerColors.InkMuted,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }

            FrostedCard(
                modifier = Modifier.weight(1f),
                onClick = onOpenLanguages
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = AizerColors.SkyActive,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Тілдер",
                            style = MaterialTheme.typography.labelLarge,
                            color = AizerColors.InkSoft
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$installedCount",
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                            color = AizerColors.Ink
                        )
                        Text(
                            text = "жүктелген",
                            style = MaterialTheme.typography.labelSmall,
                            color = AizerColors.InkMuted,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }
        }

        // Primary action card (echoing "Continue learning" card with dark circular button)
        FrostedCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onToggleOverlay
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xBBFFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (overlayRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = AizerColors.Ink,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Text(
                            text = if (overlayRunning) "Көпіршікті тоқтату" else "Көпіршікті қосу",
                            style = MaterialTheme.typography.titleMedium,
                            color = AizerColors.Ink
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(AizerColors.Ink),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color(0x88FFFFFF))
                ) {
                    val progress = (readyPermissions.toFloat() / totalPermissions.toFloat()).coerceIn(0.15f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (overlayRunning) 1f else progress)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(if (overlayRunning) AizerColors.MintOk else AizerColors.Ink)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "TikTok · Instagram · барлық қолданба",
                        style = MaterialTheme.typography.labelSmall,
                        color = AizerColors.InkMuted
                    )
                    Text(
                        text = if (overlayRunning) "Істеп тұр" else "Дайын",
                        style = MaterialTheme.typography.labelSmall,
                        color = AizerColors.InkSoft
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SourceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) AizerColors.Ink else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else AizerColors.InkSoft
        )
    }
}
