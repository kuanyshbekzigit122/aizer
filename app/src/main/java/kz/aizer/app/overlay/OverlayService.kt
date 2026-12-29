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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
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
import kz.aizer.app.asr.AsrPerfStats
import kz.aizer.app.asr.ModelCatalog
import kz.aizer.app.asr.TinyAsrEngine
import kz.aizer.app.audio.AudioCaptureController
import kz.aizer.app.audio.CaptureCallbacks
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AsrSpeedMode
import kz.aizer.app.data.AudioSourceMode
import kz.aizer.app.data.TranscriptItem
import kz.aizer.app.data.TranscriptSource
import kz.aizer.app.data.VisualizerPosition
import kz.aizer.app.watcher.AppWatcherAccessibilityService
import kz.aizer.app.widget.AizerWidgetProvider
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Foreground service hosting 4 clean overlay layers + low-latency ASR pipeline:
 * - Pre-warms kk-ky model when bubble appears (0 ms load wait on first tap)
 * - Reuses loaded model in RAM across collapse/expand and Mic/Video switches
 * - Batches exact 640-sample (40 ms) tinyasr::FR frames (160 ms / 240 ms) to cut JNI overhead
 * - Runs tinylid asynchronously on a separate low-priority 1-thread dispatcher so it NEVER
 *   blocks live Kazakh transcription
 */
class OverlayService : Service(), OverlayCaptionPanel.Callbacks {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val asrExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE - 6)
            r.run()
        }, "aizer-asr-worker")
    }
    private val asrDispatcher = asrExecutor.asCoroutineDispatcher()
    private val lidExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "aizer-lid-worker")
    }
    private val lidDispatcher = lidExecutor.asCoroutineDispatcher()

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

    @Volatile private var settings = AizerSettings()
    private var lastAppliedSpeedMode: AsrSpeedMode? = null
    private var foregroundPkg = ""
    private var bubbleAdded = false
    private var auraAdded = false
    private var dismissAdded = false
    private var dotGridAdded = false
    private var captionAdded = false
    private var expanded = false
    @Volatile private var paused = false
    private var sessionDotGridOverride: Boolean? = null

    private var activeSource = AudioSourceMode.MIC
    private var mediaProjection: MediaProjection? = null
    private var prewarmJob: Job? = null
    private var captureJob: Job? = null
    private var autoCollapseJob: Job? = null
    private var asrChannel: Channel<FloatArray>? = null
    private var asrWorkerJob: Job? = null
    private var lidJob: Job? = null

    @Volatile private var finalText = ""
    @Volatile private var partialText = ""
    @Volatile private var bannerText: String? = null
    @Volatile private var bannerPackId: String? = null
    @Volatile private var lastSpeechMs = 0L
    @Volatile private var lastRenderedSignature = ""
    private var sessionStartMs = 0L
    private var lastSavedTranscript = ""

    // Frame-aligned batch accumulator (640 samples = 40 ms tinyasr::FR)
    private val batchLock = Any()
    private var asrBatchBuf = FloatArray(640 * 4)
    private var asrBatchPos = 0

    // Rolling 3 s buffer for asynchronous tinylid checks (2x smaller & off critical path!)
    private val lidRing = FloatArray(16_000 * 3)
    private var lidWrite = 0
    private var lidFilled = 0
    private val lidInFlight = AtomicBoolean(false)
    @Volatile private var needLidCheck = true
    @Volatile private var lastLidCheckMs = 0L
    private var lidCandidateStreak = 0
    private var lastLidCandidateLang: String? = null
    private var lastSuggestPackId: String? = null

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
        AizerWidgetProvider.refreshAll(this)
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
                prewarmModelInBackground()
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

    /** Pre-loads kk-ky onto big cores as soon as bubble appears so first tap starts instantly. */
    private fun prewarmModelInBackground() {
        if (prewarmJob?.isActive == true || asrEngine.isModelLoaded) return
        prewarmJob = serviceScope.launch {
            val app = AizerApp.instance
            app.modelManager.ensureBundledAssetsReady()
            val packId = settings.pinnedPackId ?: settings.activePackId
            val speed = settings.speedMode
            val wantLid = settings.autoLanguageSwitch && settings.pinnedPackId == null
            withContext(asrDispatcher) {
                asrEngine.prepareThread()
                val packFile = app.modelManager.getPackFile(packId)
                    ?: app.modelManager.getPackFile(ModelCatalog.DEFAULT_PACK_ID)
                if (packFile != null) {
                    val resolvedId = if (app.modelManager.getPackFile(packId) != null) packId else ModelCatalog.DEFAULT_PACK_ID
                    asrEngine.loadPack(resolvedId, packFile, app.modelManager.getSileroVadFile(), speedMode = speed)
                    _perfStats.value = asrEngine.perfStats
                }
            }
            if (wantLid) {
                withContext(lidDispatcher) {
                    asrEngine.loadLid(app.modelManager.getTinyLidFile(), app.modelManager.getSileroVadFile())
                }
            }
        }
    }

    private fun observeFlows() {
        val app = AizerApp.instance
        serviceScope.launch {
            app.preferencesStore.settingsFlow.collectLatest { s ->
                val prevSpeed = lastAppliedSpeedMode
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

                // Live-apply speed mode changes (beam / lowCpu / batchFrames) immediately
                if (prevSpeed != null && prevSpeed != s.speedMode && expanded) {
                    val desiredSize = 640 * s.speedMode.batchFrames
                    synchronized(batchLock) {
                        if (asrBatchBuf.size != desiredSize) {
                            asrBatchBuf = FloatArray(desiredSize)
                            asrBatchPos = 0
                        }
                    }
                    serviceScope.launch(asrDispatcher) {
                        val lang = asrEngine.activeLangCode ?: ""
                        if (asrEngine.isModelLoaded) {
                            asrEngine.startSession(lang, s.speedMode)
                            _perfStats.value = asrEngine.perfStats
                        }
                    }
                }
                lastAppliedSpeedMode = s.speedMode
            }
        }
        serviceScope.launch {
            AppWatcherAccessibilityService.foregroundPackage.collectLatest { pkg ->
                if (pkg != foregroundPkg) {
                    foregroundPkg = pkg
                    // Trigger one fresh tinylid check when user switches videos/apps
                    needLidCheck = true
                    lastSuggestPackId = null
                    applyOverlayAppearance()
                }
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
                            auraTrailView.emitPoint(bubbleLp.x + bubbleSize / 2f, bubbleLp.y + bubbleSize / 2f)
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

        auraTrailView = AuraTrailView(this).apply { onIdle = { hideAuraTrail() } }
        auraLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { alpha = 0.65f }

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
            alpha = 0.76f
            y = 0
        }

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
        } else if (dotGridAdded) {
            runCatching { wm.removeView(dotGridWindow) }
            dotGridAdded = false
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
            edgeMode = showGrid,
            cleanVideo = settings.cleanVideoMode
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
        needLidCheck = true
        finalText = ""
        partialText = ""
        lastSavedTranscript = ""
        lastRenderedSignature = ""
        sessionStartMs = SystemClock.elapsedRealtime()
        lastSpeechMs = SystemClock.uptimeMillis()
        if (!captionAdded) {
            runCatching {
                wm.addView(captionPanel, captionLp)
                captionAdded = true
            }
        }
        applyOverlayAppearance()
        if (shouldShowDotGridNow() && settings.cleanVideoMode) {
            captionPanel.revealMicroBarTemporarily(3000L)
        }
        refreshPanelText()
        startCapturePipeline()
        startAutoCollapseWatchdog()
    }

    private fun collapseToBubble() {
        saveCurrentTranscriptIfNeeded()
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

    private fun saveCurrentTranscriptIfNeeded() {
        val text = listOf(finalText, partialText).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (text.length < 3 || text == lastSavedTranscript) return
        lastSavedTranscript = text
        val durSec = if (sessionStartMs > 0L) {
            ((SystemClock.elapsedRealtime() - sessionStartMs) / 1000L).toInt().coerceAtLeast(1)
        } else 0
        val lang = (asrEngine.activeLangCode ?: ModelCatalog.findById(settings.activePackId)?.shortBadge ?: "KK")
            .uppercase()
        val src = if (activeSource == AudioSourceMode.INTERNAL) TranscriptSource.VIDEO else TranscriptSource.MIC
        val title = text.split(Regex("\\s+")).take(5).joinToString(" ").take(36).ifBlank { "Тікелей жазба" }
        AizerApp.instance.historyStore.add(
            TranscriptItem(
                id = UUID.randomUUID().toString(),
                title = title,
                text = text,
                srtContent = null,
                langCode = lang,
                source = src,
                createdAtMs = System.currentTimeMillis(),
                durationSec = durSec
            )
        )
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

        val batchSize = 640 * settings.speedMode.batchFrames
        synchronized(batchLock) {
            asrBatchBuf = FloatArray(batchSize)
            asrBatchPos = 0
        }
        lidWrite = 0
        lidFilled = 0
        needLidCheck = true
        lastSuggestPackId = null

        captureJob = serviceScope.launch {
            val app = AizerApp.instance
            app.modelManager.ensureBundledAssetsReady()
            val packId = settings.pinnedPackId ?: settings.activePackId
            val speed = settings.speedMode
            val wantLid = settings.autoLanguageSwitch && settings.pinnedPackId == null

            val modelLoaded = withContext(asrDispatcher) {
                asrEngine.prepareThread()
                val packFile = app.modelManager.getPackFile(packId)
                    ?: app.modelManager.getPackFile(ModelCatalog.DEFAULT_PACK_ID)
                if (packFile != null) {
                    val resolvedId = if (app.modelManager.getPackFile(packId) != null) packId else ModelCatalog.DEFAULT_PACK_ID
                    // Reuses warm model in RAM if already loaded (<1 ms instead of ~1 s reload!)
                    asrEngine.loadPack(resolvedId, packFile, app.modelManager.getSileroVadFile(), speedMode = speed).also {
                        _perfStats.value = asrEngine.perfStats
                    }
                } else false
            }

            if (wantLid && !asrEngine.isLidLoaded) {
                serviceScope.launch(lidDispatcher) {
                    asrEngine.loadLid(app.modelManager.getTinyLidFile(), app.modelManager.getSileroVadFile())
                }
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

            // Small bounded queue (drops oldest stalled batch instead of building multi-second lag!)
            val channel = Channel<FloatArray>(capacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
            asrChannel = channel
            asrWorkerJob = serviceScope.launch(asrDispatcher) {
                for (batch in channel) {
                    if (paused || !modelLoaded) continue
                    val upd = asrEngine.pushAudio(batch, batch.size)
                    _perfStats.value = asrEngine.perfStats
                    if (upd != null) {
                        lastSpeechMs = SystemClock.uptimeMillis()
                        finalText = upd.fullReplaced ?: upd.committedWords
                        partialText = upd.partialText
                        mainHandler.post { refreshPanelText() }
                    }
                }
            }

            var prevHadSilence = false
            captureController.runCapture(
                source = activeSource,
                mediaProjection = mediaProjection,
                callbacks = CaptureCallbacks(
                    onAudioChunk = { samples, count, bands, rms ->
                        if (_liveBands.subscriptionCount.value > 0) {
                            _liveBands.value = bands
                        }
                        val now = SystemClock.uptimeMillis()
                        val voicedNow = rms > 0.014f
                        if (voicedNow) {
                            if (prevHadSilence && (now - lastSpeechMs) > 2500L) {
                                // Fresh speech after long pause (e.g. scrolled to next TikTok video)
                                needLidCheck = true
                            }
                            lastSpeechMs = now
                            prevHadSilence = false
                        } else if ((now - lastSpeechMs) > 1500L) {
                            prevHadSilence = true
                        }

                        val speechActive = !paused && (voicedNow || (now - lastSpeechMs) < 900L || partialText.isNotBlank())
                        mainHandler.post {
                            bubbleView.rmsLevel = (rms * 5f).coerceIn(0f, 1f)
                            if (dotGridAdded) {
                                dotGridWindow.updateLevels(bands, isSpeechDetected = speechActive)
                            }
                        }

                        if (paused || !modelLoaded) return@CaptureCallbacks

                        // Track 3s rolling window ONLY when auto language detection is enabled
                        if (settings.autoLanguageSwitch && settings.pinnedPackId == null) {
                            for (i in 0 until count) {
                                lidRing[lidWrite] = samples[i]
                                lidWrite = (lidWrite + 1) % lidRing.size
                                if (lidFilled < lidRing.size) lidFilled++
                            }
                            if (needLidCheck && voicedNow && lidFilled >= 16_000 * 2 && (now - lastLidCheckMs) > 5500L) {
                                scheduleAsyncLidCheck(now)
                            }
                        }

                        // Batch exact 640-sample frames into 160ms/240ms chunks before JNI push
                        synchronized(batchLock) {
                            var srcOff = 0
                            while (srcOff < count) {
                                val copyLen = minOf(count - srcOff, asrBatchBuf.size - asrBatchPos)
                                System.arraycopy(samples, srcOff, asrBatchBuf, asrBatchPos, copyLen)
                                asrBatchPos += copyLen
                                srcOff += copyLen
                                if (asrBatchPos >= asrBatchBuf.size) {
                                    channel.trySend(asrBatchBuf.copyOf())
                                    asrBatchPos = 0
                                }
                            }
                        }
                    },
                    onSilentBlockedHint = {
                        mainHandler.post {
                            bannerText = "Бұл қолданба ішкі дыбысқа тыйым салған — «Мик» режиміне ауысыңыз"
                            bannerPackId = null
                            refreshPanelText()
                        }
                    },
                    onError = { msg ->
                        mainHandler.post {
                            bannerText = msg
                            bannerPackId = null
                            refreshPanelText()
                        }
                    }
                )
            )
        }
    }

    /**
     * Runs tinylid OFF the critical ASR thread (1 background thread, 3s window, triggered only
     * at session start or after >=2.5s silence / app change).
     */
    private fun scheduleAsyncLidCheck(nowMs: Long) {
        if (!asrEngine.isLidLoaded || !lidInFlight.compareAndSet(false, true)) return
        lastLidCheckMs = nowMs
        needLidCheck = false

        val snapshotLen = lidFilled
        val ordered = FloatArray(snapshotLen)
        val start = if (snapshotLen < lidRing.size) 0 else lidWrite
        for (i in 0 until snapshotLen) {
            ordered[i] = lidRing[(start + i) % lidRing.size]
        }

        lidJob = serviceScope.launch(lidDispatcher) {
            try {
                val app = AizerApp.instance
                val installed = app.modelManager.installedIds.value
                // Minimal candidate set: installed packs + ru/en for one-tap download prompt
                val candSet = linkedSetOf("kk")
                installed.forEach { id -> ModelCatalog.findById(id)?.languages?.let(candSet::addAll) }
                if ("en-ru-uk" !in installed) {
                    candSet.add("ru")
                    candSet.add("en")
                }
                if (candSet.size <= 1) return@launch

                val res = asrEngine.detectLanguage(ordered, ordered.size, candSet.joinToString(",")) ?: return@launch
                if (res.probability < 0.62f) return@launch

                val targetPack = ModelCatalog.findBestPackForLanguage(res.langCode, installed) ?: return@launch
                if (targetPack.id == asrEngine.loadedPackId &&
                    asrEngine.activeLangCode?.startsWith(res.langCode, ignoreCase = true) == true
                ) {
                    lidCandidateStreak = 0
                    lastLidCandidateLang = null
                    return@launch
                }

                if (lastLidCandidateLang == res.langCode) {
                    lidCandidateStreak++
                } else {
                    lastLidCandidateLang = res.langCode
                    lidCandidateStreak = 1
                }
                if (lidCandidateStreak < 2) {
                    needLidCheck = true
                    return@launch
                }
                lidCandidateStreak = 0

                if (targetPack.id in installed) {
                    val file = app.modelManager.getPackFile(targetPack.id) ?: return@launch
                    val speed = settings.speedMode
                    mainHandler.post { bubbleView.visualState = BubbleVisualState.SWITCHING }
                    // Perform actual model switch strictly on asrDispatcher
                    val ok = withContext(asrDispatcher) {
                        asrEngine.loadPack(targetPack.id, file, app.modelManager.getSileroVadFile(), res.langCode, speed)
                    }
                    if (ok) {
                        _perfStats.value = asrEngine.perfStats
                        app.preferencesStore.update { it.copy(activePackId = targetPack.id) }
                        bannerText = null
                        bannerPackId = null
                    }
                    mainHandler.post {
                        updateBubbleState()
                        refreshPanelText()
                    }
                } else if (lastSuggestPackId != targetPack.id) {
                    lastSuggestPackId = targetPack.id
                    val langName = ModelCatalog.languageLabelKk(res.langCode)
                    mainHandler.post {
                        bannerText = "$langName анықталды · Жүктеп алу (${targetPack.sizeMb} MB)"
                        bannerPackId = targetPack.id
                        refreshPanelText()
                    }
                }
            } finally {
                lidInFlight.set(false)
            }
        }
    }

    private fun stopCapturePipeline() {
        captureController.stopImmediate()
        captureJob?.cancel()
        captureJob = null
        lidJob?.cancel()
        lidJob = null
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
        val sig = "$finalText|$partialText|${activeSource.name}|$langLabel|$paused|$bannerText|$bannerPackId"
        if (sig == lastRenderedSignature) return
        lastRenderedSignature = sig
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

    override fun onSwitchSource(source: AudioSourceMode) {
        if (source == activeSource && (source == AudioSourceMode.MIC || mediaProjection != null)) return
        saveCurrentTranscriptIfNeeded()
        finalText = ""
        partialText = ""
        lastSavedTranscript = ""
        sessionStartMs = SystemClock.elapsedRealtime()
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
        saveCurrentTranscriptIfNeeded()
        _isRunning.value = false
        AizerWidgetProvider.refreshAll(this)
        prewarmJob?.cancel()
        stopCapturePipeline()
        autoCollapseJob?.cancel()
        mediaProjection?.stop()
        mediaProjection = null
        hideAuraTrail()
        hideDismissZone()
        syncDotGridWindow(false)
        if (captionAdded) runCatching { wm.removeView(captionPanel) }
        if (bubbleAdded) runCatching { wm.removeView(bubbleView) }
        val cleanup = Executors.newSingleThreadExecutor()
        cleanup.execute {
            runCatching {
                // Ensure no in-flight lid call remains before freeing native handles
                lidExecutor.shutdown()
                lidExecutor.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS)
                asrExecutor.shutdown()
                asrExecutor.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS)
                asrEngine.release()
            }
            cleanup.shutdown()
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

        private val _perfStats = MutableStateFlow(AsrPerfStats())
        val perfStats: StateFlow<AsrPerfStats> = _perfStats.asStateFlow()
    }
}
