package com.vegavpn.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Lightweight subsetted Lucide-style stroke iconography (ISC-inspired 24x24 grid,
 * rounded caps & joins, zero extra font/APK bloat).
 */
object VegaIcons {
    private fun strokeIcon(name: String, vararg paths: String, autoMirror: Boolean = false): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        )
        paths.forEach { d ->
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    val Shield: ImageVector by lazy {
        strokeIcon("VegaShield", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z")
    }
    val ShieldCheck: ImageVector by lazy {
        strokeIcon("VegaShieldCheck", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M9 12l2 2 4-4")
    }
    val ShieldAlert: ImageVector by lazy {
        strokeIcon("VegaShieldAlert", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M12 8v4", "M12 16h.01")
    }
    val Power: ImageVector by lazy {
        strokeIcon("VegaPower", "M12 2v10", "M18.4 6.6a9 9 0 1 1-12.77.04")
    }
    val Zap: ImageVector by lazy {
        strokeIcon("VegaZap", "M13 2L3 14h9l-1 8 10-12h-9l1-8z")
    }
    val Lock: ImageVector by lazy {
        strokeIcon("VegaLock", "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", "M7 11V7a5 5 0 0 1 10 0v4")
    }
    val Unlock: ImageVector by lazy {
        strokeIcon("VegaUnlock", "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", "M7 11V7a5 5 0 0 1 9.9-1")
    }
    val Dashboard: ImageVector by lazy {
        strokeIcon("VegaDashboard", "M3 3h7v9H3z", "M14 3h7v5h-7z", "M14 12h7v9h-7z", "M3 16h7v5H3z")
    }
    val Server: ImageVector by lazy {
        strokeIcon(
            "VegaServer",
            "M2 4h20v6H2z",
            "M2 14h20v6H2z",
            "M6 7h.01",
            "M6 17h.01",
        )
    }
    val Sparkles: ImageVector by lazy {
        strokeIcon(
            "VegaSparkles",
            "M12 3l1.9 5.8a2 2 0 0 0 1.3 1.3L21 12l-5.8 1.9a2 2 0 0 0-1.3 1.3L12 21l-1.9-5.8a2 2 0 0 0-1.3-1.3L3 12l5.8-1.9a2 2 0 0 0 1.3-1.3L12 3z",
        )
    }
    val Grid: ImageVector by lazy {
        strokeIcon("VegaGrid", "M3 3h7v7H3z", "M14 3h7v7h-7z", "M14 14h7v7h-7z", "M3 14h7v7H3z")
    }
    val ArrowDown: ImageVector by lazy {
        strokeIcon("VegaArrowDown", "M12 5v14", "M19 12l-7 7-7-7")
    }
    val ArrowUp: ImageVector by lazy {
        strokeIcon("VegaArrowUp", "M12 19V5", "M5 12l7-7 7 7")
    }
    val ArrowRight: ImageVector by lazy {
        strokeIcon("VegaArrowRight", "M5 12h14", "M12 5l7 7-7 7", autoMirror = true)
    }
    val Search: ImageVector by lazy {
        strokeIcon("VegaSearch", "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z", "M21 21l-4.3-4.3")
    }
    val Plus: ImageVector by lazy {
        strokeIcon("VegaPlus", "M12 5v14", "M5 12h14")
    }
    val Play: ImageVector by lazy {
        strokeIcon("VegaPlay", "M6 4l14 8-14 8V4z")
    }
    val Trash: ImageVector by lazy {
        strokeIcon("VegaTrash", "M3 6h18", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2")
    }
    val Heart: ImageVector by lazy {
        strokeIcon("VegaHeart", "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z")
    }
    val Upload: ImageVector by lazy {
        strokeIcon("VegaUpload", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M17 8l-5-5-5 5", "M12 3v12")
    }
    val Folder: ImageVector by lazy {
        strokeIcon("VegaFolder", "M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z")
    }
    val Clipboard: ImageVector by lazy {
        strokeIcon("VegaClipboard", "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2", "M8 2h8v4H8z")
    }
    val QrCode: ImageVector by lazy {
        strokeIcon("VegaQrCode", "M3 3h7v7H3z", "M14 3h7v7h-7z", "M3 14h7v7H3z", "M14 14h3v3h-3z", "M19 14h2v2", "M14 19h2v2", "M19 19h2v2")
    }
    val Refresh: ImageVector by lazy {
        strokeIcon("VegaRefresh", "M23 4v6h-6", "M1 20v-6h6", "M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15")
    }
    val Key: ImageVector by lazy {
        strokeIcon("VegaKey", "M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4")
    }
    val User: ImageVector by lazy {
        strokeIcon("VegaUser", "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2", "M12 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8z")
    }
    val Activity: ImageVector by lazy {
        strokeIcon("VegaActivity", "M22 12h-4l-3 9L9 3l-3 9H2")
    }
    val History: ImageVector by lazy {
        strokeIcon("VegaHistory", "M3 3v5h5", "M3.05 13A9 9 0 1 0 6 5.3L3 8", "M12 7v5l4 2")
    }
    val Cpu: ImageVector by lazy {
        strokeIcon("VegaCpu", "M6 6h12v12H6z", "M9 9h6v6H9z", "M9 1v3", "M15 1v3", "M9 20v3", "M15 20v3", "M20 9h3", "M20 14h3", "M1 9h3", "M1 14h3")
    }
    val Bug: ImageVector by lazy {
        strokeIcon("VegaBug", "M8 6a4 4 0 0 1 8 0", "M6 13h12", "M6 17h12", "M12 6v14", "M5 9l3 2", "M19 9l-3 2", "M4 15h3", "M17 15h3")
    }
    val Settings: ImageVector by lazy {
        strokeIcon(
            "VegaSettings",
            "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
            "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33h.01a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51h.01a1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82v.01a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z",
        )
    }
    val Info: ImageVector by lazy {
        strokeIcon("VegaInfo", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M12 16v-4", "M12 8h.01")
    }
    val CheckCircle: ImageVector by lazy {
        strokeIcon("VegaCheckCircle", "M22 11.08V12a10 10 0 1 1-5.93-9.14", "M22 4L12 14.01l-3-3")
    }
    val AlertTriangle: ImageVector by lazy {
        strokeIcon("VegaAlertTriangle", "M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z", "M12 9v4", "M12 17h.01")
    }
    val Send: ImageVector by lazy {
        strokeIcon("VegaSend", "M22 2L11 13", "M22 2l-7 20-4-9-9-4 20-7z")
    }
    val Clock: ImageVector by lazy {
        strokeIcon("VegaClock", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M12 6v6l4 2")
    }
    val CloudSync: ImageVector by lazy {
        strokeIcon("VegaCloudSync", "M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z", "M12 12v4", "M10 14l2 2 2-2")
    }
    val Database: ImageVector by lazy {
        strokeIcon("VegaDatabase", "M12 2C7 2 3 3.79 3 6s4 4 9 4 9-1.79 9-4-4-4-9-4z", "M3 6v6c0 2.21 4 4 9 4s9-1.79 9-4V6", "M3 12v6c0 2.21 4 4 9 4s9-1.79 9-4v-6")
    }
    val Gauge: ImageVector by lazy {
        strokeIcon("VegaGauge", "M12 14l4-4", "M3.34 19a10 10 0 1 1 17.32 0")
    }
    val Sliders: ImageVector by lazy {
        strokeIcon("VegaSliders", "M4 21v-7", "M4 10V3", "M12 21v-9", "M12 8V3", "M20 21v-5", "M20 12V3", "M1 14h6", "M9 8h6", "M17 16h6")
    }
    val Globe: ImageVector by lazy {
        strokeIcon("VegaGlobe", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M2 12h20", "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z")
    }
    val BarChart: ImageVector by lazy {
        strokeIcon("VegaBarChart", "M18 20V10", "M12 20V4", "M6 20v-6")
    }
    val Sort: ImageVector by lazy {
        strokeIcon("VegaSort", "M3 6h18", "M7 12h10", "M10 18h4")
    }
    val Copy: ImageVector by lazy {
        strokeIcon("VegaCopy", "M9 9h13v13H9z", "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1")
    }
    val XCircle: ImageVector by lazy {
        strokeIcon("VegaXCircle", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M15 9l-6 6", "M9 9l6 6")
    }
    val Fingerprint: ImageVector by lazy {
        strokeIcon("VegaFingerprint", "M2 12C2 6.5 6.5 2 12 2a10 10 0 0 1 8 4", "M5 19.5C5.5 18 6 15 6 12c0-.7.1-1.3.3-2", "M12 10a2 2 0 0 0-2 2c0 2.5-.5 5-2 7.5", "M12 6a6 6 0 0 1 6 6c0 2-.5 4.5-1.5 6.5")
    }
    val Archive: ImageVector by lazy {
        strokeIcon("VegaArchive", "M21 8v13H3V8", "M1 3h22v5H1z", "M10 12h4")
    }
    val GripVertical: ImageVector by lazy {
        strokeIcon(
            "VegaGripVertical",
            "M9 6h.01", "M15 6h.01",
            "M9 12h.01", "M15 12h.01",
            "M9 18h.01", "M15 18h.01",
        )
    }
    val Check: ImageVector by lazy {
        strokeIcon("VegaCheck", "M20 6L9 17l-5-5")
    }
    val Close: ImageVector by lazy {
        strokeIcon("VegaClose", "M18 6L6 18", "M6 6l12 12")
    }
    val Layers: ImageVector by lazy {
        strokeIcon("VegaLayers", "M12 2L2 7l10 5 10-5-10-5z", "M2 17l10 5 10-5", "M2 12l10 5 10-5")
    }
    val Filter: ImageVector by lazy {
        strokeIcon("VegaFilter", "M22 3H2l8 9.46V19l4 2v-8.54L22 3z")
    }
}
