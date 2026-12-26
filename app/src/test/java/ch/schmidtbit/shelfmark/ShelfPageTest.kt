package ch.schmidtbit.shelfmark

import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The shelf as the first page of the card index (tools/render/reference/PAGES.md): the note on the wall, the labels of
 * brass, and the card at the lower edge that has everything the bars used to hold.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class ShelfPageTest : PageScreenTest() {
    override val server = ServerConfig("https://example.supabase.co", "sb_publishable_test")

    private fun book(title: String) = compose.onAllNodesWithContentDescription(title).onFirst()

    // ---- how it looks ----

    private fun looks(night: Boolean) {
        start(night)
        picture("shelf", night)
        pullCard()
        lit()
        picture("shelf_card", night)
        tap("tabLibrary")
        scrollBy(300f)
        picture("shelf_scrolled", night)
        view(ViewMode.COVERS)
        picture("shelf_covers", night)
        view(ViewMode.LIST)
        picture("shelf_list", night)
    }

    @Test fun theShelfByDay() = looks(false)

    @Test fun theShelfAtNight() = looks(true)

    private fun others(night: Boolean) {
        start(night) {
            val dune = container.library.allBooks().first { it.title == "Dune" }.id
            container.settings.setTimer(TimerState(dune, runningSince = null, accumulatedSeconds = 1264, startedAt = 1, startPage = 1))
            container.library.createShelf("Noch leer")
        }
        picture("shelf_timed", night)
        scrollBy(9_000f)
        picture("shelf_own_lists", night)
        pullCard()
        tap("filter_NONE")
        lit()
        picture("shelf_filtered", night)
        pullCard()
        tap("menuSelect")
        listOf("Schachnovelle", "Stiller").forEach { book(it).performClick() }
        lit()
        picture("shelf_choosing", night)
        tap("selectList")
        lit()
        picture("shelf_choosing_lists", night)
    }

    @Test fun moreOfTheShelfByDay() = others(false)

    @Test fun moreOfTheShelfAtNight() = others(true)

    private fun messages(night: Boolean) {
        start(night) {
            container.settings.setSignedOutNotice(true)
            val dune = container.library.allBooks().first { it.title == "Dune" }.id
            container.settings.setTimer(TimerState(dune, runningSince = null, accumulatedSeconds = 1264, startedAt = 1, startPage = 1))
        }
        picture("shelf_signed_out", night)
        pullCard()
        tap("menuSelect")
        // The notice has pushed the shelves down: the book comes out from behind the card first.
        scrollBy(330f)
        book("Dune").performClick()
        turn(12)
        tap("selectFavourite")
        waitFor { compose.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isNotEmpty() }
        turn(10)
        picture("shelf_undo", night)
        // On a page behind the main ones the strip of the timed book is at the lower edge.
        pullCard()
        tap("openSettings")
        turn(12)
        picture("strip_at_the_edge", night)
    }

    @Test fun messagesByDay() = messages(false)

    @Test fun messagesAtNight() = messages(true)

    private fun nothingYet(night: Boolean) {
        start(night)
        appDoes { container.library.allBooks().forEach { container.library.deleteBook(it.id) } }
        waitFor { has("emptyStillLife") }
        lit()
        picture("shelf_empty", night)
    }

    @Test fun anEmptyShelfByDay() = nothingYet(false)

    @Test fun anEmptyShelfAtNight() = nothingYet(true)

    private fun decorating(night: Boolean) {
        start(night)
        tap("decorate_NONE")
        waitFor { has("decorateView") }
        lit()
        picture("decorate_shelf", night)
        tap("decorateTab_WALL")
        lit()
        picture("decorate_wall", night)
        tap("decorateTab_MOOD")
        lit()
        picture("decorate_mood", night)
    }

    @Test fun decoratingByDay() = decorating(false)

    @Test fun decoratingAtNight() = decorating(true)

    private fun aFriend(night: Boolean) {
        start(night) {
            val library = ShareCodec.buildLibrary("friend-1", "Anna", container.library.allBooks(), emptyList(), emptyList(), includeStatus = true, includeRatings = true)
            container.social.import(Envelope(type = Envelope.TYPE_LIBRARY, library = library))
        }
        tap("tabFriends")
        tap("friendCard")
        waitFor { has("coverShelf") }
        turn(12)
        picture("friend", night)
        pullCard("friendTab")
        picture("friend_card", night)
        compose.onAllNodesWithText("Ausleihbar").onFirst().performClick()
        turn(20)
        picture("friend_filtered", night)
        book("Babel").performClick()
        waitFor { has("friendBookSheet") }
        turn(20)
        picture("friend_book", night)
    }

    @Test fun aFriendsShelfByDay() = aFriend(false)

    @Test fun aFriendsShelfAtNight() = aFriend(true)
}
