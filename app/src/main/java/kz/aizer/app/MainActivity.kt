package kz.aizer.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kz.aizer.app.overlay.OverlayService
import kz.aizer.app.ui.components.FloatingBottomNav
import kz.aizer.app.ui.components.NavTabItem
import kz.aizer.app.ui.components.PastelMeshBackground
import kz.aizer.app.ui.screens.HomeScreen
import kz.aizer.app.ui.screens.LanguagesScreen
import kz.aizer.app.ui.screens.SettingsScreen
import kz.aizer.app.ui.screens.VisualStudioScreen
import kz.aizer.app.ui.theme.AizerTheme
import kz.aizer.app.update.UpdateUiState
import kz.aizer.app.watcher.AppWatcherAccessibilityService

class MainActivity : ComponentActivity() {

    private var permissionRefreshTick by mutableIntStateOf(0)
    private var openLangPackId by mutableStateOf<String?>(null)

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionRefreshTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            AizerTheme {
                AizerRoot()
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
        val packId = intent?.getStringExtra(EXTRA_OPEN_LANGUAGE_PACK)
        if (!packId.isNullOrBlank()) {
            openLangPackId = packId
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
    private fun AizerRoot() {
        val app = AizerApp.instance
        val settings by app.preferencesStore.settingsFlow.collectAsState(initial = kz.aizer.app.data.AizerSettings())
        val installedIds by app.modelManager.installedIds.collectAsState()
        val downloads by app.modelManager.downloads.collectAsState()
        val overlayRunning by OverlayService.isRunning.collectAsState()
        val liveBands by OverlayService.liveBands.collectAsState()
        val updateState by app.appUpdater.state.collectAsState()
        val scope = rememberCoroutineScope()

        LaunchedEffect(settings.updateSourceUrl) {
            if (settings.updateSourceUrl.isNotBlank() && updateState is UpdateUiState.Idle) {
                app.appUpdater.checkForUpdate(settings.updateSourceUrl, silent = true)
            }
        }

        var selectedTab by remember(openLangPackId) {
            mutableIntStateOf(if (openLangPackId != null) 1 else 0)
        }

        // Trigger recomposition on return from system settings
        @Suppress("UNUSED_EXPRESSION")
        permissionRefreshTick
        val hasMic = hasMicPermission()
        val hasOverlay = hasOverlayPermission()
        val hasAccessibility = AppWatcherAccessibilityService.isEnabledInSettings(this)
        val readyPerms = listOf(hasMic, hasOverlay, hasAccessibility).count { it }

        val tabs = remember {
            listOf(
                NavTabItem("home", "Басты", Icons.Rounded.GridView),
                NavTabItem("langs", "Тілдер", Icons.Rounded.Public),
                NavTabItem("visual", "Визуал", Icons.Rounded.GraphicEq),
                NavTabItem("settings", "Баптау", Icons.Rounded.Tune)
            )
        }

        val topPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            top = topPad + 6.dp,
            bottom = navBottom + 86.dp
        )

        PastelMeshBackground {
            when (selectedTab) {
                0 -> HomeScreen(
                    settings = settings,
                    installedCount = installedIds.size.coerceAtLeast(1),
                    storageMb = app.modelManager.installedStorageMb().coerceAtLeast(36),
                    overlayRunning = overlayRunning,
                    readyPermissions = readyPerms,
                    totalPermissions = 3,
                    liveBands = liveBands,
                    updateAvailableVersion = (updateState as? UpdateUiState.Available)?.info?.versionName,
                    onToggleOverlay = { toggleOverlayService() },
                    onOpenPermissions = { selectedTab = 3 },
                    onOpenLanguages = { selectedTab = 1 },
                    onOpenVisual = { selectedTab = 2 },
                    onOpenUpdate = { selectedTab = 3 },
                    onToggleSource = { mode ->
                        scope.launch { app.preferencesStore.update { it.copy(defaultAudioSource = mode) } }
                    },
                    contentPadding = contentPadding
                )
                1 -> LanguagesScreen(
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
                2 -> VisualStudioScreen(
                    settings = settings,
                    onUpdate = { fn -> scope.launch { app.preferencesStore.update(fn) } },
                    contentPadding = contentPadding
                )
                else -> SettingsScreen(
                    settings = settings,
                    hasMic = hasMic,
                    hasOverlay = hasOverlay,
                    hasAccessibility = hasAccessibility,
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
                        scope.launch { app.appUpdater.downloadAndInstall(avail) }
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

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = navBottom + 16.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                FloatingBottomNav(
                    items = tabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_LANGUAGE_PACK = "open_language_pack"
    }
}
