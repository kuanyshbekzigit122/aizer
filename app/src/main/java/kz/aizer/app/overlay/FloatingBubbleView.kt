package kz.aizer.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

enum class BubbleVisualState {
    IDLE,
    MIC_ACTIVE,
    INTERNAL_ACTIVE,
    SWITCHING,
    PAUSED
}

/**
 * Compact circular frosted floating bubble with live status ring and signature dot-wave emblem.
 */
class FloatingBubbleView(context: Context) : View(context) {

    var visualState: BubbleVisualState = BubbleVisualState.IDLE
        set(value) {
            field = value
            invalidate()
        }

    var rmsLevel: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            if (visualState == BubbleVisualState.MIC_ACTIVE || visualState == BubbleVisualState.INTERNAL_ACTIVE) {
                invalidate()
            }
        }

    var dynamicPalette: DynamicOverlayPalette.Colors? = null
        set(value) {
            field = value
            invalidate()
        }

    var dragging: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun accentColor(): Int {
        val dyn = dynamicPalette
        return when (visualState) {
            BubbleVisualState.IDLE -> dyn?.surfaceRingIdle ?: Color.parseColor("#8A90A0")
            BubbleVisualState.MIC_ACTIVE -> dyn?.primary ?: Color.parseColor("#2FA384")
            BubbleVisualState.INTERNAL_ACTIVE -> dyn?.tertiary ?: Color.parseColor("#8479E6")
            BubbleVisualState.SWITCHING, BubbleVisualState.PAUSED -> Color.parseColor("#E2A84B")
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val density = resources.displayMetrics.density
        val coreR = width * 0.36f
        val accent = accentColor()
        val now = SystemClock.uptimeMillis()
        val pulse = 0.5f + 0.5f * sin(now * 0.006).toFloat()

        // Outer soft aura glow when active or dragging
        if (dragging || visualState == BubbleVisualState.MIC_ACTIVE || visualState == BubbleVisualState.INTERNAL_ACTIVE) {
            val glowAlpha = if (dragging) 95 else (45 + 35 * pulse + 40 * rmsLevel).toInt().coerceIn(0, 120)
            glowPaint.color = Color.argb(glowAlpha, Color.red(accent), Color.green(accent), Color.blue(accent))
            val glowR = coreR * (if (dragging) 1.38f else 1.24f + 0.14f * rmsLevel)
            canvas.drawCircle(cx, cy, glowR, glowPaint)
        }

        // Material You tonal disc
        val dyn = dynamicPalette
        if (dyn != null) {
            bgPaint.shader = null
            bgPaint.color = dyn.surfaceBubble
        } else {
            bgPaint.shader = LinearGradient(
                cx - coreR, cy - coreR, cx + coreR, cy + coreR,
                intArrayOf(
                    Color.argb(242, 232, 245, 249),
                    Color.argb(242, 244, 242, 252),
                    Color.argb(242, 246, 228, 243)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, coreR, bgPaint)
        bgPaint.shader = null

        // Accent status ring
        ringPaint.strokeWidth = (if (dragging) 3f else 2.2f) * density
        ringPaint.color = Color.argb(if (visualState == BubbleVisualState.IDLE) 130 else 235, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawCircle(cx, cy, coreR - ringPaint.strokeWidth / 2f, ringPaint)

        // Signature 5-column minimal dot-wave logo (aizer mark)
        val dotR = 2.4f * density
        val step = 6.2f * density
        val baseHeights = intArrayOf(1, 2, 3, 2, 1)
        for (i in baseHeights.indices) {
            val dx = cx + (i - 2) * step
            val liveExtra = if (visualState == BubbleVisualState.MIC_ACTIVE || visualState == BubbleVisualState.INTERNAL_ACTIVE) {
                (sin(now * 0.012 + i * 0.9) * 0.4f + rmsLevel * 1.1f).toFloat().coerceAtLeast(0f)
            } else 0f
            val h = baseHeights[i] + if (liveExtra > 0.55f && i != 0 && i != 4) 1 else 0
            val dotColor = if (i == 2 && visualState != BubbleVisualState.IDLE) accent else (dyn?.dotMark ?: Color.parseColor("#1E1F24"))
            dotPaint.color = dotColor
            for (r in 0 until h) {
                val dy = cy + (r - (h - 1) / 2f) * step
                canvas.drawCircle(dx, dy, dotR, dotPaint)
            }
        }

        if (visualState == BubbleVisualState.MIC_ACTIVE || visualState == BubbleVisualState.INTERNAL_ACTIVE) {
            postInvalidateDelayed(45L)
        }
    }
}
