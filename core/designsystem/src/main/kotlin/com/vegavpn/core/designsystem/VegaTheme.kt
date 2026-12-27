package com.vegavpn.core.designsystem

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material You (Material 3 Expressive) Obsidian-Emerald Tonal System.
 * Clean tonal surface hierarchy, luminous emerald primary, optional Android 12+ Dynamic Color.
 */
object VegaColors {
    // Material You Dark Tonal Surfaces (Default)
    val ObsidianVoid = Color(0xFF0B0F0D)
    val CarbonSurface = Color(0xFF101613)
    val SlateElevated = Color(0xFF131A17)
    val GraphiteRaised = Color(0xFF1B2420)
    val SurfaceHighest = Color(0xFF232E29)

    // Primary Brand Accent (Luminous Emerald)
    val EmeraldPulse = Color(0xFF10B981)
    val EmeraldGlow = Color(0xFF34D399)
    val EmeraldDeep = Color(0xFF0D3B2C)

    // Backwards-compatible token aliases unified to Emerald
    val OceanCyan = EmeraldPulse
    val OceanGlow = EmeraldGlow
    val OceanDeep = EmeraldDeep

    // Dedicated status color for active/verified Connected state
    val ConnectedGreen = Color(0xFF34D399)
    val ConnectedGreenDeep = Color(0xFF0D3B2C)

    val AmberCaution = Color(0xFF9CB2A8)
    val CrimsonAlert = Color(0xFFF87171)
    val CyanAccent = Color(0xFF2DD4BF)
    val IndigoAccent = Color(0xFF6EE7B7)

    // Soft Material You tonal outlines
    val TitaniumHairline = Color(0xFF23312B)
    val TitaniumHighlight = Color(0xFF31443C)

    val TextPrimary = Color(0xFFE8F3EE)
    val TextSecondary = Color(0xFF9CB2A8)
    val TextMuted = Color(0xFF7D958A)

    // Clean Alabaster-Mint Light Mode Tonal Surfaces
    val LightCanvas = Color(0xFFF4FBF7)
    val LightSurface = Color(0xFFE6F1EC)
    val LightElevated = Color(0xFFDFECE6)
    val LightSurfaceLowest = Color(0xFFFFFFFF)
    val LightSurfaceHigh = Color(0xFFD6E6DF)
    val LightHairline = Color(0xFFBDD2C8)
    val LightTextPrimary = Color(0xFF0E1914)
    val LightTextSecondary = Color(0xFF445C52)
    val LightTextMuted = Color(0xFF5D766B)
    val LightAccent = Color(0xFF059669)
    val LightConnected = Color(0xFF047857)
}

/**
 * Zero-dependency, JDK 17 compatible G2-continuous smooth-corner Squircle shape.
 *
 * @param smoothing 0f = circular arc (k = 0.5523), 0.48f = Apple-style squircle, 1f = max superellipse.
 */
@Immutable
class VegaSquircleShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    val smoothing: Float = 0.48f,
) : CornerBasedShape(
    topStart = topStart,
    topEnd = topEnd,
    bottomEnd = bottomEnd,
    bottomStart = bottomStart,
) {
    constructor(radius: Dp, smoothing: Float = 0.48f) : this(
        topStart = CornerSize(radius),
        topEnd = CornerSize(radius),
        bottomEnd = CornerSize(radius),
        bottomStart = CornerSize(radius),
        smoothing = smoothing,
    )

    constructor(
        topStart: Dp = 0.dp,
        topEnd: Dp = 0.dp,
        bottomEnd: Dp = 0.dp,
        bottomStart: Dp = 0.dp,
        smoothing: Float = 0.48f,
    ) : this(
        topStart = CornerSize(topStart),
        topEnd = CornerSize(topEnd),
        bottomEnd = CornerSize(bottomEnd),
        bottomStart = CornerSize(bottomStart),
        smoothing = smoothing,
    )

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): CornerBasedShape = VegaSquircleShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        smoothing = smoothing,
    )

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val maxR = size.minDimension / 2f
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val tl = (if (isRtl) topEnd else topStart).coerceIn(0f, maxR)
        val tr = (if (isRtl) topStart else topEnd).coerceIn(0f, maxR)
        val br = (if (isRtl) bottomStart else bottomEnd).coerceIn(0f, maxR)
        val bl = (if (isRtl) bottomEnd else bottomStart).coerceIn(0f, maxR)
        val handleFactor = 0.44771525f * (1f - smoothing.coerceIn(0f, 1f))
        val w = size.width
        val h = size.height

        val path = Path().apply {
            moveTo(tl, 0f)
            lineTo(w - tr, 0f)
            cubicTo(w - tr * handleFactor, 0f, w, tr * handleFactor, w, tr)
            lineTo(w, h - br)
            cubicTo(w, h - br * handleFactor, w - br * handleFactor, h, w - br, h)
            lineTo(bl, h)
            cubicTo(bl * handleFactor, h, 0f, h - bl * handleFactor, 0f, h - bl)
            lineTo(0f, tl)
            cubicTo(0f, tl * handleFactor, tl * handleFactor, 0f, tl, 0f)
            close()
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VegaSquircleShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }
}

/**
 * Calm continuous-curvature Squircle shapes (zero external dependencies, JDK 17 safe).
 */
object VegaShapes {
    val card: Shape = VegaSquircleShape(radius = 20.dp)
    val container: Shape = VegaSquircleShape(radius = 20.dp)
    val button: Shape = VegaSquircleShape(radius = 14.dp)
    val chip: Shape = VegaSquircleShape(radius = 12.dp)
    val dialog: Shape = VegaSquircleShape(radius = 22.dp)
    val sheet: Shape = VegaSquircleShape(topStart = 26.dp, topEnd = 26.dp)
    val navBar: Shape = VegaSquircleShape(radius = 24.dp)
    val pill: Shape = CircleShape
}

/**
 * Calm, responsive physics-based motion specs.
 */
object VegaMotion {
    val snappy: SpringSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = 380f,
    )
    val smooth: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 320f,
    )
    val gentle: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow,
    )

    fun <T> durationSpec(reducedMotion: Boolean, millis: Int = 220) =
        tween<T>(durationMillis = if (reducedMotion) 0 else millis)
}

@Immutable
data class VegaExtendedColors(
    val hairline: Color,
    val hairlineHighlight: Color,
    val elevatedSurface: Color,
    val surfaceLow: Color,
    val textMuted: Color,
    val glow: Color,
    val accent: Color,
    val accentSoft: Color,
    val connected: Color,
    val caution: Color,
    val danger: Color,
    val info: Color,
    val isDark: Boolean,
) {
    /** Subtle Material You tonal border brush (emerald/primary accent when highlighted). */
    fun heroBorderBrush(accentColor: Color? = null): Brush = Brush.verticalGradient(
        colors = if (accentColor != null) {
            listOf(accentColor.copy(alpha = 0.58f), hairline.copy(alpha = 0.72f))
        } else {
            listOf(hairlineHighlight.copy(alpha = if (isDark) 0.55f else 0.75f), hairline.copy(alpha = 0.5f))
        },
    )
}

val LocalVegaColors = staticCompositionLocalOf {
    VegaExtendedColors(
        hairline = VegaColors.TitaniumHairline,
        hairlineHighlight = VegaColors.TitaniumHighlight,
        elevatedSurface = VegaColors.GraphiteRaised,
        surfaceLow = VegaColors.CarbonSurface,
        textMuted = VegaColors.TextMuted,
        glow = VegaColors.EmeraldGlow,
        accent = VegaColors.EmeraldPulse,
        accentSoft = VegaColors.EmeraldPulse.copy(alpha = 0.14f),
        connected = VegaColors.ConnectedGreen,
        caution = VegaColors.AmberCaution,
        danger = VegaColors.CrimsonAlert,
        info = VegaColors.CyanAccent,
        isDark = true,
    )
}

val LocalVegaReducedMotion = staticCompositionLocalOf { false }

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

val VegaMonoStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontFeatureSettings = "tnum",
    fontSize = 13.sp,
    lineHeight = 18.sp,
)

private val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = VegaColors.EmeraldGlow,
    onPrimary = Color(0xFF04291B),
    primaryContainer = VegaColors.EmeraldDeep,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = VegaColors.CyanAccent,
    onSecondary = Color(0xFF03211E),
    secondaryContainer = Color(0xFF1A2B26),
    onSecondaryContainer = Color(0xFFD0EBE0),
    tertiary = VegaColors.ConnectedGreen,
    onTertiary = Color(0xFF04291B),
    background = VegaColors.ObsidianVoid,
    onBackground = VegaColors.TextPrimary,
    surface = VegaColors.SlateElevated,
    onSurface = VegaColors.TextPrimary,
    surfaceVariant = VegaColors.GraphiteRaised,
    onSurfaceVariant = VegaColors.TextSecondary,
    surfaceContainerLowest = Color(0xFF080B09),
    surfaceContainerLow = VegaColors.CarbonSurface,
    surfaceContainer = VegaColors.SlateElevated,
    surfaceContainerHigh = VegaColors.GraphiteRaised,
    surfaceContainerHighest = VegaColors.SurfaceHighest,
    outline = VegaColors.TitaniumHairline,
    outlineVariant = Color(0xFF2A3A33),
    error = VegaColors.CrimsonAlert,
    onError = Color.White,
)

private val LightColorScheme: ColorScheme = lightColorScheme(
    primary = VegaColors.LightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8F7E3),
    onPrimaryContainer = Color(0xFF053D2B),
    secondary = Color(0xFF0D9488),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EAE2),
    onSecondaryContainer = Color(0xFF123328),
    tertiary = VegaColors.LightConnected,
    onTertiary = Color.White,
    background = VegaColors.LightCanvas,
    onBackground = VegaColors.LightTextPrimary,
    surface = VegaColors.LightSurfaceLowest,
    onSurface = VegaColors.LightTextPrimary,
    surfaceVariant = VegaColors.LightElevated,
    onSurfaceVariant = VegaColors.LightTextSecondary,
    surfaceContainerLowest = VegaColors.LightSurfaceLowest,
    surfaceContainerLow = Color(0xFFEDF6F1),
    surfaceContainer = VegaColors.LightSurface,
    surfaceContainerHigh = VegaColors.LightElevated,
    surfaceContainerHighest = VegaColors.LightSurfaceHigh,
    outline = VegaColors.LightHairline,
    outlineVariant = VegaColors.LightHairline,
    error = Color(0xFFDC2626),
    onError = Color.White,
)

private fun buildTypography(isPersian: Boolean): Typography {
    val family = if (isPersian) VazirmatnFontFamily else InterFontFamily
    val lhScale = if (isPersian) 1.5f else 1.32f
    return Typography(
        displayLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = (30f * 1.25f).sp),
        headlineMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = (22f * lhScale).sp),
        titleLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = (17f * lhScale).sp),
        titleMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = (15f * lhScale).sp),
        bodyLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = (15f * lhScale).sp),
        bodyMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = (13f * lhScale).sp),
        labelLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = (13f * lhScale).sp),
        labelMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = (12f * lhScale).sp),
        labelSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = (11f * lhScale).sp),
    )
}

@Composable
fun VegaTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    reducedMotionOverride: Boolean = false,
    content: @Composable () -> Unit,
) {
    val config = LocalConfiguration.current
    val locale = config.locales.get(0)
    val isPersian = locale?.language?.equals("fa", ignoreCase = true) == true
    val context = LocalContext.current
    val systemReduced = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val extended = VegaExtendedColors(
        hairline = colorScheme.outlineVariant,
        hairlineHighlight = colorScheme.outline,
        elevatedSurface = colorScheme.surfaceContainerHigh,
        surfaceLow = colorScheme.surfaceContainerLow,
        textMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        glow = colorScheme.primary,
        accent = colorScheme.primary,
        accentSoft = colorScheme.primaryContainer.copy(alpha = if (darkTheme) 0.72f else 0.85f),
        connected = if (darkTheme) VegaColors.ConnectedGreen else VegaColors.LightConnected,
        caution = colorScheme.onSurfaceVariant,
        danger = colorScheme.error,
        info = colorScheme.secondary,
        isDark = darkTheme,
    )
    val typography = remember(isPersian) { buildTypography(isPersian) }

    CompositionLocalProvider(
        LocalVegaColors provides extended,
        LocalVegaReducedMotion provides (reducedMotionOverride || systemReduced),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
