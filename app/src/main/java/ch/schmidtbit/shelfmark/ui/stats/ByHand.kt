package ch.schmidtbit.shelfmark.ui.stats

import kotlin.math.abs

// What looks drawn or laid down by hand on the pages of the statistics, the same on every visit and the same
// as on the website (tools/render/reference/PAGES.md, "Drawn by hand"). Both sides are held against
// tools/render/reference/furniture-cases.json.

/** Numbers from 0 to 1, always the same row of them for the same [id]: a book that sticks out of its pile does so tomorrow as well. */
internal class HandChance(id: String) {
    private var s = abs(id.hashCode().toLong()) % 2147483646 + 1

    fun next(): Double {
        s = s * 16807 % 2147483647
        return s / 2147483647.0
    }
}

/** A line somebody drew with a pencil, from one point to another. */
internal data class PencilLine(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

/** A column of a chart: where it stands, how wide and how high it is. */
internal data class Column(val x: Float, val wide: Float, val high: Float)

/** The columns of a chart in pencil: their [outline] and the slanting [strokes] that fill them. */
internal class Hatching(val outline: List<PencilLine>, val strokes: List<PencilLine>)

/** How far apart the strokes of a hatched column are, and how far a stroke misses its mark at either end. */
internal const val HATCH_APART = 3.2
internal const val HATCH_MISS = 0.6

/**
 * The columns of a chart the way somebody draws them on squared paper: an outline of three strokes that do not
 * quite meet, filled with slanting ones. [columns] stand on the line y = [base], and the chance runs on from one to
 * the next, so that no two of them are hatched alike. A column without a height is not drawn.
 */
internal fun hatched(id: String, columns: List<Column>, base: Float): Hatching {
    val chance = HandChance(id)
    fun off() = (chance.next() - 0.5) * 2 * HATCH_MISS
    fun line(x0: Double, y0: Double, x1: Double, y1: Double) =
        PencilLine((x0 + off()).toFloat(), (base - y0 + off()).toFloat(), (x1 + off()).toFloat(), (base - y1 + off()).toFloat())
    val outline = ArrayList<PencilLine>()
    val strokes = ArrayList<PencilLine>()
    columns.filter { it.high > 0f }.forEach { column ->
        val x = column.x.toDouble()
        val wide = column.wide.toDouble()
        val high = column.high.toDouble()
        outline += line(x, 0.0, x, high)
        outline += line(x, high, x + wide, high)
        outline += line(x + wide, high, x + wide, 0.0)
        // They rise to the right, as a right hand draws them: on each, the way from the right edge and the way up add up to the same.
        var sum = HATCH_APART
        while (sum < wide + high) {
            val low = maxOf(0.0, sum - wide)
            val top = minOf(high, sum)
            strokes += line(x + wide - sum + low, low, x + wide - sum + top, top)
            sum += HATCH_APART
        }
    }
    return Hatching(outline, strokes)
}
