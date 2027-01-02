package ch.schmidtbit.shelfmark

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.rememberToday
import ch.schmidtbit.shelfmark.ui.stats.CalendarScreen
import ch.schmidtbit.shelfmark.ui.stats.GoalsScreen
import ch.schmidtbit.shelfmark.ui.stats.RecapScreen
import ch.schmidtbit.shelfmark.ui.stats.StatsScreen
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** The pages of the statistics when something happens around them: a day ends, the phone is turned, the letters are large, a goal begins later. */
class YearPagesTest : PaperPageTest() {
    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    private fun goals() {
        show { GoalsScreen(onBack = { }, today = calendarDay) }
        waitForTag("goalCard")
        rest()
    }

    private fun save(vararg goals: Goal) = appDoes { goals.forEach { container.library.saveGoal(it) } }
    private fun kept() = appDoes { container.library.goals.first() }

    /** What is on the card with this name on it. */
    private fun card(name: String): List<String> = compose.onAllNodesWithTag("goalCard").fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].map { text -> text.text } }.first { name in it }

    // ---- what a goal says ----

    @Test fun aGoalThatBeginsLaterSaysSoAndIsNeitherAheadNorBehind() {
        save(Goal(name = "Im Juni", kind = GoalKind.BOOKS, target = 10, startDay = day("2027-06-01"), endDay = day("2027-06-30")))
        goals()
        val june = card("Im Juni")
        assertTrue("$june", "Ein Buch alle 3 Tage bringt dich ans Ziel" in june)
        assertTrue("$june", "Beginnt am 01.06.2027" in june && "01.06.2027 bis 30.06.2027 · noch 30 Tage" in june)
        assertFalse("$june", "Im Plan" in june || "Im Rückstand" in june)
        shot("goals_later_day")
    }

    @Test fun oneADayIsSaidInWordsOfItsOwn() {
        // 23 books and 9,100 pages were read this year, and six days of it are left.
        save(
            Goal(name = "Bücher", kind = GoalKind.BOOKS, target = 27, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY),
            Goal(name = "Seiten", kind = GoalKind.PAGES, target = 9_106, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY),
            Goal(name = "Viele", kind = GoalKind.PAGES, target = 9_112, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY),
        )
        goals()
        scrollToText("goals", "Bücher")
        assertTrue("${card("Bücher")}", "Ein Buch pro Tag bringt dich ans Ziel" in card("Bücher"))
        scrollToText("goals", "Seiten")
        assertTrue("${card("Seiten")}", "1 Seite pro Tag bringt dich ans Ziel" in card("Seiten"))
        scrollToText("goals", "Viele")
        assertTrue("${card("Viele")}", "2 Seiten pro Tag bringen dich ans Ziel" in card("Viele"))
    }

    // ---- a goal is set ----

    private fun restorable(page: @Composable () -> Unit) = StateRestorationTester(compose).apply {
        setContent { ShelfmarkTheme("paper") { CompositionLocalProvider(LocalContainer provides container, LocalMotion provides false, content = page) } }
        rest()
    }

    private fun StateRestorationTester.turnThePhone() {
        compose.mainClock.autoAdvance = true
        emulateSavedInstanceStateRestore()
        compose.mainClock.autoAdvance = false
        rest()
    }

    private fun replace(tag: String, text: String) {
        scrollIntoView(tag)
        compose.onNodeWithTag(tag).performTextReplacement(text)
        rest()
    }

    @Test fun aGoalThatIsBeingSetIsStillThereWhenThePhoneIsTurned() {
        val phone = restorable { GoalsScreen(onBack = { }, today = calendarDay) }
        tap("newGoal")
        tap("goalKind_PAGES")
        replace("goalTarget", "500")
        tap("goalRepeat_ONCE")
        replace("goalName", "Sommer")
        phone.turnThePhone()
        waitForTag("goalSave")
        assertTrue(says("Neues Ziel"))
        tap("goalSave")
        waitFor { kept().any { it.name == "Sommer" } }
        assertEquals(Triple(GoalKind.PAGES, 500, GoalRepeat.ONCE), kept().first { it.name == "Sommer" }.let { Triple(it.kind, it.target, it.repeat) })
        // One that is changed comes back as the same one.
        tapText("Sommer")
        replace("goalTarget", "700")
        phone.turnThePhone()
        waitForTag("goalSave")
        tap("goalSave")
        waitFor { kept().first { it.name == "Sommer" }.target == 700 }
        assertEquals(2, kept().size)
    }

    @Test fun aGoalThatCannotBeKeptSaysSo() {
        goals()
        // As on a phone without any room left.
        appDoes { container.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON goals BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END") }
        ShadowToast.reset()
        tap("newGoal")
        tap("goalSave")
        waitFor { ShadowToast.getTextOfLatestToast() == "Das konnte nicht gespeichert werden. Ist auf diesem Gerät noch Platz?" }
        assertEquals(1, kept().size)
    }

    @Test fun anEndBeforeTheBeginningSaysWhyItCannotBeSaved() {
        save(Goal(name = "Verdreht", target = 3, startDay = day("2027-02-01"), endDay = day("2027-01-01")))
        goals()
        tapText("Verdreht")
        waitForTag("goalBackwards")
        compose.onNodeWithTag("goalSave").assertIsNotEnabled()
        // Every month has an end after its beginning, whatever these days say.
        tap("goalRepeat_MONTHLY")
        assertFalse(has("goalBackwards"))
        compose.onNodeWithTag("goalSave").assertIsEnabled()
    }

    @Test fun bothDaysOfAGoalCanBeReadInLargeLetters() {
        RuntimeEnvironment.setFontScale(2f)
        try {
            goals()
            tap("newGoal")
            tap("goalRepeat_ONCE")
            scrollIntoView("goalUntil")
            shot("goal_dialog_large_day")
            val (from, until) = listOf("goalFrom", "goalUntil").map { node(it) }
            assertEquals("Von 01.01.2026" to "Bis 31.12.2026", wordsOf("goalFrom") to wordsOf("goalUntil"))
            // Each on a line of its own, and neither squeezed: they are about as wide as each other.
            assertTrue("${from.boundsInRoot} ${until.boundsInRoot}", until.positionInRoot.y >= from.positionInRoot.y + from.size.height)
            assertTrue("${from.size} ${until.size}", until.size.width > from.size.width * 0.8f && until.size.height == from.size.height)
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    // ---- the day ends ----

    private class Phone : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private fun Phone.goes(to: Lifecycle.State) {
        compose.runOnUiThread { lifecycle.currentState = to }
        rest()
    }

    @Test fun anAppLeftOpenOvernightCountsByTheNewDay() {
        save(Goal(name = "Jeden Tag", kind = GoalKind.PAGES, target = 30, startDay = 0, endDay = 0, repeat = GoalRepeat.DAILY))
        val phone = Phone().apply { compose.runOnUiThread { lifecycle.currentState = Lifecycle.State.RESUMED } }
        show { CompositionLocalProvider(LocalLifecycleOwner provides phone) { GoalsScreen(onBack = { }, today = rememberToday { calendarDay }) } }
        waitFor { has("goalCard") && card("Jeden Tag").any { "26.12.2026 bis 26.12.2026" in it } }
        phone.goes(Lifecycle.State.CREATED)
        calendarDay = LocalDate.of(2027, 1, 1)
        phone.goes(Lifecycle.State.RESUMED)
        waitFor { card("Jeden Tag").any { "01.01.2027 bis 01.01.2027" in it } }
        // And a new year has begun. Nobody is behind with it in the morning.
        assertTrue("${card("Jeden Tag")}", "Im Plan" in card("Jeden Tag"))
        val year = card("24 Bücher, jedes Jahr")
        assertTrue("$year", "Im Plan" in year && year.any { "01.01.2027 bis 31.12.2027 · noch 365 Tage" in it } && year.any { it.startsWith("0 von 24 Bücher") })
    }

    // ---- for those who do not see it ----

    private fun saysOf(tag: String): String = compose.onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    @Test fun todayIsSaidAndNotOnlyShown() {
        show { CalendarScreen(onBack = { }, onOpenBook = { }, today = calendarDay) }
        waitFor { "Seiten" in saysOf("day_15") }
        assertTrue(saysOf("day_26"), saysOf("day_26").startsWith("Heute, 26. Dezember 2026"))
        assertEquals("15. Dezember 2026, 80 Seiten · 1 h 25 min, Die Verwandlung", saysOf("day_15"))
        assertEquals(1, compose.onAllNodes(hasContentDescription("Heute", substring = true)).fetchSemanticsNodes().size)
    }

    @Test fun theMonthThatIsRunningIsSaidAndNotOnlyRed() {
        show(tab = 2) { StatsScreen(onGoals = { }, onCalendar = { }, onRecap = { }, onMilestones = { }, today = calendarDay) }
        waitFor { saysOf("month_8") == "August: 4 Bücher" }
        assertEquals("Dezember, dieser Monat: 1 Buch", saysOf("month_12"))
    }

    // ---- what is counted ----

    @Test @Config(qualifiers = "+h2300dp") fun theListsOfTheLibraryAddUpToAllOfItsBooks() {
        show(tab = 2) { StatsScreen(onGoals = { }, onCalendar = { }, onRecap = { }, onMilestones = { }, today = calendarDay) }
        waitFor { has("library") && saysOf("month_8") == "August: 4 Bücher" }
        val slip = compose.onAllNodesWithTag("library").onFirst().fetchSemanticsNode().children.mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.map { text -> text.text } }.filter { it.size == 2 }.associate { it[0] to it[1] }
        assertEquals("48", slip["Bücher"])
        assertEquals(48, listOf("Am Lesen", "Gelesen", "Ungelesen", "Wunschliste", "Abgebrochen").sumOf { slip.getValue(it).toInt() })
    }

    @Test fun theDatabaseCountsAsThePagesDid() = appDoes {
        assertEquals(container.library.quotes.first().size, container.library.quoteCount.first())
        fun away(book: Book) = book.lentTo.isNotBlank() || book.ownership == Ownership.BORROWED
        suspend fun alone(change: (Book) -> Book) = container.library.allBooks().forEachIndexed { i, book ->
            val home = book.copy(ownership = Ownership.OWNED, lentTo = "")
            container.library.modify(book.id) { if (i == 0) change(home) else home }
        }
        for (change in listOf<(Book) -> Book>({ it }, { it.copy(lentTo = "Mama") }, { it.copy(lentTo = "  ") }, { it.copy(ownership = Ownership.BORROWED) }, { it.copy(ownership = Ownership.NOT_OWNED) })) {
            alone(change)
            assertEquals(container.library.allBooks().any(::away), container.library.anyAway.first())
        }
    }

    @Test fun theStreakOfTheLookBackSaysWhatItIs() {
        show { RecapScreen(onBack = { }, onOpenBook = { }, today = calendarDay) }
        waitForText("Längste Lesesträhne")
        assertFalse(compose.onAllNodesWithText("Rekord").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun aYearOfCoversComesInPartsAndTheNextOneBeginsAgain() {
        appDoes {
            for (year in listOf(2025, 2026)) container.database.books().insertAll(List(60) { i ->
                Book(id = year * 100L + i, title = "Band $i", authors = "Jane Austen", status = ReadingStatus.READ, readCount = 1, finishedOn = LocalDate.of(year, 1, 1).toEpochDay() + i)
            })
        }
        show { RecapScreen(onBack = { }, onOpenBook = { }, today = calendarDay) }
        waitForTag("recapYear")
        tap("recapYear")
        fun covers() = compose.onAllNodes(SemanticsMatcher("is a cover") { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().startsWith("recapBook_") }).fetchSemanticsNodes().size
        waitFor { covers() == 12 }
        scrollIntoView("recapAll")
        tap("recapAll")
        assertEquals(36, covers())
        scrollIntoView("recapPrev")
        tap("recapPrev")
        assertEquals(12, covers())
        assertTrue(compose.onAllNodes(hasText("2025")).fetchSemanticsNodes().isNotEmpty())
    }
}
