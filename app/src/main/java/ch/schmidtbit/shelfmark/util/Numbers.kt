package ch.schmidtbit.shelfmark.util

/**
 * Decimal numbers that come from outside: typed into a field, or read from somebody's
 * file. Kotlin reads "1e39" as infinity and "NaN" as a number that is none, and neither
 * can be written into a library document, so they are stopped here.
 */
object Numbers {
    /** The highest position in a series anybody needs. */
    const val MAX_SERIES = 9999f

    private val PLAIN = Regex("""\d{1,9}(\.\d{0,6})?|\.\d{1,6}""")

    /** What a field for a decimal number may hold while somebody is typing: digits and one comma or point. */
    private val TYPING = Regex("""\d{0,9}([.,]\d{0,6})?""")

    /**
     * A number written the plain way, with digits and at most one comma or point. Null
     * for everything else: an empty text, a sign, an exponent, a word.
     */
    fun decimal(text: String): Double? {
        val plain = text.trim().replace(',', '.')
        if (!PLAIN.matches(plain)) return null
        return plain.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** A price with its thousands set apart: "1.299,00" here, "1,299.00" there, and "1.299" or "1,299": no price has three digits behind its point. */
    private val THOUSANDS = Regex("""[1-9]\d{0,2}(\.\d{3})+(,\d{0,2})?|[1-9]\d{0,2}(,\d{3})+(\.\d{0,2})?""")

    /** What was paid, in any of the ways people write it. Null for what is no number. The website reads it the same way. */
    fun price(text: String): Double? = text.trim().let { typed ->
        val between = if (THOUSANDS.matches(typed)) typed.first { !it.isDigit() } else null
        decimal(typed.filter { it != between })
    }

    /**
     * How much [done] of [whole] is in percent, counted in whole numbers: 53 of 100 as a fraction are a little less than 0.53.
     * It is never 0 once something is done, and never 100 before all of it is.
     */
    fun percent(done: Int, whole: Int): Int = when {
        done <= 0 || whole <= 0 -> 0
        done >= whole -> 100
        else -> (done * 100L / whole).toInt().coerceAtLeast(1)
    }

    /** Whether [text] can still become a price, as [typable] says it of a plain number. */
    fun typablePrice(text: String): Boolean = typable(text) || THOUSANDS.matches(text)

    /** The position in a series that [text] gives, or 0 for "not set" when it gives none that makes sense. */
    fun seriesPosition(text: String): Float = decimal(text)?.toFloat()?.takeIf { it in 0f..MAX_SERIES } ?: 0f

    /** Whether [text] can still become a plain number, so that a field can refuse the key that would spoil it. */
    fun typable(text: String): Boolean = TYPING.matches(text)
}

/** This number, or 0 when it is infinite or not a number at all. */
fun Float.finite(): Float = if (isFinite()) this else 0f

/** This number, or 0 when it is infinite or not a number at all. */
fun Double.finite(): Double = if (isFinite()) this else 0.0
