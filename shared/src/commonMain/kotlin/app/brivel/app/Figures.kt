package app.brivel.app

/** Los trazos como polilíneas de puntos (x, y): lo que dibujan Android, iOS y la web sin leer SVG. */
fun polylines(path: String): List<List<Pair<Float, Float>>> {
    val out = mutableListOf<MutableList<Pair<Float, Float>>>()
    var x = 0f
    var y = 0f
    Regex("""[MhvL]|-?\d+(?:\.\d+)?""").findAll(path).map { it.value }.toList().let { tokens ->
        var i = 0
        var cmd = "M"
        while (i < tokens.size) {
            val t = tokens[i]
            if (t[0].isLetter()) { cmd = t; i++; continue }
            when (cmd) {
                "h" -> { x += t.toFloat(); i++; out.last() += x to y }
                "v" -> { y += t.toFloat(); i++; out.last() += x to y }
                else -> {
                    x = t.toFloat(); y = tokens[i + 1].toFloat(); i += 2
                    if (cmd == "M") { out += mutableListOf(x to y); cmd = "L" } else out.last() += x to y
                }
            }
        }
    }
    return out
}
