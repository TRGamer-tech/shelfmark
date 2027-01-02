package ch.schmidtbit.shelfmark.ui

import androidx.compose.runtime.Composable
import ch.schmidtbit.shelfmark.ui.components.rememberAsTimeGoesBy
import java.time.LocalDate

/**
 * Today, for a page that counts by it. The [calendar] is looked at again whenever the app comes to the front, and every
 * minute while it is there: an app that was left open in the evening would go on counting by the day before.
 */
@Composable
fun rememberToday(calendar: () -> LocalDate = LocalDate::now): LocalDate = rememberAsTimeGoesBy(calendar).value
