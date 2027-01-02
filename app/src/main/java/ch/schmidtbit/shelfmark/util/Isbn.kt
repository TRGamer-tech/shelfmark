package ch.schmidtbit.shelfmark.util

/** ISBN-10 / ISBN-13 helpers. All functions accept input with hyphens or spaces. */
object Isbn {
    fun clean(raw: String): String = raw.uppercase().filter { it.isDigit() || it == 'X' }

    fun isValid13(s: String): Boolean {
        if (s.length != 13 || !s.all(Char::isDigit) || s.all { it == '0' }) return false
        return weightedSum13(s) % 10 == 0
    }

    fun isValid10(s: String): Boolean {
        if (s.length != 10 || s.all { it == '0' }) return false
        var sum = 0
        for (i in 0 until 10) {
            val c = s[i]
            val v = when {
                c.isDigit() -> c - '0'
                c == 'X' && i == 9 -> 10
                else -> return false
            }
            sum += v * (10 - i)
        }
        return sum % 11 == 0
    }

    fun isValid(raw: String): Boolean = clean(raw).let { isValid13(it) || isValid10(it) }

    /** True for the "Bookland" EAN-13 codes printed on books (prefix 978 or 979). */
    fun isBookEan(raw: String): Boolean = clean(raw).let { isValid13(it) && (it.startsWith("978") || it.startsWith("979")) }

    /** A number as it stands in a text, and not a piece of a longer one: "ISBN-13: 978-3551551672", "ISBN 3-446-20006-X". */
    private val IN_A_TEXT = listOf(Regex("""(?<!\d)97[89][- ]?(?:\d[- ]?){9}\d(?!\d)"""), Regex("""(?<!\d)(?:\d[- ]?){9}[\dXx](?![\dXx])"""))

    /** Normalises any valid ISBN to its 13 digit form, also one with words around it, or returns null if there is none in the input. */
    fun to13(raw: String): String? = plain13(clean(raw)) ?: IN_A_TEXT.firstNotNullOfOrNull { form -> form.findAll(raw).firstNotNullOfOrNull { plain13(clean(it.value)) } }

    /** Whether an X is all that is missing. One ISBN of ten digits in eleven ends in it, and the keyboard for numbers has none. */
    fun wantsX(typed: String): Boolean = clean(typed).let { 'X' !in it && isValid10(it + "X") }

    /** Whether enough was typed for a number, and it is none. Ten digits that begin like one of thirteen are on their way there. */
    fun isWrong(typed: String): Boolean {
        val s = clean(typed)
        val whole = s.length >= 13 || (s.length == 10 && !s.startsWith("978") && !s.startsWith("979"))
        return whole && to13(typed) == null
    }

    private fun plain13(s: String): String? {
        if (isValid13(s)) return s
        if (!isValid10(s)) return null
        val body = "978" + s.substring(0, 9)
        val check = (10 - weightedSum13(body) % 10) % 10
        return body + check
    }

    private fun weightedSum13(s: String): Int =
        s.foldIndexed(0) { i, acc, c -> acc + (c - '0') * if (i % 2 == 0) 1 else 3 }
}
