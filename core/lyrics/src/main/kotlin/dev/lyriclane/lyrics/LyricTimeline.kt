package dev.lyriclane.lyrics

/**
 * Turns raw parsed lines into the sequence that is safe to show in a car.
 *
 * A single lyric line can be far too long for a head unit — Android Auto gives
 * us one line of text and truncates the rest with an ellipsis, so a long line
 * would lose its ending. Where a line is long *and* has enough time before the
 * next one, it is split at a word boundary into timed chunks, each of which gets
 * its own slot. Where there is not enough time to read two chunks, the line is
 * left alone and the renderer truncates it.
 */
object LyricTimeline {

    /** Shortest time a chunk may hold the screen. Below this it is unreadable. */
    const val MIN_CHUNK_MS = 1_200L

    fun prepare(
        lines: List<LyricLine>,
        maxWidth: Double,
        trackDurationMs: Long,
    ): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val out = ArrayList<LyricLine>(lines.size)

        for (index in lines.indices) {
            val line = lines[index]
            val endMs = lines.getOrNull(index + 1)?.timeMs
                ?: maxOf(trackDurationMs, line.timeMs + MIN_CHUNK_MS)
            val window = (endMs - line.timeMs).coerceAtLeast(0L)

            if (line.isGap || TextWidth.fits(line.text, maxWidth)) {
                out += line
                continue
            }

            // Where the source timed each word, split on the real moment the
            // singer reaches the next piece rather than guessing at an even
            // share of the window.
            val timed = splitOnWordTimes(line, maxWidth)
            if (timed != null) {
                out += timed
                continue
            }

            val chunks = splitAtWords(line.text, maxWidth)
            // Only split when every chunk gets a readable slot.
            if (chunks.size < 2 || window < chunks.size * MIN_CHUNK_MS) {
                out += line
                continue
            }
            val step = window / chunks.size
            chunks.forEachIndexed { chunkIndex, chunk ->
                val chunkStart = line.timeMs + step * chunkIndex
                out += LyricLine(
                    timeMs = chunkStart,
                    text = chunk,
                    // Each chunk ends where the next begins; the last inherits
                    // the original line's end, so gap detection still works.
                    endMs = if (chunkIndex == chunks.lastIndex) {
                        line.endMs
                    } else {
                        chunkStart + step
                    },
                )
            }
        }
        return out
    }

    /**
     * Splits a wide line using its own per-word timings, so each piece appears
     * exactly when its first word is sung. Null when the line carries no word
     * timings, or they do not cover its text, in which case the caller falls
     * back to dividing the window evenly.
     */
    fun splitOnWordTimes(line: LyricLine, maxWidth: Double): List<LyricLine>? {
        val words = line.words.filter { it.text.isNotBlank() }
        if (words.size < 2) return null

        val pieces = ArrayList<LyricLine>()
        val current = StringBuilder()
        var pieceStartMs = words.first().timeMs

        for (word in words) {
            val token = word.text.trim()
            when {
                current.isEmpty() -> {
                    current.append(token)
                    pieceStartMs = word.timeMs
                }

                TextWidth.measure("$current $token") <= maxWidth ->
                    current.append(' ').append(token)

                else -> {
                    // This word starts the next piece, so the one before it
                    // ends here.
                    pieces += LyricLine(
                        timeMs = pieceStartMs,
                        text = current.toString(),
                        endMs = word.timeMs,
                    )
                    current.setLength(0)
                    current.append(token)
                    pieceStartMs = word.timeMs
                }
            }
        }
        if (current.isNotEmpty()) {
            pieces += LyricLine(pieceStartMs, current.toString(), endMs = line.endMs)
        }

        // One piece means it fitted after all; nothing was gained.
        if (pieces.size < 2) return null
        // Word timings must run forwards, or the timeline would go backwards.
        if (pieces.zipWithNext().any { (a, b) -> b.timeMs < a.timeMs }) return null
        return pieces
    }

    /**
     * Greedy wrap at word boundaries, measured by width rather than by
     * character count. A single word wider than [maxWidth] is emitted whole
     * rather than cut mid-word; the renderer truncates it.
     */
    fun splitAtWords(text: String, maxWidth: Double): List<String> {
        if (TextWidth.fits(text, maxWidth)) return listOf(text)
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf(text)

        val chunks = ArrayList<String>()
        val current = StringBuilder()
        for (word in words) {
            when {
                current.isEmpty() -> current.append(word)
                TextWidth.measure("$current $word") <= maxWidth -> current.append(' ').append(word)
                else -> {
                    chunks += current.toString()
                    current.setLength(0)
                    current.append(word)
                }
            }
        }
        if (current.isNotEmpty()) chunks += current.toString()
        return chunks
    }

    /**
     * The next line with words in it, skipping blank gap markers. [skip] jumps
     * further ahead, so `skip = 1` gives the line after next.
     *
     * Display wants sung lines; a blank marker on screen tells the driver
     * nothing.
     */
    fun nextSung(lines: List<LyricLine>, fromIndex: Int, skip: Int = 0): LyricLine? {
        var remaining = skip
        for (index in (fromIndex + 1)..lines.lastIndex) {
            val line = lines[index]
            if (line.isGap) continue
            if (remaining == 0) return line
            remaining--
        }
        return null
    }

    /** The most recent line with words in it, at or before [fromIndex] - 1. */
    fun previousSung(lines: List<LyricLine>, fromIndex: Int): LyricLine? {
        for (index in (fromIndex - 1) downTo 0) {
            val line = lines[index]
            if (!line.isGap) return line
        }
        return null
    }

    /**
     * Index of the line showing at [positionMs], or -1 before the first line.
     * Binary search: lyric files run to several hundred lines and this is
     * called on every resync.
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }
}
