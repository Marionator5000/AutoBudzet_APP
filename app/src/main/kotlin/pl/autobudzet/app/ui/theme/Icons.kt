package pl.autobudzet.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import pl.autobudzet.core.BuiltInCategories

/** Ikony z makiet, rysowane jedną kreską. */
object AppIcons {
    val Pump = icon("M5 20V5a1 1 0 0 1 1-1h7a1 1 0 0 1 1 1v15M4 20h11M7.5 8h4M14 11h2a1.5 1.5 0 0 1 1.5 1.5V16a1.5 1.5 0 0 0 3 0V9l-3-3")
    val Wrench = icon("M20 7.5a4.5 4.5 0 0 1-6 5L7.5 19a2 2 0 0 1-3-3L11 9.5a4.5 4.5 0 0 1 5-6L13.5 6 15 9l3 .5z")
    val Drop = icon("M12 4c3 4 5 6.5 5 9.5a5 5 0 0 1-10 0C7 10.5 9 8 12 4z")
    val Parking = icon("M8.5 20V4H13a4.5 4.5 0 0 1 0 9H8.5")
    val Shield = icon("M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6z")
    val Road = icon("M8 4L4 20M16 4l4 16M12 4v3M12 10.5v3M12 17v3")
    val Alert = icon("M12 4L3 19.5h18zM12 10v4.5M12 17v.1")
    val Tyre = icon("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17M12 8.5a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7")
    val Check = icon("M5 12.5l4.5 4.5L19 7.5")
    val Tag = icon("M4 5v6.5l8.5 8.5 7-7L11 4.5 4.5 4.5zM8 8.5v.1")
    val Minus = icon("M6 12h12", 3f)
    val Bin = icon("M4 7h16M9 7V4.5h6V7M6.5 7l1 12.5h9l1-12.5M10 11v5M14 11v5")
    val Pen = icon("M4.5 19.5l1-4.5L16.5 4l3.5 3.5L9 18.5zM14 6.5l3.5 3.5")
    val Plus = icon("M12 4v16M4 12h16", 3f)
    val Cross = icon("M6 6l12 12M18 6L6 18", 3f)
    val Grid = icon("M5 5h5v5H5zM14 5h5v5h-5zM5 14h5v5H5zM14 14h5v5h-5z")
    val Back = icon("M15 4l-8 8 8 8", 2.5f)
    val ArrowDown = icon("M12 5v14M6 13l6 6 6-6", 2.4f)
    val ArrowUp = icon("M12 19V5M6 11l6-6 6 6", 2.4f)
    val Forward = icon("M9 5l7 7-7 7", 2.2f)
    val Enlarge = icon("M14 4h6v6M20 4l-7 7M10 20H4v-6M4 20l7-7")
    val Close = icon("M6 6l12 12M18 6L6 18", 2.2f)

    val Wallet = icon("M4 8.5A2.500 2.500 0 0 1 6.500 6H18v3M4 8.500V17a2.500 2.500 0 0 0 2.500 2.500H20V9H4.500M16 14v.1")
    val Camera = icon("M4 8h3l1.5-2.5h7L17 8h3v11H4zM12 16.5a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z")
    val Microphone = icon("M12 3.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3zM6 11.5a6 6 0 0 0 12 0M12 17.5V21M9 21h6")
    val Light = icon("M9 18h6M10 21h4M8.5 14.5a5.5 5.5 0 1 1 7 0c-.7.6-1 1.3-1 2h-5c0-.7-.3-1.4-1-2z")
    val Car = icon("M4 17v-4.5l2-5.5h12l2 5.5V17zM4 17v2M20 17v2M7.5 13.5v.1M16.5 13.5v.1M5 11.5h14")
    val Cloud = icon("M7 18a4 4 0 0 1-.5-8 5.5 5.5 0 0 1 10.5 1.5A3.3 3.3 0 0 1 17 18z")
    val File = icon("M7 3.5h7l4 4V20.500H7zM14 3.500v4h4")
    val Page = icon("M7 3.5h7l4 4V20.500H7zM14 3.500v4h4M10 12h5M10 15.500h5")
    val Up = icon("M12 19V6M6 11.5L12 5.5l6 6")
    val Rows = icon("M9 6h11M9 12h11M9 18h11M4.5 6v.1M4.5 12v.1M4.5 18v.1", 2.2f)
    val Chart = icon("M4 20h16M6.5 16v-5M12 16V6M17.5 16v-8", 2.2f)
    val Clock = icon("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 8v4.5l3 2", 2.2f)
    val Dots = icon("M5 12v.1M12 12v.1M19 12v.1", 3.4f)
    val Box = icon("M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8")

    /** Ikona podkategorii, a gdy nie ma własnej, jej kategorii głównej [mainId]. */
    fun of(categoryId: Long?, mainId: Long?): ImageVector = byCategory[categoryId] ?: byCategory[mainId] ?: Tag

    private val byCategory by lazy {
        mapOf(
            BuiltInCategories.FUEL to Pump, BuiltInCategories.PURCHASE to Wallet, BuiltInCategories.INSURANCE to Shield, BuiltInCategories.SERVICE to Wrench,
            BuiltInCategories.TYRES to Tyre, BuiltInCategories.UPKEEP to Drop, BuiltInCategories.ROADS to Road, BuiltInCategories.ACCESSORIES to Box,
            BuiltInCategories.PARKING to Parking, BuiltInCategories.FINE to Alert, BuiltInCategories.INSPECTION to Check,
        )
    }

    private fun icon(path: String, width: Float = 2f): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()
}
