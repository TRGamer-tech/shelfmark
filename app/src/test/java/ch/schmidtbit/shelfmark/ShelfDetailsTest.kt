package ch.schmidtbit.shelfmark

import android.content.Context
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.components.CoverShelf
import ch.schmidtbit.shelfmark.ui.components.DayPickerDialog
import ch.schmidtbit.shelfmark.ui.components.LivelyScope
import ch.schmidtbit.shelfmark.ui.components.Picked
import ch.schmidtbit.shelfmark.ui.components.ROW_INSET_DP
import ch.schmidtbit.shelfmark.ui.components.ROW_SPACING_DP
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfSection
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.ShelfThing
import ch.schmidtbit.shelfmark.ui.components.SpineShelf
import ch.schmidtbit.shelfmark.ui.components.clockTime
import ch.schmidtbit.shelfmark.ui.components.frozen
import ch.schmidtbit.shelfmark.ui.components.litRow
import ch.schmidtbit.shelfmark.ui.components.packRows
import ch.schmidtbit.shelfmark.ui.components.rowRoom
import ch.schmidtbit.shelfmark.ui.components.twinkleOf
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is small on the shelf and easily forgotten: what a screen reader hears of it, what time it takes it to be, and how it stands on a phone that is set up in another way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class ShelfDetailsTest : PageScreenTest() {
    private fun book(title: String): SemanticsNode = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode()
    private fun SemanticsNode.place() = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))
    private fun string(id: Int): String {
        var text = ""
        scenario!!.onActivity { text = it.getString(id) }
        return text
    }

    private fun says(id: Int) = compose.onAllNodesWithText(string(id)).fetchSemanticsNodes().isNotEmpty()

    /** Something by itself on the screen, in the day's theme. */
    private fun alone(content: @Composable () -> Unit) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { it.setContent(content = content) }
        turn(10)
    }

    // ---- what is heard ----

    /** What a screen reader has to say about a thing: its name, and the words that are found in it. Where there is a name as well as words, it says both. */
    private fun heard(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    @Test fun aBookSaysItsTitleOnce() {
        start(night = false)
        // By its spine and by its cover, also one that shows its cover among the spines.
        val turned = appDoes { container.library.allBooks().first { it.title == "Stiller" } }
        assertEquals(listOf("Stiller"), heard(book("Stiller")))
        appDoes { container.library.turn(turned.id, null, out = true, faceOutReading = false) }
        waitFor { has("faceOut_${turned.id}") }
        assertEquals(listOf("Stiller"), heard(book("Stiller")))
        view(ViewMode.COVERS)
        assertEquals(listOf("Stiller"), heard(book("Stiller")))
        // In the list the title is printed beside the cover, and the letter on that says nothing.
        view(ViewMode.LIST)
        val line = compose.onAllNodesWithText("Stiller").onFirst().fetchSemanticsNode()
        assertEquals(heard(line).toString(), 1, heard(line).count { it == "Stiller" })
        assertTrue("${heard(line)}", heard(line).none { it.length == 1 })
    }

    @Test fun aRibbonIsSaidInWords() {
        val items = listOf(
            ShelfItem(1, "Emma", "Jane Austen", null, ribbon = Color.Green, says = "Ausleihbar"), ShelfItem(2, "Momo", "Michael Ende", null), ShelfItem(3, "Dune", "Frank Herbert", null, away = "An Bo verliehen"),
            ShelfItem(4, "Faust", "Goethe", null, ribbon = Color.Green, says = "Am Lesen", away = "An Bo verliehen", faceOut = true),
        )
        fun state(title: String) = book(title).config.getOrNull(SemanticsProperties.StateDescription)
        fun check() {
            assertEquals(listOf("Ausleihbar", null, "An Bo verliehen", "Am Lesen, An Bo verliehen"), listOf("Emma", "Momo", "Dune", "Faust").map { state(it) })
        }
        val sections = listOf(ShelfSection("all", items, title = "Romane", onDecorate = { }))
        alone { ShelfmarkTheme { SpineShelf(sections, { }) } }
        check()
        // The flower says which shelf it is about: there is one on each.
        assertEquals(listOf("Romane: ${string(R.string.ornament_title)}"), compose.onNodeWithTag("decorate_all").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
        scenario!!.onActivity { it.setContent { ShelfmarkTheme { CoverShelf(sections, { }) } } }
        turn(10)
        check()
    }

    @Test fun aBookThatIsBeingReadSaysSoOnAList() {
        var title = ""
        start(night = false) {
            val book = container.library.allBooks().first { it.status == ReadingStatus.READING && it.lentTo.isBlank() }
            title = book.title
            container.database.shelves().insert(Shelf(id = 77, name = "Ferien", position = 9))
            container.database.shelves().link(BookShelf(book.id, 77))
        }
        // On the shelf of its status the heading says it.
        assertNull(book(title).config.getOrNull(SemanticsProperties.StateDescription))
        pullCard()
        reach("filter_list_77")
        waitFor { has("shownNote") }
        lit()
        assertEquals(string(R.string.status_reading), book(title).config.getOrNull(SemanticsProperties.StateDescription))
    }

    // ---- phones that are set up in another way ----

    @Test fun theBookcaseIsNotSeenInAMirror() {
        val items = listOf("Emma", "Momo", "Dune").mapIndexed { i, title -> ShelfItem(i + 1L, title, "", null, pageCount = 300) }
        val chosen = Picked { setOf(2L) }
        alone {
            // A phone in Arabic lays everything out from the right.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ShelfmarkTheme { SpineShelf(listOf(ShelfSection("all", items)), { }, picked = chosen) }
            }
        }
        turn(10)
        assertTrue(book("Emma").place().left < book("Momo").place().left && book("Momo").place().left < book("Dune").place().left)
        // The mark of a chosen book is on that book.
        val mark = compose.onAllNodesWithTag("chosen_2").onFirst().fetchSemanticsNode().boundsInRoot
        val momo = book("Momo").place()
        assertTrue("$mark $momo", mark.center.x in momo.left..momo.right && mark.width > 0f)
    }

    @Test fun whoSwitchesAnimationsOffOnThePhoneFindsTheShelfStandingStill() {
        start(night = false)
        fun ticks(): Int = ShelfStats.ticks.let { before -> turn(20); ShelfStats.ticks - before }
        fun scale(value: Float) {
            Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, value)
            turn(4)
        }
        assertTrue(ticks() > 5)
        scale(0f)
        assertEquals(0, ticks())
        scale(1f)
        assertTrue(ticks() > 5)
    }

    @Test fun theLastBookOfARowHasItsWholeWidth() {
        val dice = Random(3)
        // 851 dp is a common phone on its side, and at 2.75 pixels a gap of two dp is half a pixel too wide.
        for ((density, width) in listOf(2.75f to 851f, 2.75f to 393f, 2.625f to 411f, 3.5f to 360f, 1.5f to 600f)) repeat(150) {
            val things = List(60) { ShelfThing.Spine(ShelfItem(it.toLong(), "Band $it", "", null, pageCount = dice.nextInt(60, 1100))) }
            val rows = packRows(things.map { it.width }, rowRoom(width), ROW_SPACING_DP, density)
            assertEquals(things.indices.toList(), rows.flatMap { it.toList() })
            rows.forEach { row -> assertTrue(litRow(things.slice(row), null, width, density).items.last().right <= width - ROW_INSET_DP + 0.01f) }
            // Rounding never makes room for a book more than there is room for.
            rows.forEach { row -> assertTrue(things.slice(row).sumOf { it.width.toDouble() } + 2.0 * (row.count() - 1) <= rowRoom(width) + 0.001) }
        }
    }

    @Test fun theLinesOfTheListDoNotGlideWithoutMovement() {
        start(night = false) { container.settings.setMotion(false) }
        fun lines() = listOf("Stiller", "Dune", "Momo", "Emma", "Babel", "Faust", "Middlemarch").map { title ->
            compose.onAllNodesWithText(title).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        }
        fun sorted(order: SortOrder) {
            val before = lines()
            appDoes { container.settings.setSort(order) }
            waitFor { lines() != before }
        }
        view(ViewMode.LIST)
        sorted(SortOrder.AUTHOR)
        turn(30)
        sorted(SortOrder.TITLE)
        val there = lines()
        turn(30)
        assertEquals(lines(), there)
    }

    // ---- what time it is ----

    @Test fun theNoteGoesWithTheTime() {
        clockTime = LocalTime.of(8, 0)
        start(night = false) {
            container.settings.setProfileName("")
            container.settings.setMotion(false)
        }
        assertTrue(says(R.string.greeting_morning))
        // The app stays in memory, and somebody comes back to it in the evening.
        scenario!!.moveToState(Lifecycle.State.CREATED)
        clockTime = LocalTime.of(20, 0)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        turn(6)
        assertTrue(says(R.string.greeting_evening) && !says(R.string.greeting_morning))
        // And it also goes on while it is looked at.
        clockTime = LocalTime.of(23, 0)
        compose.turnClock(60_000)
        turn(6)
        assertTrue(says(R.string.greeting_night))
    }

    @Test fun midnightIsNotMissedWhileTheShelfIsOpen() {
        day = LocalDate.of(2026, 12, 31)
        start(night = false) {
            container.settings.setProfileName("")
            container.settings.setMotion(false)
            container.settings.setFestive(true)
        }
        assertTrue(says(R.string.greeting_new_years_eve))
        day = LocalDate.of(2027, 1, 1)
        compose.turnClock(60_000)
        turn(6)
        assertTrue(says(R.string.greeting_new_year))
    }

    @Test fun fireworksBurnBehindAnEmptyShelfToo() {
        day = LocalDate.of(2026, 12, 31)
        frozen = null
        appDoes {
            container.settings.setFestive(true)
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("emptyStillLife") }
        ShelfStats.lineCalls = 0
        // About one burst in two seconds, and the first when its light is worked out.
        repeat(120) {
            if (ShelfStats.lineCalls > 0) return
            turn(2)
            compose.onRoot().captureToImage()
            waitFor { ShelfStats.working.get() == 0 }
        }
        throw AssertionError("not one star in twelve seconds")
    }

    @Test fun fairyLightsWithoutAClockStandStillHalfWay() {
        var still = emptyList<Float>()
        var moving = emptyList<Float>()
        alone {
            still = List(2) { twinkleOf(it)() }
            LivelyScope { moving = List(2) { twinkleOf(it)() } }
        }
        // The shelf of a friend has no clock: there both groups are as bright as without movement, and not one of them nearly out.
        assertEquals(listOf(0.85f, 0.85f), still)
        assertTrue("$moving", moving[0] != moving[1])
    }

    // ---- the date ----

    private val third = LocalDate.of(2026, 6, 3).toEpochDay()

    @Test fun aHalfTypedDateTakesNothingAway() {
        val picked = mutableListOf<Long?>()
        alone { ShelfmarkTheme { DayPickerDialog(third, { }) { picked += it } } }
        compose.onNode(hasContentDescription(string(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode))).performClick()
        turn(10)
        compose.onNode(hasSetTextAction()).performTextReplacement("3102202")
        turn(6)
        compose.onNodeWithTag("dayOk").assertIsNotEnabled()
        compose.onNodeWithTag("dayOk").performClick()
        turn(6)
        assertEquals(emptyList<Long?>(), picked)
        // A whole one is taken over, and only the button for that clears it.
        compose.onNode(hasSetTextAction()).performTextReplacement("05062026")
        turn(6)
        compose.onNodeWithTag("dayOk").performClick()
        compose.onNodeWithTag("dayClear").performClick()
        turn(6)
        assertEquals(listOf(third + 2, null), picked)
    }

    @Test fun aDayThatHasToBeThereCannotBeCleared() {
        alone { ShelfmarkTheme { DayPickerDialog(third, { }, clearable = false) { } } }
        assertTrue(has("dayOk") && !has("dayClear"))
    }

    @Test @Config(qualifiers = "de-w640dp-h340dp-land-xhdpi") fun everyDayOfTheMonthCanBeReachedOnAPhoneOnItsSide() {
        val picked = mutableListOf<Long?>()
        alone { ShelfmarkTheme { DayPickerDialog(third, { }) { picked += it } } }
        val last = compose.onNode(hasText("28. Juni 2026", substring = true))
        // There is room for the first two weeks.
        assertEquals(0f, last.fetchSemanticsNode().boundsInRoot.height)
        val month = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollAction()
        compose.onAllNodes(month).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2_000f) }
        repeat(6) {
            turn(6)
            compose.layOutDialog()
        }
        last.performClick()
        turn(6)
        compose.onNodeWithTag("dayOk").performClick()
        assertEquals(listOf<Long?>(third + 25), picked)
    }

    /** The app has English and German. On a phone in French its texts are English, and the calendar beside them was French. */
    @Test @Config(qualifiers = "fr-w360dp-h780dp-480dpi") fun onAPhoneInFrenchTheCalendarIsEnglishLikeTheTexts() {
        alone { ShelfmarkTheme { DayPickerDialog(third, { }) { } } }
        compose.layOutDialog()
        fun says(text: String) = compose.onAllNodes(hasText(text, substring = true, ignoreCase = true)).fetchSemanticsNodes().size
        assertTrue(says("June") > 0)
        assertEquals(0, says("juin"))
    }
}
