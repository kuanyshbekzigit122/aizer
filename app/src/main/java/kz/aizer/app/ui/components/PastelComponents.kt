package kz.aizer.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kz.aizer.app.asr.LanguagePack
import kz.aizer.app.ui.theme.AizerColors

@Composable
fun PastelMeshBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AizerColors.meshBackgroundBrush)
    ) {
        // Subtle dreamy pastel radial blooms like the reference screenshot
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x88BFDDE4), Color.Transparent),
                    center = Offset(size.width * 0.15f, size.height * 0.08f),
                    radius = size.width * 0.9f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x70E9C2E6), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.92f),
                    radius = size.width * 0.95f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x55D5D8F6), Color.Transparent),
                    center = Offset(size.width * 0.25f, size.height * 0.72f),
                    radius = size.width * 0.7f
                )
            )
        }
        content()
    }
}

@Composable
fun FrostedCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    fillColor: Color = AizerColors.GlassFill,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(1.dp, AizerColors.GlassBorder, shape)
            .then(clickMod),
        content = content
    )
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = AizerColors.GlassFillStrong,
    iconTint: Color = AizerColors.Ink,
    size: Dp = 44.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, AizerColors.GlassBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun PillBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    backgroundColor: Color = Color(0x99FFFFFF),
    contentColor: Color = AizerColors.Ink
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .border(0.75.dp, Color(0xB3FFFFFF), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1
        )
    }
}

data class NavTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun FloatingBottomNav(
    items: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = CircleShape, ambientColor = Color(0x1F1E1F24), spotColor = Color(0x1F1E1F24))
            .clip(CircleShape)
            .background(Color(0xEBFFFFFF))
            .border(1.dp, Color.White, CircleShape)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, item ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(if (selected) AizerColors.Ink else Color.Transparent, label = "navBg")
            val tint by animateColorAsState(if (selected) Color.White else AizerColors.InkSoft, label = "navTint")
            Box(
                modifier = Modifier
                    .height(44.dp)
                    .width(if (selected) 68.dp else 54.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(idx) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun PastelMotifWatermark(
    palette: Int,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val color = Color(0x66FFFFFF)
        val cx = size.width * 0.78f
        val cy = size.height * 0.34f
        val r = size.minDimension * 0.48f
        when (palette % 3) {
            0 -> {
                // Bold asterisk / flower shape like card 1
                val barW = r * 0.46f
                val barH = r * 1.9f
                for (angle in listOf(0f, 60f, 120f)) {
                    rotate(angle, pivot = Offset(cx, cy)) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(cx - barW / 2f, cy - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW * 0.3f, barW * 0.3f)
                        )
                    }
                }
            }
            1 -> {
                // 4-point sparkle star like card 2
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                }
                drawPath(path, color)
            }
            else -> {
                // Soft daisy flower like card 3
                val petalR = r * 0.38f
                val offset = r * 0.56f
                for (i in 0 until 6) {
                    val deg = i * 60.0
                    val rad = Math.toRadians(deg)
                    val px = cx + (Math.cos(rad) * offset).toFloat()
                    val py = cy + (Math.sin(rad) * offset).toFloat()
                    drawCircle(color = color, radius = petalR, center = Offset(px, py))
                }
                drawCircle(color = Color(0x99C3E2E6), radius = r * 0.28f, center = Offset(cx, cy))
            }
        }
    }
}

@Composable
fun PastelLanguageCard(
    pack: LanguagePack,
    isInstalled: Boolean,
    isActive: Boolean,
    statusBadge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AizerColors.cardGradient(pack.cardPalette))
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) AizerColors.Ink.copy(alpha = 0.55f) else Color(0xAAFFFFFF),
                shape = shape
            )
            .clickable(onClick = onClick)
    ) {
        PastelMotifWatermark(
            palette = pack.cardPalette,
            modifier = Modifier
                .matchParentSize()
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
                PillBadge(text = "${pack.sizeMb} MB")
                if (statusBadge != null) {
                    PillBadge(
                        text = statusBadge,
                        backgroundColor = if (isActive) AizerColors.Ink else Color(0xA6FFFFFF),
                        contentColor = if (isActive) Color.White else AizerColors.Ink
                    )
                } else if (isInstalled) {
                    PillBadge(text = "Орнатылған")
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = pack.titleKk,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = AizerColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = pack.subtitleKk,
                style = MaterialTheme.typography.bodyMedium,
                color = AizerColors.InkSoft.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
