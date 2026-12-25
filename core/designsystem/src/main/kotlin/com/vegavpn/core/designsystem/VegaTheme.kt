package com.vegavpn.core.designsystem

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
 * Royal Black-Obsidian (deep volcanic black-violet), Jewel Emerald,
 * and restrained Champagne-Gold vein palette tokens (V2.1).
 * Zero real-time RenderEffect blur — precision elevation steps + metallic hairlines.
 */
object VegaColors {
    // Royal Obsidian Black-Violet Surfaces (Dark Mode — Default)
    val ObsidianVoid = Color(0xFF06050A)
    val CarbonSurface = Color(0xFF0C0A14)
    val SlateElevated = Color(0xFF120F1D)
    val GraphiteRaised = Color(0xFF1A1529)

    // Jewel Emerald Accents
    val EmeraldPulse = Color(0xFF10B981)
    val EmeraldGlow = Color(0xFF34D399)
    val EmeraldDeep = Color(0xFF064E3B)

    // Subtle Royal Champagne-Gold Veins (restrained, sovereign)
    val GoldVein = Color(0xFFD4AF37)
    val GoldChampagne = Color(0xFFE5C76B)
    val GoldMuted = Color(0xFF8A7231)

    val AmberCaution = Color(0xFFF59E0B)
    val CrimsonAlert = Color(0xFFEF4444)
    val CyanAccent = Color(0xFF06B6D4)
    val IndigoAccent = Color(0xFF818CF8)

    val TitaniumHairline = Color(0xFF26203A)
    val TitaniumHighlight = Color(0xFF382F52)

    val TextPrimary = Color(0xFFF4F3F8)
    val TextSecondary = Color(0xFFA7A1BC)
    val TextMuted = Color(0xFF6F6887)

    // Refined High-Contrast Light Mode
    val LightCanvas = Color(0xFFF7F6FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightElevated = Color(0xFFEFEDF5)
    val LightHairline = Color(0xFFE4E1EE)
    val LightTextPrimary = Color(0xFF14111E)
    val LightTextSecondary = Color(0xFF47415C)
    val LightTextMuted = Color(0xFF716A87)
    val LightEmerald = Color(0xFF059669)
    val LightGoldVein = Color(0xFFB5912A)
}

/**
 * Zero-dependency, JDK 17 compatible G2-continuous smooth-corner Squircle shape.
 * Replaces `com.stoyanvuchev:squircle-shape:5.2.1` (which ships Java 21 / classfile v65 bytecode
 * incompatible with JDK 17 JVM test runners).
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
 * Apple-style smooth-corner Squircle shape tokens (zero external deps, JDK 17 safe).
 */
object VegaShapes {
    val card: Shape = VegaSquircleShape(radius = 22.dp)
    val container: Shape = VegaSquircleShape(radius = 20.dp)
    val button: Shape = VegaSquircleShape(radius = 16.dp)
    val chip: Shape = VegaSquircleShape(radius = 12.dp)
    val dialog: Shape = VegaSquircleShape(radius = 24.dp)
    val sheet: Shape = VegaSquircleShape(topStart = 28.dp, topEnd = 28.dp)
    val navBar: Shape = VegaSquircleShape(radius = 26.dp)
    val pill: Shape = CircleShape
}

/**
 * Unified physics-based motion specs (Apple HIG / HyperOS responsive spring feel).
 */
object VegaMotion {
    val snappy: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 520f,
    )
    val smooth: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 380f,
    )
    val gentle: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessLow,
    )

    fun <T> durationSpec(reducedMotion: Boolean, millis: Int = 240) =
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
    val gold: Color,
    val goldChampagne: Color,
    val goldMuted: Color,
    val caution: Color,
    val danger: Color,
    val info: Color,
    val isDark: Boolean,
) {
    /** Subtle top-to-bottom champagne-gold metallic hairline vein for hero cards/dialogs/sheets. */
    fun heroBorderBrush(accent: Color? = null): Brush = Brush.verticalGradient(
        colors = if (accent != null) {
            listOf(accent.copy(alpha = 0.62f), goldChampagne.copy(alpha = 0.24f), hairline)
        } else {
            listOf(goldChampagne.copy(alpha = if (isDark) 0.28f else 0.34f), hairline.copy(alpha = 0.9f), hairline)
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
        gold = VegaColors.GoldVein,
        goldChampagne = VegaColors.GoldChampagne,
        goldMuted = VegaColors.GoldMuted,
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
    primary = VegaColors.EmeraldPulse,
    onPrimary = Color(0xFF022C22),
    primaryContainer = VegaColors.EmeraldDeep,
    onPrimaryContainer = VegaColors.EmeraldGlow,
    secondary = VegaColors.GoldVein,
    onSecondary = Color(0xFF1F1600),
    tertiary = VegaColors.CyanAccent,
    onTertiary = Color(0xFF042F2E),
    background = VegaColors.ObsidianVoid,
    onBackground = VegaColors.TextPrimary,
    surface = VegaColors.SlateElevated,
    onSurface = VegaColors.TextPrimary,
    surfaceVariant = VegaColors.GraphiteRaised,
    onSurfaceVariant = VegaColors.TextSecondary,
    outline = VegaColors.TitaniumHairline,
    outlineVariant = VegaColors.TitaniumHighlight,
    error = VegaColors.CrimsonAlert,
    onError = Color.White,
)

private val LightColorScheme: ColorScheme = lightColorScheme(
    primary = VegaColors.LightEmerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = VegaColors.LightGoldVein,
    onSecondary = Color.White,
    tertiary = Color(0xFF0E7490),
    onTertiary = Color.White,
    background = VegaColors.LightCanvas,
    onBackground = VegaColors.LightTextPrimary,
    surface = VegaColors.LightSurface,
    onSurface = VegaColors.LightTextPrimary,
    surfaceVariant = VegaColors.LightElevated,
    onSurfaceVariant = VegaColors.LightTextSecondary,
    outline = VegaColors.LightHairline,
    outlineVariant = Color(0xFFD6D0E3),
    error = Color(0xFFB91C1C),
    onError = Color.White,
)

private fun buildTypography(isPersian: Boolean): Typography {
    val family = if (isPersian) VazirmatnFontFamily else InterFontFamily
    val lhScale = if (isPersian) 1.5f else 1.32f
    return Typography(
        displayLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = (32f * 1.25f).sp),
        headlineMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 23.sp, lineHeight = (23f * lhScale).sp),
        titleLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = (18f * lhScale).sp),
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

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) {
        VegaExtendedColors(
            hairline = VegaColors.TitaniumHairline,
            hairlineHighlight = VegaColors.TitaniumHighlight,
            elevatedSurface = VegaColors.GraphiteRaised,
            surfaceLow = VegaColors.CarbonSurface,
            textMuted = VegaColors.TextMuted,
            glow = VegaColors.EmeraldGlow,
            gold = VegaColors.GoldVein,
            goldChampagne = VegaColors.GoldChampagne,
            goldMuted = VegaColors.GoldMuted,
            caution = VegaColors.AmberCaution,
            danger = VegaColors.CrimsonAlert,
            info = VegaColors.CyanAccent,
            isDark = true,
        )
    } else {
        VegaExtendedColors(
            hairline = VegaColors.LightHairline,
            hairlineHighlight = Color(0xFFC8C0DA),
            elevatedSurface = VegaColors.LightElevated,
            surfaceLow = Color(0xFFF1EFF7),
            textMuted = VegaColors.LightTextMuted,
            glow = VegaColors.LightEmerald,
            gold = VegaColors.LightGoldVein,
            goldChampagne = Color(0xFFC9A642),
            goldMuted = Color(0xFF9C7B1F),
            caution = Color(0xFFD97706),
            danger = Color(0xFFDC2626),
            info = Color(0xFF0284C7),
            isDark = false,
        )
    }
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
