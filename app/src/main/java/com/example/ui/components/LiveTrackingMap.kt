package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.data.LocationHelper
import com.example.ui.theme.JetBrainsMono
import java.util.Locale
import kotlin.math.cos

/**
 * Interactive vector live delivery map plotting real GPS rider & customer coordinates
 * with Mercator scaling, curved delivery route, pulsing beacon, pinch-zoom & pan.
 * Works completely out of the box with zero external API keys.
 */
@Composable
fun LiveTrackingMap(
    riderLat: Double?,
    riderLng: Double?,
    customerLat: Double?,
    customerLng: Double?,
    riderName: String,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceBg = MaterialTheme.colorScheme.surfaceVariant
    val cardBg = MaterialTheme.colorScheme.surface
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val inkColor = MaterialTheme.colorScheme.onSurface

    var userZoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val infinite = rememberInfiniteTransition(label = "map_pulse")
    val pulseProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )
    val dashPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 40f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "route_dash"
    )

    val hasRider = riderLat != null && riderLng != null
    val hasCustomer = customerLat != null && customerLng != null

    val distancePair = remember(riderLat, riderLng, customerLat, customerLng) {
        if (hasRider && hasCustomer) {
            val d = LocationHelper.distanceMeters(riderLat!!, riderLng!!, customerLat!!, customerLng!!)
            LocationHelper.formatDistanceAndEta(d)
        } else null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = surfaceBg
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            userZoom = (userZoom * zoom).coerceIn(0.8f, 3.2f)
                            panOffset = Offset(
                                (panOffset.x + pan.x).coerceIn(-280f, 280f),
                                (panOffset.y + pan.y).coerceIn(-280f, 280f)
                            )
                        }
                    }
            ) {
                // Soft warm topographic colony street grid
                drawColonyMapBackdrop(
                    baseColor = surfaceBg,
                    blockColor = cardBg.copy(alpha = 0.72f),
                    roadColor = outlineColor,
                    pan = panOffset,
                    zoom = userZoom
                )

                val center = Offset(size.width / 2f, size.height / 2f)

                val (riderPos, customerPos) = computeProjectedPoints(
                    size = size,
                    center = center,
                    riderLat = riderLat,
                    riderLng = riderLng,
                    customerLat = customerLat,
                    customerLng = customerLng,
                    zoom = userZoom,
                    pan = panOffset
                )

                // Draw route curve when both pins exist
                if (riderPos != null && customerPos != null) {
                    val midX = (riderPos.x + customerPos.x) / 2f
                    val midY = (riderPos.y + customerPos.y) / 2f
                    val ctrlOffset = (customerPos.y - riderPos.y).coerceIn(-90f, 90f)
                    val control = Offset(midX + ctrlOffset * 0.45f, midY - 45f)

                    val routePath = Path().apply {
                        moveTo(riderPos.x, riderPos.y)
                        quadraticTo(control.x, control.y, customerPos.x, customerPos.y)
                    }

                    // Soft glow shadow under route
                    drawPath(
                        path = routePath,
                        color = primary.copy(alpha = 0.2f),
                        style = Stroke(width = 14f, cap = StrokeCap.Round)
                    )
                    // Animated dashed route
                    drawPath(
                        path = routePath,
                        color = primary,
                        style = Stroke(
                            width = 6f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), -dashPhase)
                        )
                    )
                }

                // Customer drop-off pin (Saffron)
                if (customerPos != null) {
                    drawCustomerPin(customerPos, primary, cardBg)
                }

                // Rider live beacon (Emerald)
                if (riderPos != null) {
                    drawRiderBeacon(riderPos, tertiary, cardBg, pulseProgress)
                }

                // Subtle compass badge lines in bottom-right area
                val compassCenter = Offset(size.width - 42.dp.toPx(), size.height - 42.dp.toPx())
                drawCircle(
                    color = cardBg.copy(alpha = 0.85f),
                    radius = 16.dp.toPx(),
                    center = compassCenter
                )
                drawLine(
                    color = primary,
                    start = Offset(compassCenter.x, compassCenter.y - 9.dp.toPx()),
                    end = Offset(compassCenter.x, compassCenter.y + 1.dp.toPx()),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = inkColor.copy(alpha = 0.35f),
                    start = Offset(compassCenter.x, compassCenter.y + 1.dp.toPx()),
                    end = Offset(compassCenter.x, compassCenter.y + 9.dp.toPx()),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
            }

            // Top-left live status badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (hasRider) {
                            LivePulseDot(color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(12.dp))
                            Text(
                                text = "$riderName LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = "Awaiting GPS",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Awaiting Rider GPS",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                distancePair?.let { (dist, eta) ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = "$dist • $eta",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Top-right recenter button (strict 48dp touch target)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                IconButton(
                    onClick = {
                        userZoom = 1f
                        panOffset = Offset.Zero
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = "Recenter live map",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Bottom-left coordinate HUD
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                val coordText = when {
                    hasRider -> String.format(Locale.US, "Rider %.5f, %.5f", riderLat!!, riderLng!!)
                    hasCustomer -> String.format(Locale.US, "Drop %.5f, %.5f", customerLat!!, customerLng!!)
                    else -> "MOJ Workshop & Colony Zone"
                }
                Text(
                    text = coordText,
                    fontFamily = JetBrainsMono,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

private fun DrawScope.drawColonyMapBackdrop(
    baseColor: Color,
    blockColor: Color,
    roadColor: Color,
    pan: Offset,
    zoom: Float,
) {
    drawRect(color = baseColor)

    val step = 76.dp.toPx() * zoom
    val ox = ((pan.x % step) + step) % step
    val oy = ((pan.y % step) + step) % step

    // Stylized city/colony blocks
    var x = -step + ox
    var col = 0
    while (x < size.width + step) {
        var y = -step + oy
        var row = 0
        while (y < size.height + step) {
            if ((col + row) % 3 != 0) {
                drawRoundRect(
                    color = blockColor,
                    topLeft = Offset(x + 10.dp.toPx(), y + 10.dp.toPx()),
                    size = Size((step - 20.dp.toPx()).coerceAtLeast(10f), (step - 20.dp.toPx()).coerceAtLeast(10f)),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }
            y += step
            row++
        }
        x += step
        col++
    }

    // Subtle roads grid
    x = ox
    while (x < size.width) {
        drawLine(
            color = roadColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 2.dp.toPx()
        )
        x += step
    }
    var y = oy
    while (y < size.height) {
        drawLine(
            color = roadColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2.dp.toPx()
        )
        y += step
    }

    // Diagonal main colony avenue
    drawLine(
        color = roadColor.copy(alpha = 0.7f),
        start = Offset(0f, size.height * 0.78f + pan.y * 0.5f),
        end = Offset(size.width, size.height * 0.24f + pan.y * 0.5f),
        strokeWidth = 6.dp.toPx(),
        cap = StrokeCap.Round
    )
}

private fun computeProjectedPoints(
    size: Size,
    center: Offset,
    riderLat: Double?,
    riderLng: Double?,
    customerLat: Double?,
    customerLng: Double?,
    zoom: Float,
    pan: Offset,
): Pair<Offset?, Offset?> {
    val hasRider = riderLat != null && riderLng != null
    val hasCustomer = customerLat != null && customerLng != null

    if (hasRider && hasCustomer) {
        val midLat = (riderLat!! + customerLat!!) / 2.0
        val midLng = (riderLng!! + customerLng!!) / 2.0
        val cosLat = cos(Math.toRadians(midLat)).coerceAtLeast(0.2)

        val dx = (riderLng - customerLng) * cosLat
        val dy = riderLat - customerLat
        val span = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy), 0.0025)
        val scale = (minOf(size.width, size.height) * 0.56f / span.toFloat()) * zoom

        val rPos = Offset(
            center.x + ((riderLng - midLng) * cosLat).toFloat() * scale + pan.x,
            center.y - (riderLat - midLat).toFloat() * scale + pan.y
        )
        val cPos = Offset(
            center.x + ((customerLng - midLng) * cosLat).toFloat() * scale + pan.x,
            center.y - (customerLat - midLat).toFloat() * scale + pan.y
        )
        // If pins are virtually on top of each other, spread visually slightly so both show
        return if ((rPos - cPos).getDistance() < 48f) {
            Offset(center.x - 62f + pan.x, center.y - 26f + pan.y) to
                Offset(center.x + 62f + pan.x, center.y + 26f + pan.y)
        } else {
            rPos to cPos
        }
    }

    if (hasRider) {
        return Offset(center.x + pan.x, center.y + pan.y) to null
    }
    if (hasCustomer) {
        return null to Offset(center.x + pan.x, center.y + pan.y)
    }
    return null to null
}

private fun DrawScope.drawRiderBeacon(
    pos: Offset,
    color: Color,
    innerSurface: Color,
    pulseProgress: Float,
) {
    val maxRadius = 38.dp.toPx()
    drawCircle(
        color = color.copy(alpha = (1f - pulseProgress) * 0.38f),
        radius = 12.dp.toPx() + maxRadius * pulseProgress,
        center = pos
    )
    drawCircle(
        color = innerSurface,
        radius = 15.dp.toPx(),
        center = pos
    )
    drawCircle(
        color = color,
        radius = 11.dp.toPx(),
        center = pos
    )
    drawCircle(
        color = innerSurface,
        radius = 4.dp.toPx(),
        center = pos
    )
}

private fun DrawScope.drawCustomerPin(
    pos: Offset,
    color: Color,
    innerSurface: Color,
) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.14f),
        radius = 10.dp.toPx(),
        center = Offset(pos.x, pos.y + 4.dp.toPx())
    )
    drawCircle(
        color = innerSurface,
        radius = 13.dp.toPx(),
        center = pos
    )
    drawCircle(
        color = color,
        radius = 9.dp.toPx(),
        center = pos
    )
    drawCircle(
        color = innerSurface,
        radius = 3.5.dp.toPx(),
        center = pos
    )
}
