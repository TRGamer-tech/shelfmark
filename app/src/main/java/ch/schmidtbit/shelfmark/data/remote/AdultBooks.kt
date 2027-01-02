package ch.schmidtbit.shelfmark.data.remote

import java.text.Normalizer

/**
 * Which books are meant for adults, as far as the catalogues let on. A search leaves them out until the
 * reader says to be 18 (Settings.adultBooks).
 *
 * A book counts as one when a catalogue files it under erotica, when its publisher recommends it from 18 on, or
 * when its title or its blurb says so itself. That it is about sex is no reason: a book that explains it to
 * teenagers, a novel from the reading list of a school and a history of the subject are to be found by everybody.
 *
 * The expressions are the same as on the website, letter by letter (web/src/lib/catalogue/adult.ts), and
 * both sides are held against the same file with them and with cases, most of them real answers
 * (web/test/fixtures/adult-cases.json).
 */
internal object AdultBooks {
    /** Whole words only. The usual sign for the edge of a word knows no umlauts in one of the two languages. */
    private fun words(expression: String) = Regex("(?<![\\p{L}\\d])(?:$expression)(?![\\p{L}\\d])")

    /** An age from the publisher: "(Lesealter)ab 18 Jahre", "Unsere Leseempfehlung: ab 18 Jahre". "Ab 18 bis 99" only means readers who are grown up, "ab 18 Monate" a picture book. */
    val AGE = words("(?:lesealter|leseempfehlung|zielgruppe)[^\\p{L}\\d]+ab 18(?! bis| ?monat)")

    /** World literature, as the book trade and the libraries mark it. "Klassiker" alone is said of erotica as well. */
    val CLASSIC = words("fic004000|hauptwerk vor 1945|weltliteratur|literaturklassiker|klassikertexte|classic literature|classic fiction|fiction, classics|canon \\(literature\\)|textual criticism")

    /** Some of it is erotica all the same, and Open Library says so with these words. */
    private val EROTIC_LITERATURE = words("erotic literature")

    /**
     * What leaves no doubt: the categories of the book trade (BISAC) for erotica, dark romance and nude photography, by
     * their numbers, which publishers send to the libraries, or by their names, "Fiction / Romance / Erotica". And what
     * is called an erotic novel is one.
     */
    val CERTAIN = words(
        "fic005\\d{3}|fic027010|fic027560|fic049030|cgn004110|art050050|pho0230[35]0|fiction[,/ ]+(?:romance[,/ ]+)?erotica?|erotische[rnsm]? (?:[\\p{L}\\-]+[ \\-])?(?:liebes)?romane?|erotic romances?",
    )

    /** Erotica as a genre, in the languages of the catalogues: "Erotik", "Fiction, erotica, general", "Erotische Romane", "Roman érotique". */
    val GENRE = words("erotica|erotic|erotik|erotikromane?|erotisch\\p{L}*|érotiques?|erotic[oi]|erotiche|bdsm|hentai|aktfotografie|photography of the nude")

    /** What is about the subject, and not of it: "Erotic art, History", "Erotik in der Literatur", "Erotic poetry, Latin". */
    val ABOUT = words("history|kulturgeschichte|sittengeschichte|geschichte der|criticism|kritik|interpretation|philosophy|philosophie|psychology|psychologie|motiv|law|recht|art|kunst|poetry|lyrik|proverbs|in literature|in art|in der|in den")

    /** A genre that is written for adults as a rule. As a keyword it stands alone, the category "New Adult/Dark Romance" of the book trade has harmless books as well. */
    private val DARK_ROMANCE = Regex("^dark romance")

    /** One such word among so many others says little: it may be a theme among others, as in "One Thousand and One Nights". */
    private const val CROWD = 12

    private const val TALES_DE = "romane?|geschichten?|kurzgeschichten?|erzählung|erzählungen|novellen?|story|stories|storys|abenteuer|fantasien|phantasien|romance|thriller|liebesromane?|liebesgeschichten?|szenen|begegnungen"
    private const val TALES_EN = "romances?|novels?|novellas?|fiction|story|stories|tales?|thrillers?|collection|anthology|fantasy|fantasies|encounters?|adventures?|confessions?|bundle|comics?|manga|shorts?"

    /** "Erotischer Roman", "Erotische SM-Geschichten", "Erotic short stories": a word may stand in between. */
    private const val CALLED_EROTIC =
        "erotikromane?|erotik-\\p{L}+|erotische[rnsm]? (?:[\\p{L}\\-]+[ \\-])?(?:$TALES_DE)|erotic (?:[\\p{L}'\\-]+ )?(?:$TALES_EN)|" +
            "(?:romans?|nouvelles|récits?|histoires) érotiques?|(?:romanzo|romanzi|racconti) erotic[oi]"

    /** Words that no harmless title has. */
    private const val CRUDE =
        "bdsm|hentai|m\\.?i\\.?l\\.?f\\.?s?|gangbangs?|threesomes?|hotwi(?:fe|ves)|cuckold\\p{L}*|femdom|dominatrix|creampies?|blowjobs?|porn ?stars?|^xxx$|xxx (?:lesbian|gay|sex)|(?:hardcore|gay|sutra) xxx|" +
            "ficken|fick mich|fotzen?|versaute[rnsm]?|analsex|(?:sex|sm)[ \\-]?sklav\\p{L}+|(?:sex|porn)[ \\-]?(?:geschichten?|stories|story|storys|romane?|stellungen?|positions?|spiele?|games?)|" +
            "joy of sex|kama[ \\-]?sutras?|aktfotografien?|nacktfotos?|nudes|male nudes?|nude (?:photography|photographs|photos|men|women|girls)"

    /** Old books that stand among the classics and are erotica all the same. */
    private const val NOTORIOUS =
        "mutzenbacher|fanny hill|woman of pleasure|tage von sodom|days of sodom|leiden der tugend|misfortunes of virtue|wonnen des lasters|philosophie im boudoir|philosophy in the (?:bedroom|boudoir)|gamiani|" +
            "geschichte der o$|story of o$|histoire d.o$"

    /** "A Dark Mafia Romance", "Kriminalroman / Dark Romance", "Stiefbruder-Liebesroman": novels with explicit scenes, as they are advertised. */
    private const val LURID =
        "an?(?: [\\p{L}'\\-]+){0,4} dark(?: [\\p{L}'\\-]+){0,3} romance|dark-(?:\\p{L}+-)?romance|dark [\\p{L}'\\-]+[ \\-]romance|(?<=. )dark romance$|" +
            "(?:tabu|taboo|stepbrother|stepsister|stepfather|stepdad|stiefbruder|stiefvater|bully)[ \\-](?:romance|liebesroman|romanze)"

    /** A title that says itself what kind of book it is. */
    val TITLE = words("erotica|jahrbuch der erotik|erotik pur|erotische fotos|$CALLED_EROTIC|$CRUDE|$NOTORIOUS|$LURID")

    /** "Nicht nur für Erwachsene", "no explicit scenes": then it is the other way round. */
    private const val UNLESS = "(?<!no |not |not for |without |any |nicht |ohne |keine |keinen )"

    /**
     * A blurb that says who the book is for, or what is in it. "Over 18" alone may be million copies, "at age 18" is the life of anybody, whoever may vote or drive "ab 18
     * Jahren" is no reader, and "mature content" may be a strategy.
     */
    val BLURB = words(
        "$UNLESS(?:$CALLED_EROTIC|bdsm|explizite[rnsm]? (?:szenen|sexszenen|sex|erotik|erotische|sexuelle|inhalte?|darstellungen?)|" +
            "sexually explicit|explicit (?:sex|sexual|scenes?|love scenes?)|graphic sexual content|mature (?:audiences?|readers? only)|" +
            "(?:contains?|includes?|including|warning|due to|for)[ :]+(?:(?:some|its|the|very|strong|graphic|sexual|and) )*(?:mature|explicit) content|" +
            "adults only|only for adults|nur für erwachsene|ausschlie\\S{1,2}lich für erwachsene|älter als 18|" +
            "(?:buch|roman|geschichte|lektüre)(?: (?:ist|wird|erst|nur))* ab 18(?! ?monat)|(?:leser|leserinnen|lesende)(?: (?:erst|nur))? ab 18(?! ?monat)|ab 18(?: jahren?)? (?:empfohlen|geeignet|freigegeben|zu empfehlen)|" +
            "(?:empfohlen|geeignet|lesealter|leseempfehlung|altersempfehlung|freigegeben)[^\\p{L}\\d]+(?:erst )?ab 18(?! ?monat)|" +
            "(?:readers?|suitable for anyone) (?:over |under |aged )?(?:the age of )?18(?! months?)|(?:readers?|ages?) 18 (?:years )?(?:and|or) (?:over|older|up))",
    )

    /** "18+" on its own, in brackets or after a word that speaks of an age or of readers. Not "React 18+", not "2.18+", not "18 + 3", and not the months of a child. */
    val EIGHTEEN_PLUS = Regex(
        "(?:^|[.!?:;] |[(\\[*|/] ?)18 ?\\+(?= ?(?:$|[)\\].,!?;:*|/]|only|readers?|adults?|content|romance|audiences?|due|dark|mature))|" +
            "(?<![a-z])(?:ages?|aged|fsk|usk|ab|readers?|adults?|only|rated|recommended|empfohlen|freigegeben|warning|warnung|mature|strictly)[ :(]{1,3}18 ?\\+(?! ?(?:\\d|mo))|" +
            "(?<![a-z])for 18 ?\\+(?= ?(?:readers?|audiences?|only|adults?|$|[.,;:!?)]))",
    )

    /** The catalogues write an umlaut as one sign or as two. */
    private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()

    private fun List<String>.anyIs(expression: Regex) = any { expression.containsMatchIn(it) }

    /** Whether the genres, subjects and keywords of a book file it under erotica. */
    fun byTerms(terms: List<String>): Boolean {
        val said = terms.map(::plain)
        if (said.anyIs(AGE)) return true
        if (said.anyIs(CLASSIC) && !said.anyIs(EROTIC_LITERATURE)) return false
        if (said.anyIs(CERTAIN)) return true
        val count = said.count { (GENRE.containsMatchIn(it) && !ABOUT.containsMatchIn(it)) || DARK_ROMANCE.containsMatchIn(it) }
        return count >= 2 || (count == 1 && terms.size <= CROWD)
    }

    /** [terms] are genres, subjects and the keywords of the publisher, in whatever words the catalogue has. */
    fun isAdult(title: String = "", subtitle: String = "", description: String = "", terms: List<String> = emptyList()): Boolean {
        val named = listOf(plain(title), plain(subtitle))
        val told = named + plain(description)
        return byTerms(terms) || named.anyIs(TITLE) || told.anyIs(BLURB) || told.anyIs(EIGHTEEN_PLUS)
    }
}
