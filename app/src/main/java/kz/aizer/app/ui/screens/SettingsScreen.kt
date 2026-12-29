package kz.aizer.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kz.aizer.app.BuildConfig
import kz.aizer.app.asr.AsrPerfStats
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AppThemeMode
import kz.aizer.app.data.AsrSpeedMode
import kz.aizer.app.ui.components.M3GroupedRow
import kz.aizer.app.ui.components.M3GroupedSection
import kz.aizer.app.ui.components.groupedItemShape
import kz.aizer.app.ui.theme.AizerStatusColors
import kz.aizer.app.update.UpdateCheckJobService
import kz.aizer.app.update.UpdateUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AizerSettings,
    hasMic: Boolean,
    hasOverlay: Boolean,
    hasAccessibility: Boolean,
    perfStats: AsrPerfStats = AsrPerfStats(),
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
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Баптаулар",
            style = MaterialTheme.typography.headlineLarge,
            color = cs.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // Material You Appearance section (Google Pixel Settings grouped card style)
        M3GroupedSection(title = "Сыртқы түрі") {
            M3GroupedRow(shape = groupedItemShape(0, 2)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBox(Icons.Rounded.ColorLens, active = settings.dynamicColor)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dynamic Color (Material You)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Android 12+ тұсқағаз түстерін қолдану",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.dynamicColor,
                        onCheckedChange = { on -> onUpdate { it.copy(dynamicColor = on) } }
                    )
                }
            }
            M3GroupedRow(shape = groupedItemShape(1, 2)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBox(Icons.Rounded.Palette, active = false)
                        Text("Тақырып", style = MaterialTheme.typography.titleSmall)
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = AppThemeMode.entries.size
                                ),
                                selected = settings.themeMode == mode,
                                onClick = { onUpdate { it.copy(themeMode = mode) } },
                                label = { Text(mode.labelKk, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }

        // Permissions grouped section
        M3GroupedSection(title = "Рұқсаттар") {
            PermissionGroupedRow(0, 4, Icons.Rounded.Mic, "Микрофон", "Сыртқы дауысты оффлайн тану үшін", hasMic, false, onRequestMic)
            PermissionGroupedRow(1, 4, Icons.Rounded.Layers, "Басқа қолданба үстінен көрсету", "Floating bubble және субтитр панелі үшін", hasOverlay, false, onRequestOverlay)
            PermissionGroupedRow(2, 4, Icons.Rounded.AccessibilityNew, "Accessibility (TikTok / Instagram)", "Экран мәтінін оқымайды — тек қолданба атын анықтайды", hasAccessibility, false, onOpenAccessibility)
            PermissionGroupedRow(3, 4, Icons.Rounded.BatterySaver, "Батарея шектеуін алу", "Android 12 қызметті жауып тастамауы үшін", false, true, onOpenBatterySettings)
        }

        // Behavior & Performance grouped section
        M3GroupedSection(title = "Өнімділік және тіл") {
            M3GroupedRow(shape = groupedItemShape(0, 3)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBox(Icons.Rounded.Speed, active = true)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Тану жылдамдығы", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when (settings.speedMode) {
                                    AsrSpeedMode.FAST -> "beam=1 · lowCpu · 240 мс (ең жылдам)"
                                    AsrSpeedMode.BALANCED -> "тірі beam=1, соңы beam=2 · 160 мс (ұсынылады)"
                                    AsrSpeedMode.ACCURATE -> "beam=4 · 30 с контекст (ауыр CPU)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AsrSpeedMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = idx,
                                    count = AsrSpeedMode.entries.size
                                ),
                                selected = settings.speedMode == mode,
                                onClick = { onUpdate { it.copy(speedMode = mode) } },
                                label = { Text(mode.labelKk, maxLines = 1) }
                            )
                        }
                    }
                    if (perfStats.loadMs > 0L || perfStats.avgPushMs > 0f) {
                        val avgStr = if (perfStats.avgPushMs > 0f) "%.0f".format(perfStats.avgPushMs) else "—"
                        Text(
                            text = "Жүктеу: ${perfStats.loadMs} мс · Өңдеу: $avgStr / ${perfStats.batchMs} мс · ${perfStats.threads} ядро",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary
                        )
                    }
                }
            }
            M3GroupedRow(shape = groupedItemShape(1, 3)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBox(Icons.Rounded.Translate, active = settings.autoLanguageSwitch)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Тілді автоматты ауыстыру", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "tinylid бөлек ағында істейді — қазақшаны баяулатпайды",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.autoLanguageSwitch,
                        onCheckedChange = { on -> onUpdate { it.copy(autoLanguageSwitch = on) } }
                    )
                }
            }
            M3GroupedRow(shape = groupedItemShape(2, 3)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Көшіру қимылы", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Қысқа басу — соңғы сөйлем, ұстап тұру — бүкіл көрініп тұрған мәтін. TikTok/IG сыртында ${settings.autoCollapseSeconds.toInt()} с үнсіздіктен соң көпіршікке жиналады.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        // In-app self-update card
        M3GroupedSection(title = "Жаңарту") {
            var urlText by remember(settings.updateSourceUrl) { mutableStateOf(settings.updateSourceUrl) }
            M3GroupedRow(shape = groupedItemShape(0, 2)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBox(Icons.Rounded.SystemUpdate, active = updateState is UpdateUiState.Available)
                        Text("aizer жаңартулары", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        singleLine = true,
                        label = { Text("GitHub owner/repo немесе update.json") },
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    )

                    when (updateState) {
                        UpdateUiState.Idle -> Unit
                        UpdateUiState.Checking -> Text("Тексерілуде…", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        UpdateUiState.UpToDate -> Text("Соңғы нұсқа орнатылған ✓", style = MaterialTheme.typography.labelMedium, color = AizerStatusColors.ActiveMint)
                        is UpdateUiState.Available -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Жаңа нұсқа бар: v${updateState.info.versionName}", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                            if (updateState.info.notes.isNotBlank()) {
                                Text(updateState.info.notes, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 4)
                            }
                        }
                        is UpdateUiState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { updateState.progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                strokeCap = StrokeCap.Round
                            )
                            val mbDone = "%.1f".format(updateState.downloadedBytes / 1_048_576f)
                            val mbTotal = if (updateState.totalBytes > 0L) "%.1f".format(updateState.totalBytes / 1_048_576f) else "?"
                            val speedLabel = when {
                                updateState.speedBytesPerSec >= 1_048_576L -> " · %.1f MB/с".format(updateState.speedBytesPerSec / 1_048_576f)
                                updateState.speedBytesPerSec >= 1024L -> " · ${updateState.speedBytesPerSec / 1024L} KB/с"
                                else -> ""
                            }
                            Text("Жүктелуде: ${(updateState.progress * 100).toInt()}% ($mbDone / $mbTotal MB)$speedLabel", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                        is UpdateUiState.NeedsInstallPermission -> Text("Бір рет «Осы көзден орнатуға рұқсат» беріп, қайта басыңыз.", style = MaterialTheme.typography.bodySmall, color = AizerStatusColors.WarningAmber)
                        is UpdateUiState.ReadyToInstall -> Text("APK дайын — орнату терезесін растаңыз.", style = MaterialTheme.typography.labelMedium, color = AizerStatusColors.ActiveMint)
                        is UpdateUiState.Error -> Text(updateState.message, style = MaterialTheme.typography.bodySmall, color = cs.error)
                    }

                    val (btnLabel, btnEnabled, btnAction) = when (updateState) {
                        UpdateUiState.Checking -> Triple("Тексерілуде…", false) {}
                        is UpdateUiState.Downloading -> Triple("Жүктелуде…", false) {}
                        is UpdateUiState.Available -> Triple("Бір батырмамен жаңарту · v${updateState.info.versionName}", true, onDownloadUpdate)
                        is UpdateUiState.NeedsInstallPermission -> Triple("Орнату рұқсатын ашу", true, onOpenInstallPermission)
                        is UpdateUiState.ReadyToInstall -> Triple("Орнатуды ашу", true, onLaunchDownloadedApk)
                        else -> Triple("Жаңартуды тексеру", true) { onCheckUpdate(urlText) }
                    }
                    Button(
                        onClick = btnAction,
                        enabled = btnEnabled,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text(btnLabel)
                    }
                }
            }
            M3GroupedRow(shape = groupedItemShape(1, 2)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconBox(Icons.Rounded.NotificationsActive, active = settings.dailyUpdateNotifications)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Жаңа нұсқа хабарламасы", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Күніне 1 рет GitHub Releases-ті фонда тексеру",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.dailyUpdateNotifications,
                        onCheckedChange = { on ->
                            onUpdate { it.copy(dailyUpdateNotifications = on) }
                            if (on) UpdateCheckJobService.schedule(ctx) else UpdateCheckJobService.cancel(ctx)
                        }
                    )
                }
            }
        }

        // About grouped card
        M3GroupedSection(title = "Қолданба туралы") {
            M3GroupedRow(shape = groupedItemShape(0, 1)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("aizer · v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Қозғалтқыш: TelegramMessenger/TinyASR (dkaraush/tinyasr) + tinylid + Silero VAD.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Text(
                        "Лицензия: GPL-3.0-or-later. Барлық дыбыс тек құрылғының өзінде өңделеді.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PermissionGroupedRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    hideStatusIcon: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    M3GroupedRow(shape = groupedItemShape(index, count), onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconBox(icon = icon, active = granted)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            if (!hideStatusIcon && granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Дайын",
                    tint = AizerStatusColors.ActiveMint,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Ашу",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun IconBox(icon: ImageVector, active: Boolean) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) cs.primaryContainer else cs.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
