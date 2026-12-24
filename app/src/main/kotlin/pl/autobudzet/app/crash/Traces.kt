package pl.autobudzet.app.crash

/** Początek komunikatu i każdej części śladu; dalsze wiersze to już wnętrze systemu, a cały ślad miewa setki wierszy. */
internal fun shortTrace(trace: String): String {
    var calls = false
    var run = 0
    return trace.lineSequence().filter { line ->
        val call = line.startsWith("\tat ")
        run = if (call == calls) run + 1 else 1
        calls = call
        run <= if (call) 40 else 10
    }.joinToString("\n") { it.take(300) }.take(9_000)
}

/** Z zapisu wszystkich wątków tylko główny: to on nie odpowiadał. */
internal fun mainThread(trace: String): String =
    trace.lineSequence().dropWhile { !it.startsWith("\"main\"") }.takeWhile { it.isNotBlank() }.filter { !it.startsWith("  | ") }.take(60).joinToString("\n") { it.take(300) }

/**
 * Najważniejsze z zapisu błędu w kodzie systemowym: rodzaj błędu i wywołania w wątku, który zawinił. Zapis to plik protobuf
 * (tombstone.proto z Androida), w którym jest też zrzut pamięci i dziennik; mogą zawierać prywatną treść, więc ich nie czyta.
 */
internal fun nativeTrace(bytes: ByteArray): String {
    val tombstone = fields(bytes)
    val signal = tombstone.message(10)?.let { "${it.text(2)} (${it.text(4)})" }
    val causes = tombstone.mapNotNull { (number, value) -> if (number == 15 && value is ByteArray) fields(value).text(1) else null }
    val guilty = tombstone.number(6)
    val thread = tombstone.asSequence().filter { it.first == 16 }.mapNotNull { (_, value) -> (value as? ByteArray)?.let(::fields) }
        .firstOrNull { it.number(1) == guilty }?.message(2)
    val calls = thread.orEmpty().filter { it.first == 4 }.take(40).mapNotNull { (_, value) -> (value as? ByteArray)?.let(::fields) }
        .map { "  ${it.text(6)?.substringAfterLast('/')} ${it.text(4).orEmpty()}" }
    return (listOfNotNull(signal, tombstone.text(14)?.take(300)) + causes + listOfNotNull(thread?.let { "wątek ${it.text(2)}" }) + calls).joinToString("\n") { it.take(300) }
}

private typealias Fields = List<Pair<Int, Any>>

private fun Fields.number(field: Int) = firstOrNull { it.first == field }?.second as? Long
private fun Fields.text(field: Int) = (firstOrNull { it.first == field }?.second as? ByteArray)?.decodeToString()
private fun Fields.message(field: Int) = (firstOrNull { it.first == field }?.second as? ByteArray)?.let(::fields)

/** Pola wiadomości protobuf: numer i liczba albo surowa treść. Uszkodzony zapis kończy się wyjątkiem. */
private fun fields(bytes: ByteArray): Fields = buildList {
    var at = 0
    fun number(): Long {
        var value = 0L
        var shift = 0
        while (true) {
            val byte = bytes[at++].toInt()
            value = value or ((byte and 0x7F).toLong() shl shift)
            if (byte >= 0) return value
            shift += 7
        }
    }
    fun raw(size: Int): ByteArray {
        require(size >= 0 && at + size <= bytes.size) { "Uszkodzony zapis" }
        return bytes.copyOfRange(at, at + size).also { at += size }
    }
    while (at < bytes.size) {
        val key = number().toInt()
        add((key ushr 3) to when (key and 7) {
            0 -> number()
            1 -> raw(8)
            2 -> raw(number().toInt())
            5 -> raw(4)
            else -> error("Nieznany rodzaj pola")
        })
    }
}
