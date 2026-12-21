package com.vegavpn.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.vegavpn.core.model.EngineId

/**
 * Obsidian elevated card with crisp 1.dp TitaniumHairline edge stroke.
 * Uses pure surface elevation steps — zero real-time blur overhead.
 */
@Composable
fun TitaniumCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalVegaColors.current
    val bg = if (elevated) ext.elevatedSurface else MaterialTheme.colorScheme.surface
    val border = BorderStroke(1.dp, accentBorder ?: ext.hairline)
    val shape = RoundedCornerShape(18.dp)

    if (onClick != null) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
            onClick = onClick,
        ) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
        ) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    }
}

/**
 * Explicit LTR isolation wrapper for IPs, ports, URIs, hashes, and logs inside Persian RTL layouts.
 */
@Composable
fun LtrIsolated(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        content()
    }
}

@Composable
fun MonoMetricText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSizeSp: Float = 13f,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    LtrIsolated {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            style = VegaMonoStyle.copy(fontSize = fontSizeSp.sp, fontWeight = fontWeight),
            maxLines = 1,
        )
    }
}

@Composable
fun EngineBadge(
    engineId: EngineId,
    modifier: Modifier = Modifier,
) {
    val badgeColor = when (engineId) {
        EngineId.SING_BOX -> VegaColors.EmeraldPulse
        EngineId.XRAY -> VegaColors.CyanAccent
        EngineId.OPENVPN3 -> VegaColors.AmberCaution
        EngineId.WIREGUARD -> Color(0xFF38BDF8)
        EngineId.AMNEZIAWG -> Color(0xFFA78BFA)
        EngineId.ARMAN_VPN -> Color(0xFFFB7185)
        EngineId.MTPROTO -> Color(0xFF60A5FA)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(badgeColor.copy(alpha = 0.14f))
            .border(1.dp, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(badgeColor),
        )
        Spacer(Modifier.width(5.dp))
        LtrIsolated {
            Text(
                text = engineId.shortLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = badgeColor,
                maxLines = 1,
            )
        }
    }
}

enum class OrbVisualState {
    IDLE,
    PROBING,
    CONNECTING,
    CONNECTED,
    WARNING,
    ERROR,
}

/**
 * Hero Smart Connect Orb drawn purely on GPU Canvas with draw-phase animation.
 * Automatically pauses continuous animations when Lifecycle < RESUMED or Reduced Motion is active.
 */
@Composable
fun SmartConnectOrb(
    visualState: OrbVisualState,
    statusLabel: String,
    actionHint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 204.dp,
) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animateActive = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val haptics = LocalHapticFeedback.current

    val accentColor by animateColorAsState(
        targetValue = when (visualState) {
            OrbVisualState.IDLE -> ext.hairlineHighlight
            OrbVisualState.PROBING -> VegaColors.CyanAccent
            OrbVisualState.CONNECTING -> VegaColors.EmeraldGlow
            OrbVisualState.CONNECTED -> VegaColors.EmeraldPulse
            OrbVisualState.WARNING -> VegaColors.AmberCaution
            OrbVisualState.ERROR -> VegaColors.CrimsonAlert
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "orbColor",
    )

    val scale by animateFloatAsState(
        targetValue = if (visualState == OrbVisualState.CONNECTED) 1.02f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "orbScale",
    )

    val infinite = rememberInfiniteTransition(label = "orbInfinite")
    val sweepAngle = if (animateActive) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (visualState) {
                        OrbVisualState.PROBING, OrbVisualState.CONNECTING -> 1400
                        OrbVisualState.CONNECTED -> 4800
                        else -> 7200
                    },
                    easing = LinearEasing,
                ),
            ),
            label = "orbSweep",
        ).value
    } else {
        0f
    }
    val breath = if (animateActive) {
        infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orbBreath",
        ).value
    } else {
        0.6f
    }

    val icon = when (visualState) {
        OrbVisualState.CONNECTED -> Icons.Rounded.Shield
        OrbVisualState.WARNING -> Icons.Rounded.Warning
        OrbVisualState.PROBING, OrbVisualState.CONNECTING -> Icons.Rounded.Bolt
        else -> Icons.Rounded.PowerSettingsNew
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .semantics {
                contentDescription = "$statusLabel. $actionHint"
            }
            .clickable(role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        // Draw-phase GPU Canvas rings + radial glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Outer ambient gradient halo (single static radial shader, zero RenderEffect blur)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (visualState == OrbVisualState.IDLE) 0.14f else 0.28f * breath),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // Inner obsidian disc
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        VegaColors.SlateElevated,
                        VegaColors.CarbonSurface,
                    ),
                ),
                radius = radius * 0.72f,
                center = center,
            )

            // Static metallic hairline track
            drawCircle(
                color = ext.hairline,
                radius = radius * 0.80f,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )

            // Animated orbital sweep arc (draw phase only)
            rotate(degrees = sweepAngle, pivot = center) {
                val arcRadius = radius * 0.80f
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcLen = when (visualState) {
                    OrbVisualState.CONNECTED -> 290f
                    OrbVisualState.PROBING, OrbVisualState.CONNECTING -> 125f
                    OrbVisualState.ERROR -> 90f
                    else -> 65f
                }
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, accentColor, accentColor.copy(alpha = 0.2f)),
                        center = center,
                    ),
                    startAngle = 0f,
                    sweepAngle = arcLen,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Inner emerald rim when connected
            drawCircle(
                color = accentColor.copy(alpha = if (visualState == OrbVisualState.CONNECTED) 0.65f else 0.28f),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (visualState == OrbVisualState.IDLE) MaterialTheme.colorScheme.onSurface else accentColor,
                modifier = Modifier.size(38.dp),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                text = actionHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
