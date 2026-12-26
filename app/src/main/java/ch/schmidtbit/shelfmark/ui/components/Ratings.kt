package ch.schmidtbit.shelfmark.ui.components

import kotlin.math.roundToInt

/** What tapping star number [star] does to the current [rating]: whole, then half, then clear. */
fun nextRating(rating: Float, star: Int): Float = when (rating) {
    star.toFloat() -> star - 0.5f
    star - 0.5f -> 0f
    else -> star.toFloat()
}

/** The rating a screen reader asked for, on the half star steps there are. */
fun ratingFor(asked: Float): Float = ((asked.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 5f) * 2).roundToInt() / 2f
