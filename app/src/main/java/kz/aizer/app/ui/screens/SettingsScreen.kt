package kz.aizer.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import kz.aizer.app.BuildConfig
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.ui.components.FrostedCard
import kz.aizer.app.ui.theme.AizerColors
import kz.aizer.app.update.UpdateUiState

@Composable
fun SettingsScreen(
    settings: AizerSettings,
    hasMic: Boolean,
    hasOverlay: Boolean,
    hasAccessibility: Boolean,
    updateState: UpdateUiState,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onCheckUpdate: (String) -> Unit,
    onDownloadUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onLaunchDownloadedApk: () -> Unit,
    onUpdate: ((AizerSettings) -> AizerSettings) -> Unit,
    contentPadding: PaddingValues
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Баптаулар",
            style = MaterialTheme.typography.headlineMedium,
            color = AizerColors.Ink
        )

        // Permissions card
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Рұқсаттар", style = MaterialTheme.typography.titleMedium)

                PermissionRow(
                    icon = Icons.Rounded.Mic,
                    title = "Микрофон",
                    subtitle = "Сыртқы дауысты оффлайн тану үшін",
                    granted = hasMic,
                    onClick = onRequestMic
                )
                PermissionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Басқа қолданба үстінен көрсету",
                    subtitle = "Floating bubble және субтитр панелі үшін",
                    granted = hasOverlay,
                    onClick = onRequestOverlay
                )
                PermissionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accessibility (TikTok / Instagram)",
                    subtitle = "Экран мәтінін оқымайды — тек ашылған қолданбаны анықтайды",
                    granted = hasAccessibility,
                    onClick = onOpenAccessibility
                )
                PermissionRow(
                    icon = Icons.Rounded.BatterySaver,
                    title = "Батарея шектеуін алу",
                    subtitle = "Android 12 жүйесі қызметті жауып тастамауы үшін (ұсынылады)",
                    granted = false,
                    hideStatusIcon = true,
                    onClick = onOpenBatterySettings
                )
            }
        }

        // Language switching behavior
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Тілді автоматты ауыстыру", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "tinylid (~4 MB) арқылы орысша видеода en-ru-uk моделін өзі іске қосады",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = settings.autoLanguageSwitch,
                        onCheckedChange = { on -> onUpdate { it.copy(autoLanguageSwitch = on) } },
                        colors = aizerSwitchColors()
                    )
                }
            }
        }

        // Copy & behavior hint
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Көшіру қимылы", style = MaterialTheme.typography.titleMedium)
                Text(
                    "«Көшіру» батырмасын қысқа басу — соңғы сөйлем, ұстап тұру — бүкіл көрініп тұрған мәтін.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "TikTok/Instagram-нан шыққанда dot-grid жасырылып, ықшам субтитр қалады. ${settings.autoCollapseSeconds.toInt()} секунд сөз болмаса көпіршікке жиналады.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // One-button self-update card
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            var urlText by remember(settings.updateSourceUrl) { mutableStateOf(settings.updateSourceUrl) }
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = AizerColors.Ink,
                        modifier = Modifier.size(19.dp)
                    )
                    Text("Жаңарту", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.labelSmall,
                        color = AizerColors.InkMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xB8FFFFFF))
                        .border(1.dp, Color.White, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    BasicTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = AizerColors.Ink),
                        cursorBrush = SolidColor(AizerColors.Ink),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (urlText.isEmpty()) {
                                Text(
                                    "GitHub owner/repo немесе update.json сілтемесі",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AizerColors.InkHint
                                )
                            }
                            inner()
                        }
                    )
                }

                when (updateState) {
                    UpdateUiState.Idle -> Unit
                    UpdateUiState.Checking -> Text(
                        "Тексерілуде…",
                        style = MaterialTheme.typography.labelMedium,
                        color = AizerColors.InkMuted
                    )
                    UpdateUiState.UpToDate -> Text(
                        "Соңғы нұсқа орнатылған ✓",
                        style = MaterialTheme.typography.labelMedium,
                        color = AizerColors.MintOk
                    )
                    is UpdateUiState.Available -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Жаңа нұсқа бар: v${updateState.info.versionName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = AizerColors.Ink
                        )
                        if (updateState.info.notes.isNotBlank()) {
                            Text(
                                updateState.info.notes,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4
                            )
                        }
                    }
                    is UpdateUiState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { updateState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = AizerColors.Ink,
                            trackColor = Color(0x301E1F24)
                        )
                        val mbDone = updateState.downloadedBytes / 1_048_576
                        val mbTotal = (updateState.totalBytes / 1_048_576).coerceAtLeast(1)
                        Text(
                            "Жүктелуде: ${(updateState.progress * 100).toInt()}% ($mbDone / $mbTotal MB)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AizerColors.InkMuted
                        )
                    }
                    is UpdateUiState.NeedsInstallPermission -> Text(
                        "Бір рет «Осы көзден орнатуға рұқсат» беріп, қайта басыңыз.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AizerColors.AmberWait
                    )
                    is UpdateUiState.ReadyToInstall -> Text(
                        "APK дайын — орнату терезесін растаңыз.",
                        style = MaterialTheme.typography.labelMedium,
                        color = AizerColors.MintOk
                    )
                    is UpdateUiState.Error -> Text(
                        updateState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AizerColors.RoseError
                    )
                }

                val (btnLabel, btnAction) = when (updateState) {
                    UpdateUiState.Checking -> "Тексерілуде…" to {}
                    is UpdateUiState.Downloading -> "Жүктелуде…" to {}
                    is UpdateUiState.Available -> "Бір батырмамен жаңарту · v${updateState.info.versionName}" to onDownloadUpdate
                    is UpdateUiState.NeedsInstallPermission -> "Орнату рұқсатын ашу" to onOpenInstallPermission
                    is UpdateUiState.ReadyToInstall -> "Орнатуды ашу" to onLaunchDownloadedApk
                    else -> "Жаңартуды тексеру" to { onCheckUpdate(urlText) }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(AizerColors.Ink)
                        .clickable(onClick = btnAction),
                    contentAlignment = Alignment.Center
                ) {
                    Text(btnLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        // Open-source & license card
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("aizer · v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Қозғалтқыш: TelegramMessenger/TinyASR (dkaraush/tinyasr) + tinylid + Silero VAD.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Лицензия: GPL-3.0-or-later. Барлық дыбыс тек құрылғының өзінде өңделеді.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    hideStatusIcon: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x94FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (granted) AizerColors.MintOk.copy(alpha = 0.16f) else Color(0xFFECEEF4)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) AizerColors.MintOk else AizerColors.Ink,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = AizerColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = AizerColors.InkMuted)
        }
        if (!hideStatusIcon && granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Дайын",
                tint = AizerColors.MintOk,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Ашу",
                tint = AizerColors.InkMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
