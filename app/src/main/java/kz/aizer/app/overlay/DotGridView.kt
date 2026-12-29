package kz.aizer.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import kz.aizer.app.data.VisualizerPalette
import kz.aizer.app.data.VisualizerPosition
import kotlin.math.abs
import kotlin.math.min

/** Palette helper matching aizer's pastel dot-matrix aesthetic. */
object DotGridColors {
    private val pastelStops = intArrayOf(
        Color.parseColor("#61C0E8"), // Luminous sky blue
        Color.parseColor("#7CA8F5"), // Soft azure
        Color.parseColor("#A494F3"), // Periwinkle
        Color.parseColor("#D493E6"), // Lavender pink
        Color.parseColor("#F19EC4"), // Blush rose
        Color.parseColor("#F6C097")  // Warm peach
    )
    private val vibrantStops = intArrayOf(
        Color.parseColor("#00E5FF"),
        Color.parseColor("#3B9BFF"),
        Color.parseColor("#8D5CFF"),
        Color.parseColor("#F252C2"),
        Color.parseColor("#FF6E7F"),
        Color.parseColor("#FFD166")
    )
    private val monoStops = intArrayOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#DCE7F3"),
        Color.parseColor("#B8CCE2")
    )

    fun colorFor(
        columnFraction: Float,
        rowFraction: Float,
        palette: VisualizerPalette,
        dynamicStops: IntArray? = null
    ): Int {
        val stops = when (palette) {
            VisualizerPalette.DYNAMIC -> if (dynamicStops != null && dynamicStops.size >= 2) dynamicStops else pastelStops
            VisualizerPalette.PASTEL -> pastelStops
            VisualizerPalette.VIBRANT -> vibrantStops
            VisualizerPalette.MONO -> monoStops
        }
        val t = (columnFraction * 0.82f + rowFraction * 0.18f).coerceIn(0f, 1f)
        val scaled = t * (stops.size - 1)
        val idx = scaled.toInt().coerceIn(0, stops.size - 2)
        val frac = scaled - idx
        return lerpColor(stops[idx], stops[idx + 1], frac)
    }

    fun lerpColor(c1: Int, c2: Int, t: Float): Int {
        val a = (Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t).toInt()
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t).toInt()
        return Color.argb(a, r, g, b)
    }
}

/**
 * Frameless, edge-to-edge pixel/dot-matrix audio visualizer embedded along the phone edge
 * (bottom, top, or center). Contains NO card box: blooms smoothly out of the screen edge
 * ONLY when speech is actively being recognized, and gently melts away during silence.
 * Always sits inside a separate FLAG_NOT_TOUCHABLE overlay window so TikTok/IG touches pass through.
 */
class DotGridView(
    context: Context,
    private val columns: Int = 26,
    private val rows: Int = 7
) : View(context) {

    var palette: VisualizerPalette = VisualizerPalette.DYNAMIC
        set(value) {
            field = value
            invalidate()
        }

    var dynamicStops: IntArray? = null
        set(value) {
            field = value
            invalidate()
        }

    var position: VisualizerPosition = VisualizerPosition.BOTTOM
        set(value) {
            field = value
            invalidate()
        }

    var alwaysVisiblePreview: Boolean = false

    private val rawLevels = FloatArray(columns)
    private val displayLevels = FloatArray(columns)
    private var speechActive = false
    private var speechPresence = 0f

    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun updateLevels(bands: FloatArray, isSpeechDetected: Boolean) {
        speechActive = isSpeechDetected
        val half = (columns - 1) / 2f
        for (c in 0 until columns) {
            // Center-symmetric mapping: bass/voice core rises cleanly in the middle, shimmering outward
            val distNorm = abs(c - half) / half.coerceAtLeast(1f)
            val srcIdx = (distNorm * (bands.size - 1)).toInt().coerceIn(0, (bands.size - 1).coerceAtLeast(0))
            val energy = if (bands.isEmpty()) 0f else bands[srcIdx].coerceIn(0f, 1f)
            // Arch weighting keeps the matrix shape elegant and grounded
            val arch = 1.0f - 0.36f * distNorm * distNorm
            rawLevels[c] = (energy * arch * 1.18f).coerceIn(0f, 1f)
        }
        postInvalidateOnAnimation()
    }

    fun setSpeechActiveOnly(active: Boolean) {
        speechActive = active
        if (active) postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // Smooth organic fade-in when voice appears, gentle melt-away when silent
        val targetPresence = if (alwaysVisiblePreview || speechActive) 1f else 0f
        speechPresence += (targetPresence - speechPresence) * if (targetPresence > speechPresence) 0.24f else 0.06f
        if (abs(targetPresence - speechPresence) < 0.008f) speechPresence = targetPresence

        if (speechPresence <= 0.01f && !alwaysVisiblePreview) {
            return
        }

        // Smooth bar heights
        var stillAnimating = abs(targetPresence - speechPresence) >= 0.008f
        for (c in 0 until columns) {
            val target = rawLevels[c] * speechPresence
            val prev = displayLevels[c]
            val next = if (target > prev) prev * 0.42f + target * 0.58f else prev * 0.80f + target * 0.20f
            displayLevels[c] = next
            if (next > 0.01f) stillAnimating = true
        }

        // Whisper-soft edge wash (NO solid box/card — seamlessly melts into the screen edge!)
        val washAlpha = (72f * speechPresence).toInt().coerceIn(0, 72)
        if (washAlpha > 2) {
            val yStart = when (position) {
                VisualizerPosition.BOTTOM -> height.toFloat()
                VisualizerPosition.TOP -> 0f
                VisualizerPosition.CENTER -> height * 0.5f
            }
            val yEnd = when (position) {
                VisualizerPosition.BOTTOM -> 0f
                VisualizerPosition.TOP -> height.toFloat()
                VisualizerPosition.CENTER -> 0f
            }
            washPaint.shader = LinearGradient(
                0f, yStart, 0f, yEnd,
                Color.argb(washAlpha, 12, 14, 22),
                Color.argb(0, 12, 14, 22),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), washPaint)
            washPaint.shader = null
        }

        val cellW = width.toFloat() / columns
        val cellH = height.toFloat() / rows
        val baseRadius = min(cellW, cellH) * 0.36f

        for (c in 0 until columns) {
            val level = displayLevels[c].coerceIn(0f, 1f)
            val colFrac = if (columns > 1) c.toFloat() / (columns - 1) else 0f
            val cx = cellW * (c + 0.5f)
            // Keep a very faint baseline row glowing while speech is present so the matrix feels alive
            val minBaseline = 0.14f * speechPresence
            val litRows = (level * rows).coerceAtLeast(minBaseline * rows)

            for (r in 0 until rows) {
                val rowFrac = if (rows > 1) r.toFloat() / (rows - 1) else 0f
                val intensity = (litRows - r).coerceIn(0f, 1f)
                if (intensity <= 0.03f) {
                    // Subtle faint ghost dots ONLY near the edge when speech is active
                    if (r <= 2 && speechPresence > 0.15f) {
                        val ghostAlpha = ((1f - r / 3.5f) * 44f * speechPresence).toInt().coerceIn(0, 44)
                        dotPaint.color = Color.argb(ghostAlpha, 255, 255, 255)
                        val cy = rowCenterY(r, cellH)
                        canvas.drawCircle(cx, cy, baseRadius * 0.72f, dotPaint)
                    }
                    continue
                }

                val cy = rowCenterY(r, cellH)
                val baseColor = DotGridColors.colorFor(colFrac, rowFrac, palette, dynamicStops)
                val finalAlpha = ((115f + 140f * intensity) * speechPresence).toInt().coerceIn(0, 255)

                // Soft luminous bloom halo on bright dots
                if (intensity > 0.35f) {
                    glowPaint.color = Color.argb(
                        (76f * intensity * speechPresence).toInt().coerceIn(0, 82),
                        Color.red(baseColor),
                        Color.green(baseColor),
                        Color.blue(baseColor)
                    )
                    canvas.drawCircle(cx, cy, baseRadius * 1.65f, glowPaint)
                }

                dotPaint.color = Color.argb(
                    finalAlpha,
                    Color.red(baseColor),
                    Color.green(baseColor),
                    Color.blue(baseColor)
                )
                val dotR = baseRadius * (0.78f + 0.28f * intensity)
                canvas.drawCircle(cx, cy, dotR, dotPaint)
            }
        }

        if (stillAnimating || speechActive) {
            postInvalidateOnAnimation()
        }
    }

    private fun rowCenterY(r: Int, cellH: Float): Float = when (position) {
        VisualizerPosition.BOTTOM -> height - cellH * (r + 0.5f)
        VisualizerPosition.TOP -> cellH * (r + 0.5f)
        VisualizerPosition.CENTER -> {
            // Mirror symmetrically around midline
            val offset = (r - (rows - 1) / 2f) * cellH
            height * 0.5f + offset
        }
    }
}

/** Compose version of the same edge-embedded Dot-Grid visualizer for Home and Visual Studio previews. */
@Composable
fun DotGridPreview(
    levels: FloatArray,
    palette: VisualizerPalette,
    modifier: Modifier = Modifier,
    columns: Int = 22,
    rows: Int = 6,
    onDark: Boolean = false,
    symmetric: Boolean = false,
    dynamicStops: IntArray? = null,
    idleColor: androidx.compose.ui.graphics.Color? = null
) {
    Canvas(modifier = modifier) {
        val cellW = size.width / columns
        val cellH = size.height / rows
        val radius = min(cellW, cellH) * 0.35f
        val idle = idleColor ?: if (onDark) {
            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f)
        } else {
            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f)
        }
        val half = (columns - 1) / 2f
        for (c in 0 until columns) {
            val idx = if (symmetric) {
                val distNorm = abs(c - half) / half.coerceAtLeast(1f)
                (distNorm * (levels.size - 1)).toInt().coerceIn(0, (levels.size - 1).coerceAtLeast(0))
            } else {
                ((c.toFloat() / columns) * levels.size).toInt().coerceIn(0, (levels.size - 1).coerceAtLeast(0))
            }
            val raw = if (levels.isEmpty()) 0f else levels[idx].coerceIn(0f, 1f)
            val arch = if (symmetric) {
                val d = abs(c - half) / half.coerceAtLeast(1f)
                1f - 0.34f * d * d
            } else 1f
            val litRows = (raw * arch * rows).coerceIn(0f, rows.toFloat())
            val cx = cellW * (c + 0.5f)
            val colFrac = if (columns > 1) c.toFloat() / (columns - 1) else 0f
            for (r in 0 until rows) {
                val cy = size.height - cellH * (r + 0.5f)
                val rowIntensity = (litRows - r).coerceIn(0f, 1f)
                if (rowIntensity <= 0.04f) {
                    if (!onDark || r <= 2) {
                        drawCircle(color = idle, radius = radius * 0.85f, center = Offset(cx, cy))
                    }
                } else {
                    val rowFrac = if (rows > 1) r.toFloat() / (rows - 1) else 0f
                    val colInt = DotGridColors.colorFor(colFrac, rowFrac, palette, dynamicStops)
                    val color = androidx.compose.ui.graphics.Color(colInt)
                    if (rowIntensity > 0.38f) {
                        drawCircle(
                            color = color.copy(alpha = 0.25f * rowIntensity),
                            radius = radius * 1.6f,
                            center = Offset(cx, cy)
                        )
                    }
                    drawCircle(
                        color = color.copy(alpha = 0.48f + 0.52f * rowIntensity),
                        radius = radius * (0.82f + 0.22f * rowIntensity),
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}
