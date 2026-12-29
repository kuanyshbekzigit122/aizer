package kz.aizer.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kz.aizer.app.asr.LanguagePack
import kz.aizer.app.ui.theme.AizerCorners

data class NavTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

/** Full-width standard Material Design 3 NavigationBar with tonal container & pill indicator. */
@Composable
fun M3NavigationBar(
    items: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp
    ) {
        items.forEachIndexed { idx, item ->
            val selected = idx == selectedIndex
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(idx) },
                icon = {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.icon,
                        contentDescription = item.label
                    )
                },
                label = {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

/** Google Pixel / M3 Expressive grouped surface corner helper (24dp outer, 4dp inner). */
fun groupedItemShape(index: Int, count: Int): Shape {
    val outer = AizerCorners.GroupedOuter
    val inner = AizerCorners.GroupedInner
    return when {
        count <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
        index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
        else -> RoundedCornerShape(inner)
    }
}

@Composable
fun M3GroupedSection(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp)
            )
        }
        content()
    }
}

@Composable
fun M3GroupedRow(
    shape: Shape,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable BoxScope.() -> Unit
) {
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(clickMod),
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp,
        content = { Box(content = content) }
    )
}

@Composable
fun M3TonalBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(13.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}

@Composable
fun M3GeometricWatermark(
    palette: Int,
    tint: Color,
    cutoutColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.84f
        val cy = size.height * 0.32f
        val r = size.minDimension * 0.50f
        when (palette % 3) {
            0 -> {
                val barW = r * 0.44f
                val barH = r * 1.85f
                for (angle in listOf(0f, 60f, 120f)) {
                    rotate(angle, pivot = Offset(cx, cy)) {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(cx - barW / 2f, cy - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW * 0.3f, barW * 0.3f)
                        )
                    }
                }
            }
            1 -> {
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                }
                drawPath(path, tint)
            }
            else -> {
                val petalR = r * 0.36f
                val offset = r * 0.54f
                for (i in 0 until 6) {
                    val rad = Math.toRadians(i * 60.0)
                    drawCircle(
                        color = tint,
                        radius = petalR,
                        center = Offset(cx + (Math.cos(rad) * offset).toFloat(), cy + (Math.sin(rad) * offset).toFloat())
                    )
                }
                drawCircle(color = cutoutColor, radius = r * 0.25f, center = Offset(cx, cy))
            }
        }
    }
}

/** Material You tonal language pack card adapting dynamically to wallpaper primary/secondary/tertiary containers. */
@Composable
fun M3LanguageCard(
    pack: LanguagePack,
    isInstalled: Boolean,
    isActive: Boolean,
    statusBadge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (pack.cardPalette % 3) {
        0 -> cs.secondaryContainer to cs.onSecondaryContainer
        1 -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
    val shape = RoundedCornerShape(AizerCorners.GroupedOuter)

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            M3GeometricWatermark(
                palette = pack.cardPalette,
                tint = fg.copy(alpha = 0.08f),
                cutoutColor = bg,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    M3TonalBadge(
                        text = "${pack.sizeMb} MB",
                        containerColor = cs.surface.copy(alpha = 0.65f),
                        contentColor = cs.onSurface
                    )
                    if (statusBadge != null) {
                        M3TonalBadge(
                            text = statusBadge,
                            containerColor = if (isActive) cs.primary else cs.surface.copy(alpha = 0.72f),
                            contentColor = if (isActive) cs.onPrimary else cs.onSurface
                        )
                    } else if (isInstalled) {
                        M3TonalBadge(
                            text = "Орнатылған",
                            containerColor = cs.surface.copy(alpha = 0.65f),
                            contentColor = cs.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = pack.titleKk,
                    style = MaterialTheme.typography.titleLarge,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pack.subtitleKk,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.80f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
