package pl.autobudzet.core

import kotlin.math.abs

/** Wiersz tekstu odczytany z obrazu, w pikselach. [height] mówi też, jak duże są litery. */
data class ScannedLine(val text: String, val left: Int, val top: Int, val height: Int) {
    val middle: Int get() = top + height / 2
}

/**
 * Łączy kawałki leżące na tej samej wysokości, od lewej do prawej: na paragonie litry i kwota są w jednym wierszu,
 * ale z odstępem, więc aparat widzi je osobno.
 */
fun rows(lines: List<ScannedLine>): List<String> {
    val rows = mutableListOf<MutableList<ScannedLine>>()
    lines.sortedBy { it.middle }.forEach { line ->
        val row = rows.lastOrNull()?.takeIf { last -> abs(last.map { it.middle }.average() - line.middle) < SAME_ROW * minOf(line.height, last.minOf { it.height }) }
        if (row != null) row += line else rows += mutableListOf(line)
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private const val SAME_ROW = 0.6
