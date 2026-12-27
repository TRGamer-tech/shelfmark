package ch.schmidtbit.shelfmark.util

/**
 * Knows where a small c can stand in a German or an English word, and where it must be an e that lost its bar: in many a typeface
 * that bar is as thin as a hair, and a text recogniser reads "cin" for "ein" and "hicr" for "hier". The tables are counted by
 * tools/letters/letters.py, which has the same rules in Python.
 */
class Letters private constructor(private val says: Map<String, Char>, private val seen: Set<String>) {

    /** Puts the bar back on the [rows] of a page. A word that is parted at the end of a row is looked at as a whole. */
    fun mend(rows: List<String>): List<String> {
        val out = rows.map { StringBuilder(it) }
        val text = StringBuilder()
        val places = ArrayList<Pair<Int, Int>?>()
        rows.forEachIndexed { r, row ->
            val goesOn = rows.getOrNull(r + 1)?.let { OcrText.goesOn(row, it) } == true
            for (i in 0 until if (goesOn) row.length - 1 else row.length) {
                text.append(row[i])
                places += r to i
            }
            if (!goesOn) {
                text.append(' ')
                places += null
            }
        }
        for (found in WORD.findAll(text)) {
            val mended = mend(found.value)
            for (i in mended.indices) if (mended[i] != found.value[i]) places[found.range.first + i]?.let { (r, at) -> out[r].setCharAt(at, mended[i]) }
        }
        return out.map { it.toString() }
    }

    /** One word. It is left as it is if every c in it may stand where it stands. */
    fun mend(word: String): String {
        val at = word.indices.filter { word[it] == 'c' && word.getOrNull(it + 1)?.isUpperCase() != true }
        // The tables have no big letters but one: it stands for the sharp s.
        val small = word.lowercase().replace('\u2019', '\'').replace('\u00DF', 'S')
        if (at.isEmpty() || small.length != word.length || at.all { said(small, it) == 'c' }) return word
        // All of them are taken for an e first. Then those that cannot be one are put back, until nothing changes any more.
        val now = StringBuilder(small)
        for (i in at) now.setCharAt(i, 'e')
        repeat(6) {
            val wrong = at.firstOrNull { now[it] != if (known(now, it)) said(now, it) else 'c' } ?: return@repeat
            now.setCharAt(wrong, if (now[wrong] == 'c') 'e' else 'c')
        }
        return buildString(word.length) { word.forEachIndexed { i, sign -> append(if (i in at) now[i] else sign) } }
    }

    /** The longest surroundings that say something decide. */
    private fun said(word: CharSequence, at: Int): Char =
        SIZES.firstNotNullOfOrNull { (before, after) -> says[around(word, at, before, after)] } ?: 'e'

    /** Whether an e has been seen between these letters at all. */
    private fun known(word: CharSequence, at: Int): Boolean = SEEN.all { (before, after) -> around(word, at, before, after) in seen }

    private fun around(word: CharSequence, at: Int, before: Int, after: Int): String = buildString(before + after + 1) {
        for (i in at - before..at + after) append(if (i == at) '.' else word.getOrNull(i) ?: '#')
    }

    companion object {
        /** How many letters before and after are looked at, from much to little. */
        private val SIZES = listOf(5 to 5, 4 to 4, 3 to 4, 3 to 3, 2 to 3, 3 to 2, 2 to 2, 1 to 2, 2 to 1, 1 to 1)
        private val SEEN = listOf(2 to 1, 1 to 2, 2 to 2)
        private val WORD = Regex("\\p{L}+(?:['\u2019]\\p{L}+)*")

        /** Reads a table: a line with the places of a c, one with those of an e, and one with all places an e was seen at. */
        fun read(table: String): Letters {
            val (c, e, seen) = table.lineSequence().filterNot { it.startsWith("# ") || it.isBlank() }.map { it.split(' ') }.toList()
            return Letters(HashMap<String, Char>((c.size + e.size) * 2).apply { c.forEach { put(it, 'c') }; e.forEach { put(it, 'e') } }, seen.toHashSet())
        }

        private val GERMAN = "der die das und ich nicht ist zu ein eine er sie es den war mit sich dem von auf wie als auch im an so aber".split(' ').toSet()
        private val ENGLISH = "the and of to a in he that was it his her with i you had is for she not but as at on be".split(' ').toSet()

        /** "de" or "en" if that is what the page is written in, told by its smallest words. Other languages are not touched. */
        fun language(rows: List<String>): String? {
            val words = rows.flatMap { row -> WORD.findAll(row).map { it.value.lowercase() } }.ifEmpty { return null }
            val german = words.count { it in GERMAN } / words.size.toFloat()
            val english = words.count { it in ENGLISH } / words.size.toFloat()
            return if (german > 0.12f && german > 1.5f * english) "de" else if (english > 0.12f && english > 1.5f * german) "en" else null
        }
    }
}
