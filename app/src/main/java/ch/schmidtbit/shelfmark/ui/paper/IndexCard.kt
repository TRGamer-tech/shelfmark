package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

// How a page gets something onto its card. The card index stands at the lower edge of the app, outside of
// the pages, and stays where it is while they come and go. So a page lays what belongs on its card into a
// slot (IndexCard), and the index takes it from there. The website has the same under the same name.

/**
 * Where the pages lay what stands on their card. The frame of the app has one, gives it the [state] of its card, provides it as
 * [LocalIndexCard] around the pages and hands [content] to its [CardIndex].
 */
@Stable
class IndexCardSlot(private val state: CardState? = null) {
    private val laid = mutableStateListOf<@Composable ColumnScope.() -> Unit>()

    /** What stands on the card, or null while no page has anything for it. While one page makes way for another both are there: the one that came last counts. */
    val content: (@Composable ColumnScope.() -> Unit)? get() = laid.lastOrNull()

    /** Pushes the card back, for something on it that opens elsewhere on the page. A page that is left takes its card along by itself. */
    fun push() { state?.push() }

    internal fun lay(card: @Composable ColumnScope.() -> Unit) { laid += card }

    internal fun take(card: @Composable ColumnScope.() -> Unit) { laid -= card }
}

/** The slot of the frame. Where there is none, a page works without a card. */
val LocalIndexCard = staticCompositionLocalOf { IndexCardSlot() }

/**
 * What the page has on its card of the index. It may stand anywhere on the page and draws nothing there: the [content] is on the
 * card, and only while that is up. What it reads of the page's state is always the latest.
 */
@Composable
fun IndexCard(content: @Composable ColumnScope.() -> Unit) {
    val slot = LocalIndexCard.current
    val latest by rememberUpdatedState(content)
    DisposableEffect(slot) {
        // It is composed in the index and not on the page: from there too it finds the way back into its box.
        val card: @Composable ColumnScope.() -> Unit = { CompositionLocalProvider(LocalIndexCard provides slot) { latest() } }
        slot.lay(card)
        onDispose { slot.take(card) }
    }
}
