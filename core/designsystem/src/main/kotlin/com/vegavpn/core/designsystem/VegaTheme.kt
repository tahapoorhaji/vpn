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
 * Arman-inspired calm, minimalist Dark-First palette (Midnight Ink + Luminous Ocean Cyan).
 * One cohesive primary accent, soft emerald strictly for Connected status,
 * restrained coral-red strictly for real errors. Zero yellow/gold, zero purple-black.
 */
object VegaColors {
    // Deep Midnight-Ink Surfaces (Dark Mode — Default)
    val ObsidianVoid = Color(0xFF090D16)
    val CarbonSurface = Color(0xFF0D121F)
    val SlateElevated = Color(0xFF131A2B)
    val GraphiteRaised = Color(0xFF1A2338)

    // Primary Brand Accent (Ocean Cyan / Sapphire)
    val OceanCyan = Color(0xFF2EA8FF)
    val OceanGlow = Color(0xFF66C2FF)
    val OceanDeep = Color(0xFF0E2A47)

    // Backwards-compatible token aliases unified to primary Ocean Cyan
    val EmeraldPulse = OceanCyan
    val EmeraldGlow = OceanGlow
    val EmeraldDeep = OceanDeep

    // Dedicated status color strictly for active/verified Connected state
    val ConnectedGreen = Color(0xFF34D399)
    val ConnectedGreenDeep = Color(0xFF0B3B2E)

    val AmberCaution = Color(0xFF94A3B8)
    val CrimsonAlert = Color(0xFFF87171)
    val CyanAccent = Color(0xFF38BDF8)
    val IndigoAccent = Color(0xFF60A5FA)

    val TitaniumHairline = Color(0xFF232E47)
    val TitaniumHighlight = Color(0xFF303E5E)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF687791)

    // Ultra-Clean Light Mode
    val LightCanvas = Color(0xFFF4F6FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightElevated = Color(0xFFEBEEF5)
    val LightHairline = Color(0xFFDCE2EE)
    val LightTextPrimary = Color(0xFF0F172A)
    val LightTextSecondary = Color(0xFF475569)
    val LightTextMuted = Color(0xFF76839B)
    val LightAccent = Color(0xFF0284C7)
    val LightConnected = Color(0xFF059669)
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
        dampingRatio = 0.86f,
        stiffness = 480f,
    )
    val smooth: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 340f,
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
    /** Subtle top-to-bottom structural border brush (ocean cyan accent when highlighted). */
    fun heroBorderBrush(accentColor: Color? = null): Brush = Brush.verticalGradient(
        colors = if (accentColor != null) {
            listOf(accentColor.copy(alpha = 0.55f), hairline.copy(alpha = 0.9f), hairline)
        } else {
            listOf(hairlineHighlight.copy(alpha = if (isDark) 0.72f else 0.9f), hairline)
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
        glow = VegaColors.OceanGlow,
        accent = VegaColors.OceanCyan,
        accentSoft = VegaColors.OceanCyan.copy(alpha = 0.14f),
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
    primary = VegaColors.OceanCyan,
    onPrimary = Color(0xFF041423),
    primaryContainer = VegaColors.OceanDeep,
    onPrimaryContainer = VegaColors.OceanGlow,
    secondary = VegaColors.CyanAccent,
    onSecondary = Color(0xFF041826),
    tertiary = VegaColors.ConnectedGreen,
    onTertiary = Color(0xFF032319),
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
    primary = VegaColors.LightAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    tertiary = VegaColors.LightConnected,
    onTertiary = Color.White,
    background = VegaColors.LightCanvas,
    onBackground = VegaColors.LightTextPrimary,
    surface = VegaColors.LightSurface,
    onSurface = VegaColors.LightTextPrimary,
    surfaceVariant = VegaColors.LightElevated,
    onSurfaceVariant = VegaColors.LightTextSecondary,
    outline = VegaColors.LightHairline,
    outlineVariant = Color(0xFFC8D2E3),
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
            glow = VegaColors.OceanGlow,
            accent = VegaColors.OceanCyan,
            accentSoft = VegaColors.OceanCyan.copy(alpha = 0.14f),
            connected = VegaColors.ConnectedGreen,
            caution = VegaColors.AmberCaution,
            danger = VegaColors.CrimsonAlert,
            info = VegaColors.CyanAccent,
            isDark = true,
        )
    } else {
        VegaExtendedColors(
            hairline = VegaColors.LightHairline,
            hairlineHighlight = Color(0xFFBFC9DC),
            elevatedSurface = VegaColors.LightElevated,
            surfaceLow = Color(0xFFEDF1F7),
            textMuted = VegaColors.LightTextMuted,
            glow = VegaColors.LightAccent,
            accent = VegaColors.LightAccent,
            accentSoft = VegaColors.LightAccent.copy(alpha = 0.12f),
            connected = VegaColors.LightConnected,
            caution = Color(0xFF64748B),
            danger = Color(0xFFDC2626),
            info = VegaColors.LightAccent,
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
