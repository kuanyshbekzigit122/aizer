package kz.aizer.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kz.aizer.app.data.AizerSettings
import kz.aizer.app.data.AuraTheme
import kz.aizer.app.data.VisualizerPalette
import kz.aizer.app.data.VisualizerPosition
import kz.aizer.app.overlay.DotGridPreview
import kz.aizer.app.ui.components.FrostedCard
import kz.aizer.app.ui.theme.AizerColors
import kotlin.math.roundToInt
import kotlin.math.sin

private data class PreviewDot(val x: Float, val y: Float, val bornMs: Long, val color: Color)

@Composable
fun VisualStudioScreen(
    settings: AizerSettings,
    onUpdate: ((AizerSettings) -> AizerSettings) -> Unit,
    contentPadding: PaddingValues
) {
    val inf = rememberInfiniteTransition(label = "visPreview")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "p"
    )
    val demoBands = remember(phase) {
        FloatArray(18) { i ->
            val v = 0.25f + 0.55f * ((sin(phase * 1.4f + i * 0.52f) + 1f) * 0.5f)
            val env = 0.45f + 0.55f * sin(i * Math.PI.toFloat() / 17f)
            (v * env).coerceIn(0.1f, 0.96f)
        }
    }

    // Interactive drag-to-feel Aura Bubble playground state
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var bubblePos by remember { mutableStateOf(Offset(260f, 150f)) }
    val trail = remember { mutableStateListOf<PreviewDot>() }
    var tick by remember { mutableStateOf(0L) }
    var colorIdx by remember { mutableStateOf(0) }

    val auraColors = when (settings.auraTheme) {
        AuraTheme.PASTEL -> listOf(Color(0xFF83C9E2), Color(0xFFB5B6F3), Color(0xFFE3A6DE), Color(0xFFF5CBB5))
        AuraTheme.OCEAN -> listOf(Color(0xFF61C0E8), Color(0xFF7DD8C9), Color(0xFF92B4F4))
        AuraTheme.LILAC -> listOf(Color(0xFFB49BF5), Color(0xFFE2A4DF), Color(0xFFF5B8CE))
    }

    LaunchedEffect(trail.size) {
        while (trail.isNotEmpty()) {
            val now = System.currentTimeMillis()
            tick = now
            trail.removeAll { now - it.bornMs > 460L }
            delay(16L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Визуал және аура",
            style = MaterialTheme.typography.headlineMedium,
            color = AizerColors.Ink
        )

        // Interactive Aura Bubble Playground
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Көпіршік аурасы", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Сүйреп көріңіз — артынан пастель шлейф қалады",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = settings.auraEnabled,
                        onCheckedChange = { on -> onUpdate { it.copy(auraEnabled = on) } },
                        colors = aizerSwitchColors()
                    )
                }

                Spacer(Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFD6E9EE), Color(0xFFEBEAF7), Color(0xFFF1D4EC))
                            )
                        )
                        .border(1.dp, Color(0xB3FFFFFF), RoundedCornerShape(22.dp))
                        .onSizeChanged {
                            boxSize = it
                            if (bubblePos == Offset(260f, 150f)) {
                                bubblePos = Offset(it.width * 0.5f, it.height * 0.5f)
                            }
                        }
                        .pointerInput(settings.auraEnabled, settings.auraTheme) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                val maxX = (boxSize.width - 56f).coerceAtLeast(56f)
                                val maxY = (boxSize.height - 56f).coerceAtLeast(56f)
                                val nx = (bubblePos.x + drag.x).coerceIn(48f, maxX)
                                val ny = (bubblePos.y + drag.y).coerceIn(48f, maxY)
                                bubblePos = Offset(nx, ny)
                                if (settings.auraEnabled) {
                                    trail.add(
                                        PreviewDot(
                                            x = nx,
                                            y = ny,
                                            bornMs = System.currentTimeMillis(),
                                            color = auraColors[colorIdx % auraColors.size]
                                        )
                                    )
                                    colorIdx++
                                    if (trail.size > 40) trail.removeAt(0)
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val now = tick.takeIf { it > 0 } ?: System.currentTimeMillis()
                        trail.forEach { d ->
                            val life = (1f - (now - d.bornMs) / 460f).coerceIn(0f, 1f)
                            if (life > 0f) {
                                val r = (24f + 34f * life) * (0.6f + 0.5f * settings.auraIntensity)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            d.color.copy(alpha = life * life * 0.58f * settings.auraIntensity),
                                            Color.Transparent
                                        ),
                                        center = Offset(d.x, d.y),
                                        radius = r
                                    ),
                                    radius = r,
                                    center = Offset(d.x, d.y)
                                )
                            }
                        }
                    }

                    // Mini draggable bubble handle
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((bubblePos.x - 26.dp.toPx()).roundToInt(), (bubblePos.y - 26.dp.toPx()).roundToInt()) }
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0xF0FFFFFF))
                            .border(2.dp, AizerColors.SkyActive, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("a", style = MaterialTheme.typography.titleMedium, color = AizerColors.Ink)
                    }
                }

                Spacer(Modifier.height(12.dp))
                ChoicePillRow(
                    options = AuraTheme.entries.map { it to it.labelKk },
                    selected = settings.auraTheme,
                    onSelect = { t -> onUpdate { it.copy(auraTheme = t) } }
                )
            }
        }

        // Dot-Grid Visualizer settings card
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dot-grid аудиовизуализатор", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "TikTok пен Instagram видеосында дауыспен бірге толқиды",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Switch(
                        checked = settings.visualizerEnabled,
                        onCheckedChange = { on -> onUpdate { it.copy(visualizerEnabled = on) } },
                        colors = aizerSwitchColors()
                    )
                }

                // Live preview mirroring the REAL TikTok/IG edge layout:
                // high-contrast obsidian subtitle pill strictly ABOVE the frameless dot-matrix edge!
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF2B2E38), Color(0xFF14161E))
                            )
                        )
                        .padding(top = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 14.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xE60B0D14))
                            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "Бүгін біз жаңа мүмкіндікті тексереміз…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White
                        )
                    }
                    if (settings.visualizerEnabled) {
                        DotGridPreview(
                            levels = demoBands,
                            palette = settings.visualizerPalette,
                            columns = 24,
                            rows = 6,
                            onDark = true,
                            symmetric = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        )
                    } else {
                        Spacer(Modifier.height(10.dp))
                    }
                }

                Text("Қай қолданбада көрсету", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterToggleChip("TikTok", settings.visualizerInTikTok) {
                        onUpdate { s -> s.copy(visualizerInTikTok = !s.visualizerInTikTok) }
                    }
                    FilterToggleChip("Instagram", settings.visualizerInInstagram) {
                        onUpdate { s -> s.copy(visualizerInInstagram = !s.visualizerInInstagram) }
                    }
                    FilterToggleChip("Барлығы", settings.visualizerInAllApps) {
                        onUpdate { s -> s.copy(visualizerInAllApps = !s.visualizerInAllApps) }
                    }
                }

                Text("Экрандағы орны", style = MaterialTheme.typography.labelLarge)
                ChoicePillRow(
                    options = VisualizerPosition.entries.map { it to it.labelKk },
                    selected = settings.visualizerPosition,
                    onSelect = { pos -> onUpdate { it.copy(visualizerPosition = pos) } }
                )

                Text(
                    "Жиектен арақашықтық (${(settings.visualizerOffsetFraction * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = settings.visualizerOffsetFraction,
                    onValueChange = { v -> onUpdate { it.copy(visualizerOffsetFraction = v) } },
                    valueRange = 0.02f..0.28f,
                    colors = aizerSliderColors()
                )

                Text("Түс палитрасы", style = MaterialTheme.typography.labelLarge)
                ChoicePillRow(
                    options = VisualizerPalette.entries.map { it to it.labelKk },
                    selected = settings.visualizerPalette,
                    onSelect = { pal -> onUpdate { it.copy(visualizerPalette = pal) } }
                )
            }
        }

        // Subtitle appearance card
        FrostedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Субтитр көрінісі", style = MaterialTheme.typography.titleMedium)
                Text("Қаріп өлшемі: ${settings.captionFontSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.captionFontSp,
                    onValueChange = { v -> onUpdate { it.copy(captionFontSp = v) } },
                    valueRange = 14f..24f,
                    colors = aizerSliderColors()
                )
                Text("Фон тығыздығы: ${(settings.overlayOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.overlayOpacity,
                    onValueChange = { v -> onUpdate { it.copy(overlayOpacity = v) } },
                    valueRange = 0.50f..0.95f,
                    colors = aizerSliderColors()
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun <T> ChoicePillRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (active) AizerColors.Ink else Color(0xBAFFFFFF))
                    .border(1.dp, if (active) AizerColors.Ink else Color.White, CircleShape)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) Color.White else AizerColors.InkSoft
                )
            }
        }
    }
}

@Composable
private fun FilterToggleChip(label: String, checked: Boolean, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (checked) AizerColors.Ink else Color(0xBAFFFFFF))
            .border(1.dp, if (checked) AizerColors.Ink else Color.White, CircleShape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = if (checked) "$label ✓" else label,
            style = MaterialTheme.typography.labelMedium,
            color = if (checked) Color.White else AizerColors.InkSoft
        )
    }
}

@Composable
internal fun aizerSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = AizerColors.Ink,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = Color(0x401E1F24),
    uncheckedBorderColor = Color.Transparent
)

@Composable
internal fun aizerSliderColors() = SliderDefaults.colors(
    thumbColor = AizerColors.Ink,
    activeTrackColor = AizerColors.Ink,
    inactiveTrackColor = Color(0x281E1F24)
)
