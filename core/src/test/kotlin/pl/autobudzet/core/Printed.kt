package pl.autobudzet.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Każdy napis to wiersz; „ | ” rozdziela lewą i prawą stronę, które aparat widzi osobno. [degrees] przekrzywia całość. */
internal fun printed(text: String, degrees: Double = 0.0): List<ScannedLine> = text.trimIndent().lines().flatMapIndexed { i, row ->
    val parts = row.split(" | ").map(String::trim)
    parts.mapIndexed { j, part ->
        val width = part.length * 15
        // Lewa strona zaczyna się od brzegu, a ostatni kawałek kończy przy prawym, jak na szerokim wydruku
        val x = if (j == 0) width / 2.0 else 800.0 * j / (parts.size - 1) - width / 2.0
        val y = i * 40 + j * 4.0
        val angle = Math.toRadians(degrees)
        val center = x * cos(angle) - y * sin(angle) to x * sin(angle) + y * cos(angle)
        ScannedLine(part, (center.first - width / 2).toInt(), (center.second - 15).toInt(), height = 30, width, slope = tan(angle))
    }
}.shuffled(java.util.Random(1))
