package ch.schmidtbit.shelfmark.data.model

/** What somebody can be reported for, in the words the server knows (in lower case). */
enum class ReportReason {
    ABUSE, HATE, SEXUAL, SPAM, IMPOSTOR, OTHER;

    val word: String get() = name.lowercase()
}

/**
 * A report to whoever runs the server (see "Blocking and reporting" in supabase/README.md): about
 * the person, or about one thing of theirs, a book on their shelf by the id it has in their library
 * or a loan between the two. What there is to see the server notes down by itself.
 */
data class Report(val personId: String, val reason: ReportReason, val words: String = "", val bookId: Long? = null, val loanId: String? = null) {
    companion object {
        /** The server keeps no more of what somebody writes about it. */
        const val MOST_WORDS = 1000
    }
}
