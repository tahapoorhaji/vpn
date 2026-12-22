package com.vegavpn.core.designsystem

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sv.lib.squircleshape.CornerSmoothing
import sv.lib.squircleshape.SquircleShape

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
 * Apple G2-continuous curvature Squircle shapes powered by `com.stoyanvuchev:squircle-shape:5.2.1` (MIT).
 */
object VegaShapes {
    val card: Shape = SquircleShape(radius = 22.dp, smoothing = CornerSmoothing.Medium)
    val container: Shape = SquircleShape(radius = 20.dp, smoothing = CornerSmoothing.Medium)
    val button: Shape = SquircleShape(radius = 16.dp, smoothing = CornerSmoothing.Medium)
    val chip: Shape = SquircleShape(radius = 12.dp, smoothing = CornerSmoothing.Medium)
    val dialog: Shape = SquircleShape(radius = 24.dp, smoothing = CornerSmoothing.Medium)
    val sheet: Shape = SquircleShape(topStart = 28.dp, topEnd = 28.dp, smoothing = CornerSmoothing.Medium)
    val navBar: Shape = SquircleShape(radius = 26.dp, smoothing = CornerSmoothing.Medium)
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
