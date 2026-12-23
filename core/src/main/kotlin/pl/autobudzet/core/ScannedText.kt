package pl.autobudzet.core

import kotlin.math.abs

/**
 * Wiersz tekstu odczytany z obrazu, w pikselach. Przekrzywiony ma wymiary takie jak po wyprostowaniu wokół środka, a [slope] mówi,
 * o ile opada na każdy piksel w prawo. [height] to wielkość liter.
 */
data class ScannedLine(val text: String, val left: Int, val top: Int, val height: Int, val width: Int = text.length * height / 2, val slope: Double = 0.0) {
    val middle: Int get() = top + height / 2
    val center: Int get() = left + width / 2
}

/**
 * Łączy kawałki leżące na tej samej wysokości, od lewej do prawej: na paragonie litry i kwota są w jednym wierszu,
 * ale z odstępem, więc aparat widzi je osobno. Najpierw prostuje całość, bo przy przekrzywieniu o dwa stopnie kwota
 * z prawej strony trafiłaby do sąsiedniego wiersza.
 */
fun rows(lines: List<ScannedLine>): List<String> {
    // Krótkie kawałki źle pokazują kierunek, więc decydują dłuższe
    val slope = lines.sortedByDescending { it.width }.take((lines.size + 1) / 2).map { it.slope }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
    val level = lines.associateWith { it.middle - slope * it.center }
    val rows = mutableListOf<MutableList<ScannedLine>>()
    lines.sortedBy { level.getValue(it) }.forEach { line ->
        val row = rows.lastOrNull()?.takeIf { last -> abs(last.map(level::getValue).average() - level.getValue(line)) < SAME_ROW * minOf(line.height, last.minOf { it.height }) }
        if (row != null) row += line else rows += mutableListOf(line)
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } }
}

private const val SAME_ROW = 0.6
