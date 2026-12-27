package ch.schmidtbit.shelfmark.util

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A small grey copy of a photo, row by row. 0 is black, 255 is white. */
class Grey(val wide: Int, val high: Int, val light: FloatArray) {
    operator fun get(x: Int, y: Int): Float = light[y * wide + x]
}

/**
 * How the paper of an open book lies. Lines of print are straight on the page, so the way they run in the photo is the way the paper
 * bends, and the photo can be drawn anew with straight lines. A text recogniser tears bent lines into pieces and misreads their ends.
 *
 * All of it is measured on a small copy, about [WIDE] pixels across the print, and says for every place of that copy where it belongs
 * once the page lies flat: how high ([down]) and how far from the left ([across]).
 */
class PageBend private constructor(private val wide: Int, private val high: Int, private val looks: List<Lines>, focal: Float) {

    /** The height at which the place [x], [y] of the copy lies on the flat page. */
    fun down(x: Float, y: Float): Float = looks.fold(y) { at, look -> look.flat(x, at) }

    /** How far from the left the column [x] of the copy lies on the flat page. */
    fun across(x: Float): Float {
        val at = (x / STEP).coerceIn(0f, columns.size - 1.001f)
        return columns[at.toInt()] + (at - at.toInt()) * (columns[at.toInt() + 1] - columns[at.toInt()])
    }

    /**
     * Paper that dives into the fold is seen from the side, which squeezes the letters there. How steep it is follows from the size of
     * the print: what is further away from the camera is smaller. [focal] is how many pixels the camera is away.
     */
    private val columns: FloatArray = run {
        val top = high * 0.15f
        val bottom = high * 0.85f
        val count = wide / STEP + 2
        val away = FloatArray(count) { c -> focal * (down(c * STEP.toFloat(), bottom) - down(c * STEP.toFloat(), top)) / (bottom - top) }
        val real = FloatArray(count) { c ->
            val before = max(0, c - 2)
            val after = min(count - 1, c + 2)
            val steep = (away[after] - away[before]) / ((after - before) * STEP)
            sqrt(1 + steep * steep).coerceAtMost(2f) * STEP
        }
        val middle = count / 2
        FloatArray(count).also { out ->
            out[middle] = middle * STEP.toFloat()
            for (c in middle + 1 until count) out[c] = out[c - 1] + (real[c - 1] + real[c]) / 2
            for (c in middle - 1 downTo 0) out[c] = out[c + 1] - (real[c + 1] + real[c]) / 2
        }
    }

    /**
     * What one look at the page found: for every fourth column the height of the lines that run through the middle of the page at every
     * fourth height.
     */
    private class Lines(val wide: Int, val high: Int, slope: Slope, middle: Int) {
        private val columns = wide / STEP + 2
        private val rows = (high + 2 * BEYOND) / STEP + 1
        private val heights = Array(columns) { FloatArray(rows) }

        init {
            val start = (middle / STEP).coerceIn(0, columns - 1)
            for (r in 0 until rows) heights[start][r] = (r * STEP - BEYOND).toFloat()
            for (way in intArrayOf(1, -1)) {
                var c = start + way
                while (c in 0 until columns) {
                    val from = heights[c - way]
                    val x = ((c - way) * STEP).toFloat()
                    for (r in 0 until rows) {
                        val half = from[r] + way * slope.at(x, from[r]) * STEP / 2
                        heights[c][r] = from[r] + way * slope.at(x + way * STEP / 2f, half) * STEP
                    }
                    c += way
                }
            }
        }

        fun flat(x: Float, y: Float): Float {
            val at = (x / STEP).coerceIn(0f, columns - 1.001f)
            val c = at.toInt()
            val part = at - c
            return under(heights[c], y) * (1 - part) + under(heights[c + 1], y) * part
        }

        /** Which of the lines of a column passes at the height [y]. */
        private fun under(column: FloatArray, y: Float): Float {
            var low = 0
            var high = column.size - 1
            while (high - low > 1) {
                val mid = (low + high) / 2
                if (column[mid] <= y) low = mid else high = mid
            }
            val gap = (column[high] - column[low]).takeIf { it > 0.01f } ?: STEP.toFloat()
            return (low + (y - column[low]) / gap) * STEP - BEYOND
        }

        /** The copy as this look would have it, for the next one. */
        fun straighten(grey: Grey): Grey {
            val out = FloatArray(grey.light.size)
            for (x in 0 until grey.wide) {
                val c = x / STEP
                val part = (x % STEP) / STEP.toFloat()
                for (y in 0 until grey.high) {
                    val r = (y + BEYOND) / STEP
                    val rest = ((y + BEYOND) % STEP) / STEP.toFloat()
                    val left = heights[c][r] * (1 - rest) + heights[c][min(r + 1, rows - 1)] * rest
                    val right = heights[c + 1][r] * (1 - rest) + heights[c + 1][min(r + 1, rows - 1)] * rest
                    val from = (left * (1 - part) + right * part).coerceIn(0f, grey.high - 1.001f)
                    val above = from.toInt()
                    out[y * grey.wide + x] = grey[x, above] * (above + 1 - from) + grey[x, above + 1] * (from - above)
                }
            }
            return Grey(grey.wide, grey.high, out)
        }
    }

    /** How steep the lines run at a place: straight between [posts], and changing evenly from the top of the page to the bottom. */
    private class Slope(private val posts: FloatArray, private val share: FloatArray, private val high: Int) {
        fun at(x: Float, y: Float): Float {
            val n = posts.size
            val margin = (posts[n - 1] - posts[0]) * 0.05f
            // A little beyond the first and the last measure the paper goes on as it went.
            val inside = x.coerceIn(posts[0] - margin, posts[n - 1] + margin)
            var j = 0
            while (j < n - 2 && inside >= posts[j + 1]) j++
            val part = (inside - posts[j]) / (posts[j + 1] - posts[j])
            val down = (y / high * 2 - 1).coerceIn(-1.1f, 1.1f)
            val steep = (1 - part) * (share[j] + down * share[n + j]) + part * (share[j + 1] + down * share[n + j + 1])
            return steep.coerceIn(-0.9f, 0.9f)
        }

        fun steepest(): Float = posts.maxOf { max(abs(at(it, 0f)), abs(at(it, high.toFloat()))) }
    }

    private class Measure(val x: Float, val y: Float, val steep: Float, val weight: Float)

    companion object {
        /** Pixels across the print at which the measuring works best: a letter is about six of them wide. */
        const val WIDE = 420

        private const val STEP = 4
        private const val BEYOND = 80
        private const val POSTS = 9

        /**
         * Looks at the [grey] copy of a page several times, each time at what the last look left bent. [focal] is how far away the
         * camera was, in pixels of the copy. Null means that there are too few lines to tell how the paper lies, or none that go on.
         */
        fun measure(grey: Grey, focal: Float, looks: Int = 5): PageBend? {
            val found = mutableListOf<Lines>()
            var page = grey
            for (look in 1..looks) {
                val slope = slope(ink(page)) ?: break
                if (look > 1 && slope.steepest() < 0.012f) break
                val lines = Lines(page.wide, page.high, slope, page.wide / 2)
                found += lines
                page = lines.straighten(page)
            }
            return if (found.isEmpty()) null else PageBend(grey.wide, grey.high, found, focal)
        }

        /** Print is darker than the paper right around it. A shadow is not: it is wide. */
        private fun ink(grey: Grey): Grey {
            val w = grey.wide
            val h = grey.high
            val reach = max(4, w / 38)
            val sums = DoubleArray((w + 1) * (h + 1))
            for (y in 0 until h) {
                var row = 0.0
                for (x in 0 until w) {
                    row += grey[x, y]
                    sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
                }
            }
            val out = FloatArray(w * h)
            for (y in 0 until h) {
                val top = max(0, y - reach) * (w + 1)
                val end = min(h, y + reach + 1) * (w + 1)
                for (x in 0 until w) {
                    val left = max(0, x - reach)
                    val right = min(w, x + reach + 1)
                    val around = (sums[end + right] - sums[top + right] - sums[end + left] + sums[top + left]) / ((end - top) / (w + 1) * (right - left))
                    out[y * w + x] = (3 * max(0.0, around - grey[x, y] - 3) / max(around, 24.0)).coerceAtMost(1.0).toFloat()
                }
            }
            return Grey(w, h, out)
        }

        private fun slope(ink: Grey): Slope? {
            val sides = printed(ink)
            val all = measures(ink).filter { it.x >= sides.first && it.x <= sides.last }
            if (all.size < 60 || sides.last - sides.first < ink.wide / 4) return null
            return fit(all, sides.first.toFloat(), sides.last.toFloat(), ink.high)
        }

        /** From where to where there is about as much print as elsewhere: a strip that hangs over the end of the lines sees too few of them. */
        private fun printed(ink: Grey): IntRange {
            val w = ink.wide
            val column = FloatArray(w)
            for (y in 0 until ink.high) for (x in 0 until w) column[x] += ink[x, y]
            val near = FloatArray(w) { x -> (max(0, x - 5) until min(w, x + 5)).sumOf { column[it].toDouble() }.toFloat() / 10 }
            val usual = near.sorted()[w / 2]
            val full = (0 until w).filter { x -> (max(0, x - 7) until min(w, x + 8)).all { near[it] > 0.45f * usual } }
            return if (full.isEmpty()) 0..0 else full.first()..full.last()
        }

        /** How far the print goes down from one narrow strip to the next, at places all over the page. */
        private fun measures(ink: Grey): List<Measure> {
            val strip = 10
            val step = 5
            val reach = 5
            val w = ink.wide
            val h = ink.high
            // Several lines at once: one alone could be mistaken for the next.
            val half = max(36, h / 14).coerceAtMost(75)
            val hann = FloatArray(2 * half + 1) { (0.5 - 0.5 * cos(2 * PI * it / (2 * half))).toFloat() }
            val total = hann.sum()
            // How much print stands in a row of a strip, for every strip.
            val rows = Array(w - strip) { FloatArray(h) }
            for (y in 0 until h) {
                var sum = 0f
                for (x in 0 until strip) sum += ink[x, y]
                for (x in 0 until w - strip) {
                    rows[x][y] = sum
                    sum += ink[x + strip, y] - ink[x, y]
                }
            }
            val out = mutableListOf<Measure>()
            val alike = FloatArray(2 * reach + 1)
            for (x in 0 until w - strip - step step step) {
                val here = rows[x]
                val next = rows[x + step]
                for (y in half + reach until h - half - reach step half / 2) {
                    var mean = 0f
                    for (k in hann.indices) mean += hann[k] * here[y - half + k]
                    mean /= total
                    var print = 0f
                    for (k in hann.indices) (here[y - half + k] - mean).let { print += hann[k] * it * it }
                    if (print < 0.6f) continue
                    for (s in -reach..reach) {
                        var other = 0f
                        for (k in hann.indices) other += hann[k] * next[y - half + s + k]
                        other /= total
                        var both = 0f
                        var square = 0f
                        for (k in hann.indices) {
                            val b = next[y - half + s + k] - other
                            both += hann[k] * (here[y - half + k] - mean) * b
                            square += hann[k] * b * b
                        }
                        alike[s + reach] = both / sqrt(print * square + 1e-6f)
                    }
                    val best = alike.indices.maxBy { alike[it] }
                    if (alike[best] < 0.35f || best == 0 || best == 2 * reach) continue
                    val before = alike[best - 1]
                    val after = alike[best + 1]
                    val between = (before - after) / (2 * (before - 2 * alike[best] + after) - 1e-9f)
                    out += Measure(x + step / 2f + strip / 2f, y.toFloat(), (best - reach + between.coerceIn(-0.5f, 0.5f)) / step, alike[best] * sqrt(print))
                }
            }
            return out
        }

        /** Makes one smooth surface out of all measures. Those far off, a picture or the next page for instance, lose their vote. */
        private fun fit(all: List<Measure>, left: Float, right: Float, high: Int): Slope {
            val n = POSTS
            val wide = right - left
            // Posts stand closer at both ends of the lines, where the paper dives into the fold.
            val posts = FloatArray(n) { k -> cos(PI * k / (n - 1)).let { c -> left + wide * (0.5 - 0.5 * c * (0.55 + 0.45 * abs(c))).toFloat() } }
            // What most lines near a place say, in four bands from the top to the bottom.
            val top = all.minOf { it.y }
            val tall = all.maxOf { it.y } + 1 - top
            val said = all.groupBy { min(((it.y - top) / tall * 4).toInt(), 3) * 1000 + ((it.x - left) / 6).toInt() }.values.map { group ->
                val sorted = group.sortedBy { it.steep }
                val half = sorted.fold(0f) { sum, m -> sum + m.weight } / 2
                var sum = 0f
                val median = sorted.first { sum += it.weight; sum >= half }
                Measure(group.map { it.x }.average().toFloat(), group.map { it.y }.average().toFloat(), median.steep, sqrt(half * 2))
            }
            val usual = said.map { it.weight }.average()
            val size = 2 * n
            val rows = said.map { m ->
                DoubleArray(size).also { row ->
                    var j = 0
                    while (j < n - 2 && m.x >= posts[j + 1]) j++
                    val part = ((m.x - posts[j]) / (posts[j + 1] - posts[j])).toDouble()
                    val down = m.y / high * 2.0 - 1
                    row[j] = 1 - part
                    row[j + 1] = part
                    row[n + j] = (1 - part) * down
                    row[n + j + 1] = part * down
                }
            }
            val votes = DoubleArray(said.size) { said[it].weight / usual }
            val first = votes.copyOf()
            var share = DoubleArray(size)
            repeat(3) {
                val sums = Array(size) { DoubleArray(size) }
                val aim = DoubleArray(size)
                for ((i, row) in rows.withIndex()) for (a in 0 until size) if (row[a] != 0.0) {
                    aim[a] += votes[i] * row[a] * said[i].steep
                    for (b in 0 until size) sums[a][b] += votes[i] * row[a] * row[b]
                }
                smooth(sums, posts, wide, said.size)
                share = solve(sums, aim)
                val off = DoubleArray(said.size) { i -> abs(rows[i].indices.sumOf { rows[i][it] * share[it] } - said[i].steep) }
                val bearable = 0.05 + 2 * off.sorted()[off.size / 2]
                for (i in votes.indices) votes[i] = first[i] / (1 + (off[i] / bearable).let { it * it })
            }
            return Slope(posts, FloatArray(size) { share[it].toFloat() }, high)
        }

        /** Paper bends, it does not crumple: neighbouring posts have to agree a little. */
        private fun smooth(sums: Array<DoubleArray>, posts: FloatArray, wide: Float, count: Int) {
            val n = posts.size
            for (k in 0 until n - 2) {
                val scale = wide / n.toDouble()
                val one = scale / (posts[k + 1] - posts[k])
                val two = scale / (posts[k + 2] - posts[k + 1])
                val bend = doubleArrayOf(one, -one - two, two)
                for (a in 0..2) for (b in 0..2) {
                    sums[k + a][k + b] += bend[a] * bend[b] * count * 0.0001
                    sums[n + k + a][n + k + b] += bend[a] * bend[b] * count * 0.0004
                }
            }
            for (k in 0 until 2 * n) sums[k][k] += 1e-6 + if (k >= n) count * 0.002 else 0.0
        }

        /** Gauss, with the largest number first. */
        private fun solve(sums: Array<DoubleArray>, aim: DoubleArray): DoubleArray {
            val n = aim.size
            for (c in 0 until n) {
                val pivot = (c until n).maxBy { abs(sums[it][c]) }
                sums[c] = sums[pivot].also { sums[pivot] = sums[c] }
                aim[c] = aim[pivot].also { aim[pivot] = aim[c] }
                for (r in c + 1 until n) {
                    val times = sums[r][c] / sums[c][c]
                    if (times == 0.0) continue
                    for (k in c until n) sums[r][k] -= times * sums[c][k]
                    aim[r] -= times * aim[c]
                }
            }
            val out = DoubleArray(n)
            for (r in n - 1 downTo 0) out[r] = (aim[r] - (r + 1 until n).sumOf { sums[r][it] * out[it] }) / sums[r][r]
            return out
        }
    }
}
