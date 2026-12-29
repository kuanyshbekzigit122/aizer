package kz.aizer.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kz.aizer.app.data.AuraTheme
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Full-screen non-touchable transparent trail canvas shown ONLY while dragging the floating bubble.
 * Renders a dreamy fading pastel aura ribbon + luminous droplets behind the finger.
 * Respects Android 12 untrusted-touch opacity limits (overall alpha <= 0.65f).
 */
class AuraTrailView(context: Context) : View(context) {

    private data class TrailNode(
        val x: Float,
        val y: Float,
        val createdAtMs: Long,
        val baseRadius: Float,
        val color: Int
    )

    private data class Sparkle(
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        val createdAtMs: Long,
        val radius: Float,
        val color: Int
    )

    var auraTheme: AuraTheme = AuraTheme.DYNAMIC
    var dynamicTrailStops: IntArray? = null
    var intensity: Float = 0.78f
    var onIdle: (() -> Unit)? = null

    private val nodes = ArrayDeque<TrailNode>(64)
    private val sparkles = ArrayDeque<Sparkle>(48)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trailLifetimeMs = 420L
    private val sparkleLifetimeMs = 520L
    private var lastX = -1f
    private var lastY = -1f
    private var colorPhase = 0

    private fun paletteColors(): IntArray = when (auraTheme) {
        AuraTheme.DYNAMIC -> dynamicTrailStops?.takeIf { it.size >= 2 } ?: intArrayOf(
            Color.parseColor("#83C9E2"),
            Color.parseColor("#B5B6F3"),
            Color.parseColor("#E3A6DE")
        )
        AuraTheme.PASTEL -> intArrayOf(
            Color.parseColor("#83C9E2"),
            Color.parseColor("#B5B6F3"),
            Color.parseColor("#E3A6DE"),
            Color.parseColor("#F5CBB5")
        )
        AuraTheme.OCEAN -> intArrayOf(
            Color.parseColor("#61C0E8"),
            Color.parseColor("#7DD8C9"),
            Color.parseColor("#92B4F4")
        )
        AuraTheme.LILAC -> intArrayOf(
            Color.parseColor("#B49BF5"),
            Color.parseColor("#E2A4DF"),
            Color.parseColor("#F5B8CE")
        )
    }

    fun emitPoint(screenX: Float, screenY: Float) {
        val now = SystemClock.uptimeMillis()
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val x = screenX - loc[0]
        val y = screenY - loc[1]

        val dist = if (lastX < 0f) 24f else hypot(x - lastX, y - lastY)
        if (dist < 4f) return
        val colors = paletteColors()
        val c = colors[colorPhase % colors.size]
        colorPhase++

        val density = resources.displayMetrics.density
        val r = (24f + dist.coerceAtMost(48f) * 0.45f) * density * (0.65f + 0.55f * intensity)
        nodes.addLast(TrailNode(x, y, now, r, c))
        while (nodes.size > 48) nodes.removeFirst()

        // Delicate floating aura droplets
        if (dist > 10f && sparkles.size < 36) {
            val angle = Random.nextFloat() * Math.PI.toFloat() * 2f
            val speed = (0.25f + Random.nextFloat() * 0.55f) * density
            sparkles.addLast(
                Sparkle(
                    x = x + (Random.nextFloat() - 0.5f) * 18f * density,
                    y = y + (Random.nextFloat() - 0.5f) * 18f * density,
                    vx = kotlin.math.cos(angle) * speed,
                    vy = kotlin.math.sin(angle) * speed,
                    createdAtMs = now,
                    radius = (3f + Random.nextFloat() * 4.5f) * density,
                    color = colors[(colorPhase + 1) % colors.size]
                )
            )
        }

        lastX = x
        lastY = y
        invalidate()
    }

    fun endGesture() {
        lastX = -1f
        lastY = -1f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()

        while (nodes.isNotEmpty() && now - nodes.first().createdAtMs > trailLifetimeMs) {
            nodes.removeFirst()
        }
        while (sparkles.isNotEmpty() && now - sparkles.first().createdAtMs > sparkleLifetimeMs) {
            sparkles.removeFirst()
        }

        // Draw soft radial aura puffs behind the bubble
        for (node in nodes) {
            val age = (now - node.createdAtMs).toFloat() / trailLifetimeMs
            val life = (1f - age).coerceIn(0f, 1f)
            val radius = node.baseRadius * (0.45f + 0.72f * life)
            // Keep max alpha <= 0.62 to stay well within Android 12 untrusted touch threshold
            val alpha = (life * life * 150f * intensity.coerceIn(0.2f, 1f)).toInt().coerceIn(0, 158)
            if (alpha <= 1 || radius <= 2f) continue

            val inner = Color.argb(alpha, Color.red(node.color), Color.green(node.color), Color.blue(node.color))
            val outer = Color.argb(0, Color.red(node.color), Color.green(node.color), Color.blue(node.color))
            paint.shader = RadialGradient(node.x, node.y, radius, inner, outer, Shader.TileMode.CLAMP)
            canvas.drawCircle(node.x, node.y, radius, paint)
        }

        // Draw tiny luminous droplets
        paint.shader = null
        for (sp in sparkles) {
            val age = (now - sp.createdAtMs).toFloat() / sparkleLifetimeMs
            val life = (1f - age).coerceIn(0f, 1f)
            val px = sp.x + sp.vx * (now - sp.createdAtMs) * 0.08f
            val py = sp.y + sp.vy * (now - sp.createdAtMs) * 0.08f
            val alpha = (life * 175f * intensity.coerceIn(0.2f, 1f)).toInt().coerceIn(0, 175)
            paint.color = Color.argb(alpha, Color.red(sp.color), Color.green(sp.color), Color.blue(sp.color))
            canvas.drawCircle(px, py, sp.radius * (0.5f + 0.5f * life), paint)
        }

        if (nodes.isNotEmpty() || sparkles.isNotEmpty()) {
            postInvalidateOnAnimation()
        } else {
            onIdle?.invoke()
        }
    }
}
