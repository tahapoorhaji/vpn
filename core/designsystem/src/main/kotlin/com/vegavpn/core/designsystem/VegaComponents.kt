package com.vegavpn.core.designsystem

import android.text.BidiFormatter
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.composables.core.Dialog
import com.composables.core.DialogPanel
import com.composables.core.DialogState
import com.composables.core.Scrim
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ServerVerificationState

/**
 * Spacing, shape, and elevation design tokens (Obsidian & Emerald 17-pillar system).
 */
object VegaTokens {
    val SpaceXs = 4.dp
    val SpaceSm = 8.dp
    val SpaceMd = 12.dp
    val SpaceLg = 16.dp
    val SpaceXl = 24.dp

    val RadiusSm = 8.dp
    val RadiusMd = 12.dp
    val RadiusLg = 18.dp
    val RadiusPill = 999.dp

    val MinTouchTarget = 48.dp
    val HairlineWidth = 1.dp
}

/**
 * Obsidian elevated card with crisp 1.dp TitaniumHairline edge stroke.
 * Uses pure surface elevation steps — ZERO real-time RenderEffect blur overhead.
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
    val border = BorderStroke(VegaTokens.HairlineWidth, accentBorder ?: ext.hairline)
    val shape = RoundedCornerShape(VegaTokens.RadiusLg)

    if (onClick != null) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
            onClick = onClick,
        ) {
            Column(modifier = Modifier.padding(VegaTokens.SpaceLg), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = bg,
            border = border,
        ) {
            Column(modifier = Modifier.padding(VegaTokens.SpaceLg), content = content)
        }
    }
}

/**
 * Accessible unstyled Dialog powered by `com.composables:core` (compose-unstyled).
 * No deprecated BottomSheet used anywhere.
 */
@Composable
fun VegaDialog(
    state: DialogState,
    title: String,
    onDismiss: () -> Unit = { state.visible = false },
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    Dialog(state = state, onDismiss = onDismiss) {
        Scrim(
            scrimColor = Color.Black.copy(alpha = 0.68f),
            enter = fadeIn(tween(if (reducedMotion) 0 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 150)),
        )
        DialogPanel(
            modifier = Modifier
                .padding(VegaTokens.SpaceXl)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .border(VegaTokens.HairlineWidth, ext.hairlineHighlight, RoundedCornerShape(VegaTokens.RadiusLg)),
            shape = RoundedCornerShape(VegaTokens.RadiusLg),
            backgroundColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + scaleIn(initialScale = 0.94f),
            exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + scaleOut(targetScale = 0.96f),
            contentPadding = PaddingValues(VegaTokens.SpaceLg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceSm)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

@Composable
fun VegaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.height(VegaTokens.MinTouchTarget),
        shape = RoundedCornerShape(VegaTokens.RadiusMd),
        colors = ButtonDefaults.buttonColors(
            containerColor = VegaColors.EmeraldPulse,
            contentColor = Color(0xFF022C22),
        ),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(VegaTokens.SpaceSm))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun VegaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val ext = LocalVegaColors.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(VegaTokens.MinTouchTarget),
        shape = RoundedCornerShape(VegaTokens.RadiusMd),
        border = BorderStroke(VegaTokens.HairlineWidth, ext.hairlineHighlight),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun VegaStateBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    isWarning: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val accent = when {
        isError -> VegaColors.CrimsonAlert
        isWarning -> VegaColors.AmberCaution
        else -> VegaColors.EmeraldPulse
    }
    val icon = when {
        isError -> VegaIcons.XCircle
        isWarning -> VegaIcons.AlertTriangle
        else -> VegaIcons.CheckCircle
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VegaTokens.RadiusMd))
            .background(accent.copy(alpha = 0.12f))
            .border(VegaTokens.HairlineWidth, accent.copy(alpha = 0.45f), RoundedCornerShape(VegaTokens.RadiusMd))
            .padding(VegaTokens.SpaceMd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(VegaTokens.SpaceSm))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = accent, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(VegaTokens.SpaceSm))
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(VegaTokens.RadiusSm))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun VegaEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val ext = LocalVegaColors.current
    TitaniumCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = VegaTokens.SpaceSm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ext.elevatedSurface)
                    .border(VegaTokens.HairlineWidth, ext.hairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = ext.textMuted, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(VegaTokens.SpaceMd))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(VegaTokens.SpaceMd))
                VegaPrimaryButton(text = actionLabel, onClick = onAction, icon = VegaIcons.Plus)
            }
        }
    }
}

/**
 * Draw-phase GPU skeleton shimmer card with zero recomposition per frame.
 * Automatically pauses when lifecycle < RESUMED or Reduced Motion is enabled.
 */
@Composable
fun VegaSkeletonCard(modifier: Modifier = Modifier, height: Dp = 76.dp) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = !reducedMotion && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val phase = if (animate) {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing)),
            label = "skeletonPhase",
        ).value
    } else {
        0.5f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(VegaTokens.RadiusLg))
            .background(MaterialTheme.colorScheme.surface)
            .border(VegaTokens.HairlineWidth, ext.hairline, RoundedCornerShape(VegaTokens.RadiusLg)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sweepX = size.width * (phase * 1.4f - 0.2f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, ext.hairlineHighlight.copy(alpha = 0.22f), Color.Transparent),
                    start = Offset(sweepX - size.width * 0.3f, 0f),
                    end = Offset(sweepX + size.width * 0.3f, size.height),
                ),
            )
        }
    }
}

/**
 * Zero-allocation Ring-Buffer GPU Canvas Sparkline for live Dashboard speed.
 */
@Composable
fun VegaRingBufferSparkline(
    buffer: FloatArray,
    writeIndex: Int,
    sampleCount: Int,
    strokeColor: Color = VegaColors.EmeraldPulse,
    modifier: Modifier = Modifier,
) {
    val ext = LocalVegaColors.current
    val path = remember { Path() }
    val fillPath = remember { Path() }

    Canvas(modifier = modifier) {
        drawLine(
            color = ext.hairline,
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 1.dp.toPx(),
        )
        if (sampleCount < 2 || buffer.isEmpty()) return@Canvas
        val cap = buffer.size
        var maxVal = 10f
        for (i in 0 until sampleCount) {
            val idx = (writeIndex - sampleCount + i + cap * 2) % cap
            val v = buffer[idx]
            if (v > maxVal) maxVal = v
        }
        val stepX = size.width / (sampleCount - 1).coerceAtLeast(1)
        path.reset()
        fillPath.reset()
        for (i in 0 until sampleCount) {
            val idx = (writeIndex - sampleCount + i + cap * 2) % cap
            val x = i * stepX
            val y = size.height - (buffer[idx] / maxVal) * (size.height * 0.88f) - 2f
            if (i == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(strokeColor.copy(alpha = 0.24f), Color.Transparent),
            ),
        )
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/**
 * Explicit LTR isolation using BidiFormatter + LayoutDirection.Ltr
 * for IPs, ports, URIs, hashes, ciphers, and logs inside Persian RTL layouts.
 */
@Composable
fun LtrIsolated(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        content()
    }
}

fun formatLtrBidi(text: String): String =
    runCatching { BidiFormatter.getInstance(false).unicodeWrap(text) }.getOrDefault(text)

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
            text = formatLtrBidi(text),
            modifier = modifier,
            color = color,
            style = VegaMonoStyle.copy(fontSize = fontSizeSp.sp, fontWeight = fontWeight),
            maxLines = 1,
        )
    }
}

@Composable
fun VerificationStateBadge(
    state: ServerVerificationState,
    label: String,
    modifier: Modifier = Modifier,
) {
    val ext = LocalVegaColors.current
    val color = when (state) {
        ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> VegaColors.EmeraldGlow
        ServerVerificationState.PROTOCOL_VALIDATED -> VegaColors.CyanAccent
        ServerVerificationState.NETWORK_REACHABLE -> VegaColors.AmberCaution
        ServerVerificationState.UNVERIFIED -> ext.textMuted
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(VegaTokens.RadiusSm))
            .background(color.copy(alpha = 0.14f))
            .border(VegaTokens.HairlineWidth, color.copy(alpha = 0.35f), RoundedCornerShape(VegaTokens.RadiusSm))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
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
            .clip(RoundedCornerShape(VegaTokens.RadiusSm))
            .background(badgeColor.copy(alpha = 0.14f))
            .border(VegaTokens.HairlineWidth, badgeColor.copy(alpha = 0.35f), RoundedCornerShape(VegaTokens.RadiusSm))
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
 * Pauses continuous animations immediately when Lifecycle < RESUMED or Reduced Motion is enabled.
 */
@Composable
fun SmartConnectOrb(
    visualState: OrbVisualState,
    statusLabel: String,
    actionHint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 208.dp,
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
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 360, easing = FastOutSlowInEasing),
        label = "orbColor",
    )

    val scale by animateFloatAsState(
        targetValue = if (visualState == OrbVisualState.CONNECTED) 1.03f else 1.0f,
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
                        OrbVisualState.PROBING, OrbVisualState.CONNECTING -> 1250
                        OrbVisualState.CONNECTED -> 4800
                        else -> 7600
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
            initialValue = 0.38f,
            targetValue = 0.88f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orbBreath",
        ).value
    } else {
        0.65f
    }

    val icon = when (visualState) {
        OrbVisualState.CONNECTED -> VegaIcons.ShieldCheck
        OrbVisualState.WARNING -> VegaIcons.AlertTriangle
        OrbVisualState.ERROR -> VegaIcons.ShieldAlert
        OrbVisualState.PROBING, OrbVisualState.CONNECTING -> VegaIcons.Zap
        else -> VegaIcons.Power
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
                haptics.performHapticFeedback(
                    if (visualState == OrbVisualState.ERROR) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                )
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (visualState == OrbVisualState.IDLE) 0.14f else 0.30f * breath),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        if (ext.isDark) VegaColors.SlateElevated else Color.White,
                        if (ext.isDark) VegaColors.CarbonSurface else VegaColors.LightElevated,
                    ),
                ),
                radius = radius * 0.72f,
                center = center,
            )

            drawCircle(
                color = ext.hairline,
                radius = radius * 0.80f,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )

            rotate(degrees = sweepAngle, pivot = center) {
                val arcRadius = radius * 0.80f
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcLen = when (visualState) {
                    OrbVisualState.CONNECTED -> 295f
                    OrbVisualState.PROBING, OrbVisualState.CONNECTING -> 135f
                    OrbVisualState.ERROR -> 95f
                    else -> 68f
                }
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, accentColor, accentColor.copy(alpha = 0.25f)),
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

            drawCircle(
                color = accentColor.copy(alpha = if (visualState == OrbVisualState.CONNECTED) 0.72f else 0.30f),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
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
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                text = actionHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
