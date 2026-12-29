package kz.aizer.app.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kz.aizer.app.AizerApp
import kz.aizer.app.MainActivity
import kz.aizer.app.R
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.asr.TinyAsrEngine
import kz.aizer.app.audio.AudioCaptureController
import kz.aizer.app.audio.CaptureCallbacks
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AudioSourceMode
import kz.aizer.app.data.VisualizerPosition
import kz.aizer.app.watcher.AppWatcherAccessibilityService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Foreground service hosting 4 clean overlay layers:
 * 1) FloatingBubbleView (magnetic edge-snap button)
 * 2) AuraTrailView (pastel drag trail shown ONLY while dragging)
 * 3) Edge DotGridView (SEPARATE full-width, frameless, FLAG_NOT_TOUCHABLE layer along the
 *    bottom/top/center edge that blooms ONLY when voice is detected inside TikTok/Instagram!)
 * 4) OverlayCaptionPanel (high-contrast obsidian subtitle capsule positioned cleanly ABOVE the dots)
 */
class OverlayService : Service(), OverlayCaptionPanel.Callbacks {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val asrDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aizer-asr-worker").apply { priority = Thread.MAX_PRIORITY - 1 }
    }.asCoroutineDispatcher()

    private lateinit var wm: WindowManager
    private lateinit var bubbleView: FloatingBubbleView
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private lateinit var dismissZone: TextView
    private lateinit var dismissLp: WindowManager.LayoutParams
    private lateinit var auraTrailView: AuraTrailView
    private lateinit var auraLp: WindowManager.LayoutParams
    private lateinit var dotGridWindow: DotGridView
    private lateinit var dotGridLp: WindowManager.LayoutParams
    private lateinit var captionPanel: OverlayCaptionPanel
    private lateinit var captionLp: WindowManager.LayoutParams

    private val asrEngine = TinyAsrEngine()
    private val captureController = AudioCaptureController()

    private var settings = AizerSettings()
    private var foregroundPkg = ""
    private var bubbleAdded = false
    private var auraAdded = false
    private var dismissAdded = false
    private var dotGridAdded = false
    private var captionAdded = false
    private var expanded = false
    private var paused = false
    private var sessionDotGridOverride: Boolean? = null

    private var activeSource = AudioSourceMode.MIC
    private var mediaProjection: MediaProjection? = null
    private var captureJob: Job? = null
    private var autoCollapseJob: Job? = null
    private var asrChannel: Channel<FloatArray>? = null
    private var asrWorkerJob: Job? = null

    @Volatile private var finalText = ""
    @Volatile private var partialText = ""
    @Volatile private var bannerText: String? = null
    @Volatile private var bannerPackId: String? = null
    @Volatile private var lastSpeechMs = 0L

    // Rolling 6 s buffer for tinylid spoken-language identification
    private val lidRing = FloatArray(16_000 * 6)
    private var lidWrite = 0
    private var lidFilled = 0
    private var lastLidCheckMs = 0L
    private var lidCandidateStreak = 0
    private var lastLidCandidateLang: String? = null

    private var dragDownX = 0f
    private var dragDownY = 0f
    private var dragStartWinX = 0
    private var dragStartWinY = 0
    private var isDragging = false
    private var captionDragStartRawY = 0f
    private var captionDragStartY = 0

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).roundToInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        initOverlayViews()
        observeFlows()
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_INTERNAL_PROJECTION -> {
                val code = intent.getIntExtra(EXTRA_PROJECTION_CODE, 0)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA)
                if (code != 0 && data != null) {
                    promoteForeground(withProjection = true)
                    val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    mediaProjection?.stop()
                    mediaProjection = mgr.getMediaProjection(code, data)
                    activeSource = AudioSourceMode.INTERNAL
                    ensureBubbleVisible()
                    expandAndListen()
                }
                return START_STICKY
            }
            ACTION_PROJECTION_DENIED -> {
                bannerText = "Ішкі дыбыс рұқсаты берілмеді — Микрофон қосылды"
                bannerPackId = null
                activeSource = AudioSourceMode.MIC
                ensureBubbleVisible()
                expandAndListen()
                return START_STICKY
            }
            else -> {
                promoteForeground(withProjection = false)
                ensureBubbleVisible()
                return START_STICKY
            }
        }
    }

    private fun promoteForeground(withProjection: Boolean) {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (withProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIF_ID, notif, type)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun observeFlows() {
        val app = AizerApp.instance
        serviceScope.launch {
            app.preferencesStore.settingsFlow.collectLatest { s ->
                val sourceUnset = !expanded
                settings = s
                if (sourceUnset) activeSource = s.defaultAudioSource
                val dyn = if (s.dynamicColor) DynamicOverlayPalette.resolve(this@OverlayService) else null
                bubbleView.dynamicPalette = dyn
                auraTrailView.dynamicTrailStops = dyn?.trailStops
                auraTrailView.auraTheme = s.auraTheme
                auraTrailView.intensity = s.auraIntensity
                dotGridWindow.dynamicStops = dyn?.dotStops
                applyOverlayAppearance()
                refreshPanelText()
            }
        }
        serviceScope.launch {
            AppWatcherAccessibilityService.foregroundPackage.collectLatest { pkg ->
                foregroundPkg = pkg
                applyOverlayAppearance()
            }
        }
    }

    private fun shouldShowDotGridNow(): Boolean {
        if (!expanded) return false
        val override = sessionDotGridOverride
        if (override != null) return override
        if (!settings.visualizerEnabled) return false
        return AppWatcherAccessibilityService.shouldShowDotGrid(
            pkg = foregroundPkg,
            inTikTok = settings.visualizerInTikTok,
            inInstagram = settings.visualizerInInstagram,
            inAllApps = settings.visualizerInAllApps
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initOverlayViews() {
        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val dm = resources.displayMetrics

        // 1) Floating bubble
        val bubbleSize = dp(64)
        bubbleView = FloatingBubbleView(this)
        bubbleLp = WindowManager.LayoutParams(
            bubbleSize, bubbleSize, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - bubbleSize - dp(8)
            y = (dm.heightPixels * 0.42f).roundToInt()
        }

        bubbleView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = false
                    dragDownX = event.rawX
                    dragDownY = event.rawY
                    dragStartWinX = bubbleLp.x
                    dragStartWinY = bubbleLp.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - dragDownX
                    val dy = event.rawY - dragDownY
                    if (!isDragging && (abs(dx) > dp(6) || abs(dy) > dp(6))) {
                        isDragging = true
                        bubbleView.dragging = true
                        showDismissZone()
                        if (settings.auraEnabled) showAuraTrail()
                    }
                    if (isDragging) {
                        bubbleLp.x = (dragStartWinX + dx).roundToInt()
                        bubbleLp.y = (dragStartWinY + dy).roundToInt().coerceIn(dp(24), dm.heightPixels - bubbleSize - dp(24))
                        runCatching { wm.updateViewLayout(bubbleView, bubbleLp) }
                        if (settings.auraEnabled && auraAdded) {
                            auraTrailView.emitPoint(
                                bubbleLp.x + bubbleSize / 2f,
                                bubbleLp.y + bubbleSize / 2f
                            )
                        }
                        val inDismiss = event.rawY > dm.heightPixels - dp(125)
                        dismissZone.scaleX = if (inDismiss) 1.18f else 1f
                        dismissZone.scaleY = if (inDismiss) 1.18f else 1f
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        isDragging = false
                        bubbleView.dragging = false
                        hideDismissZone()
                        if (auraAdded) auraTrailView.endGesture()
                        if (event.rawY > dm.heightPixels - dp(125)) {
                            stopSelf()
                        } else {
                            snapBubbleToEdge(dm.widthPixels, bubbleSize)
                        }
                    } else {
                        if (expanded) collapseToBubble() else expandAndListen()
                    }
                    true
                }
                else -> false
            }
        }

        // 2) Drag aura trail canvas (added strictly while dragging; alpha <= 0.65 for Android 12 safety)
        auraTrailView = AuraTrailView(this).apply {
            onIdle = { hideAuraTrail() }
        }
        auraLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            alpha = 0.65f
        }

        // 3) Bottom dismiss target "×" shown while dragging bubble
        dismissZone = TextView(this).apply {
            text = "×"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(190, 217, 108, 126))
                setStroke(dp(2), Color.WHITE)
            }
        }
        dismissLp = WindowManager.LayoutParams(
            dp(58), dp(58), overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(40)
        }

        // 4) SEPARATE frameless edge-to-edge Dot-Grid Matrix window (FLAG_NOT_TOUCHABLE!)
        // Touches pass 100% straight through to TikTok / Instagram buttons & scrolling!
        dotGridWindow = DotGridView(this, columns = 26, rows = 7)
        dotGridLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            dp(108),
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            // Stay under Android 12 max_obscuring_opacity (0.8) so touches never get blocked
            alpha = 0.76f
            y = 0
        }

        // 5) High-contrast subtitle capsule positioned cleanly ABOVE the dot-grid matrix
        captionPanel = OverlayCaptionPanel(this, this)
        captionLp = WindowManager.LayoutParams(
            dm.widthPixels - dp(24),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(118)
        }
    }

    private fun snapBubbleToEdge(screenW: Int, bubbleSize: Int) {
        val margin = dp(8)
        bubbleLp.x = if (bubbleLp.x + bubbleSize / 2 < screenW / 2) margin else screenW - bubbleSize - margin
        runCatching { wm.updateViewLayout(bubbleView, bubbleLp) }
    }

    private fun ensureBubbleVisible() {
        if (!bubbleAdded) {
            runCatching {
                wm.addView(bubbleView, bubbleLp)
                bubbleAdded = true
            }
        }
    }

    private fun showAuraTrail() {
        if (!auraAdded) {
            runCatching {
                wm.addView(auraTrailView, auraLp)
                auraAdded = true
            }
        }
    }

    private fun hideAuraTrail() {
        if (auraAdded) {
            runCatching { wm.removeView(auraTrailView) }
            auraAdded = false
        }
    }

    private fun showDismissZone() {
        if (!dismissAdded) {
            runCatching {
                wm.addView(dismissZone, dismissLp)
                dismissAdded = true
            }
        }
    }

    private fun hideDismissZone() {
        if (dismissAdded) {
            runCatching { wm.removeView(dismissZone) }
            dismissAdded = false
        }
    }

    private fun syncDotGridWindow(showGrid: Boolean) {
        val dm = resources.displayMetrics
        dotGridWindow.palette = settings.visualizerPalette
        dotGridWindow.position = settings.visualizerPosition
        val edgeBaseOffset = (dm.heightPixels * settings.visualizerOffsetFraction).roundToInt()

        if (showGrid) {
            dotGridLp.gravity = when (settings.visualizerPosition) {
                VisualizerPosition.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                VisualizerPosition.CENTER -> Gravity.CENTER
                VisualizerPosition.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            dotGridLp.y = when (settings.visualizerPosition) {
                VisualizerPosition.CENTER -> 0
                // Edge-embedded right into bottom/top margin (with subtle user offset)
                else -> (edgeBaseOffset - dp(32)).coerceAtLeast(0)
            }
            if (!dotGridAdded) {
                runCatching {
                    wm.addView(dotGridWindow, dotGridLp)
                    dotGridAdded = true
                }
            } else {
                runCatching { wm.updateViewLayout(dotGridWindow, dotGridLp) }
            }
        } else {
            if (dotGridAdded) {
                runCatching { wm.removeView(dotGridWindow) }
                dotGridAdded = false
            }
        }
    }

    private fun applyOverlayAppearance() {
        val showGrid = shouldShowDotGridNow()
        val dm = resources.displayMetrics
        val gridH = dp(108)
        val gap = dp(12)
        val edgeBaseOffset = (dm.heightPixels * settings.visualizerOffsetFraction).roundToInt()

        syncDotGridWindow(showGrid)
        captionPanel.applyAppearance(
            opacity = settings.overlayOpacity,
            fontSp = settings.captionFontSp,
            edgeMode = showGrid
        )

        if (captionAdded) {
            if (showGrid) {
                val dotOffset = (edgeBaseOffset - dp(32)).coerceAtLeast(0)
                when (settings.visualizerPosition) {
                    VisualizerPosition.BOTTOM -> {
                        captionLp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        captionLp.y = dotOffset + gridH + gap
                    }
                    VisualizerPosition.TOP -> {
                        captionLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        captionLp.y = dotOffset + gridH + gap
                    }
                    VisualizerPosition.CENTER -> {
                        captionLp.gravity = Gravity.CENTER
                        captionLp.y = -(gridH / 2 + gap + dp(52))
                    }
                }
            } else {
                captionLp.gravity = when (settings.visualizerPosition) {
                    VisualizerPosition.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    VisualizerPosition.CENTER -> Gravity.CENTER
                    VisualizerPosition.BOTTOM -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                }
                captionLp.y = when (settings.visualizerPosition) {
                    VisualizerPosition.CENTER -> 0
                    else -> edgeBaseOffset
                }
            }
            runCatching { wm.updateViewLayout(captionPanel, captionLp) }
        }
        updateBubbleState()
    }

    private fun updateBubbleState() {
        bubbleView.visualState = when {
            !expanded -> BubbleVisualState.IDLE
            paused -> BubbleVisualState.PAUSED
            activeSource == AudioSourceMode.INTERNAL -> BubbleVisualState.INTERNAL_ACTIVE
            else -> BubbleVisualState.MIC_ACTIVE
        }
    }

    private fun expandAndListen() {
        expanded = true
        paused = false
        lastSpeechMs = SystemClock.uptimeMillis()
        if (!captionAdded) {
            runCatching {
                wm.addView(captionPanel, captionLp)
                captionAdded = true
            }
        }
        applyOverlayAppearance()
        refreshPanelText()
        startCapturePipeline()
        startAutoCollapseWatchdog()
    }

    private fun collapseToBubble() {
        expanded = false
        paused = false
        autoCollapseJob?.cancel()
        stopCapturePipeline()
        syncDotGridWindow(false)
        if (captionAdded) {
            runCatching { wm.removeView(captionPanel) }
            captionAdded = false
        }
        updateBubbleState()
    }

    private fun startAutoCollapseWatchdog() {
        autoCollapseJob?.cancel()
        autoCollapseJob = serviceScope.launch {
            while (expanded) {
                delay(1500L)
                val inMedia = AppWatcherAccessibilityService.shouldShowDotGrid(
                    foregroundPkg, settings.visualizerInTikTok, settings.visualizerInInstagram, false
                )
                val silentMs = SystemClock.uptimeMillis() - lastSpeechMs
                if (!paused && !inMedia && silentMs > (settings.autoCollapseSeconds * 1000f).toLong()) {
                    collapseToBubble()
                }
            }
        }
    }

    private fun startCapturePipeline() {
        stopCapturePipeline()
        if (activeSource == AudioSourceMode.INTERNAL && mediaProjection == null) {
            MediaProjectionConsentActivity.launch(this)
            return
        }
        captureJob = serviceScope.launch {
            val app = AizerApp.instance
            app.modelManager.ensureBundledAssetsReady()
            val packId = settings.pinnedPackId ?: settings.activePackId
            val modelLoaded = withContext(asrDispatcher) {
                asrEngine.prepareThread()
                asrEngine.loadLid(app.modelManager.getTinyLidFile(), app.modelManager.getSileroVadFile())
                val packFile = app.modelManager.getPackFile(packId)
                    ?: app.modelManager.getPackFile(ModelCatalog.DEFAULT_PACK_ID)
                if (packFile != null) {
                    asrEngine.loadPack(
                        packId = if (app.modelManager.getPackFile(packId) != null) packId else ModelCatalog.DEFAULT_PACK_ID,
                        asrFile = packFile,
                        vadFile = app.modelManager.getSileroVadFile()
                    )
                } else false
            }

            if (!modelLoaded) {
                bannerText = if (!asrEngine.isAvailable) {
                    "Native libtinyasr_bridge.so табылмады"
                } else {
                    "Модель файлын оқу сәтсіз аяқталды"
                }
                refreshPanelText()
            } else {
                bannerText = null
                bannerPackId = null
                refreshPanelText()
            }

            val channel = Channel<FloatArray>(capacity = 96, onBufferOverflow = BufferOverflow.DROP_OLDEST)
            asrChannel = channel
            asrWorkerJob = serviceScope.launch(asrDispatcher) {
                for (chunkCopy in channel) {
                    if (paused || !modelLoaded) continue
                    maybeAutoSwitchLanguage()
                    val upd = asrEngine.pushAudio(chunkCopy, chunkCopy.size)
                    if (upd != null) {
                        lastSpeechMs = SystemClock.uptimeMillis()
                        finalText = upd.fullReplaced ?: upd.committedWords
                        partialText = upd.partialText
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            refreshPanelText()
                        }
                    }
                }
            }

            captureController.runCapture(
                source = activeSource,
                mediaProjection = mediaProjection,
                callbacks = CaptureCallbacks(
                    onAudioChunk = { samples, count, bands, rms ->
                        _liveBands.value = bands
                        val now = SystemClock.uptimeMillis()
                        if (rms > 0.014f) lastSpeechMs = now
                        // Dot-grid matrix blooms strictly while voice is actively detected (or text streaming)
                        val speechActive = !paused && (rms > 0.014f || (now - lastSpeechMs) < 950L || partialText.isNotBlank())

                        serviceScope.launch(Dispatchers.Main.immediate) {
                            bubbleView.rmsLevel = (rms * 5f).coerceIn(0f, 1f)
                            if (dotGridAdded) {
                                dotGridWindow.updateLevels(bands, isSpeechDetected = speechActive)
                            }
                        }
                        if (paused || !modelLoaded) return@CaptureCallbacks

                        for (i in 0 until count) {
                            lidRing[lidWrite] = samples[i]
                            lidWrite = (lidWrite + 1) % lidRing.size
                            if (lidFilled < lidRing.size) lidFilled++
                        }

                        channel.trySend(samples.copyOf(count))
                    },
                    onSilentBlockedHint = {
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            bannerText = "Бұл қолданба ішкі дыбысқа тыйым салған — «Мик» режиміне ауысыңыз"
                            bannerPackId = null
                            refreshPanelText()
                        }
                    },
                    onError = { msg ->
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            bannerText = msg
                            bannerPackId = null
                            refreshPanelText()
                        }
                    }
                )
            )
        }
    }

    private suspend fun maybeAutoSwitchLanguage() {
        if (!settings.autoLanguageSwitch || settings.pinnedPackId != null) return
        val now = SystemClock.uptimeMillis()
        if (now - lastLidCheckMs < 3200L || lidFilled < 16_000 * 2) return
        lastLidCheckMs = now

        val ordered = FloatArray(lidFilled)
        val start = if (lidFilled < lidRing.size) 0 else lidWrite
        for (i in 0 until lidFilled) {
            ordered[i] = lidRing[(start + i) % lidRing.size]
        }

        val candidates = "kk,ru,en,uk,tr,uz,az,ko,ja,zh,ar,fr,de,es"
        val res = asrEngine.detectLanguage(ordered, ordered.size, candidates) ?: return
        if (res.probability < 0.58f) return

        val app = AizerApp.instance
        val installed = app.modelManager.installedIds.value
        val targetPack = ModelCatalog.findBestPackForLanguage(res.langCode, installed) ?: return

        if (targetPack.id == asrEngine.loadedPackId &&
            asrEngine.activeLangCode?.startsWith(res.langCode, ignoreCase = true) == true
        ) {
            lidCandidateStreak = 0
            lastLidCandidateLang = null
            return
        }

        if (lastLidCandidateLang == res.langCode) {
            lidCandidateStreak++
        } else {
            lastLidCandidateLang = res.langCode
            lidCandidateStreak = 1
        }
        if (lidCandidateStreak < 2) return
        lidCandidateStreak = 0

        if (targetPack.id in installed) {
            val file = app.modelManager.getPackFile(targetPack.id) ?: return
            serviceScope.launch(Dispatchers.Main.immediate) {
                bubbleView.visualState = BubbleVisualState.SWITCHING
            }
            val ok = if (targetPack.id == asrEngine.loadedPackId) {
                asrEngine.startSession(res.langCode)
            } else {
                asrEngine.loadPack(targetPack.id, file, app.modelManager.getSileroVadFile(), res.langCode)
            }
            if (ok) {
                app.preferencesStore.update { it.copy(activePackId = targetPack.id) }
                bannerText = null
                bannerPackId = null
            }
            serviceScope.launch(Dispatchers.Main.immediate) {
                updateBubbleState()
                refreshPanelText()
            }
        } else {
            val langName = ModelCatalog.languageLabelKk(res.langCode)
            serviceScope.launch(Dispatchers.Main.immediate) {
                bannerText = "$langName анықталды · Жүктеп алу (${targetPack.sizeMb} MB)"
                bannerPackId = targetPack.id
                refreshPanelText()
            }
        }
    }

    private fun stopCapturePipeline() {
        captureController.stopImmediate()
        captureJob?.cancel()
        captureJob = null
        asrChannel?.close()
        asrChannel = null
        asrWorkerJob?.cancel()
        asrWorkerJob = null
    }

    private fun refreshPanelText() {
        if (!captionAdded) return
        val langCode = (asrEngine.activeLangCode ?: ModelCatalog.findById(settings.activePackId)?.shortBadge ?: "kk")
            .uppercase()
        val langLabel = if (settings.autoLanguageSwitch && settings.pinnedPackId == null) {
            "АВТО · $langCode"
        } else {
            langCode
        }
        captionPanel.updateState(
            finalText = finalText,
            partialText = partialText,
            source = activeSource,
            langBadge = langLabel,
            paused = paused,
            bannerText = bannerText,
            downloadPackId = bannerPackId
        )
    }

    // --- OverlayCaptionPanel.Callbacks ---
    override fun onSwitchSource(source: AudioSourceMode) {
        if (source == activeSource && (source == AudioSourceMode.MIC || mediaProjection != null)) return
        activeSource = source
        bannerText = null
        bannerPackId = null
        if (source == AudioSourceMode.INTERNAL && mediaProjection == null) {
            MediaProjectionConsentActivity.launch(this)
        } else {
            updateBubbleState()
            startCapturePipeline()
            refreshPanelText()
        }
    }

    override fun onCycleLanguage() {
        val installed = AizerApp.instance.modelManager.installedIds.value.toList().sorted()
        if (installed.isEmpty()) return
        val currentIdx = installed.indexOf(settings.activePackId)
        val nextId = installed[(currentIdx + 1) % installed.size]
        serviceScope.launch {
            AizerApp.instance.preferencesStore.update {
                it.copy(activePackId = nextId, pinnedPackId = nextId)
            }
            startCapturePipeline()
        }
    }

    override fun onTogglePause() {
        paused = !paused
        if (dotGridAdded) dotGridWindow.setSpeechActiveOnly(!paused)
        updateBubbleState()
        refreshPanelText()
    }

    override fun onToggleVisualizer() {
        sessionDotGridOverride = !shouldShowDotGridNow()
        applyOverlayAppearance()
    }

    override fun onFontDelta(deltaSp: Float) {
        serviceScope.launch {
            AizerApp.instance.preferencesStore.update {
                it.copy(captionFontSp = (it.captionFontSp + deltaSp).coerceIn(14f, 26f))
            }
        }
    }

    override fun onCopyLast() {
        val all = listOf(finalText, partialText).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (all.isEmpty()) return
        val lastSentence = all.split(Regex("(?<=[.!?…])\\s+")).lastOrNull { it.isNotBlank() } ?: all
        copyToClipboard(lastSentence)
        captionPanel.showCopyToast("Сөйлем ✓")
    }

    override fun onCopyAll() {
        val all = listOf(finalText, partialText).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (all.isEmpty()) return
        copyToClipboard(all)
        captionPanel.showCopyToast("Барлығы ✓")
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("aizer", text))
    }

    override fun onCollapseToBubble() {
        collapseToBubble()
    }

    override fun onSuggestDownload(packId: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_LANGUAGE_PACK, packId)
        }
        startActivity(intent)
    }

    override fun onDragStart(rawX: Float, rawY: Float) {
        captionDragStartRawY = rawY
        captionDragStartY = captionLp.y
    }

    override fun onDragMove(rawX: Float, rawY: Float) {
        val dy = rawY - captionDragStartRawY
        val dm = resources.displayMetrics
        captionLp.y = when (settings.visualizerPosition) {
            VisualizerPosition.BOTTOM -> (captionDragStartY - dy).roundToInt().coerceIn(dp(12), dm.heightPixels - dp(220))
            VisualizerPosition.TOP -> (captionDragStartY + dy).roundToInt().coerceIn(dp(24), dm.heightPixels - dp(220))
            VisualizerPosition.CENTER -> (captionDragStartY + dy).roundToInt().coerceIn(-dm.heightPixels / 3, dm.heightPixels / 3)
        }
        if (captionAdded) runCatching { wm.updateViewLayout(captionPanel, captionLp) }
    }

    override fun onDragEnd() = Unit

    override fun onDestroy() {
        _isRunning.value = false
        stopCapturePipeline()
        autoCollapseJob?.cancel()
        mediaProjection?.stop()
        mediaProjection = null
        hideAuraTrail()
        hideDismissZone()
        syncDotGridWindow(false)
        if (captionAdded) runCatching { wm.removeView(captionPanel) }
        if (bubbleAdded) runCatching { wm.removeView(bubbleView) }
        val releaseExecutor = Executors.newSingleThreadExecutor()
        releaseExecutor.execute {
            runCatching { asrEngine.release() }
            asrDispatcher.close()
            releaseExecutor.shutdown()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("aizer белсенді")
            .setContentText("Оффлайн субтитр көпіршігі экранда")
            .setContentIntent(openPi)
            .addAction(0, "Тоқтату", stopPi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        const val ACTION_SHOW_BUBBLE = "kz.aizer.app.SHOW_BUBBLE"
        const val ACTION_START_INTERNAL_PROJECTION = "kz.aizer.app.START_INTERNAL_PROJECTION"
        const val ACTION_PROJECTION_DENIED = "kz.aizer.app.PROJECTION_DENIED"
        const val ACTION_STOP = "kz.aizer.app.STOP"
        const val EXTRA_PROJECTION_CODE = "projection_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        private const val CHANNEL_ID = "aizer_overlay"
        private const val NOTIF_ID = 1001

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _liveBands = MutableStateFlow(FloatArray(18))
        val liveBands: StateFlow<FloatArray> = _liveBands.asStateFlow()
    }
}
