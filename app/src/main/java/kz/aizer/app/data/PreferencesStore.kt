package kz.aizer.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kz.aizer.app.asr.ModelCatalog

enum class AppThemeMode(val labelKk: String) {
    SYSTEM("Жүйелік"),
    LIGHT("Жарық"),
    DARK("Қараңғы")
}

enum class AsrSpeedMode(val labelKk: String, val beam: Int, val lowCpu: Int, val batchFrames: Int) {
    /** Greedy everywhere + 10s EOU window + 240 ms batching: fastest response on mid-range phones. */
    FAST("Жылдам", beam = 1, lowCpu = 1, batchFrames = 6),
    /** Greedy live updates + beam=2 sentence commits + 10s EOU window + 160 ms batching. */
    BALANCED("Баланс", beam = 2, lowCpu = 1, batchFrames = 4),
    /** Full beam=4 re-decodes & 30s EOU window (highest accuracy, heaviest CPU). */
    ACCURATE("Дәл", beam = 4, lowCpu = 0, batchFrames = 4)
}

enum class AudioSourceMode(val labelKk: String) {
    MIC("Мик"),
    INTERNAL("Видео")
}

enum class VisualizerPosition(val labelKk: String) {
    BOTTOM("Төмен"),
    CENTER("Орта"),
    TOP("Жоғары")
}

enum class VisualizerPalette(val labelKk: String) {
    DYNAMIC("Обой"),
    PASTEL("Пастель"),
    VIBRANT("Түрлі-түсті"),
    MONO("Моно")
}

enum class AuraTheme(val labelKk: String) {
    DYNAMIC("Обой"),
    PASTEL("Пастель"),
    OCEAN("Көгілдір"),
    LILAC("Лаванда")
}

data class AizerSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val speedMode: AsrSpeedMode = AsrSpeedMode.BALANCED,
    val defaultAudioSource: AudioSourceMode = AudioSourceMode.MIC,
    val autoLanguageSwitch: Boolean = true,
    val activePackId: String = ModelCatalog.DEFAULT_PACK_ID,
    val pinnedPackId: String? = null,
    val auraEnabled: Boolean = true,
    val auraTheme: AuraTheme = AuraTheme.DYNAMIC,
    val auraIntensity: Float = 0.78f,
    val visualizerEnabled: Boolean = true,
    val visualizerInTikTok: Boolean = true,
    val visualizerInInstagram: Boolean = true,
    val visualizerInAllApps: Boolean = false,
    val visualizerPosition: VisualizerPosition = VisualizerPosition.BOTTOM,
    val visualizerOffsetFraction: Float = 0.08f,
    val visualizerPalette: VisualizerPalette = VisualizerPalette.DYNAMIC,
    val captionFontSp: Float = 17f,
    val overlayOpacity: Float = 0.88f,
    val autoCollapseSeconds: Float = 10f,
    val cleanVideoMode: Boolean = true,
    val dailyUpdateNotifications: Boolean = true,
    val updateSourceUrl: String = DEFAULT_UPDATE_SOURCE
) {
    companion object {
        const val DEFAULT_UPDATE_SOURCE = "kuanyshbekzigit122/aizer"
    }
}

private val Context.aizerDataStore by preferencesDataStore(name = "aizer_settings")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SPEED_MODE = stringPreferencesKey("speed_mode")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val AUTO_LANG = booleanPreferencesKey("auto_lang")
        val ACTIVE_PACK = stringPreferencesKey("active_pack")
        val PINNED_PACK = stringPreferencesKey("pinned_pack")
        val AURA_ENABLED = booleanPreferencesKey("aura_enabled")
        val AURA_THEME = stringPreferencesKey("aura_theme")
        val AURA_INTENSITY = floatPreferencesKey("aura_intensity")
        val VIS_ENABLED = booleanPreferencesKey("vis_enabled")
        val VIS_TIKTOK = booleanPreferencesKey("vis_tiktok")
        val VIS_INSTAGRAM = booleanPreferencesKey("vis_instagram")
        val VIS_ALL = booleanPreferencesKey("vis_all")
        val VIS_POS = stringPreferencesKey("vis_pos")
        val VIS_OFFSET = floatPreferencesKey("vis_offset")
        val VIS_PALETTE = stringPreferencesKey("vis_palette")
        val FONT_SP = floatPreferencesKey("font_sp")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val AUTO_COLLAPSE = floatPreferencesKey("auto_collapse")
        val CLEAN_VIDEO_MODE = booleanPreferencesKey("clean_video_mode")
        val DAILY_UPDATE_NOTIFS = booleanPreferencesKey("daily_update_notifs")
        val UPDATE_SOURCE_URL = stringPreferencesKey("update_source_url")
    }

    private fun readFrom(p: androidx.datastore.preferences.core.Preferences): AizerSettings = AizerSettings(
        themeMode = p[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.SYSTEM,
        dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
        speedMode = p[Keys.SPEED_MODE]?.let { runCatching { AsrSpeedMode.valueOf(it) }.getOrNull() }
            ?: AsrSpeedMode.BALANCED,
        defaultAudioSource = p[Keys.AUDIO_SOURCE]?.let { runCatching { AudioSourceMode.valueOf(it) }.getOrNull() }
            ?: AudioSourceMode.MIC,
        autoLanguageSwitch = p[Keys.AUTO_LANG] ?: true,
        activePackId = p[Keys.ACTIVE_PACK] ?: ModelCatalog.DEFAULT_PACK_ID,
        pinnedPackId = p[Keys.PINNED_PACK]?.takeIf { it.isNotBlank() },
        auraEnabled = p[Keys.AURA_ENABLED] ?: true,
        auraTheme = p[Keys.AURA_THEME]?.let { runCatching { AuraTheme.valueOf(it) }.getOrNull() }
            ?: AuraTheme.DYNAMIC,
        auraIntensity = p[Keys.AURA_INTENSITY] ?: 0.78f,
        visualizerEnabled = p[Keys.VIS_ENABLED] ?: true,
        visualizerInTikTok = p[Keys.VIS_TIKTOK] ?: true,
        visualizerInInstagram = p[Keys.VIS_INSTAGRAM] ?: true,
        visualizerInAllApps = p[Keys.VIS_ALL] ?: false,
        visualizerPosition = p[Keys.VIS_POS]?.let { runCatching { VisualizerPosition.valueOf(it) }.getOrNull() }
            ?: VisualizerPosition.BOTTOM,
        visualizerOffsetFraction = p[Keys.VIS_OFFSET] ?: 0.08f,
        visualizerPalette = p[Keys.VIS_PALETTE]?.let { runCatching { VisualizerPalette.valueOf(it) }.getOrNull() }
            ?: VisualizerPalette.DYNAMIC,
        captionFontSp = p[Keys.FONT_SP] ?: 17f,
        overlayOpacity = p[Keys.OVERLAY_OPACITY] ?: 0.88f,
        autoCollapseSeconds = p[Keys.AUTO_COLLAPSE] ?: 10f,
        cleanVideoMode = p[Keys.CLEAN_VIDEO_MODE] ?: true,
        dailyUpdateNotifications = p[Keys.DAILY_UPDATE_NOTIFS] ?: true,
        updateSourceUrl = p[Keys.UPDATE_SOURCE_URL]?.takeIf { it.isNotBlank() } ?: AizerSettings.DEFAULT_UPDATE_SOURCE
    )

    val settingsFlow: Flow<AizerSettings> = context.aizerDataStore.data.map { readFrom(it) }

    suspend fun update(transform: (AizerSettings) -> AizerSettings) {
        context.aizerDataStore.edit { p ->
            val next = transform(readFrom(p))
            p[Keys.THEME_MODE] = next.themeMode.name
            p[Keys.DYNAMIC_COLOR] = next.dynamicColor
            p[Keys.SPEED_MODE] = next.speedMode.name
            p[Keys.AUDIO_SOURCE] = next.defaultAudioSource.name
            p[Keys.AUTO_LANG] = next.autoLanguageSwitch
            p[Keys.ACTIVE_PACK] = next.activePackId
            if (next.pinnedPackId == null) p.remove(Keys.PINNED_PACK) else p[Keys.PINNED_PACK] = next.pinnedPackId
            p[Keys.AURA_ENABLED] = next.auraEnabled
            p[Keys.AURA_THEME] = next.auraTheme.name
            p[Keys.AURA_INTENSITY] = next.auraIntensity
            p[Keys.VIS_ENABLED] = next.visualizerEnabled
            p[Keys.VIS_TIKTOK] = next.visualizerInTikTok
            p[Keys.VIS_INSTAGRAM] = next.visualizerInInstagram
            p[Keys.VIS_ALL] = next.visualizerInAllApps
            p[Keys.VIS_POS] = next.visualizerPosition.name
            p[Keys.VIS_OFFSET] = next.visualizerOffsetFraction
            p[Keys.VIS_PALETTE] = next.visualizerPalette.name
            p[Keys.FONT_SP] = next.captionFontSp
            p[Keys.OVERLAY_OPACITY] = next.overlayOpacity
            p[Keys.AUTO_COLLAPSE] = next.autoCollapseSeconds
            p[Keys.CLEAN_VIDEO_MODE] = next.cleanVideoMode
            p[Keys.DAILY_UPDATE_NOTIFS] = next.dailyUpdateNotifications
            p[Keys.UPDATE_SOURCE_URL] = next.updateSourceUrl
        }
    }
}
