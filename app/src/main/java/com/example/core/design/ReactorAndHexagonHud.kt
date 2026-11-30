package com.example.core.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class HexPanelData(
    val id: String,
    val title: String,
    val primaryValue: String,
    val secondaryValue: String,
    val icon: ImageVector,
    val accentColor: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun JarvisReactorOrb(
    statusText: String,
    isActivePulse: Boolean,
    animateReactor: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val infiniteTransition = rememberInfiniteTransition(label = "reactor_pulse")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActivePulse) 5000 else 16000, easing = LinearEasing)
        ),
        label = "reactor_rotation"
    )

    val glowScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reactor_glow"
    )

    val effectiveRotation = if (animateReactor) rotation else 0f
    val effectiveGlow = if (animateReactor) glowScale else 0.92f

    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primary),
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = "JARVIS Central Energy Reactor: $statusText" }
            .testTag("central_reactor_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = minOf(size.width, size.height)
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = minDim * 0.48f

            // Ambient radial energy glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.34f * effectiveGlow),
                        secondary.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerR * 1.15f
                ),
                radius = outerR * 1.15f,
                center = center
            )

            // Outer segmented rotating ring
            rotate(degrees = effectiveRotation, pivot = center) {
                val arcRectSize = Size(outerR * 1.72f, outerR * 1.72f)
                val arcTopLeft = Offset(center.x - arcRectSize.width / 2f, center.y - arcRectSize.height / 2f)
                for (i in 0 until 6) {
                    drawArc(
                        color = primary.copy(alpha = 0.85f),
                        startAngle = i * 60f + 8f,
                        sweepAngle = 44f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcRectSize,
                        style = Stroke(width = minDim * 0.032f, cap = StrokeCap.Round)
                    )
                }
            }

            // Inner counter-rotating ring
            rotate(degrees = -effectiveRotation * 1.4f, pivot = center) {
                val innerRectSize = Size(outerR * 1.24f, outerR * 1.24f)
                val innerTopLeft = Offset(center.x - innerRectSize.width / 2f, center.y - innerRectSize.height / 2f)
                for (i in 0 until 4) {
                    drawArc(
                        color = secondary.copy(alpha = 0.78f),
                        startAngle = i * 90f + 12f,
                        sweepAngle = 66f,
                        useCenter = false,
                        topLeft = innerTopLeft,
                        size = innerRectSize,
                        style = Stroke(width = minDim * 0.022f, cap = StrokeCap.Round)
                    )
                }
            }

            // Solid reactor core disc
            drawCircle(
                color = HudDeepSpace,
                radius = outerR * 0.52f,
                center = center
            )
            drawCircle(
                color = primary.copy(alpha = 0.9f),
                radius = outerR * 0.52f,
                center = center,
                style = Stroke(width = minDim * 0.018f)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = "JARVIS",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                ),
                color = primary,
                maxLines = 1
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Arranges 6 flat-top hexagons seamlessly around a central circular energy reactor.
 * Neighboring hexagons touch flush with zero overlap and zero unwanted gaps on any screen size.
 */
@Composable
fun HoneycombHudDashboard(
    panels: List<HexPanelData>,
    reactorStatusText: String,
    isActivePulse: Boolean,
    animateReactor: Boolean,
    onReactorClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    require(panels.size == 6) { "HoneycombHudDashboard requires exactly 6 hexagon panels." }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }

        // Flat-top 7-cell flower bounding box: width = 5.0 * R, height = 3 * sqrt(3) * R (~5.196 * R)
        val sqrt3 = sqrt(3f)
        val radiusPx = minOf(maxWidthPx / 5.08f, maxHeightPx / (3f * sqrt3 + 0.08f))
            .coerceAtLeast(with(density) { 42.dp.toPx() })

        val hexWidthPx = (2f * radiusPx).roundToInt()
        val hexHeightPx = (sqrt3 * radiusPx).roundToInt()
        val totalWidthPx = (5.0f * radiusPx).roundToInt()
        val totalHeightPx = (3f * sqrt3 * radiusPx).roundToInt()
        val reactorDiameterPx = (sqrt3 * radiusPx * 0.90f).roundToInt()

        val radiusDp: Dp = with(density) { radiusPx.toDp() }
        val compactMode = radiusDp < 66.dp

        Layout(
            content = {
                // Child 0: Central Reactor
                JarvisReactorOrb(
                    statusText = reactorStatusText,
                    isActivePulse = isActivePulse,
                    animateReactor = animateReactor,
                    onClick = onReactorClick
                )
                // Children 1..6: Six Hexagons
                panels.forEach { panel ->
                    HexagonPanelTile(
                        data = panel,
                        compact = compactMode
                    )
                }
            }
        ) { measurables, _ ->
            val reactorPlaceable = measurables[0].measure(
                Constraints.fixed(reactorDiameterPx, reactorDiameterPx)
            )
            val hexPlaceables = measurables.drop(1).map {
                it.measure(Constraints.fixed(hexWidthPx, hexHeightPx))
            }

            val cx = totalWidthPx / 2f
            val cy = totalHeightPx / 2f

            // Exact flat-top honeycomb neighbor offsets (distance = sqrt(3) * R)
            val offsets = listOf(
                Offset(0f, -sqrt3 * radiusPx),                  // 0: Top (AI STATUS)
                Offset(1.5f * radiusPx, -0.5f * sqrt3 * radiusPx), // 1: Top-Right (BATTERY)
                Offset(1.5f * radiusPx, 0.5f * sqrt3 * radiusPx),  // 2: Bottom-Right (CPU/DEVICE)
                Offset(0f, sqrt3 * radiusPx),                   // 3: Bottom (VOICE)
                Offset(-1.5f * radiusPx, 0.5f * sqrt3 * radiusPx), // 4: Bottom-Left (MEMORY)
                Offset(-1.5f * radiusPx, -0.5f * sqrt3 * radiusPx) // 5: Top-Left (SYSTEM)
            )

            layout(totalWidthPx, totalHeightPx) {
                reactorPlaceable.placeRelative(
                    x = (cx - reactorDiameterPx / 2f).roundToInt(),
                    y = (cy - reactorDiameterPx / 2f).roundToInt()
                )
                hexPlaceables.forEachIndexed { index, placeable ->
                    val off = offsets[index]
                    placeable.placeRelative(
                        x = (cx + off.x - hexWidthPx / 2f).roundToInt(),
                        y = (cy + off.y - hexHeightPx / 2f).roundToInt()
                    )
                }
            }
        }
    }
}

@Composable
private fun HexagonPanelTile(
    data: HexPanelData,
    compact: Boolean
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val hexShape = remember { FlatTopHexagonShape() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(hexShape)
            .background(surfaceColor.copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = data.accentColor),
                role = Role.Button,
                onClick = data.onClick
            )
            .semantics {
                contentDescription = "${data.title}: ${data.primaryValue}, ${data.secondaryValue}"
            }
            .testTag(data.testTag),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = buildFlatTopHexagonPath(size.width, size.height, inset = 1.5f)
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        data.accentColor.copy(alpha = 0.16f),
                        HudPanelSurface.copy(alpha = 0.95f)
                    )
                )
            )
            drawPath(
                path = path,
                color = data.accentColor.copy(alpha = 0.72f),
                style = Stroke(width = 2.2f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 6.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = data.icon,
                contentDescription = null,
                tint = data.accentColor,
                modifier = Modifier.size(if (compact) 18.dp else 22.dp)
            )
            Spacer(modifier = Modifier.height(if (compact) 2.dp else 4.dp))
            Text(
                text = data.title,
                style = if (compact) {
                    MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                } else {
                    MaterialTheme.typography.labelSmall
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = data.primaryValue,
                style = if (compact) {
                    MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp)
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (!compact) {
                Text(
                    text = data.secondaryValue,
                    style = MaterialTheme.typography.labelSmall,
                    color = data.accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private class FlatTopHexagonShape : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        return androidx.compose.ui.graphics.Outline.Generic(
            buildFlatTopHexagonPath(size.width, size.height, inset = 0f)
        )
    }
}

private fun buildFlatTopHexagonPath(width: Float, height: Float, inset: Float): Path {
    val cx = width / 2f
    val cy = height / 2f
    val rx = (width / 2f - inset).coerceAtLeast(1f)
    val ry = (height / 2f - inset).coerceAtLeast(1f)
    return Path().apply {
        for (i in 0 until 6) {
            val angleRad = (60.0 * i) * PI / 180.0
            val px = cx + rx * cos(angleRad).toFloat()
            val py = cy + ry * sin(angleRad).toFloat() * (2f / sqrt(3f))
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
}
