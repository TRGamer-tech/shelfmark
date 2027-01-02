package ch.schmidtbit.shelfmark.util

/** Turns the lines a text recogniser found on a book page back into running text. */
object OcrText {
    /** What a book parts a word with at the end of a line, as recognisers read it: the last three are a soft hyphen, a not sign and a short dash. */
    private const val HYPHENS = "-\u2010\u2011\u00AD\u00AC\u2013"

    /** After one of these the hyphen before it stands for a word that is left out: "Haupt- und Nebensatz", "two- or threefold". */
    private val LEFT_OUT = setOf("und", "oder", "bis", "bzw", "beziehungsweise", "sowie", "wie", "als", "noch", "statt", "and", "or", "to", "nor", "than", "et", "ou")

    /** And these are whole words all the same, although they end in one of those: "den-" + "noch", "Werk-" + "statt", "in-" + "to". */
    private val WHOLE = setOf(
        "dennoch", "irgendwie", "sowie", "gleichwie", "anstatt", "werkstatt", "heimstatt", "ruhestatt", "bettstatt", "lagerstatt", "schlafstatt", "wohnstatt", "kürbis", "cannabis",
        "materials", "rituals", "ideals", "potenzials", "potentials",
        "into", "onto", "unto", "hitherto", "potato", "tomato", "motto", "ghetto", "manifesto", "mosquito", "veto", "photo", "auto", "quiet", "poet", "planet", "diet", "duet", "juliet",
        "minor", "governor", "donor", "tenor", "manor", "honor", "color", "favor", "labor", "prior", "senior", "junior", "superior", "inferior", "interior", "exterior", "warrior", "behavior", "savior",
        "jonathan", "nathan", "leviathan",
    )

    /** Whether the hyphen between these two stands for a word that is left out, and is not the end of a line in the middle of one. */
    private fun leavesOut(before: String, after: String) = after in LEFT_OUT && (before + after).lowercase() !in WHOLE

    /** The sign that ends what each of these opens. German books point the angles inwards, Swiss ones outwards. */
    private val MARKS = mapOf('\u201E' to '\u201C', '\u00BB' to '\u00AB', '\u00AB' to '\u00BB', '\u201C' to '\u201D', '"' to '"')

    /**
     * Joins lines with spaces and mends the words that were parted at the end of a line: "Geschich-" + "te" becomes
     * "Geschichte". "Haupt-" + "und Nebensatz" and "Nord-" + "Amerika" keep their hyphen, the first one with a space after it.
     */
    fun join(lines: List<String>): String {
        val out = StringBuilder()
        lines.map(::tidy).filter { it.isNotEmpty() }.forEach { line ->
            val parted = out.length >= 2 && out.last() in HYPHENS && out[out.length - 2].isLetterOrDigit()
            if (!parted) {
                if (out.isNotEmpty() && out.last() != '/') out.append(' ')
                out.append(line)
                return@forEach
            }
            val before = out.dropLast(1).takeLastWhile { it.isLetterOrDigit() }.toString()
            val after = line.takeWhile { it.isLetterOrDigit() }
            // Words in capitals are parted like all others, but only their size says that it is one word: "FRIE-" + "DEN".
            val capitals = before.length >= 2 && after.length >= 2 && (before + after).all { it.isUpperCase() }
            val sign = if (out.last() == '\u2013') '\u2013' else '-'
            out.setLength(out.length - 1)
            when {
                leavesOut(before, after) -> out.append(sign).append(' ')
                capitals || after.firstOrNull()?.isLowerCase() == true && before.last().isLetter() -> Unit
                else -> out.append(sign)
            }
            out.append(line)
        }
        return marks(out.toString())
    }

    /** Whether [line] ends in the middle of a word that [next] finishes. */
    fun goesOn(line: String, next: String): Boolean {
        val rest = next.takeWhile { it.isLetterOrDigit() }
        return line.length >= 2 && line.last() in HYPHENS && line[line.length - 2].isLetter() && rest.firstOrNull()?.isLowerCase() == true && !leavesOut(line.dropLast(1).takeLastWhile { it.isLetterOrDigit() }, rest)
    }

    private const val WORD_BEGINS = "(?<![\\p{L}\\p{N}'\u2019])"

    /** What a recogniser takes for something else again and again, and what it can only be. */
    private val HABITS = listOf(
        // The edge of the paper is no letter. Before the rest of a word like this one it is.
        Regex("\\|(?=(?:ch|hr\\p{Ll}{0,2}|hn(?:en)?|hm|m|n|st|t|f|s)\\b)") to "I",
        Regex("^[\\s|_~]+|[\\s|_~]+$") to "",
        Regex(",,") to "\u201E",
        // Angles by their shape. On their own, between two spaces, they stay what they are.
        Regex("[<\u00AB]{2,}|(?<=[^\\s\\d])<|<(?=[^\\s\\d])") to "\u00AB",
        Regex("[>\u00BB]{2,}|(?<=[^\\s\\d])>|>(?=[^\\s\\d])") to "\u00BB",
        // A hyphen with a space on both sides is a dash.
        Regex("(?<!\\S)(?:- -|--?|\\u2014)(?=[\\s,]|$)") to "\u2013",
        // No word begins like this with a small L, but for a few that are short for something: "lt. Polizeibericht", "lfd. Nr.", "Ltd." in small letters, "800 lm".
        Regex(WORD_BEGINS + "(?!lt\\.|lfd\\b|ltd\\b|(?<=\\d )lm\\b)l(?=[cdfghkmnrstvz]\\p{Ll}*\\b|['\u2019](?:m|ll|ve|d)\\b)") to "I",
        // And none has a big I in the middle, but for readers of both sexes, "LeserInnen", and for the sons of Scotland, "McInerney".
        Regex("(?<=\\p{Ll})(?<!\\bMa?c)I(?!n(?:nen)?\\b)(?=\\p{Ll}|\\b)") to "l",
        // One sign of old and new spelling, read as two.
        Regex("(?<=[aeiou\u00E4\u00F6\u00FC])[fl]\u00DF") to "\u00DF",
        Regex("\\s+") to " ",
    )

    /**
     * The same for a page in German. The dots on a big letter are the first to go, and those on a small one are taken for the accents of
     * languages from far away. Accents that stand in names, like those of Knausgård and Málaga, are left alone.
     */
    private val GERMAN_HABITS = listOf(
        Regex("\\bU(?=ber|br[ai]|bung|bel|bl(?:e|ich))") to "\u00DC",
        Regex("\\bO(?=ffn|ffent)") to "\u00D6",
        Regex("\\bA(?=hnlich|rger|nderung)") to "\u00C4",
        Regex("[\u0101\u0103\u1EA3\u1EA1]|\u00E0(?=\\p{Ll})") to "\u00E4",
        Regex("[\u014F\u1ECF\u1ECD]") to "\u00F6",
        Regex("[\u016D\u1EE7\u1EE5]|\u00F9(?=[\\p{Ll}-])") to "\u00FC",
        Regex("\u1ECB|\u00EC(?=\\p{Ll})") to "i",
        Regex("\u0165") to "f",
    )

    /** One line as it is shown to choose from. */
    fun tidy(line: String): String = HABITS.fold(line) { text, (wrong, right) -> text.replace(wrong, right) }
        // A big umlaut in the middle of a small word was taken for its bigger brother.
        .replace(Regex("(?<=\\p{Ll})[\u00C4\u00D6\u00DC](?=\\p{Ll})")) { it.value.lowercase() }

    /** What only a page in German needs besides. */
    fun tidyGerman(line: String): String = GERMAN_HABITS.fold(line) { text, (wrong, right) -> text.replace(wrong, right) }

    /**
     * Marks that were opened the German way are closed the German way: a recogniser gives the second one as a straight or as an English
     * one. And where the text goes on in small letters after a question, the mark behind it was lost, unless it still comes: "Ach! wie schön".
     */
    private fun marks(text: String): String {
        fun opens(at: Int): Boolean {
            val before = text.getOrNull(at - 1)
            return text[at] in MARKS && text.getOrNull(at + 1)?.isWhitespace() == false && (before == null || before.isWhitespace() || before in "(\u2013/")
        }
        /** Whether the next mark after this place opens something new, or there is none. */
        fun endIsLost(from: Int): Boolean = (from until text.length).firstOrNull { text[it] in MARKS || text[it] == '\u201D' }?.let(::opens) != false
        var end: Char? = null
        return buildString(text.length + 4) {
            text.forEachIndexed { i, sign ->
                val before = text.getOrNull(i - 1)
                val next = text.getOrNull(i + 1)
                if (sign in MARKS || sign == '\u201D') {
                    val opens = opens(i)
                    append(if (!opens && end == '\u201C' && sign in "\"\u201D") '\u201C' else sign)
                    end = if (opens) MARKS[sign] else null
                } else if (sign in "*%" && end != null && before != null && before in "?!.,") {
                    // So small a mark can look like many things.
                    append(end)
                    end = null
                } else {
                    append(sign)
                    if (sign in "?!" && next == ' ' && text.getOrNull(i + 2)?.isLowerCase() == true && end != null && endIsLost(i + 1)) {
                        append(end)
                        end = null
                    }
                }
            }
        }
    }
}
