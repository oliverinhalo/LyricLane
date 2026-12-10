package dev.lyriclane.lyrics

/**
 * How wide a piece of text is, rather than how many characters it has.
 *
 * Counting characters is the wrong unit for fitting a line onto a car screen:
 * "Will I miss will" and "lililililililili" are both sixteen characters and
 * nowhere near the same width. A limit in characters therefore has to be set
 * for the worst case, which wastes most of the line on ordinary text, or for
 * the average, which lets wide lines wrap.
 *
 * Widths are in **ems** — multiples of the font size — so they hold whatever
 * size the head unit picks. The figures approximate a Roboto-like UI sans,
 * which is what Android Auto draws with. They do not have to be exact: what
 * matters is that `W` counts for roughly three times `i`, so a limit set once
 * against a real dashboard keeps holding for other lyrics.
 */
object TextWidth {

    /** Width of a character that is not in any of the tables below. */
    private const val DEFAULT = 0.58

    /** Anything outside Latin — CJK, Hangul — is drawn full width. */
    private const val FULL_WIDTH = 1.0

    /** Roughly the width of one character of ordinary mixed-case prose. */
    const val AVERAGE_CHARACTER = 0.52

    private val NARROW = "il|!.,:;'`’I[](){}".toSet()      // ~a third of an em
    private val SEMI_NARROW = "ftrj\"/\\-–*".toSet()
    private val WIDE_LOWER = "mw".toSet()
    private val WIDE_UPPER = "MW".toSet()

    fun of(character: Char): Double = when {
        character == ' ' -> 0.26
        character in NARROW -> 0.30
        character in SEMI_NARROW -> 0.36
        character in WIDE_LOWER -> 0.86
        character in WIDE_UPPER -> 0.92
        character.isDigit() -> 0.57
        character.isLowerCase() && character.code < 0x250 -> 0.55
        character.isUpperCase() && character.code < 0x250 -> 0.67
        character.code > 0x2E80 -> FULL_WIDTH
        else -> DEFAULT
    }

    fun measure(text: String): Double {
        var total = 0.0
        for (character in text) total += of(character)
        return total
    }

    fun fits(text: String, maxWidth: Double): Boolean = measure(text) <= maxWidth

    /**
     * Cuts [text] to [maxWidth], at a word boundary where one is reasonably
     * close to the end, and marks the cut with an ellipsis.
     */
    fun truncate(text: String, maxWidth: Double, ellipsis: String = "…"): String {
        val trimmed = text.trim()
        if (fits(trimmed, maxWidth)) return trimmed

        val budget = maxWidth - measure(ellipsis)
        if (budget <= 0.0) return ellipsis

        var width = 0.0
        var cut = 0
        var lastSpace = -1
        for ((index, character) in trimmed.withIndex()) {
            val next = width + of(character)
            if (next > budget) break
            if (character == ' ') lastSpace = index
            width = next
            cut = index + 1
        }
        // Prefer a word boundary, but not one so early that most of the line
        // is thrown away.
        val body = if (lastSpace > 0 && measure(trimmed.take(lastSpace)) >= budget / 2) {
            trimmed.take(lastSpace)
        } else {
            trimmed.take(cut)
        }
        return body.trimEnd(' ', ',', ';', '-') + ellipsis
    }

    /**
     * A measuring bar exactly as wide as [maxWidth], for checking against a real
     * dashboard. Underscores because every font has them and a run of them reads
     * as a plain rule rather than as words.
     */
    fun ruler(maxWidth: Double, fill: Char = '_', cap: Char = '|'): String {
        val capWidth = of(cap)
        val inner = maxWidth - capWidth * 2
        if (inner <= 0.0) return cap.toString()
        val fillWidth = of(fill)
        val count = (inner / fillWidth).toInt().coerceAtLeast(1)
        return cap + fill.toString().repeat(count) + cap
    }
}
