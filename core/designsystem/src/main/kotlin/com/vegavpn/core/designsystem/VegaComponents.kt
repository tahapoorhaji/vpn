package com.vegavpn.core.designsystem

import android.graphics.RuntimeShader
import android.os.Build
import android.text.BidiFormatter
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.composeunstyled.DialogState
import com.composeunstyled.UnstyledDialog
import com.composeunstyled.UnstyledDialogPanel
import com.composeunstyled.UnstyledScrim
import com.composeunstyled.UnstyledTab
import com.composeunstyled.UnstyledTabGroup
import com.composeunstyled.UnstyledTabList
import com.dokar.sonner.Toast
import com.dokar.sonner.ToastType
import com.dokar.sonner.Toaster
import com.dokar.sonner.ToasterState
import com.dokar.sonner.rememberToasterState
import com.valentinilk.shimmer.ShimmerBounds
import com.valentinilk.shimmer.rememberShimmer
import com.valentinilk.shimmer.shimmer
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ServerVerificationState

/**
 * Spacing, shape, and elevation design tokens (Obsidian & Emerald V2 single source of truth).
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
    val HairlineWidth = 0.75.dp
}

/**
 * Unified press-scale spring micro-interaction for all interactive VEGA controls.
 */
fun Modifier.vegaPressScale(
    enabled: Boolean = true,
    targetScale: Float = 0.96f,
    interactionSource: MutableInteractionSource? = null,
): Modifier = composed {
    if (!enabled || LocalVegaReducedMotion.current) return@composed this
    val src = interactionSource ?: return@composed this
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = VegaMotion.snappy,
        label = "vegaPressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * RTL-aware smooth GPU fading edges for horizontal scroll containers (`ScrollState`).
 * Uses `CompositingStrategy.Offscreen` + `BlendMode.DstIn` so content gracefully dissolves
 * into ANY background surface without harsh clipping.
 */
fun Modifier.vegaHorizontalFadingEdges(
    scrollState: ScrollState,
    edgeWidth: Dp = 24.dp,
): Modifier = composed {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fadeStart = scrollState.canScrollBackward
    val fadeEnd = scrollState.canScrollForward
    if (!fadeStart && !fadeEnd) return@composed this
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val edgePx = edgeWidth.toPx().coerceAtMost(size.width / 2f)
            if (edgePx <= 0f) return@drawWithContent
            val fadeLeft = if (isRtl) fadeEnd else fadeStart
            val fadeRight = if (isRtl) fadeStart else fadeEnd
            if (fadeLeft) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black,
                        startX = 0f,
                        endX = edgePx,
                    ),
                    size = Size(edgePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (fadeRight) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        startX = size.width - edgePx,
                        endX = size.width,
                    ),
                    topLeft = Offset(size.width - edgePx, 0f),
                    size = Size(edgePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Smooth GPU fading edges for vertical `ScrollState` containers.
 */
fun Modifier.vegaVerticalFadingEdges(
    scrollState: ScrollState,
    edgeHeight: Dp = 20.dp,
): Modifier = composed {
    val fadeTop = scrollState.canScrollBackward
    val fadeBottom = scrollState.canScrollForward
    if (!fadeTop && !fadeBottom) return@composed this
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val edgePx = edgeHeight.toPx().coerceAtMost(size.height / 2f)
            if (edgePx <= 0f) return@drawWithContent
            if (fadeTop) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black,
                        startY = 0f,
                        endY = edgePx,
                    ),
                    size = Size(size.width, edgePx),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (fadeBottom) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        startY = size.height - edgePx,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - edgePx),
                    size = Size(size.width, edgePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Smooth GPU fading edges for vertical `LazyListState` lists.
 */
fun Modifier.vegaFadingEdges(
    listState: LazyListState,
    edgeHeight: Dp = 20.dp,
): Modifier = composed {
    val fadeTop = listState.canScrollBackward
    val fadeBottom = listState.canScrollForward
    if (!fadeTop && !fadeBottom) return@composed this
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val edgePx = edgeHeight.toPx().coerceAtMost(size.height / 2f)
            if (edgePx <= 0f) return@drawWithContent
            if (fadeTop) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black,
                        startY = 0f,
                        endY = edgePx,
                    ),
                    size = Size(size.width, edgePx),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (fadeBottom) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        startY = size.height - edgePx,
                        endY = size.height,
                    ),
                    topLeft = Offset(0f, size.height - edgePx),
                    size = Size(size.width, edgePx),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Animated numeric/metric counter with smooth vertical slide + fade transition.
 * Automatically degrades to instant swap when Reduced Motion is active.
 */
@Composable
fun VegaAnimatedCounter(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontSizeSp: Float = 12f,
    fontWeight: FontWeight = FontWeight.SemiBold,
) {
    val reducedMotion = LocalVegaReducedMotion.current
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(160))) togetherWith
                    (slideOutVertically(tween(140)) { -it / 2 } + fadeOut(tween(120)))
            }
        },
        modifier = modifier,
        label = "vegaCounter",
    ) { value ->
        MonoMetricText(
            text = value,
            color = color,
            fontSizeSp = fontSizeSp,
            fontWeight = fontWeight,
        )
    }
}

/**
 * Global CompositionLocal providing the unified Sonner-backed Obsidian Toast controller.
 */
val LocalVegaToaster = staticCompositionLocalOf<ToasterState?> { null }

@Composable
fun rememberVegaToasterState(): ToasterState = rememberToasterState()

@Composable
fun VegaToastHost(
    toaster: ToasterState,
    modifier: Modifier = Modifier,
) {
    val ext = LocalVegaColors.current
    Toaster(
        state = toaster,
        modifier = modifier,
        alignment = Alignment.BottomCenter,
        darkTheme = ext.isDark,
        containerPadding = PaddingValues(horizontal = VegaTokens.SpaceLg, vertical = 14.dp),
        border = { toast ->
            val accent = when (toast.type) {
                ToastType.Success -> VegaColors.EmeraldPulse
                ToastType.Warning -> VegaColors.AmberCaution
                ToastType.Error -> VegaColors.CrimsonAlert
                else -> ext.hairlineHighlight
            }
            BorderStroke(VegaTokens.HairlineWidth, accent.copy(alpha = 0.55f))
        },
        background = { _ -> SolidColor(MaterialTheme.colorScheme.surface) },
        contentColor = { _ -> MaterialTheme.colorScheme.onSurface },
        shape = { _ -> VegaShapes.button },
    )
}

fun ToasterState.showVegaToast(
    message: String,
    type: ToastType = ToastType.Normal,
) {
    show(Toast(message = message, type = type))
}

/**
 * Unified Obsidian screen container with consistent background & padding.
 */
@Composable
fun VegaScreenScaffold(
    modifier: Modifier = Modifier,
    floatingActionButton: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
        if (floatingActionButton != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(VegaTokens.SpaceLg),
            ) {
                floatingActionButton()
            }
        }
    }
}

@Composable
fun VegaSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (icon != null) {
                Icon(icon, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(VegaTokens.SpaceSm))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

/**
 * Clean Material You tonal continuous-squircle card (`surfaceContainer` / `surfaceContainerHigh`).
 * Relies on soft tonal contrast + subtle border strictly when highlighted — zero fake glass noise.
 */
@Composable
fun TitaniumCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    hero: Boolean = false,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalVegaColors.current
    val bg = if (elevated) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer
    val border = when {
        accentBorder != null -> BorderStroke(1.dp, accentBorder.copy(alpha = 0.55f))
        hero -> BorderStroke(VegaTokens.HairlineWidth, ext.accent.copy(alpha = 0.32f))
        else -> null
    }
    val shape = VegaShapes.card
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current

    if (onClick != null) {
        Surface(
            modifier = modifier.vegaPressScale(interactionSource = interaction),
            shape = shape,
            color = bg,
            border = border,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            interactionSource = interaction,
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
 * Arman-inspired calm, minimalist Inset Grouped Squircle Container.
 */
@Composable
fun VegaGroupedSection(
    title: String,
    modifier: Modifier = Modifier,
    accentDot: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalVegaColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, bottom = 8.dp),
        ) {
            if (accentDot) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(ext.accent),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = ext.textMuted,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = VegaShapes.container,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun VegaInsetDivider(startPadding: Dp = 16.dp) {
    val ext = LocalVegaColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding)
            .height(0.5.dp)
            .background(ext.hairline),
    )
}

@Composable
fun VegaCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    accentBorder: Color? = null,
    expanded: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reducedMotion = LocalVegaReducedMotion.current
    TitaniumCard(
        modifier = modifier,
        elevated = elevated,
        accentBorder = accentBorder,
        onClick = onClick,
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = if (reducedMotion) fadeIn(tween(0)) else expandVertically() + fadeIn(),
            exit = if (reducedMotion) fadeOut(tween(0)) else shrinkVertically() + fadeOut(),
        ) {
            Column(content = content)
        }
    }
}

/**
 * Canonical single-source-of-truth row component for lists, hub menus, settings,
 * history, vault entries, and diagnostics across ALL 15 screens.
 */
@Composable
fun VegaListItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    ltrMeta: String? = null,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = VegaColors.EmeraldPulse,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val ext = LocalVegaColors.current
    TitaniumCard(
        modifier = modifier.fillMaxWidth(),
        accentBorder = accentBorder,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(VegaShapes.chip)
                        .background(leadingTint.copy(alpha = 0.12f))
                        .border(VegaTokens.HairlineWidth, leadingTint.copy(alpha = 0.25f), VegaShapes.chip),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(leadingIcon, null, tint = leadingTint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(VegaTokens.SpaceMd))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textMuted,
                        textAlign = TextAlign.Start,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!ltrMeta.isNullOrBlank()) {
                    LtrIsolated {
                        MonoMetricText(ltrMeta, color = ext.textMuted, fontSizeSp = 11f)
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(VegaTokens.SpaceSm))
                Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
            }
        }
    }
}

/**
 * Accessible unstyled Dialog powered by `com.composeunstyled` (zero deprecated APIs).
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
    UnstyledDialog(state = state, onDismiss = onDismiss) {
        UnstyledScrim(
            scrimColor = Color.Black.copy(alpha = 0.70f),
            enter = fadeIn(tween(if (reducedMotion) 0 else 200)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 150)),
        )
        UnstyledDialogPanel(
            modifier = Modifier
                .padding(VegaTokens.SpaceXl)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .border(VegaTokens.HairlineWidth, ext.heroBorderBrush(), VegaShapes.dialog),
            shape = VegaShapes.dialog,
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

/**
 * Accessible modal sheet anchored to bottom using UnstyledDialog (NO deprecated BottomSheet).
 */
@Composable
fun VegaModalSheet(
    state: DialogState,
    title: String,
    onDismiss: () -> Unit = { state.visible = false },
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    UnstyledDialog(state = state, onDismiss = onDismiss) {
        UnstyledScrim(
            scrimColor = Color.Black.copy(alpha = 0.72f),
            enter = fadeIn(tween(if (reducedMotion) 0 else 180)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 140)),
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            UnstyledDialogPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 540.dp)
                    .border(
                        VegaTokens.HairlineWidth,
                        ext.heroBorderBrush(),
                        VegaShapes.sheet,
                    ),
                shape = VegaShapes.sheet,
                backgroundColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                enter = if (reducedMotion) fadeIn(tween(0)) else slideInVertically { it / 2 } + fadeIn(tween(180)),
                exit = if (reducedMotion) fadeOut(tween(0)) else slideOutVertically { it / 2 } + fadeOut(tween(140)),
                contentPadding = PaddingValues(VegaTokens.SpaceLg),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceSm)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(VegaTokens.RadiusPill))
                            .background(ext.hairlineHighlight),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    content()
                }
            }
        }
    }
}

/**
 * Unified segmented tab bar powered by `com.composeunstyled.UnstyledTabGroup`.
 */
@Composable
fun VegaTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalVegaColors.current
    val haptics = LocalHapticFeedback.current
    val keys = remember(tabs) { tabs.indices.map { "tab_$it" } }
    val selectedKey = keys.getOrElse(selectedIndex) { keys.firstOrNull().orEmpty() }
    UnstyledTabGroup(
        selectedTab = selectedKey,
        tabs = keys,
        modifier = modifier.fillMaxWidth(),
    ) {
        UnstyledTabList(
            modifier = Modifier.fillMaxWidth(),
            shape = VegaShapes.button,
            backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { idx, label ->
                val isSelected = idx == selectedIndex
                UnstyledTab(
                    key = keys[idx],
                    selected = isSelected,
                    onSelected = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(idx)
                    },
                    modifier = Modifier.weight(1f),
                    shape = VegaShapes.chip,
                    backgroundColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Helper to copy plain text to clipboard safely across all APIs using Android ClipboardManager
 * (avoids deprecated Compose `LocalClipboardManager`).
 */
fun copyTextToClipboard(context: android.content.Context, label: String, text: String) {
    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
    cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
}

/**
 * Helper to read plain text from clipboard safely across all APIs without deprecated Compose APIs.
 */
fun readTextFromClipboard(context: android.content.Context): String {
    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
    return cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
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
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = VegaShapes.button,
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .defaultMinSize(minHeight = VegaTokens.MinTouchTarget)
            .vegaPressScale(enabled = enabled, interactionSource = interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = VegaTokens.SpaceLg, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(VegaTokens.SpaceSm))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = VegaShapes.button,
        color = if (enabled) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
        contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else ext.textMuted,
        modifier = modifier
            .defaultMinSize(minHeight = VegaTokens.MinTouchTarget)
            .vegaPressScale(enabled = enabled, interactionSource = interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun VegaDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = VegaShapes.button,
        color = VegaColors.CrimsonAlert.copy(alpha = if (enabled) 0.16f else 0.08f),
        contentColor = VegaColors.CrimsonAlert,
        border = BorderStroke(VegaTokens.HairlineWidth, VegaColors.CrimsonAlert.copy(alpha = if (enabled) 0.55f else 0.25f)),
        modifier = modifier
            .defaultMinSize(minHeight = VegaTokens.MinTouchTarget)
            .vegaPressScale(enabled = enabled, interactionSource = interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun VegaTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = VegaColors.EmeraldGlow,
    icon: ImageVector? = null,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .clip(VegaShapes.chip)
            .clickable(role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

@Composable
fun VegaIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 40.dp,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .vegaPressScale(targetScale = 0.90f, interactionSource = interaction)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
fun VegaFloatingActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interaction,
        shape = VegaShapes.button,
        color = VegaColors.EmeraldPulse,
        contentColor = Color(0xFF022419),
        border = BorderStroke(VegaTokens.HairlineWidth, VegaColors.EmeraldGlow.copy(alpha = 0.50f)),
        modifier = modifier
            .size(56.dp)
            .vegaPressScale(targetScale = 0.93f, interactionSource = interaction),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(24.dp))
        }
    }
}

/**
 * Custom Obsidian & Emerald animated Switch (zero raw Material 3 Switch).
 */
@Composable
fun VegaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val ext = LocalVegaColors.current
    val haptics = LocalHapticFeedback.current
    val reducedMotion = LocalVegaReducedMotion.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) VegaColors.EmeraldPulse else ext.elevatedSurface,
        animationSpec = VegaMotion.durationSpec(reducedMotion, 180),
        label = "vegaSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = 700f, dampingRatio = 0.78f),
        label = "vegaSwitchThumb",
    )
    val borderColor = if (checked) ext.accent.copy(alpha = 0.5f) else ext.hairlineHighlight

    Box(
        modifier = modifier
            .width(50.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(if (enabled) trackColor else trackColor.copy(alpha = 0.4f))
            .border(VegaTokens.HairlineWidth, borderColor, CircleShape)
            .clickable(enabled = enabled, role = Role.Switch) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else MaterialTheme.colorScheme.onSurfaceVariant),
        )
    }
}

/**
 * Custom Obsidian & Emerald FilterChip (zero raw Material 3 FilterChip).
 */
@Composable
fun VegaFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val ext = LocalVegaColors.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val border = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else Color.Transparent
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interaction,
        shape = VegaShapes.chip,
        color = bg,
        border = if (selected) BorderStroke(VegaTokens.HairlineWidth, border) else null,
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .vegaPressScale(targetScale = 0.95f, interactionSource = interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = contentColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

/**
 * Unified Obsidian text field (zero raw Material 3 OutlinedTextField).
 */
@Composable
fun VegaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onTrailingClick: (() -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    monospace: Boolean = false,
) {
    val ext = LocalVegaColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ext.textMuted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        val textStyle = (if (monospace) VegaMonoStyle else MaterialTheme.typography.bodyMedium)
            .copy(color = MaterialTheme.colorScheme.onSurface)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = textStyle,
            visualTransformation = visualTransformation,
            cursorBrush = SolidColor(VegaColors.EmeraldPulse),
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(VegaShapes.button)
                        .background(ext.elevatedSurface)
                        .border(VegaTokens.HairlineWidth, ext.hairlineHighlight.copy(alpha = 0.7f), VegaShapes.button)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leadingIcon != null) {
                        Icon(leadingIcon, null, tint = ext.textMuted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = ext.textMuted,
                                maxLines = maxLines,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                    if (trailingIcon != null) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            trailingIcon,
                            null,
                            tint = ext.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .then(if (onTrailingClick != null) Modifier.clickable(onClick = onTrailingClick) else Modifier),
                        )
                    }
                }
            },
        )
    }
}

@Composable
fun VegaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    VegaTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = placeholder,
        leadingIcon = VegaIcons.Search,
        trailingIcon = if (query.isNotEmpty()) VegaIcons.Close else null,
        onTrailingClick = { onQueryChange("") },
        singleLine = true,
        modifier = modifier,
    )
}

@Composable
fun VegaSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
) {
    val ext = LocalVegaColors.current
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = VegaColors.EmeraldPulse,
            activeTrackColor = VegaColors.EmeraldPulse,
            inactiveTrackColor = ext.hairlineHighlight,
        ),
    )
}

@Composable
fun VegaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = VegaColors.EmeraldPulse,
) {
    val ext = LocalVegaColors.current
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(VegaTokens.RadiusPill)),
        color = color,
        trackColor = ext.elevatedSurface,
    )
}

@Composable
fun VegaSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = VegaColors.EmeraldPulse,
        strokeWidth = 2.dp,
    )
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
            .clip(VegaShapes.button)
            .background(accent.copy(alpha = 0.12f))
            .border(VegaTokens.HairlineWidth, accent.copy(alpha = 0.45f), VegaShapes.button)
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
                    .clip(VegaShapes.chip)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun VegaErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) = VegaStateBanner(
    message = message,
    isError = true,
    modifier = modifier,
    actionLabel = actionLabel,
    onAction = onAction,
)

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
 * Synchronized GPU skeleton shimmer powered by `com.valentinilk.shimmer:compose-shimmer:1.5.0`.
 * Auto-disabled when Reduced Motion is enabled or Lifecycle < RESUMED.
 */
@Composable
fun VegaSkeletonCard(modifier: Modifier = Modifier, height: Dp = 76.dp) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animate = !reducedMotion && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val shimmerMod = if (animate) {
        val shimmerInstance = rememberShimmer(shimmerBounds = ShimmerBounds.Window)
        Modifier.shimmer(shimmerInstance)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(VegaShapes.card)
            .background(MaterialTheme.colorScheme.surface)
            .border(VegaTokens.HairlineWidth, ext.hairline, VegaShapes.card)
            .then(shimmerMod),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ext.elevatedSurface.copy(alpha = 0.35f)),
        )
    }
}

@Composable
fun VegaSkeletonRow(modifier: Modifier = Modifier) =
    VegaSkeletonCard(modifier = modifier, height = 62.dp)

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
            overflow = TextOverflow.Ellipsis,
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
            .clip(VegaShapes.chip)
            .background(color.copy(alpha = 0.14f))
            .border(VegaTokens.HairlineWidth, color.copy(alpha = 0.35f), VegaShapes.chip)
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
    val ext = LocalVegaColors.current
    val badgeColor = when (engineId) {
        EngineId.SING_BOX, EngineId.XRAY, EngineId.WIREGUARD, EngineId.AMNEZIAWG -> ext.glow
        EngineId.OPENVPN3, EngineId.ARMAN_VPN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .clip(VegaShapes.chip)
            .background(badgeColor.copy(alpha = 0.14f))
            .border(VegaTokens.HairlineWidth, badgeColor.copy(alpha = 0.35f), VegaShapes.chip)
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

/**
 * Full 7-state Hero Smart Connect Orb choreography.
 */
enum class OrbVisualState {
    IDLE,
    PROBING,
    CONNECTING,
    VERIFYING,
    CONNECTED,
    RECONNECTING,
    ERROR,
}

private const val ORB_AGSL_SRC = """
uniform float2 uResolution;
uniform float uTime;
uniform half4 uAccent;
half4 main(float2 fragCoord) {
    float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
    float d = length(uv);
    float ring = smoothstep(0.49, 0.36, d) * smoothstep(0.18, 0.36, d);
    float wave = 0.5 + 0.5 * sin(atan(uv.y, uv.x) * 3.0 + uTime * 2.2);
    float a = ring * wave * 0.22;
    return half4(uAccent.rgb * a, a);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createOrbShaderBrush(accent: Color, time: Float, size: Size): ShaderBrush? = runCatching {
    val shader = RuntimeShader(ORB_AGSL_SRC)
    shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
    shader.setFloatUniform("uTime", time)
    shader.setColorUniform("uAccent", android.graphics.Color.argb(255, (accent.red * 255).toInt(), (accent.green * 255).toInt(), (accent.blue * 255).toInt()))
    ShaderBrush(shader)
}.getOrNull()

/**
 * Hero Smart Connect Orb drawn purely on GPU Canvas with 7-state draw-phase choreography,
 * subtle optional API 33+ AGSL RuntimeShader ring glow, vector fallback on API 26–32,
 * and automatic pause when Lifecycle < RESUMED or Reduced Motion is enabled.
 */
@Composable
fun SmartConnectOrb(
    visualState: OrbVisualState,
    statusLabel: String,
    actionHint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 216.dp,
) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val animateActive = !reducedMotion && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }

    val isConnected = visualState == OrbVisualState.CONNECTED
    val isBusy = visualState == OrbVisualState.PROBING ||
        visualState == OrbVisualState.CONNECTING ||
        visualState == OrbVisualState.VERIFYING ||
        visualState == OrbVisualState.RECONNECTING
    val isIdle = visualState == OrbVisualState.IDLE
    val isError = visualState == OrbVisualState.ERROR

    val accentColor by animateColorAsState(
        targetValue = when (visualState) {
            OrbVisualState.IDLE -> if (ext.isDark) Color(0xFF4B5B55) else Color(0xFF8AA096)
            OrbVisualState.PROBING, OrbVisualState.CONNECTING, OrbVisualState.VERIFYING -> Color(0xFF2DD4BF)
            OrbVisualState.CONNECTED -> Color(0xFF10B981)
            OrbVisualState.RECONNECTING -> Color(0xFFE5B567)
            OrbVisualState.ERROR -> ext.danger
        },
        animationSpec = VegaMotion.durationSpec(reducedMotion, 420),
        label = "orbColor",
    )

    val discTopColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF10B981)
            isError && ext.isDark -> Color(0xFF2A1516)
            isBusy && ext.isDark -> Color(0xFF132624)
            ext.isDark -> Color(0xFF1B2320)
            else -> Color(0xFFFFFFFF)
        },
        animationSpec = VegaMotion.durationSpec(reducedMotion, 450),
        label = "orbDiscTop",
    )
    val discBottomColor by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF059669)
            isError && ext.isDark -> Color(0xFF1C1011)
            isBusy && ext.isDark -> Color(0xFF0E1B1A)
            ext.isDark -> Color(0xFF121816)
            else -> Color(0xFFEDF4F0)
        },
        animationSpec = VegaMotion.durationSpec(reducedMotion, 450),
        label = "orbDiscBottom",
    )
    val foregroundOnDisc by animateColorAsState(
        targetValue = when {
            isConnected -> Color.White
            isError -> ext.danger
            isBusy -> Color(0xFF5EEAD4)
            ext.isDark -> Color(0xFFF4FAF7)
            else -> Color(0xFF0E1914)
        },
        animationSpec = VegaMotion.durationSpec(reducedMotion, 320),
        label = "orbFg",
    )

    val scale by animateFloatAsState(
        targetValue = when (visualState) {
            OrbVisualState.CONNECTED -> 1.04f
            OrbVisualState.VERIFYING -> 1.018f
            else -> 1.0f
        },
        animationSpec = VegaMotion.smooth,
        label = "orbScale",
    )

    val infinite = rememberInfiniteTransition(label = "orbInfinite")
    val phase = if (animateActive) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2.0).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (visualState) {
                        OrbVisualState.CONNECTING, OrbVisualState.PROBING, OrbVisualState.VERIFYING -> 2400
                        OrbVisualState.CONNECTED -> 5200
                        OrbVisualState.RECONNECTING -> 3000
                        else -> 7600
                    },
                    easing = LinearEasing,
                ),
            ),
            label = "orbWavePhase",
        ).value
    } else {
        0.9f
    }
    val sweepAngle = if (animateActive) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when (visualState) {
                        OrbVisualState.CONNECTING -> 1050
                        OrbVisualState.PROBING, OrbVisualState.VERIFYING -> 1400
                        OrbVisualState.RECONNECTING -> 2000
                        OrbVisualState.CONNECTED -> 6800
                        else -> 11000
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
            initialValue = 0.45f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "orbBreath",
        ).value
    } else {
        0.68f
    }

    val icon = when (visualState) {
        OrbVisualState.CONNECTED -> VegaIcons.ShieldCheck
        OrbVisualState.RECONNECTING -> VegaIcons.Refresh
        OrbVisualState.ERROR -> VegaIcons.ShieldAlert
        OrbVisualState.PROBING, OrbVisualState.CONNECTING, OrbVisualState.VERIFYING -> VegaIcons.Zap
        OrbVisualState.IDLE -> VegaIcons.Power
    }

    val wavePath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(size),
        contentAlignment = Alignment.Center,
    ) {
        // Silky Arman-inspired layered flowing wave lines flanking the circular Connect Button
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val center = Offset(w / 2f, h / 2f)
            val isActive = visualState == OrbVisualState.CONNECTED
            val isBusy = visualState == OrbVisualState.PROBING ||
                visualState == OrbVisualState.CONNECTING ||
                visualState == OrbVisualState.VERIFYING ||
                visualState == OrbVisualState.RECONNECTING
            val baseAmp = when {
                visualState == OrbVisualState.ERROR -> 3.dp.toPx()
                isBusy -> 16.dp.toPx()
                isActive -> 12.dp.toPx()
                else -> 8.dp.toPx()
            }
            val waveAlpha = when {
                visualState == OrbVisualState.ERROR -> 0.18f
                isActive -> 0.34f
                isBusy -> 0.32f
                else -> 0.16f
            }
            val waveBrush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.18f to accentColor.copy(alpha = waveAlpha),
                    0.50f to accentColor.copy(alpha = waveAlpha * 1.15f),
                    0.82f to accentColor.copy(alpha = waveAlpha),
                    1.0f to Color.Transparent,
                ),
            )
            val waveBrushSoft = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.22f to accentColor.copy(alpha = waveAlpha * 0.55f),
                    0.50f to accentColor.copy(alpha = waveAlpha * 0.65f),
                    0.78f to accentColor.copy(alpha = waveAlpha * 0.55f),
                    1.0f to Color.Transparent,
                ),
            )
            val steps = 48
            val dx = w / steps
            for (layer in 0 until 4) {
                val freq = 1.6f + layer * 0.48f
                val layerAmp = baseAmp * (1f - layer * 0.16f)
                val layerOffset = (layer - 1.5f) * 9.dp.toPx()
                val layerPhase = phase * (if (layer % 2 == 0) 1f else -1f) + layer * 1.15f
                wavePath.reset()
                for (i in 0..steps) {
                    val x = i * dx
                    val norm = (i.toFloat() / steps)
                    val envelope = kotlin.math.sin(norm * Math.PI).toFloat()
                    val y = center.y + layerOffset +
                        kotlin.math.sin(norm * Math.PI * 2.0 * freq + layerPhase).toFloat() * layerAmp * envelope
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                drawPath(
                    path = wavePath,
                    brush = if (layer < 2) waveBrush else waveBrushSoft,
                    style = Stroke(width = if (layer == 0) 1.6.dp.toPx() else 1.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }

        // Sleek circular Connect Button centered over the flowing waves
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .vegaPressScale(targetScale = 0.955f, interactionSource = interaction)
                .clip(CircleShape)
                .semantics {
                    contentDescription = "$statusLabel. $actionHint"
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                ) {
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
                            accentColor.copy(
                                alpha = when {
                                    isConnected -> 0.42f * breath
                                    isIdle -> 0.04f
                                    isBusy -> 0.28f * breath
                                    else -> 0.22f
                                },
                            ),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )

                // Distinct state-driven circular connect button (neutral slate idle vs radiant emerald connected)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(discTopColor, discBottomColor),
                    ),
                    radius = radius * 0.72f,
                    center = center,
                )

                // Calm structural outer ring
                drawCircle(
                    color = if (isIdle) Color(0xFF3A4641) else accentColor.copy(alpha = 0.26f),
                    radius = radius * 0.80f,
                    center = center,
                    style = Stroke(width = if (isConnected) 2.dp.toPx() else 1.5.dp.toPx()),
                )

                // Smooth progress/status arc
                if (visualState != OrbVisualState.IDLE) {
                    rotate(degrees = sweepAngle, pivot = center) {
                        val arcRadius = radius * 0.80f
                        val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                        val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                        val arcLen = when (visualState) {
                            OrbVisualState.CONNECTED -> 320f
                            OrbVisualState.VERIFYING -> 210f
                            OrbVisualState.CONNECTING -> 140f
                            OrbVisualState.PROBING -> 115f
                            OrbVisualState.RECONNECTING -> 160f
                            OrbVisualState.ERROR -> 360f
                            OrbVisualState.IDLE -> 0f
                        }
                        drawArc(
                            brush = if (visualState == OrbVisualState.CONNECTED || visualState == OrbVisualState.ERROR) {
                                SolidColor(accentColor.copy(alpha = if (visualState == OrbVisualState.CONNECTED) 0.82f else 0.65f))
                            } else {
                                Brush.sweepGradient(
                                    colors = listOf(Color.Transparent, accentColor, accentColor.copy(alpha = 0.2f)),
                                    center = center,
                                )
                            },
                            startAngle = 0f,
                            sweepAngle = arcLen,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                // Crisp inner button rim
                drawCircle(
                    color = if (visualState == OrbVisualState.IDLE) {
                        ext.hairlineHighlight.copy(alpha = 0.8f)
                    } else {
                        accentColor.copy(alpha = if (visualState == OrbVisualState.CONNECTED) 0.68f else 0.35f)
                    },
                    radius = radius * 0.72f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 22.dp),
            ) {
                AnimatedContent(
                    targetState = icon,
                    label = "orbIcon",
                ) { ic ->
                    Icon(
                        imageVector = ic,
                        contentDescription = null,
                        tint = foregroundOnDisc,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isConnected) Color.White else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = actionHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isConnected) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
