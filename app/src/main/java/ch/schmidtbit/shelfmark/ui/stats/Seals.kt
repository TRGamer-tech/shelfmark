package ch.schmidtbit.shelfmark.ui.stats

import ch.schmidtbit.shelfmark.data.stats.Milestone
import ch.schmidtbit.shelfmark.data.stats.MilestoneCategory

// The milestones are a printed pass with five seals in a row for every kind (tools/render/reference/PAGES.md,
// "Milestones"). Which five, and which of them are gold, is worked out here. The website counts the same,
// and both are held against tools/render/reference/furniture-cases.json.

/** So many seals fit into a row of the pass. */
internal const val SEALS_IN_A_ROW = 5

/** The rows of the pass from top to bottom. */
internal val PassRows = listOf(
    MilestoneCategory.BOOKS,
    MilestoneCategory.PAGES,
    MilestoneCategory.HOURS,
    MilestoneCategory.SESSIONS,
    MilestoneCategory.STREAK,
    MilestoneCategory.REVIEWS,
    MilestoneCategory.QUOTES,
    MilestoneCategory.LONG_BOOKS,
)

/** A seal of the pass: [gold] once its [tier] was reached, pressed into the paper without foil before. */
internal data class Seal(val tier: Int, val gold: Boolean)

/**
 * The seals of a kind. Most kinds have more tiers than fit into a row, so the row moves on with the reader:
 * from the fifth seal on the last one is always the next to reach, until there is none left.
 */
internal fun Milestone.seals(): List<Seal> {
    val from = (reached - SEALS_IN_A_ROW + 1).coerceIn(0, tiers.size - SEALS_IN_A_ROW)
    return List(SEALS_IN_A_ROW) { Seal(tiers[from + it], gold = from + it < reached) }
}

/** How large the number on a seal is set, in dp. Long ones are smaller, so that they stay within the rings. */
internal fun sealSize(number: String): Float = when (number.length) {
    0, 1, 2 -> 20f
    3 -> 17f
    4 -> 13.5f
    5, 6 -> 12f
    else -> 10f
}
