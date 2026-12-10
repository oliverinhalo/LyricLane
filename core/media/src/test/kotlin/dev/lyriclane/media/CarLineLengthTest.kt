package dev.lyriclane.media

import com.google.common.truth.Truth.assertThat
import dev.lyriclane.lyrics.LyricLine
import dev.lyriclane.lyrics.LyricSyncEngine
import dev.lyriclane.lyrics.LyricTimeline
import dev.lyriclane.lyrics.TextWidth
import dev.lyriclane.lyrics.LyricsResult
import dev.lyriclane.spotify.SpotifyPlayback
import dev.lyriclane.spotify.SpotifyState
import dev.lyriclane.spotify.SpotifyTrack
import org.junit.Test

/**
 * Line length drives two things at once: where the timeline splits a long line,
 * and where the formatter truncates whatever survives. They have to agree, or
 * the car gets a line the head unit then wraps and clips.
 */
class CarLineLengthTest {

    private val longLine =
        "a line of placeholder words that runs on well past the width of a dashboard card"

    private val track = SpotifyTrack(
        title = "A Song",
        artist = "An Artist",
        album = null,
        durationMs = 200_000,
        artwork = null,
        isAdvertisement = false,
    )

    private val playing = SpotifyState(
        permissionGranted = true,
        spotifyRunning = true,
        track = track,
        playback = SpotifyPlayback(true, 0, 1f, 0),
    )

    @Test
    fun `lengths are ordered and the default fits a dashboard card`() {
        assertThat(CarLineLength.entries.map { it.maxWidth }).isInOrder()
        // Wide enough to be readable, narrow enough not to wrap on the 1/3 card.
        assertThat(CarLineLength.DEFAULT.approximateCharacters).isAtMost(40)
        assertThat(CarLineLength.DEFAULT.approximateCharacters).isAtLeast(28)
    }

    @Test
    fun `cycling the length comes back round`() {
        var length = CarLineLength.DEFAULT
        repeat(CarLineLength.entries.size) { length = length.next() }

        assertThat(length).isEqualTo(CarLineLength.DEFAULT)
    }

    @Test
    fun `a shorter length splits a line into more pieces`() {
        val lines = listOf(LyricLine(0, longLine), LyricLine(30_000, "next"))

        val short = LyricTimeline.prepare(lines, CarLineLength.SHORT.maxWidth, 60_000)
        val full = LyricTimeline.prepare(lines, CarLineLength.FULL.maxWidth, 60_000)

        assertThat(short.size).isGreaterThan(full.size)
        // Splitting loses nothing: the pieces reassemble into the line.
        assertThat(short.filter { it.text != "next" }.joinToString(" ") { it.text })
            .isEqualTo(longLine)
    }

    @Test
    fun `every split piece fits the chosen length`() {
        CarLineLength.entries.forEach { length ->
            val prepared = LyricTimeline.prepare(
                lines = listOf(LyricLine(0, longLine), LyricLine(60_000, "next")),
                maxWidth = length.maxWidth,
                trackDurationMs = 120_000,
            )

            prepared.forEach { line ->
                assertThat(TextWidth.measure(line.text)).isAtMost(length.maxWidth)
            }
        }
    }

    @Test
    fun `the formatter never hands the car more than the chosen length`() {
        CarLineLength.entries.forEach { length ->
            val display = CarDisplayFormatter.format(
                spotify = playing,
                lyrics = LyricsResult.Synced(emptyList(), fromCache = false),
                frame = LyricSyncEngine.Frame(
                    lineIndex = 0,
                    current = LyricLine(0, longLine),
                    next = LyricLine(1, longLine),
                    lineCount = 2,
                ),
                maxWidth = length.maxWidth,
            )

            assertThat(TextWidth.measure(display.primary)).isAtMost(length.maxWidth)
            assertThat(TextWidth.measure(display.secondary)).isAtMost(length.maxWidth)
        }
    }

    @Test
    fun `a split timeline stays in step with the index the engine reports`() {
        // The phone renders the prepared timeline, not the raw lyrics, because
        // the frame's index counts split pieces. This pins that the index is
        // meaningful against the prepared list at every position.
        val prepared = LyricTimeline.prepare(
            lines = listOf(
                LyricLine(0, longLine),
                LyricLine(20_000, "a short one"),
                LyricLine(30_000, longLine),
            ),
            maxWidth = CarLineLength.SHORT.maxWidth,
            trackDurationMs = 60_000,
        )

        assertThat(prepared.size).isGreaterThan(3)
        prepared.forEachIndexed { index, line ->
            assertThat(LyricTimeline.indexAt(prepared, line.timeMs)).isEqualTo(index)
        }
    }

    @Test
    fun `short lines are left alone at every length`() {
        val lines = listOf(LyricLine(0, "short"), LyricLine(5_000, "also short"))

        CarLineLength.entries.forEach { length ->
            assertThat(LyricTimeline.prepare(lines, length.maxWidth, 10_000)).isEqualTo(lines)
        }
    }
}

/**
 * Calibration mode: the only way to find the right limit, since a head unit
 * will not say how wide its text area is and the dashboard card is far
 * narrower than the now-playing screen.
 */
class CalibrationTest {

    @Test
    fun `calibrating shows a bar instead of whatever is playing`() {
        val display = CarDisplayFormatter.format(
            spotify = SpotifyState(permissionGranted = true, spotifyRunning = false),
            lyrics = LyricsResult.Idle,
            frame = LyricSyncEngine.Frame(),
            maxWidth = CarLineLength.MEDIUM.maxWidth,
            calibrating = true,
        )

        // Works with nothing playing: it is a measuring tool, not a lyric.
        assertThat(display.primary).startsWith("|")
        assertThat(display.primary).endsWith("|")
        assertThat(display.secondary).contains("Medium")
    }

    @Test
    fun `the bar matches the limit being tested`() {
        CarLineLength.entries.forEach { length ->
            val display = CarDisplayFormatter.format(
                spotify = SpotifyState(permissionGranted = true),
                lyrics = LyricsResult.Idle,
                frame = LyricSyncEngine.Frame(),
                maxWidth = length.maxWidth,
                calibrating = true,
            )

            assertThat(TextWidth.measure(display.primary)).isAtMost(length.maxWidth)
            assertThat(display.secondary).contains(length.label)
        }
    }

    @Test
    fun `a longer limit draws a longer bar`() {
        fun bar(length: CarLineLength) = CarDisplayFormatter.calibrationDisplay(length.maxWidth)

        assertThat(bar(CarLineLength.FULL).primary.length)
            .isGreaterThan(bar(CarLineLength.TIGHT).primary.length)
    }

    @Test
    fun `calibration overrides even a missing permission, so it can always be used`() {
        val display = CarDisplayFormatter.format(
            spotify = SpotifyState(permissionGranted = false),
            lyrics = LyricsResult.Idle,
            frame = LyricSyncEngine.Frame(),
            maxWidth = CarLineLength.SHORT.maxWidth,
            calibrating = true,
        )

        assertThat(display.primary).doesNotContain("Notification access")
    }

    @Test
    fun `the hint says what to do when it wraps`() {
        val display = CarDisplayFormatter.calibrationDisplay(CarLineLength.LONG.maxWidth)

        assertThat(display.secondary).contains("shorter")
    }
}
