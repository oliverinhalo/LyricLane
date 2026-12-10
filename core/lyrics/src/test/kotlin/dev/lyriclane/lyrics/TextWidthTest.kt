package dev.lyriclane.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The reason the limit is a width and not a character count: the same number
 * of characters can differ in rendered size by a factor of three, so a count
 * either wastes most of the line or lets wide lines wrap.
 */
class TextWidthTest {

    @Test
    fun `the same character count can be wildly different widths`() {
        val narrow = "iiiiiiiiiiiiiiii"
        val wide = "WWWWWWWWWWWWWWWW"

        assertThat(narrow.length).isEqualTo(wide.length)
        assertThat(TextWidth.measure(wide)).isGreaterThan(TextWidth.measure(narrow) * 2.5)
    }

    @Test
    fun `narrow letters are narrower than ordinary ones, which are narrower than wide ones`() {
        assertThat(TextWidth.of('i')).isLessThan(TextWidth.of('a'))
        assertThat(TextWidth.of('a')).isLessThan(TextWidth.of('A'))
        assertThat(TextWidth.of('A')).isLessThan(TextWidth.of('W'))
        assertThat(TextWidth.of('l')).isLessThan(TextWidth.of('m'))
    }

    @Test
    fun `a space is the narrowest thing on the line`() {
        assertThat(TextWidth.of(' ')).isLessThan(TextWidth.of('i'))
    }

    @Test
    fun `measuring is additive`() {
        assertThat(TextWidth.measure("ab")).isWithin(1e-9)
            .of(TextWidth.of('a') + TextWidth.of('b'))
        assertThat(TextWidth.measure("")).isEqualTo(0.0)
    }

    @Test
    fun `an ordinary line of prose is about half an em per character`() {
        val line = "a line of ordinary words to measure"

        val perCharacter = TextWidth.measure(line) / line.length

        assertThat(perCharacter).isWithin(0.08).of(TextWidth.AVERAGE_CHARACTER)
    }

    @Test
    fun `scripts drawn full width are counted as such`() {
        // One CJK character occupies about two Latin ones.
        assertThat(TextWidth.of('歌')).isGreaterThan(TextWidth.of('W'))
    }

    @Test
    fun `text that fits is returned untouched`() {
        assertThat(TextWidth.truncate("short", maxWidth = 20.0)).isEqualTo("short")
    }

    @Test
    fun `truncation respects the width, not the character count`() {
        val narrow = "illilli illilli illilli illilli illilli"
        val wide = "WAMMA WAMMA WAMMA WAMMA WAMMA"

        val narrowCut = TextWidth.truncate(narrow, maxWidth = 8.0)
        val wideCut = TextWidth.truncate(wide, maxWidth = 8.0)

        assertThat(TextWidth.measure(narrowCut)).isAtMost(8.0)
        assertThat(TextWidth.measure(wideCut)).isAtMost(8.0)
        // The narrow line keeps more characters for the same width, which is
        // the entire point.
        assertThat(narrowCut.length).isGreaterThan(wideCut.length)
    }

    @Test
    fun `truncation cuts at a word boundary and marks it`() {
        val cut = TextWidth.truncate("alpha bravo charlie delta echo", maxWidth = 10.0)

        assertThat(cut).endsWith("…")
        assertThat("alpha bravo charlie delta echo").contains(cut.removeSuffix("…").trim())
    }

    @Test
    fun `a single long word is cut rather than dropped`() {
        val cut = TextWidth.truncate("supercalifragilisticexpialidocious", maxWidth = 5.0)

        assertThat(TextWidth.measure(cut)).isAtMost(5.0)
        assertThat(cut).endsWith("…")
    }

    @Test
    fun `an absurdly small budget degrades to the ellipsis alone`() {
        assertThat(TextWidth.truncate("anything at all", maxWidth = 0.1)).isEqualTo("…")
    }

    @Test
    fun `the calibration ruler is as wide as the limit it measures`() {
        listOf(10.0, 13.5, 18.0, 23.0, 28.0).forEach { width ->
            val ruler = TextWidth.ruler(width)

            assertThat(TextWidth.measure(ruler)).isAtMost(width)
            // Close enough that the bar genuinely shows the limit, not a hint.
            assertThat(TextWidth.measure(ruler)).isGreaterThan(width - 0.8)
            assertThat(ruler).startsWith("|")
            assertThat(ruler).endsWith("|")
        }
    }

    @Test
    fun `a wider limit gives a longer ruler`() {
        assertThat(TextWidth.ruler(28.0).length).isGreaterThan(TextWidth.ruler(10.0).length)
    }
}
