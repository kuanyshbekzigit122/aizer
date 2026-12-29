package kz.aizer.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kz.aizer.app.data.AudioSourceMode
import kotlin.math.roundToInt

/**
 * Dual-mode subtitle overlay positioned clearly ABOVE (or below for TOP edge) the frameless
 * edge-embedded DotGridView so text NEVER overlaps or blends with the dot-matrix colors.
 *
 * - Edge Dot-Grid mode (TikTok / Instagram): minimal micro-control row + ultra-high-contrast
 *   obsidian frosted capsule (#E60B0D14) with pure white committed words & icy-cyan partial words.
 * - Compact card mode (outside TikTok/IG or when visualizer is disabled): fuller utility controls.
 */
@SuppressLint("SetTextI18n")
class OverlayCaptionPanel(
    context: Context,
    private val callbacks: Callbacks
) : LinearLayout(context) {

    interface Callbacks {
        fun onSwitchSource(source: AudioSourceMode)
        fun onCycleLanguage()
        fun onTogglePause()
        fun onToggleVisualizer()
        fun onFontDelta(deltaSp: Float)
        fun onCopyLast()
        fun onCopyAll()
        fun onCollapseToBubble()
        fun onSuggestDownload(packId: String)
        fun onDragStart(rawX: Float, rawY: Float)
        fun onDragMove(rawX: Float, rawY: Float)
        fun onDragEnd()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).roundToInt()

    private val microBar = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(3), dp(6), dp(3))
    }

    private val btnMic = makeChip("Мик")
    private val btnVideo = makeChip("Видео")
    private val btnLang = makeChip("ҚАЗ")
    private val btnCopy = makeChip("Көшіру")
    private val btnFontDown = makeIconText("A-")
    private val btnFontUp = makeIconText("A+")
    private val btnVisToggle = makeIconText("▦")
    private val btnPause = makeIconText("❚❚")
    private val btnCollapse = makeIconText("—")

    private val captionPill = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(16), dp(10), dp(16), dp(11))
    }

    private val scrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }

    private val captionText = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setLineSpacing(dp(2).toFloat(), 1.14f)
        // Subtle crisp dark shadow guarantees readability even at lower background opacity
        setShadowLayer(4f, 0f, 1.5f, Color.argb(210, 0, 0, 0))
        gravity = Gravity.CENTER
        text = "Тыңдауға дайын…"
    }

    private val hintBanner = TextView(context).apply {
        visibility = GONE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(Color.parseColor("#FFF4C2"))
        setPadding(dp(10), dp(5), dp(10), dp(5))
        gravity = Gravity.CENTER
        background = roundedRect(Color.argb(200, 74, 52, 16), dp(12).toFloat())
    }

    private var currentSource: AudioSourceMode = AudioSourceMode.MIC
    private var currentOpacity: Float = 0.88f
    private var suggestedPackId: String? = null
    private var edgeMinimalMode: Boolean = false
    private var cleanVideoMode: Boolean = true
    private var isPaused: Boolean = false
    private var hasBanner: Boolean = false

    private val autoHideMicroBarRunnable = Runnable {
        if (edgeMinimalMode && cleanVideoMode && !isPaused && !hasBanner && microBar.visibility == VISIBLE) {
            microBar.animate()
                .alpha(0f)
                .setDuration(200L)
                .withEndAction {
                    if (edgeMinimalMode && cleanVideoMode && !isPaused && !hasBanner) {
                        microBar.visibility = GONE
                        microBar.alpha = 1f
                    }
                }
                .start()
        }
    }

    private fun scheduleMicroBarAutoHide(delayMs: Long) {
        removeCallbacks(autoHideMicroBarRunnable)
        if (edgeMinimalMode && cleanVideoMode && !isPaused && !hasBanner) {
            postDelayed(autoHideMicroBarRunnable, delayMs)
        }
    }

    fun revealMicroBarTemporarily(hideAfterMs: Long = 4000L) {
        removeCallbacks(autoHideMicroBarRunnable)
        microBar.animate().cancel()
        microBar.alpha = 1f
        microBar.visibility = VISIBLE
        scheduleMicroBarAutoHide(hideAfterMs)
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        val sourceGroup = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = roundedRect(Color.argb(45, 255, 255, 255), dp(14).toFloat())
            setPadding(dp(2), dp(2), dp(2), dp(2))
            addView(btnMic)
            addView(btnVideo)
        }

        microBar.addView(sourceGroup)
        microBar.addView(spacer(dp(5)))
        microBar.addView(btnLang)
        microBar.addView(spacer(dp(5)))
        microBar.addView(btnCopy)
        microBar.addView(View(context), LayoutParams(0, 1, 1f))
        microBar.addView(btnFontDown)
        microBar.addView(btnFontUp)
        microBar.addView(btnVisToggle)
        microBar.addView(btnPause)
        microBar.addView(btnCollapse)

        // Allow smooth vertical dragging via the micro control row
        microBar.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    callbacks.onDragStart(event.rawX, event.rawY)
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    callbacks.onDragMove(event.rawX, event.rawY)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    callbacks.onDragEnd()
                    false
                }
                else -> false
            }
        }

        scrollView.addView(captionText)
        captionPill.addView(hintBanner, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
        captionPill.addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, dp(76)))

        addView(microBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
        addView(captionPill, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        btnMic.setOnClickListener { callbacks.onSwitchSource(AudioSourceMode.MIC) }
        btnVideo.setOnClickListener { callbacks.onSwitchSource(AudioSourceMode.INTERNAL) }
        btnLang.setOnClickListener { callbacks.onCycleLanguage() }
        btnFontDown.setOnClickListener { callbacks.onFontDelta(-1.5f) }
        btnFontUp.setOnClickListener { callbacks.onFontDelta(+1.5f) }
        btnVisToggle.setOnClickListener { callbacks.onToggleVisualizer() }
        btnCollapse.setOnClickListener { callbacks.onCollapseToBubble() }
        btnPause.setOnClickListener { callbacks.onTogglePause() }
        btnCopy.setOnClickListener { callbacks.onCopyLast() }
        btnCopy.setOnLongClickListener {
            callbacks.onCopyAll()
            true
        }
        hintBanner.setOnClickListener {
            suggestedPackId?.let { callbacks.onSuggestDownload(it) }
        }
        val revealTapListener = OnClickListener {
            if (edgeMinimalMode && cleanVideoMode) {
                revealMicroBarTemporarily(4000L)
            }
        }
        captionPill.setOnClickListener(revealTapListener)
        captionText.setOnClickListener(revealTapListener)

        applyAppearance(currentOpacity, 17f, edgeMode = false, cleanVideo = true)
    }

    fun applyAppearance(
        opacity: Float,
        fontSp: Float,
        edgeMode: Boolean,
        cleanVideo: Boolean
    ) {
        val modeChanged = (edgeMinimalMode != edgeMode) || (cleanVideoMode != cleanVideo)
        currentOpacity = opacity.coerceIn(0.65f, 0.96f)
        edgeMinimalMode = edgeMode
        cleanVideoMode = cleanVideo
        captionText.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp.coerceIn(13f, 28f))
        captionText.gravity = if (edgeMode) Gravity.CENTER else Gravity.START

        // Hide extra font buttons in ultra-clean TikTok/IG edge mode so video stays open
        val extraVis = if (edgeMode) GONE else VISIBLE
        btnFontDown.visibility = extraVis
        btnFontUp.visibility = extraVis
        btnVisToggle.alpha = if (edgeMode) 1f else 0.55f

        val maxH = if (edgeMode) dp(74) else dp(104)
        (scrollView.layoutParams as LayoutParams).height = maxH
        scrollView.requestLayout()

        // High-contrast obsidian pill: pure white text NEVER blends into pastel/colorful dot-matrix!
        val pillAlpha = (currentOpacity * 238).toInt().coerceIn(195, 240)
        captionPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(if (edgeMode) 22 else 24).toFloat()
            setColor(Color.argb(pillAlpha, 11, 13, 20))
            setStroke(dp(1), Color.argb(72, 255, 255, 255))
        }
        microBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(Color.argb(175, 14, 16, 24))
            setStroke(dp(1), Color.argb(46, 255, 255, 255))
        }

        if (!edgeMode || !cleanVideo) {
            removeCallbacks(autoHideMicroBarRunnable)
            microBar.animate().cancel()
            microBar.alpha = 1f
            microBar.visibility = VISIBLE
        } else if (modeChanged) {
            revealMicroBarTemporarily(3000L)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(autoHideMicroBarRunnable)
        microBar.animate().cancel()
        super.onDetachedFromWindow()
    }

    fun updateState(
        finalText: String,
        partialText: String,
        source: AudioSourceMode,
        langBadge: String,
        paused: Boolean,
        bannerText: String? = null,
        downloadPackId: String? = null
    ) {
        currentSource = source
        isPaused = paused
        hasBanner = !bannerText.isNullOrBlank()
        styleSourceChips()
        btnLang.text = langBadge
        btnPause.text = if (paused) "▶" else "❚❚"

        if (isPaused || hasBanner) {
            removeCallbacks(autoHideMicroBarRunnable)
            microBar.animate().cancel()
            microBar.alpha = 1f
            microBar.visibility = VISIBLE
        } else if (edgeMinimalMode && cleanVideoMode && microBar.visibility == VISIBLE) {
            scheduleMicroBarAutoHide(3000L)
        }

        if (!bannerText.isNullOrBlank()) {
            hintBanner.text = bannerText
            hintBanner.visibility = VISIBLE
            suggestedPackId = downloadPackId
        } else {
            hintBanner.visibility = GONE
            suggestedPackId = null
        }

        val combined = SpannableStringBuilder()
        if (finalText.isBlank() && partialText.isBlank()) {
            combined.append(if (paused) "Паузада" else "Тыңдауға дайын…")
            combined.setSpan(
                ForegroundColorSpan(Color.argb(200, 225, 232, 244)),
                0, combined.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        } else {
            if (finalText.isNotBlank()) {
                combined.append(finalText)
                combined.setSpan(
                    ForegroundColorSpan(Color.WHITE),
                    0, combined.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (partialText.isNotBlank()) {
                if (combined.isNotEmpty()) combined.append(" ")
                val start = combined.length
                combined.append(partialText)
                // Bright high-contrast icy cyan (#A6F0FF) pops clearly against #0B0D14 pill
                combined.setSpan(
                    ForegroundColorSpan(Color.parseColor("#A6F0FF")),
                    start, combined.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                combined.setSpan(
                    StyleSpan(Typeface.ITALIC),
                    start, combined.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        captionText.text = combined
        scrollView.post { scrollView.fullScroll(FOCUS_DOWN) }
    }

    fun showCopyToast(message: String) {
        btnCopy.text = message
        btnCopy.postDelayed({ btnCopy.text = "Көшіру" }, 1100L)
    }

    private fun styleSourceChips() {
        val activeBg = roundedRect(Color.WHITE, dp(12).toFloat())
        if (currentSource == AudioSourceMode.MIC) {
            btnMic.background = activeBg
            btnMic.setTextColor(Color.parseColor("#11131A"))
            btnVideo.background = null
            btnVideo.setTextColor(Color.argb(220, 255, 255, 255))
        } else {
            btnVideo.background = activeBg
            btnVideo.setTextColor(Color.parseColor("#11131A"))
            btnMic.background = null
            btnMic.setTextColor(Color.argb(220, 255, 255, 255))
        }
    }

    private fun makeChip(label: String): TextView = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(9), dp(4), dp(9), dp(4))
        background = roundedRect(Color.argb(52, 255, 255, 255), dp(12).toFloat())
    }

    private fun makeIconText(label: String): TextView = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.argb(235, 255, 255, 255))
        gravity = Gravity.CENTER
        minWidth = dp(26)
        setPadding(dp(4), dp(4), dp(4), dp(4))
    }

    private fun spacer(widthPx: Int): View = View(context).apply {
        layoutParams = LayoutParams(widthPx, 1)
    }

    private fun roundedRect(color: Int, radiusPx: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(color)
    }
}
