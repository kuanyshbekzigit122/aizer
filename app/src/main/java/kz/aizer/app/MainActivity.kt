package kz.aizer.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.debug.CrashReporter
import kz.aizer.app.overlay.OverlayService
import kz.aizer.app.ui.components.M3NavigationBar
import kz.aizer.app.ui.components.NavTabItem
import kz.aizer.app.ui.screens.HistoryScreen
import kz.aizer.app.ui.screens.HomeScreen
import kz.aizer.app.ui.screens.LanguagesScreen
import kz.aizer.app.ui.screens.SettingsScreen
import kz.aizer.app.ui.screens.VisualStudioScreen
import kz.aizer.app.ui.theme.AizerMotion
import kz.aizer.app.ui.theme.AizerTheme
import kz.aizer.app.ui.theme.isAizerDarkTheme
import kz.aizer.app.update.UpdateUiState
import kz.aizer.app.watcher.AppWatcherAccessibilityService

class MainActivity : ComponentActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private var openLangPackId by mutableStateOf<String?>(null)
    private var pendingShareUri by mutableStateOf<Uri?>(null)
    private var openUpdatesFlag by mutableStateOf(false)

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRefreshTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        runCatching { handleIncomingIntent(intent) }

        setContent {
            val settings by AizerApp.instance.preferencesStore.settingsFlow.collectAsState(initial = AizerSettings())
            val darkTheme = isAizerDarkTheme(settings.themeMode)
            var lastCrash by remember { mutableStateOf(CrashReporter.readLastCrash(this)) }

            DisposableEffect(darkTheme) {
                runCatching {
                    enableEdgeToEdge(
                        statusBarStyle = if (darkTheme) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = if (darkTheme) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        }
                    )
                }
                onDispose {}
            }

            AizerTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                val crashText = lastCrash
                if (crashText != null) {
                    CrashRecoveryScreen(
                        crashText = crashText,
                        onShare = { CrashReporter.shareCrash(this, crashText) },
                        onDismiss = {
                            CrashReporter.clear(this)
                            lastCrash = null
                        }
                    )
                } else {
                    AizerRoot(settings)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        permissionRefreshTick++
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val packId = intent.getStringExtra(EXTRA_OPEN_LANGUAGE_PACK)
        if (!packId.isNullOrBlank()) {
            openLangPackId = packId
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) {
            openUpdatesFlag = true
        }
        if (intent.action == Intent.ACTION_SEND) {
            val sharedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (sharedUri != null) {
                pendingShareUri = sharedUri
            }
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun requestMicAndNotif() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        micLauncher.launch(perms.toTypedArray())
    }

    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryOptimization() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun toggleOverlayService() {
        if (OverlayService.isRunning.value) {
            startService(Intent(this, OverlayService::class.java).apply { action = OverlayService.ACTION_STOP })
            return
        }
        if (!hasMicPermission()) {
            requestMicAndNotif()
            return
        }
        if (!hasOverlayPermission()) {
            requestOverlayPermission()
            return
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, OverlayService::class.java).apply { action = OverlayService.ACTION_SHOW_BUBBLE }
        )
    }

    @Composable
    private fun AizerRoot(settings: AizerSettings) {
        val app = AizerApp.instance
        val installedIds by app.modelManager.installedIds.collectAsState()
        val downloads by app.modelManager.downloads.collectAsState()
        val overlayRunning by OverlayService.isRunning.collectAsState()
        val liveBands by OverlayService.liveBands.collectAsState()
        val perfStats by OverlayService.perfStats.collectAsState()
        val updateState by app.appUpdater.state.collectAsState()
        val historyItems by app.historyStore.items.collectAsState()
        val fileJobState by app.fileTranscriber.state.collectAsState()
        val scope = rememberCoroutineScope()

        LaunchedEffect(settings.updateSourceUrl) {
            if (settings.updateSourceUrl.isNotBlank() && updateState is UpdateUiState.Idle) {
                app.appUpdater.checkForUpdate(settings.updateSourceUrl, silent = true)
            }
        }

        var selectedTab by remember {
            mutableIntStateOf(
                when {
                    pendingShareUri != null -> 1
                    openLangPackId != null -> 2
                    openUpdatesFlag -> 4
                    else -> 0
                }
            )
        }

        LaunchedEffect(openLangPackId) {
            if (openLangPackId != null) selectedTab = 2
        }

        LaunchedEffect(openUpdatesFlag) {
            if (openUpdatesFlag) {
                selectedTab = 4
                openUpdatesFlag = false
            }
        }

        LaunchedEffect(pendingShareUri) {
            val uri = pendingShareUri ?: return@LaunchedEffect
            pendingShareUri = null
            selectedTab = 1
            val currentSettings = app.preferencesStore.settingsFlow.first()
            app.fileTranscriber.transcribeUri(
                uri = uri,
                preferredPackId = currentSettings.pinnedPackId ?: currentSettings.activePackId,
                autoDetectLang = currentSettings.autoLanguageSwitch && currentSettings.pinnedPackId == null
            )
        }

        @Suppress("UNUSED_EXPRESSION")
        permissionRefreshTick
        val hasMic = hasMicPermission()
        val hasOverlay = hasOverlayPermission()
        val hasAccessibility = AppWatcherAccessibilityService.isEnabledInSettings(this)
        val readyPerms = listOf(hasMic, hasOverlay, hasAccessibility).count { it }

        val tabs = remember {
            listOf(
                NavTabItem("home", "Басты", Icons.Outlined.GridView, Icons.Rounded.GridView),
                NavTabItem("history", "Тарих", Icons.Outlined.History, Icons.Rounded.History),
                NavTabItem("langs", "Тілдер", Icons.Outlined.Public, Icons.Rounded.Public),
                NavTabItem("visual", "Визуал", Icons.Outlined.GraphicEq, Icons.Rounded.GraphicEq),
                NavTabItem("settings", "Баптау", Icons.Outlined.Tune, Icons.Rounded.Tune)
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = {
                M3NavigationBar(
                    items = tabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }
        ) { innerPadding ->
            val contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 8.dp
            )
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = AizerMotion.effectsDefault()) togetherWith
                        fadeOut(animationSpec = AizerMotion.effectsDefault())
                },
                label = "tabTransition"
            ) { tab ->
                when (tab) {
                    0 -> HomeScreen(
                        settings = settings,
                        installedCount = installedIds.size.coerceAtLeast(1),
                        storageMb = app.modelManager.installedStorageMb().coerceAtLeast(36),
                        overlayRunning = overlayRunning,
                        readyPermissions = readyPerms,
                        totalPermissions = 3,
                        liveBands = liveBands,
                        updateAvailableVersion = (updateState as? UpdateUiState.Available)?.info?.versionName,
                        historyCount = historyItems.size,
                        onToggleOverlay = { toggleOverlayService() },
                        onOpenPermissions = { selectedTab = 4 },
                        onOpenHistory = { selectedTab = 1 },
                        onOpenLanguages = { selectedTab = 2 },
                        onOpenVisual = { selectedTab = 3 },
                        onOpenUpdate = { selectedTab = 4 },
                        onToggleSource = { mode ->
                            scope.launch { app.preferencesStore.update { it.copy(defaultAudioSource = mode) } }
                        },
                        contentPadding = contentPadding
                    )
                    1 -> HistoryScreen(
                        items = historyItems,
                        fileJobState = fileJobState,
                        onPickFile = { uri ->
                            scope.launch {
                                val currentSettings = app.preferencesStore.settingsFlow.first()
                                app.fileTranscriber.transcribeUri(
                                    uri = uri,
                                    preferredPackId = currentSettings.pinnedPackId ?: currentSettings.activePackId,
                                    autoDetectLang = currentSettings.autoLanguageSwitch && currentSettings.pinnedPackId == null
                                )
                            }
                        },
                        onDismissFileState = { app.fileTranscriber.dismissState() },
                        onShareText = { item -> app.historyStore.shareText(item) },
                        onShareFile = { item, asSrt -> app.historyStore.shareExportFile(item, asSrt) },
                        onDeleteItem = { id -> app.historyStore.delete(id) },
                        onClearAll = { app.historyStore.clearAll() },
                        contentPadding = contentPadding
                    )
                    2 -> LanguagesScreen(
                        installedIds = installedIds,
                        activePackId = settings.activePackId,
                        downloads = downloads,
                        initialDetailPackId = openLangPackId,
                        onClearInitialDetail = { openLangPackId = null },
                        onDownload = { id -> scope.launch { app.modelManager.downloadPack(id) } },
                        onCancelDownload = { id -> app.modelManager.cancelDownload(id) },
                        onDelete = { id ->
                            app.modelManager.deletePack(id)
                            if (settings.activePackId == id) {
                                scope.launch {
                                    app.preferencesStore.update { it.copy(activePackId = "kk-ky", pinnedPackId = null) }
                                }
                            }
                        },
                        onSetActive = { id ->
                            scope.launch {
                                app.preferencesStore.update { it.copy(activePackId = id, pinnedPackId = id) }
                            }
                        },
                        contentPadding = contentPadding
                    )
                    3 -> VisualStudioScreen(
                        settings = settings,
                        onUpdate = { fn -> scope.launch { app.preferencesStore.update(fn) } },
                        contentPadding = contentPadding
                    )
                    else -> SettingsScreen(
                        settings = settings,
                        hasMic = hasMic,
                        hasOverlay = hasOverlay,
                        hasAccessibility = hasAccessibility,
                        perfStats = perfStats,
                        updateState = updateState,
                        onRequestMic = { requestMicAndNotif() },
                        onRequestOverlay = { requestOverlayPermission() },
                        onOpenAccessibility = { openAccessibilitySettings() },
                        onOpenBatterySettings = { openBatteryOptimization() },
                        onCheckUpdate = { url ->
                            scope.launch {
                                app.preferencesStore.update { it.copy(updateSourceUrl = url.trim()) }
                                app.appUpdater.checkForUpdate(url)
                            }
                        },
                        onDownloadUpdate = {
                            val avail = (updateState as? UpdateUiState.Available)?.info ?: return@SettingsScreen
                            scope.launch {
                                app.appUpdater.downloadAndInstall(
                                    info = avail,
                                    preferLite = app.modelManager.hasAllBundledModelsOnDisk()
                                )
                            }
                        },
                        onOpenInstallPermission = {
                            val pending = (updateState as? UpdateUiState.NeedsInstallPermission)?.info
                            app.appUpdater.openInstallPermissionSettings()
                            if (pending != null) {
                                app.appUpdater.markAvailable(pending)
                            }
                        },
                        onLaunchDownloadedApk = {
                            val ready = (updateState as? UpdateUiState.ReadyToInstall)?.apkFile ?: return@SettingsScreen
                            app.appUpdater.launchInstaller(ready)
                        },
                        onUpdate = { fn -> scope.launch { app.preferencesStore.update(fn) } },
                        contentPadding = contentPadding
                    )
                }
            }
        }
    }

    @Composable
    private fun CrashRecoveryScreen(
        crashText: String,
        onShare: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val cs = MaterialTheme.colorScheme
        val clipboard = LocalClipboardManager.current
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = cs.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("aizer қате туралы есеп", style = MaterialTheme.typography.headlineSmall, color = cs.error)
                Text(
                    "Соңғы іске қосуда қате шықты. Осы мәтінді көшіріп немесе жіберіп қойсаңыз, нақты себебін бірден түзетемін.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHighest),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            text = crashText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = cs.onSurface,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { clipboard.setText(AnnotatedString(crashText)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Көшіру") }
                    FilledTonalButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f)
                    ) { Text("Жіберу") }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) { Text("Қайта ашу") }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_LANGUAGE_PACK = "open_language_pack"
        const val EXTRA_OPEN_UPDATES = "open_updates"
    }
}
