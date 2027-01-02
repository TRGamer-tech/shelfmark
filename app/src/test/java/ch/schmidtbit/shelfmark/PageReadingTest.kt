package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.util.OcrText
import org.junit.Assert.assertFalse
import ch.schmidtbit.shelfmark.util.Grey
import ch.schmidtbit.shelfmark.util.Letters
import ch.schmidtbit.shelfmark.util.PageBend
import ch.schmidtbit.shelfmark.util.PageText
import ch.schmidtbit.shelfmark.util.Part
import ch.schmidtbit.shelfmark.util.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** What the app makes of a photographed page, apart from the reading itself: that is done by a recogniser that only runs on a phone. */
class PageReadingTest {
    // ---- what belongs together ----

    /** A line as a recogniser reports it: 10 pixels a letter, 30 high. */
    private fun line(text: String, x: Int, y: Int, wide: Int = text.length * 10): Piece {
        val left = x.toFloat()
        val right = left + wide
        return Piece(text, floatArrayOf(left, y - 15f, right, y - 15f, right, y + 15f, left, y + 15f))
    }

    private fun page(x: Int, y: Int = 200, name: String = "Seite", lines: Int = 12) = List(lines) { line("$name, Zeile $it, wie sie in einem Buch steht", x, y + 45 * it, wide = 500) }

    private fun rowsOf(pieces: List<Piece>, wide: Float = 1600f, high: Float = 1200f) = PageText.parts(pieces, 0f, wide, high).flatMap { PageText.rows(it.pieces) }

    @Test fun tornRowsAreMendedInOrder() {
        // The recogniser found the end of the first line first, and read a word on both pieces.
        val pieces = listOf(
            line("us unruhigen Träumen erwachte,", 415, 198), line("Als Gregor Samsa eines Morgens aus", 100, 202),
            line("Bett zu einem", 500, 246), line("fand er sich", 100, 247), line("in seinem", 300, 250), line("Ungeziefer verwandelt.", 100, 292),
            line("Sein Zimmer, ein richtiges, nu", 100, 338), line("nur etwas zu kleines", 380, 336),
        )
        assertEquals(listOf("Als Gregor Samsa eines Morgens aus unruhigen Träumen erwachte,", "fand er sich in seinem Bett zu einem", "Ungeziefer verwandelt.", "Sein Zimmer, ein richtiges, nur etwas zu kleines"), rowsOf(pieces))
    }

    /** A line with its words, each of them [off] pixels lower than the one before: that is how a bent line is reported. */
    private fun words(text: String, x: Int, y: Int, off: Float = 0f): Piece {
        var at = x
        val words = text.split(' ').mapIndexed { i, word -> line(word, at, y).moved { a, b -> a to b + i * off }.also { at += (word.length + 1) * 10 } }
        return Piece(text, floatArrayOf(x.toFloat(), y - 15f, at - 10f, y - 15f, at - 10f, y + 15f, x.toFloat(), y + 15f), 1f, words)
    }

    @Test fun aDroppedWordComesFromTheFirstReading() {
        val text = listOf("Als Gregor Samsa eines Morgens aus unruhigen Träumen", "erwachte, fand er sich in seinem Bett zu einem ungeheueren", "Ungeziefer verwandelt.")
        val before = text.mapIndexed { i, row -> words(row, 100, 200 + 45 * i, off = 2.5f) } + words("Zim- zwi-", 0, 245)
        fun rows(vararg reading: Piece) = PageText.rows(PageText.filled(reading.toList(), before))
        // Nothing is missing, so nothing is added, however crooked the words of the first reading are, or misread.
        assertEquals(text, rows(*text.mapIndexed { i, row -> words(row, 100, 200 + 45 * i) }.toTypedArray()))
        val slip = text[0].replace("Gregor", "Grcgor")
        assertEquals(listOf(slip) + text.drop(1), rows(words(slip, 100, 200), words(text[1], 100, 245), words(text[2], 100, 290)))
        // A hole in the middle, and one at the beginning.
        assertEquals(
            text,
            rows(words("Als Gregor Samsa eines Morgens", 100, 200), words("unruhigen Träumen", 450, 201), words("fand er sich in seinem Bett zu einem ungeheueren", 200, 245), words(text[2], 100, 290)),
        )
    }

    @Test fun halfOfTheOtherPageIsLeftOut() {
        val scraps = List(12) { line(listOf("Zim-", "zwi-", "eine", "eitet")[it % 4], 0, 190 + 45 * it) }
        assertEquals(page(150).map { it.text }, rowsOf(scraps + page(150), wide = 800f))
        // On its own the page stays, even if it is cut.
        assertEquals(12, rowsOf(page(0), wide = 500f).size)
        // A page that was cut out on purpose has no other one beside it, however close to the edge it begins.
        val short = List(4) { line("Ein Absatz, der gleich am Rand beginnt", 5, 20 + 45 * it) }
        assertEquals(16, PageText.parts(short + page(200, y = 260)).flatMap { PageText.rows(it.pieces) }.size)
    }

    @Test fun twoWholePagesAreReadOneAfterTheOther() {
        val left = page(100, name = "Links")
        val right = page(800, name = "Rechts")
        val number = line("81", 1040, 200 + 45 * 13)
        assertEquals((left + right + number).map { it.text }, rowsOf((right + number + left).shuffled(java.util.Random(4))))
    }

    @Test fun aHeadingAboveTwoColumnsHoldsNothingTogether() {
        val heading = line("Ein Morgen im Leben des Gregor Samsa", 200, 150, wide = 900)
        val left = page(100, name = "Links")
        val right = page(640, name = "Rechts")
        assertEquals((listOf(heading) + left + right).map { it.text }, rowsOf((right + left + heading).shuffled(java.util.Random(4))))
    }

    @Test fun aPageTornFromTopToBottomIsNoPairOfColumns() {
        val left = List(12) { line("Links von der Stelle $it", 100, 200 + 45 * it, wide = 240) }
        val right = List(12) { line("und rechts davon $it", 352, 203 + 45 * it, wide = 400) }
        assertEquals(left.zip(right) { l, r -> "${l.text} ${r.text}" }, rowsOf((right + left).shuffled(java.util.Random(4))))
    }

    @Test fun aPageCanBePhotographedFromAnySide() {
        val upright = page(150)
        for (degrees in listOf(0f, 7f, -12f, 90f, 180f, -90f, 97f)) {
            val taken = upright.map { it.turned(degrees) }
            val turn = PageText.turn(taken)
            assertEquals(0f, (turn - degrees + 540) % 360 - 180, 0.6f)
            assertEquals(upright.map { it.text }, PageText.rows(taken.map { it.turned(-turn) }))
        }
    }

    @Test fun edgesOfThePrintAreFoundInPerspective() {
        // The page leans: it begins further right at the bottom, and its lines get longer. Some are short, some are indented.
        val pieces = List(20) { i ->
            val left = 100 + 3 * i + if (i % 7 == 3) 40 else 0
            line("eine Zeile", left, 200 + 40 * i, wide = if (i % 7 == 2) 200 else 700 + 5 * i - (left - 100))
        }
        val (left, right) = Part(pieces).edges
        assertEquals(99f, left.first, 6f)
        assertEquals(158f, left.second, 6f)
        assertEquals(800f, right.first, 8f)
        assertEquals(895f, right.second, 8f)
    }

    // ---- paper that bends ----

    /**
     * A page as a camera sees it that hangs above the lower half of an open book. The paper of a right page dives into the fold where the
     * lines begin, that of a left page where they end. Sizes in pixels.
     */
    private class Bent(private val deep: Float, private val leftPage: Boolean = false, private val soft: Float = 45f) {
        val wide = 420
        val high = 640
        val focal = 1000f
        private val eye = 0.75f * high
        val lines = List(28) { 50 + 19 * it }
        private val real = FloatArray(500).also { x ->
            // Where the paper is steep, a step along it is only a small one for the camera.
            for (s in 1 until x.size) x[s] = x[s - 1] + sqrt(1 - steep(s.toFloat()).let { it * it }.coerceAtMost(0.96f))
        }

        private fun depth(s: Float) = deep * exp(-s / soft)
        private fun steep(s: Float) = depth(s) / soft

        /** Where the camera sees what stands [s] from the fold and [t] from the top. */
        fun seen(s: Float, t: Float): Pair<Float, Float> {
            val size = focal / (focal + depth(s))
            val x = (real[s.toInt()] + (s - s.toInt()) * (real[s.toInt() + 1] - real[s.toInt()]) - real[250]) * size
            return wide / 2f + (if (leftPage) -x else x) to eye + (t - eye) * size
        }

        val photo: Grey = run {
            val ink = FloatArray(wide * high)
            for ((n, t) in lines.withIndex()) {
                var s = 58f
                while (s < 425f) {
                    // Letters are two strokes with a bar, words are three to eight letters long.
                    val inLetter = ((s - 58) % 7)
                    val gap = ((s - 58) / 7).toInt().let { (it + n) % (4 + (it / 9 + n) % 5) == 0 }
                    if (!gap && inLetter < 5) for (up in 0..28) if (inLetter < 1.6f || inLetter > 3.4f || up in 12..16) {
                        val (x, y) = seen(s, t - up / 4f)
                        if (x in 1f..wide - 2f && y in 1f..high - 2f) (y.toInt() * wide + x.toInt()).let { ink[it] = (ink[it] + 0.24f).coerceAtMost(1f) }
                    }
                    s += 0.25f
                }
            }
            Grey(wide, high, FloatArray(wide * high) { i -> (215 - 60f * (i % wide) / wide) * (1 - 0.8f * ink[i]) })
        }
    }

    @Test fun aPageThatDivesIntoTheFoldIsPulledFlat() {
        for (deep in listOf(50f, 90f, 130f)) for (leftPage in listOf(false, true)) {
            val page = Bent(deep, leftPage)
            val bend = PageBend.measure(page.photo, page.focal)!!
            var before = 0f
            var after = 0f
            for (t in page.lines) {
                val places = (62..420 step 6).map { page.seen(it.toFloat(), t - 3f) }
                before = maxOf(before, places.maxOf { it.second } - places.minOf { it.second })
                val flat = places.map { (x, y) -> bend.down(x, y) }
                after = maxOf(after, flat.max() - flat.min())
            }
            assertTrue("left $leftPage: bent by $before, still by $after", after < 2.6f && after < before / 2)
            // Letters at the fold get back most of the width that the slope took from them.
            fun narrow(at: (Float) -> Float) = (at(page.seen(78f, 300f).first) - at(page.seen(62f, 300f).first)) / (at(page.seen(258f, 300f).first) - at(page.seen(242f, 300f).first))
            assertTrue("left $leftPage: ${narrow { it }} became ${narrow(bend::across)}", narrow(bend::across) in 0.8f..1.1f && narrow(bend::across) > narrow { it })
        }
    }

    @Test fun aFlatPageStaysAsItIs() {
        val page = Bent(0f)
        val bend = PageBend.measure(page.photo, page.focal)!!
        for (x in 40..400 step 40) for (y in 60..580 step 65) assertEquals(y.toFloat(), bend.down(x.toFloat(), y.toFloat()), 1.2f)
        for (x in 0..420 step 60) assertEquals(x.toFloat(), bend.across(x.toFloat()), 1.5f)
    }

    @Test fun withoutLinesNobodyCanTell() {
        assertNull(PageBend.measure(Grey(420, 600, FloatArray(420 * 600) { 200f }), 1000f))
    }

    // ---- a bar for the e ----

    private fun letters(language: String) = Letters.read(File("src/main/res/raw/letters_$language.txt").readText())

    @Test fun theBarOfTheEComesBack() {
        val german = letters("de")
        assertEquals("ein hier Mehr meinte leise Niedergleiten zweckmässig sehen", "cin hicr Mchr mcintc lcisc Nicdcrgleiten zwcckmässig schcn".split(' ').joinToString(" ", transform = german::mend))
        val english = letters("en")
        assertEquals("the replied expect electric offered", "thc rcplicd cxpect clcctric offcrcd".split(' ').joinToString(" ", transform = english::mend))
    }

    @Test fun wordsWithACKeepIt() {
        val german = letters("de")
        for (word in "Scheck schwach Zweck glücklich Wulckow Reclam Café Computer Science McIntyre MacBook Vincent Alice circa cool Szene c".split(' ')) assertEquals(word, german.mend(word))
        val english = letters("en")
        for (word in "cinema cycle accident clinic genetics concert McCarthy each car".split(' ')) assertEquals(word, english.mend(word))
    }

    @Test fun aPartedWordIsLookedAtAsAWhole() {
        val rows = listOf("Als Gregor Samsa cincs Morgcns aus unruhigen Träu-", "mcn erwachtc, fand cr sich in scincm Bctt, ein Haupt-", "und Nebcnsatz")
        assertEquals("de", Letters.language(rows + "und er ist nicht mit der Uhr in dem Bett"))
        assertEquals(listOf("Als Gregor Samsa eines Morgens aus unruhigen Träu-", "men erwachte, fand er sich in seinem Bett, ein Haupt-", "und Nebensatz"), letters("de").mend(rows))
        // Whoever quotes French is left alone.
        assertNull(Letters.language(listOf("Longtemps, je me suis couché de bonne heure. Parfois, à peine ma bougie éteinte, mes yeux se fermaient")))
        assertEquals("en", Letters.language(listOf("It is a truth universally acknowledged, that a single man in possession of a good fortune")))
    }

    @Test fun aWholePageTakesNoTime() {
        val page = Bent(90f)
        PageBend.measure(page.photo, page.focal)
        val start = System.nanoTime()
        repeat(5) { PageBend.measure(page.photo, page.focal) }
        assertTrue(abs(System.nanoTime() - start) / 5e6 < 2_000)
    }

    @Test fun wordsThatAreRightStayRight() {
        listOf(
            "Alle LeserInnen und MitarbeiterInnen, jede LeserIn", "Jay McInerney und William McIlvanney", "Alasdair MacIntyre", "Lt. Polizeibericht", "lt. Polizeibericht war es so", "lfd. Nr. 5", "Acme ltd.", "Lampen mit 800 lm",
        ).forEach { assertEquals(it, OcrText.tidy(it)) }
        // And what is read wrong is still mended.
        assertEquals("Im Haus war es still", OcrText.tidy("lm Haus war es still"))
        assertEquals("In der Nacht", OcrText.tidy("ln der Nacht"))
        assertEquals("It was late", OcrText.tidy("lt was late"))
        assertEquals("viel, alles", OcrText.tidy("vieI, aIles"))
    }

    @Test fun aWordIsPutTogetherAlsoWhenItsEndIsAWordOfItsOwn() {
        fun joined(first: String, second: String) = OcrText.join(listOf(first, second))
        assertEquals("dennoch kam er", joined("den-", "noch kam er"))
        assertEquals("in der Werkstatt", joined("in der Werk-", "statt"))
        assertEquals("irgendwie und sowie", OcrText.join(listOf("irgend-", "wie und so-", "wie")))
        assertEquals("into the quiet potato", OcrText.join(listOf("in-", "to the qui-", "et pota-", "to")))
        assertEquals("Haupt- und Nebensatz", joined("Haupt-", "und Nebensatz"))
        assertEquals("two- or threefold", joined("two-", "or threefold"))
        assertTrue(OcrText.goesOn("er war den-", "noch da"))
        assertFalse(OcrText.goesOn("Haupt-", "und Nebensatz"))
    }

    @Test fun aMarkThatStillComesIsNotPutInTwice() {
        val halt = "\u201EHalt! sag\u2019 ich,\u201C schrie Hauke."
        assertEquals(halt, OcrText.join(listOf(halt)))
        // Where it does not come, before the next one opens or the text ends, it was lost.
        assertEquals("\u201EBist du da?\u201C fragte sie. \u201EJa.\u201C", OcrText.join(listOf("\u201EBist du da? fragte sie. \u201EJa.\u201C")))
        assertEquals("\u201EBist du da?\u201C fragte sie.", OcrText.join(listOf("\u201EBist du da? fragte sie.")))
    }
}
