package de.autoapp.obd.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Linien-Icons aus dem Design-Entwurf (24er Raster, Strichstärke 1.8).
 * Verwendung: Icon(AppIcons.Home, contentDescription = null, tint = colors().muted)
 */
object AppIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val Home = icon("home", "M3 11l9-7 9 7v9h-6v-6H9v6H3z")
    val Chart = icon("chart", "M4 20V10M10 20V4M16 20v-7M22 20H2")
    val Wrench = icon("wrench", "M14.7 6.3a4 4 0 0 0-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 0 0 5.4-5.4l-2.7 2.7-3-3z")
    val Fuel = icon("fuel", "M5 21V5a2 2 0 0 1 2-2h5a2 2 0 0 1 2 2v16M3 21h13M5 10h9M14 8h3a2 2 0 0 1 2 2v7a1.5 1.5 0 0 0 3 0V9l-3-3")
    val Settings = icon("settings", "M4 7h10M18 7h2M4 17h2M10 17h10", circle(16f, 7f, 2f), circle(8f, 17f, 2f))
    val Camera = icon("camera", "M4 8h3l2-3h6l2 3h3v11H4z", circle(12f, 13f, 3.5f))
    val Plus = icon("plus", "M12 5v14M5 12h14")
    val Back = icon("back", "M15 5l-7 7 7 7")
    val ChevronRight = icon("chevron", "M9 5l7 7-7 7")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    val Trash = icon("trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v6M14 11v6")
    val Pin = icon("pin", "M12 21s-7-6.2-7-11.5A7 7 0 0 1 19 9.5C19 14.8 12 21 12 21z", circle(12f, 9.5f, 2.5f))
    val Bluetooth = icon("bluetooth", "M7 7l10 10-5 4V3l5 4L7 17")
    val Bell = icon("bell", "M6 16V11a6 6 0 0 1 12 0v5l2 2H4z", "M10 20a2 2 0 0 0 4 0")
    val Warning = icon("warning", "M12 3l10 18H2z", "M12 10v5M12 18v.01")
    val Battery = icon("battery", "M3 8h16v8H3z", "M21 11v2M7 11v2M11 11v2")
    val Check = icon("check", "M5 12l5 5L19 7")

    // Rechnungen und ABE
    val Receipt = icon("receipt", "M6 3h12v18l-3-2-3 2-3-2-3 2z", "M9 8h6M9 12h6M9 16h4")
    val Shield = icon("shield", "M12 3l8 3v6c0 4.5-3.4 8.3-8 9-4.6-.7-8-4.5-8-9V6z", "M8.5 12l2.5 2.5 4.5-5")
    val Scan = icon("scan", "M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3", "M4 12h16")
    val Image = icon("image", "M4 5h16v14H4z", circle(9f, 10f, 1.5f), "M20 16l-5-5-9 8")
    val File = icon("file", "M6 3h8l4 4v14H6z", "M14 3v4h4")
    val Search = icon("search", circle(11f, 11f, 6.5f), "M16 16l5 5")
    val Edit = icon("edit", "M4 20h4L19 9l-4-4L4 16z", "M13 7l4 4")
    val Paperclip = icon("paperclip", "M20 11.5l-8 8a5 5 0 0 1-7-7l8.5-8.5a3.5 3.5 0 0 1 5 5L10 17.5a2 2 0 0 1-3-3l7.5-7.5")
    val External = icon("external", "M14 4h6v6M20 4l-9 9", "M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5")
    val Refresh = icon("refresh", "M20 12a8 8 0 1 1-2.3-5.6", "M20 4v5h-5")
    val Calendar = icon("calendar", "M4 6h16v14H4z", "M4 10h16M8 3v4M16 3v4", "M8 14h2M14 14h2M8 17h2")
    val Copy = icon("copy", "M8 8h12v12H8z", "M16 8V4H4v12h4")
    val Sparkle = icon("sparkle", "M11 3l1.9 5.1L18 10l-5.1 1.9L11 17l-1.9-5.1L4 10l5.1-1.9z", "M19 14v6", "M16 17h6")
    val Download = icon("download", "M12 4v11M7 10l5 5 5-5M5 20h14")

    // Startseite
    val Gauge = icon("gauge", "M4.5 17a8.5 8.5 0 1 1 15 0", "M12 13l4-4", circle(12f, 13.5f, 1.2f))
    val Route = icon("route", circle(6f, 18f, 2.2f), circle(18f, 6f, 2.2f), "M8.2 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.8")
    val Euro = icon("euro", "M17 6.5A7 7 0 1 0 17 17.5", "M4 10.5h9M4 13.5h9")
    val Filter = icon("dpf", "M4 7h16v10H4z", "M8 7v10M12 7v10M16 7v10")
    val Plug = icon("plug", "M9 3v5M15 3v5M6 8h12v3a6 6 0 0 1-12 0z", "M12 17v4")
}
