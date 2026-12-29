package kz.aizer.app.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Resolves live Material You (Android 12+ wallpaper-derived) tonal colors for WindowManager Views
 * outside Compose (FloatingBubbleView, AuraTrailView, DotGridView).
 * Falls back cleanly to aizer's signature pastel palette on Android 10–11.
 */
object DynamicOverlayPalette {

    data class Colors(
        val primary: Int,
        val primarySoft: Int,
        val secondary: Int,
        val tertiary: Int,
        val surfaceBubble: Int,
        val surfaceRingIdle: Int,
        val dotMark: Int,
        val trailStops: IntArray,
        val dotStops: IntArray
    )

    fun resolve(context: Context): Colors {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dynamic = runCatching {
                val a1 = ContextCompat.getColor(context, android.R.color.system_accent1_400)
                val a1Bright = ContextCompat.getColor(context, android.R.color.system_accent1_200)
                val a2 = ContextCompat.getColor(context, android.R.color.system_accent2_300)
                val a3 = ContextCompat.getColor(context, android.R.color.system_accent3_300)
                val a3Bright = ContextCompat.getColor(context, android.R.color.system_accent3_200)
                val surf = if (isDark) {
                    ContextCompat.getColor(context, android.R.color.system_neutral1_800)
                } else {
                    ContextCompat.getColor(context, android.R.color.system_neutral1_50)
                }
                val onSurf = if (isDark) {
                    ContextCompat.getColor(context, android.R.color.system_neutral1_100)
                } else {
                    ContextCompat.getColor(context, android.R.color.system_neutral1_900)
                }
                val idleRing = if (isDark) {
                    ContextCompat.getColor(context, android.R.color.system_neutral2_500)
                } else {
                    ContextCompat.getColor(context, android.R.color.system_neutral2_400)
                }
                Colors(
                    primary = a1,
                    primarySoft = a1Bright,
                    secondary = a2,
                    tertiary = a3,
                    surfaceBubble = Color.argb(242, Color.red(surf), Color.green(surf), Color.blue(surf)),
                    surfaceRingIdle = idleRing,
                    dotMark = onSurf,
                    trailStops = intArrayOf(a1Bright, a2, a3Bright, a3),
                    dotStops = intArrayOf(a1Bright, a1, a2, a3, a3Bright)
                )
            }.getOrNull()
            if (dynamic != null) return dynamic
        }

        // Android 10–11 fallback palette
        val c1 = Color.parseColor("#61C0E8")
        val c2 = Color.parseColor("#9B9CE8")
        val c3 = Color.parseColor("#E3A6DE")
        val c4 = Color.parseColor("#F5CBB5")
        return Colors(
            primary = Color.parseColor("#33617A"),
            primarySoft = c1,
            secondary = c2,
            tertiary = c3,
            surfaceBubble = if (isDark) Color.argb(242, 39, 42, 47) else Color.argb(242, 244, 247, 251),
            surfaceRingIdle = Color.parseColor("#8A90A0"),
            dotMark = if (isDark) Color.parseColor("#E1E2E8") else Color.parseColor("#191C20"),
            trailStops = intArrayOf(c1, c2, c3, c4),
            dotStops = intArrayOf(c1, Color.parseColor("#7CA8F5"), c2, c3, c4)
        )
    }
}
