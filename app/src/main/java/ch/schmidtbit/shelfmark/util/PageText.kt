package ch.schmidtbit.shelfmark.util

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A line of print, or a piece of one, as a text recogniser found it. [corners] are x and y of the four corners of its box in reading
 * direction: top left, top right, bottom right, bottom left. [sure] says from 0 to 1 how sure the recogniser is, and [words] are the
 * single words of it.
 */
class Piece(val text: String, private val corners: FloatArray, val sure: Float = 1f, val words: List<Piece> = emptyList()) {
    val left = min(min(corners[0], corners[2]), min(corners[4], corners[6]))
    val right = max(max(corners[0], corners[2]), max(corners[4], corners[6]))
    val top = min(min(corners[1], corners[3]), min(corners[5], corners[7]))
    val bottom = max(max(corners[1], corners[3]), max(corners[5], corners[7]))
    val middle = (corners[1] + corners[3] + corners[5] + corners[7]) / 4
    val wide = hypot(corners[2] - corners[0], corners[3] - corners[1])
    val tall = (hypot(corners[6] - corners[0], corners[7] - corners[1]) + hypot(corners[4] - corners[2], corners[5] - corners[3])) / 2

    /** Where it begins and where it ends, as x and y. */
    val start = (corners[0] + corners[6]) / 2 to (corners[1] + corners[7]) / 2
    val end = (corners[2] + corners[4]) / 2 to (corners[3] + corners[5]) / 2

    /** The direction it is read in, in degrees: 0 from the left to the right, 90 from the top to the bottom. */
    val degrees = atan2(corners[3] - corners[1], corners[2] - corners[0]) * 180 / PI.toFloat()

    /** The same piece after everything was turned by [degrees] around the corner of the picture. */
    fun turned(degrees: Float): Piece {
        val c = cos(degrees * PI / 180).toFloat()
        val s = sin(degrees * PI / 180).toFloat()
        return moved { x, y -> c * x - s * y to s * x + c * y }
    }

    /** The same piece on another picture. [to] says where a place of this one is on that. */
    fun moved(to: (Float, Float) -> Pair<Float, Float>): Piece {
        val there = FloatArray(8)
        for (i in 0 until 8 step 2) to(corners[i], corners[i + 1]).let { (x, y) -> there[i] = x; there[i + 1] = y }
        return Piece(text, there, sure, words.map { it.moved(to) })
    }

    /** Whether it begins or ends at the edge of a picture of this size: then it goes on outside. */
    fun isCut(wide: Float, high: Float): Boolean {
        val near = 0.4f * tall
        fun outside(x: Float, y: Float) = x < near || y < near || x > wide - near || y > high - near
        return outside(start.first, start.second) || outside(end.first, end.second)
    }
}

/** Lines that belong together: a page, a column, or a heading that stands alone. */
class Part(val pieces: List<Piece>) {
    val left = pieces.minOf { it.left }
    val right = pieces.maxOf { it.right }
    val top = pieces.minOf { it.top }
    val bottom = pieces.maxOf { it.bottom }
    val letters = pieces.sumOf { it.text.length }

    /** How high a line usually is. A page number or a speck does not count. */
    val tall = (pieces.filter { it.text.length > 8 }.ifEmpty { pieces }).map { it.tall }.sorted().let { it[it.size / 2] }

    /**
     * The left and the right edge of the print, each as x at the [top] and at the [bottom]. In a photo they are hardly ever upright, nor
     * do they run side by side. Lines begin below each other, and mostly end below each other as well.
     */
    val edges: Pair<Pair<Float, Float>, Pair<Float, Float>> by lazy {
        val lefts = edge(pieces.map { it.start }, -1) ?: (left to left)
        // Without a common end of the lines the right edge runs like the left one, past the longest of them.
        val slant = lefts.second - lefts.first
        fun along(y: Float) = slant * (y - top) / max(1f, bottom - top)
        val rights = edge(pieces.map { it.end }, 1) ?: pieces.maxOf { it.end.first - along(it.end.second) }.let { it to it + slant }
        val above = rights.first - lefts.first
        val below = rights.second - lefts.second
        // No page is held so far askew that it is half as wide at one end as at the other.
        if (above > 2 * tall && below > 2 * tall && above / below in 0.6f..1.6f) lefts to rights else (left to left) to (right to right)
    }

    /** The straight line most of the [ends] stand at while hardly any is outside of it, to the left for [side] -1 and to the right for 1. */
    private fun edge(ends: List<Pair<Float, Float>>, side: Int): Pair<Float, Float>? {
        val high = bottom - top
        var best = 0
        var found: Pair<Float, Float>? = null
        for (a in ends) for (b in ends) {
            if (b.second - a.second < 0.3f * high) continue
            val slant = (b.first - a.first) / (b.second - a.second)
            if (abs(slant) > 0.4f) continue
            val off = ends.map { (it.first - a.first - slant * (it.second - a.second)) * side }
            val score = off.count { abs(it) < 0.35f * tall } - 2 * off.count { it > 0.6f * tall }
            if (score > best) {
                best = score
                found = a.first + slant * (top - a.second) to a.first + slant * (bottom - a.second)
            }
        }
        return found.takeIf { best >= max(4, ends.size / 4) }
    }
}

/** What belongs together on the photo of a page, and in which order it is read. */
object PageText {
    /** By how many degrees the lines are turned: a book can be photographed from any side. */
    fun turn(pieces: List<Piece>): Float {
        val heavy = pieces.filter { it.text.length > 3 }.ifEmpty { return 0f }
        // Angles go round in a circle, so they are counted from the most common quarter.
        val quarter = heavy.groupBy { Math.floorMod(Math.round(it.degrees / 90), 4) }.maxBy { (_, group) -> group.sumOf { it.wide.toDouble() } }.key * 90
        val off = heavy.map { ((it.degrees - quarter + 540) % 360 - 180) to it.wide }.filter { abs(it.first) <= 50 }.sortedBy { it.first }
        val half = off.sumOf { it.second.toDouble() } / 2
        var sum = 0.0
        return quarter + off.first { sum += it.second; sum >= half }.first
    }

    /**
     * What stands in a photo of [wide] by [high], turned upright by [turn], in the order it is read. The other page of the book, of which
     * only halves of words are to be seen, is left out.
     */
    fun parts(taken: List<Piece>, turn: Float, wide: Float, high: Float): List<Part> {
        val upright = taken.map { it.turned(-turn) }
        return parts(upright, cut = upright.filterIndexed { i, _ -> taken[i].isCut(wide, high) }.toSet())
    }

    /** What stands on a page that is upright, in the order it is read. Lines that are [cut] go on outside of the picture. */
    fun parts(pieces: List<Piece>, cut: Set<Piece> = emptySet()): List<Part> {
        if (pieces.isEmpty()) return emptyList()
        val all = groups(pieces).flatMap(::columns)
        fun goesOn(part: Part) = part.pieces.count { it in cut } * 2 > part.pieces.size
        val most = all.filterNot(::goesOn).maxOfOrNull { it.letters } ?: 0
        val whole = all.filterNot { goesOn(it) && it.letters * 1.5f < most }
        return ordered(gathered(whole))
    }

    /** What stands at the same height. */
    private class Row(first: Piece) {
        val own = mutableListOf(first)
        val middle get() = (own.sumOf { it.middle * it.wide.toDouble() } / own.sumOf { it.wide.toDouble() }).toFloat()
    }

    private fun inRows(pieces: List<Piece>): List<Row> {
        val tall = Part(pieces).tall
        val rows = mutableListOf<Row>()
        for (piece in pieces.sortedBy { it.middle }) {
            val row = rows.takeLast(3).lastOrNull { row ->
                abs(row.middle - piece.middle) < 0.5f * tall && row.own.none { beside(it, piece) > max(0.5f * tall, 0.15f * min(it.wide, piece.wide)) }
            }
            if (row != null) row.own += piece else rows += Row(piece)
        }
        return rows.sortedBy { it.middle }
    }

    /** How far two pieces reach over each other from the left to the right. Below zero it is the gap between them. */
    private fun beside(a: Piece, b: Piece) = min(a.right, b.right) - max(a.left, b.left)

    /**
     * The rows of a part that lies flat: what stands at the same height is one row, from the left to the right. Where a row was torn, a
     * word can have been read on both pieces: "eines Morgens aus" and "us unruhigen Träumen", or "ein richtiges, nu" and "nur etwas".
     */
    fun rows(pieces: List<Piece>): List<String> {
        if (pieces.isEmpty()) return emptyList()
        return inRows(pieces).map { row ->
            val sorted = row.own.sortedBy { it.left }
            sorted.drop(1).foldIndexed(sorted[0].text) { i, text, piece ->
                val first = piece.text.substringBefore(' ')
                val last = text.substringAfterLast(' ')
                when {
                    piece.left >= sorted[i].right || min(first.length, last.length) < 2 -> "$text ${piece.text}"
                    last.endsWith(first) -> text + piece.text.removePrefix(first)
                    first.startsWith(last) -> text.removeSuffix(last) + piece.text
                    else -> "$text ${piece.text}"
                }
            }
        }
    }

    /**
     * Now and then a recogniser drops a word in the middle of a row. What it read [before], on the page as it was, fills such a hole in
     * the second [reading]. Words of bent lines are not quite where they belong, so one only counts as missing if nothing like it was
     * read around there.
     */
    fun filled(reading: List<Piece>, before: List<Piece>): List<Piece> {
        if (reading.isEmpty()) return reading
        val page = Part(reading)
        val tall = page.tall
        val read = reading.flatMap { it.words }
        val rows = inRows(reading)
        val found = mutableListOf<Piece>()
        for (word in before.flatMap { it.words }.sortedBy { it.left }) {
            if (word.sure < 0.5f || word.text.count { it.isLetterOrDigit() } < 2 || word.left < page.left - 0.3f * tall || word.right > page.right + 0.3f * tall) continue
            if (read.any { abs(it.middle - word.middle) < 1.6f * tall && beside(it, word) > 0.3f * min(it.wide, word.wide) && alike(it.text, word.text) }) continue
            val row = rows.filter { abs(it.middle - word.middle) < 0.8f * tall }.minByOrNull { abs(it.middle - word.middle) } ?: continue
            // There has to be a hole of its size, and print right beside it.
            if (row.own.any { beside(it, word) > 0.2f * word.wide } || row.own.none { beside(it, word) > -1.2f * tall }) continue
            val there = word.moved { x, y -> x to y + row.middle - word.middle }
            row.own += there
            found += there
        }
        return reading + found
    }

    /** Whether two words are the same but for a letter or two. */
    private fun alike(a: String, b: String): Boolean {
        val one = a.lowercase().filter { it.isLetterOrDigit() }
        val two = b.lowercase().filter { it.isLetterOrDigit() }
        var above = IntArray(two.length + 1) { it }
        for (i in one.indices) {
            val here = IntArray(two.length + 1)
            here[0] = i + 1
            for (j in two.indices) here[j + 1] = min(min(here[j], above[j + 1]) + 1, above[j] + if (one[i] == two[j]) 0 else 1)
            above = here
        }
        return above[two.length] <= max(1, max(one.length, two.length) / 3)
    }

    /** Pieces right below each other go together, and so do pieces of which one goes on where the other one ends. */
    private fun groups(pieces: List<Piece>): List<Part> {
        val tall = Part(pieces).tall
        val up = IntArray(pieces.size) { it }
        fun root(of: Int): Int {
            var i = of
            while (up[i] != i) i = up[i].also { up[i] = up[it] }
            return i
        }
        fun goesOn(a: Piece, b: Piece) = b.start.first - a.end.first in -1.5f * tall..0.8f * tall && abs(b.start.second - a.end.second) < 0.6f * tall
        for (i in pieces.indices) for (j in 0 until i) {
            val a = pieces[i]
            val b = pieces[j]
            val beside = min(a.right, b.right) - max(a.left, b.left)
            val between = max(a.top, b.top) - min(a.bottom, b.bottom)
            if (beside > 0.4f * min(a.right - a.left, b.right - b.left) && between < 1.6f * tall || goesOn(a, b) || goesOn(b, a)) up[root(i)] = root(j)
        }
        return pieces.indices.groupBy(::root).values.map { group -> Part(group.map { pieces[it] }) }
    }

    /**
     * Takes a group with a gutter apart: a heading above two columns holds them together. A gap between words is crossed by most of the
     * other lines, and what is narrow is no column.
     */
    private fun columns(part: Part): List<Part> {
        val tall = part.tall
        val some = part.pieces.size
        if (some < 8) return listOf(part)
        for (x in part.pieces.map { it.right + 0.45f * tall }.sorted()) {
            val left = part.pieces.filter { it.right <= x }
            val right = part.pieces.filter { it.left >= x }
            val across = part.pieces.filter { it.right > x && it.left < x }
            if (left.size < 4 || right.size < 4 || across.size > 0.15f * some) continue
            val one = Part(left)
            val two = Part(right)
            if (min(one.right - one.left, two.right - two.left) < 8 * tall || min(one.bottom, two.bottom) - max(one.top, two.top) < 4 * tall) continue
            val gaps = left.mapNotNull { l -> right.filter { abs(it.middle - l.middle) < 0.6f * tall }.minOfOrNull { it.left - l.right } }.sorted()
            if (gaps.size < 3 || gaps[gaps.size / 2] < 0.9f * tall) continue
            return columns(one) + columns(two) + across.map { Part(listOf(it)) }
        }
        return listOf(part)
    }

    /** A heading, a page number or the rest after a gap goes with the page it stands above or below. */
    private fun gathered(parts: List<Part>): List<Part> {
        val open = parts.sortedByDescending { it.letters }.toMutableList()
        val out = mutableListOf<Part>()
        while (open.isNotEmpty()) {
            var page = open.removeAt(0)
            while (true) {
                val next = open.firstOrNull { other ->
                    min(other.right, page.right) - max(other.left, page.left) > 0.7f * (other.right - other.left) &&
                        max(other.top, page.top) - min(other.bottom, page.bottom) < 6 * page.tall &&
                        // Not if there is something else at the same height: then it belongs to that.
                        page.pieces.none { min(it.bottom, other.bottom) - max(it.top, other.top) > 0.5f * other.tall && min(it.right, other.right) > max(it.left, other.left) }
                } ?: break
                open -= next
                page = Part(page.pieces + next.pieces)
            }
            out += page
        }
        return out
    }

    /** From the left to the right, and from the top to the bottom where nothing stands side by side. */
    private fun ordered(parts: List<Part>): List<Part> {
        if (parts.size < 2) return parts
        val halves = halves(parts, Part::left, Part::right) ?: halves(parts, Part::top, Part::bottom) ?: return parts.sortedBy { it.top }
        return ordered(halves.first) + ordered(halves.second)
    }

    private fun halves(parts: List<Part>, from: (Part) -> Float, to: (Part) -> Float): Pair<List<Part>, List<Part>>? {
        val sorted = parts.sortedBy(from)
        var end = to(sorted[0])
        for (i in 1 until sorted.size) {
            if (from(sorted[i]) >= end) return sorted.take(i) to sorted.drop(i)
            end = max(end, to(sorted[i]))
        }
        return null
    }
}
