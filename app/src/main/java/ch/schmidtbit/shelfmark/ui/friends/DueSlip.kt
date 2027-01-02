package ch.schmidtbit.shelfmark.ui.friends

import ch.schmidtbit.shelfmark.data.model.Loan

// The due-date slip that looks out of the pocket with the loans (tools/render/reference/PAGES.md, "Friends"):
// which books are out, who has them, and by when they are wanted back. The website writes the same slip, and
// both are held against tools/render/reference/paper-cases.json.

/** So many lines the slip has. */
internal const val SLIP_LINES = 4

/**
 * A line of the slip. [mine] is whether the reader has the book, otherwise the friend has it. [due] is the day it is
 * wanted back by, or null for no fixed date, and [late] that this day has passed: on the day itself a book is due, not late.
 */
internal data class SlipLine(val loan: Loan, val mine: Boolean, val due: Long?, val late: Boolean)

/**
 * What is written on the slip, and on the pocket it looks out of: how many books of friends are with the reader ([here]), how
 * many of the reader's are with friends ([away]), and how many loans wait for the reader's own word ([waiting]).
 */
internal data class DueSlip(val lines: List<SlipLine>, val here: Int, val away: Int, val waiting: Int)

/**
 * The slip for these [loans]. Only a book that is in the borrower's hands is on it, not one that is asked for or promised. The
 * ones to be back first come first, those without a date last.
 */
internal fun dueSlip(loans: List<Loan>, today: Long): DueSlip {
    val out = loans.filter { it.state.out }
    val (dated, open) = out.partition { it.stillDue != null }
    val here = out.count { !it.lender }
    return DueSlip(
        lines = (dated.sortedBy { it.stillDue } + open).take(SLIP_LINES).map { loan -> SlipLine(loan, mine = !loan.lender, due = loan.stillDue, late = loan.stillDue.let { it != null && it < today }) },
        here = here,
        away = out.size - here,
        waiting = loans.count { it.waitsForMe },
    )
}
