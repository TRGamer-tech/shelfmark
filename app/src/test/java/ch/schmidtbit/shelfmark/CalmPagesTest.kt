package ch.schmidtbit.shelfmark

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import ch.schmidtbit.shelfmark.data.cart.Cart
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.remote.BookSource
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages without a picture of their own (tools/render/reference/PAGES.md, section 7): slips on the desk, the camera, and the first start. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class CalmPagesTest : PageScreenTest() {
    /** A catalogue that knows a few books by heart. */
    private object Catalogue : BookSource {
        override val name = "calm"
        override val suggests = true
        val hits = listOf(
            RemoteBook("Der Vorleser", authors = listOf("Bernhard Schlink"), isbn = "9783257229530", publisher = "Diogenes", year = "1997", pageCount = 206, format = BookFormat.PAPERBACK, language = "de", description = "Sie ist reizbar, rätselhaft und viel älter als er. Und sie wird seine erste Leidenschaft."),
            RemoteBook("Vorlesungen über die Philosophie der Geschichte", authors = listOf("Georg Wilhelm Friedrich Hegel"), year = "1837", pageCount = 568, format = BookFormat.HARDCOVER, language = "de"),
            RemoteBook("Vorlesetage", authors = listOf("Astrid Lindgren"), isbn = "9783551551672", year = "2004", publisher = "Oetinger", pageCount = 160),
            RemoteBook("Das Vorleserecht", year = "1988"),
        )

        override suspend fun search(query: String, limit: Int, lang: String, partial: Boolean): List<RemoteBook> = if ("vorl" in query.lowercase()) hits else emptyList()
        override suspend fun byIsbn(isbn: String, lang: String): RemoteBook? = hits.firstOrNull { it.isbn == isbn }
    }

    override val catalogues: List<BookSource> = listOf(Catalogue)

    private fun add(way: String) {
        tap("addBook")
        tap(way)
        turn(12)
    }

    private fun type(tag: String, text: String) {
        waitFor { has(tag) }
        compose.onNodeWithTag(tag).performTextInput(text)
        turn(12)
    }

    private fun settings(night: Boolean) {
        start(night)
        pullCard()
        tap("openSettings")
        waitFor { has("openDecorate") }
        turn(12)
        picture("settings", night)
        compose.bringInSight("importCsv") { turn(12) }
        picture("settings_lower", night)
        compose.bringInSight("newTheme") { turn(12) }
        tap("newTheme")
        turn(12)
        picture("theme", night)
        tap("colourAccent")
        turn(12)
        picture("theme_colour", night)
    }

    @Test fun settingsByDay() = settings(false)

    @Test fun settingsAtNight() = settings(true)

    private fun adding(night: Boolean) {
        start(night)
        tap("addBook")
        turn(12)
        picture("add", night)
        tap("addSearch")
        turn(12)
        picture("search_begins", night)
        type("searchField", "vorles")
        waitFor { compose.onAllNodesWithText("Vorlesetage").fetchSemanticsNodes().isNotEmpty() }
        val lindgren = Cart.keyOf(Catalogue.hits[2].toBook())
        tap("cartToggle_$lindgren")
        turn(12)
        picture("search", night)
        compose.onAllNodesWithText("Der Vorleser").onFirst().performClick()
        waitFor { has("previewSheet") }
        turn(12)
        picture("preview", night)
        tap("previewCart")
        turn(12)
        tap("openCart")
        waitFor { has("cartList") }
        turn(12)
        picture("cart", night)
        tap("cartItem_$lindgren")
        waitFor { has("cartOne") }
        turn(12)
        picture("cart_one", night)
    }

    @Test fun addingByDay() = adding(false)

    @Test fun addingAtNight() = adding(true)

    private fun writing(night: Boolean) {
        start(night)
        add("addManual")
        waitFor { has("fieldTitle") }
        type("fieldTitle", "Der Zauberberg")
        type("fieldAuthors", "Thomas Mann")
        picture("edit_new", night)
        compose.bringInSight("editToCart") { turn(12) }
        picture("edit_new_lower", night)
        back()
        waitFor { has("discardDialog") }
        turn(12)
        picture("discard", night)
    }

    @Test fun writingByDay() = writing(false)

    @Test fun writingAtNight() = writing(true)

    @Test fun scanning() {
        start(false)
        add("addScan")
        waitFor { has("isbnField") }
        type("isbnField", "9783257229530")
        picture("scan", false)
        tap("cartStraight")
        tap("isbnLookup")
        waitFor { has("cartNote") }
        turn(12)
        picture("scan_cart", false)
    }

    private fun first(night: Boolean) {
        appDoes { container.settings.setTheme(if (night) "ember" else "paper") }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("onboarding") }
        bars()
        turn(12)
        picture("first_start", night)
        tap("onboardingNext")
        waitFor { has("onboardingName") }
        type("onboardingName", "Ivy")
        picture("first_name", night)
        tap("onboardingNext")
        waitFor { has("startEmpty") }
        turn(12)
        picture("first_shelf", night)
    }

    @Test fun theFirstStartByDay() = first(false)

    @Test fun theFirstStartAtNight() = first(true)
}
