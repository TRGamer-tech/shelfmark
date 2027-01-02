package ch.schmidtbit.shelfmark

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.contrast
import ch.schmidtbit.shelfmark.ui.paper.BarCode
import ch.schmidtbit.shelfmark.ui.paper.BarSize
import ch.schmidtbit.shelfmark.ui.paper.BrassLabel
import ch.schmidtbit.shelfmark.ui.paper.BrassPlate
import ch.schmidtbit.shelfmark.ui.paper.CardHeading
import ch.schmidtbit.shelfmark.ui.paper.CardIndex
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.Chance
import ch.schmidtbit.shelfmark.ui.paper.Chillies
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.Cut
import ch.schmidtbit.shelfmark.ui.paper.DayInks
import ch.schmidtbit.shelfmark.ui.paper.Desk
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.ExLibris
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Highlighters
import ch.schmidtbit.shelfmark.ui.paper.IndexTab
import ch.schmidtbit.shelfmark.ui.paper.Knob
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.Lamp
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.Marked
import ch.schmidtbit.shelfmark.ui.paper.MarkerButton
import ch.schmidtbit.shelfmark.ui.paper.NightInks
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperStats
import ch.schmidtbit.shelfmark.ui.paper.PaperTheme
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.Pencil
import ch.schmidtbit.shelfmark.ui.paper.Pieces
import ch.schmidtbit.shelfmark.ui.paper.PlainWall
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Ribbon
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Seal
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Tally
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.TickWord
import ch.schmidtbit.shelfmark.ui.paper.TimerStrip
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.bindingFor
import ch.schmidtbit.shelfmark.ui.paper.bindingOf
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.pictured
import ch.schmidtbit.shelfmark.ui.paper.rememberCardState
import ch.schmidtbit.shelfmark.ui.paper.tiltOf
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.schemeOf
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.Code39Reader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The parts the pages are made of (tools/render/reference/PAGES.md): how they look by day and at night, and what they are to a finger, a keyboard and a screen reader. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class PaperKitTest {
    @get:Rule val compose = createComposeRule()

    private fun show(night: Boolean = false, motion: Boolean = false, wall: String = "", content: @Composable () -> Unit) = compose.setContent {
        ShelfmarkTheme(if (night) "ember" else "paper", wall = wall) { CompositionLocalProvider(LocalMotion provides motion, content = content) }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        // The wall is read beside the main thread and comes up when it is there.
        compose.waitUntil(60_000) { ShelfStats.working.get() == 0 }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    // ---- how they look ----

    private val tabs = listOf(
        IndexTab("Regal", Icons.AutoMirrored.Rounded.MenuBook, TabColour.CREAM, "tabLibrary"),
        IndexTab("Listen", Icons.Rounded.Bookmarks, TabColour.SAGE, "tabLists"),
        IndexTab("Statistik", Icons.Rounded.BarChart, TabColour.BLUE, "tabStats"),
        IndexTab("Zitate", Icons.Rounded.FormatQuote, TabColour.OCHRE, "tabQuotes"),
        IndexTab("Freunde", Icons.Rounded.Group, TabColour.ROSE, "tabFriends", flag = 2, flagTag = "loansBadge"),
    )

    @Test @Config(qualifiers = "de-w360dp-h2560dp-480dpi") fun theWholeKitByDay() { show { Kit() }; shot("kit_day") }

    @Test @Config(qualifiers = "de-w360dp-h2560dp-480dpi") fun theWholeKitAtNight() { show(night = true) { Kit() }; shot("kit_night") }

    /** The same things in the same places as in the approved picture of the shelf, so that the two can be laid over each other. */
    @Test fun theShelfByDay() { show { ShelfScene(false) }; shot("kit_shelf_day") }

    @Test fun theShelfAtNight() { show(night = true, wall = "night_sky") { ShelfScene(false) }; shot("kit_shelf_night") }

    @Test fun theCardByDay() { show { ShelfScene(true) }; shot("kit_card_day") }

    @Test fun theCardAtNight() { show(night = true, wall = "night_sky") { ShelfScene(true) }; shot("kit_card_night") }

    @Test fun theDeskByDay() { show { FriendsScene() }; shot("kit_desk_day") }

    @Test fun theDeskAtNight() { show(night = true) { FriendsScene() }; shot("kit_desk_night") }

    @Composable
    private fun ShelfScene(up: Boolean) {
        val inks = inks()
        Box(Modifier.fillMaxSize()) {
            PlainWall(Modifier.matchParentSize())
            Slip(Modifier.offset(24.dp, 52.dp).width(312.dp), tilt = -0.8f, tack = Tacked.MIDDLE, padding = PaddingValues(start = 20.dp, top = 15.dp, end = 18.dp, bottom = 17.dp)) {
                Column {
                    Text("Guten Tag, Ivy", color = inks.hand, style = Hand(31f, 32f))
                    Text("21 Bücher in deinen Regalen", Modifier.padding(top = 1.dp), color = inks.soft, style = Typed(12.5f, 16f, spacing = -0.35f))
                    Spacer(Modifier.padding(top = 12.dp, bottom = 13.dp).fillMaxWidth().height(1.dp).background(Color(90, 65, 40).copy(alpha = 0.32f)))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        BookCover("Middlemarch", "", null, Modifier.size(52.dp, 78.dp), ratio = null)
                        Column(Modifier.weight(1f)) {
                            Text("WEITERLESEN", color = inks.red, style = Print(10.5f, 13f, weight = 600, spacing = 1.9f))
                            Text("Middlemarch", color = inks.ink, style = Print(22f, 25f, weight = 600))
                            PageBar(0.33f, Modifier.padding(top = 7.dp), cover = Color(0xFF94411D), label = "Seite 301 von 904")
                        }
                    }
                }
            }
            listOf(Triple("Am Lesen", 3, 353), Triple("Ungelesen", 6, 606)).forEach { (name, count, y) ->
                BrassLabel(name, Modifier.offset(16.dp, y.dp), count = count) { }
                Knob({ }, Modifier.align(Alignment.TopEnd).offset((-14).dp, (y - 2).dp)) { Icon(Icons.Rounded.LocalFlorist, contentDescription = null) }
            }
            if (!up) LeatherButton(text = { Text("Buch hinzufügen") }, icon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = { }, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 62.dp))
            CardIndex(tabs, 0, { }, state = rememberCardState(up)) { LibraryCard() }
        }
    }

    @Composable
    private fun ColumnScope.LibraryCard() {
        RuledField("", { }, textStyle = Typed(14.5f, 20f, spacing = -0.4f), placeholder = "Titel oder Autor suchen", leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) }, singleLine = true, modifier = Modifier.testTag("librarySearch"))
        CardHeading("Zeigen")
        Choices {
            listOf("Alle" to 21, "Am Lesen" to 3, "Ungelesen" to 6, "Gelesen" to 10, "Wunschliste" to 4, "Fantasy" to 5, "Lieblinge" to 7).forEachIndexed { i, (name, count) ->
                Choice(i == 0, { }, label = { Text(name) }, count = count)
            }
        }
        CardHeading("Ansicht")
        Choices { listOf("Rücken", "Cover", "Liste").forEachIndexed { i, name -> Choice(i == 0, { }, label = { Text(name) }) } }
        CardHeading("Sortiert nach")
        Choices { listOf("Zuletzt dazu", "Titel", "Autor", "Sterne").forEachIndexed { i, name -> Choice(i == 0, { }, label = { Text(name) }) } }
        CardRule()
        CardLine(Icons.Rounded.Checklist, "Mehrere auswählen", { })
        CardLine(Icons.Rounded.LocalFlorist, "Regal einrichten", { })
        CardLine(Icons.Rounded.Settings, "Einstellungen", { })
    }

    /** The desk with the cards of the friends, where the approved picture has them. */
    @Composable
    private fun FriendsScene() {
        val inks = inks()
        Box(Modifier.fillMaxSize()) {
            Desk(Modifier.matchParentSize())
            Slip(Modifier.offset(16.dp, 37.dp).size(328.dp, 158.dp), Paper.CARD, tilt = -0.6f) {
                Column(Modifier.padding(start = 16.dp, top = 41.dp)) {
                    Text("NAME", color = inks.faint, style = Label())
                    Text("Ivy", color = inks.hand, style = Hand(29f, 30f))
                    Text("DEIN FREUNDESCODE", Modifier.padding(top = 8.dp), color = inks.faint, style = Label())
                    Text("K7PQM-3XTRA", color = inks.ink, style = Typed(21f, 23f, bold = true, spacing = 0.6f))
                }
                BarCode("K7PQM-3XTRA", Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 16.dp))
            }
            Slip(Modifier.offset(18.dp, 208.dp).size(322.dp, 54.dp), Paper.CARD, tilt = -0.25f, contentAlignment = Alignment.CenterStart) {
                Text("Freund hinzufügen", Modifier.padding(start = 60.dp), color = inks.hand, style = Hand(24f, 26f))
            }
            listOf(Triple("Anna", 274, 0.5f), Triple("Jonas", 351, -0.4f)).forEach { (name, y, tilt) ->
                Slip(Modifier.offset(if (name == "Anna") 20.dp else 16.dp, y.dp).size(322.dp, 66.dp), Paper.CARD, tilt = tilt) {
                    Text(name, Modifier.offset(26.dp, 17.dp), color = inks.hand, style = Hand(28f, 32f))
                    Text(if (name == "Anna") "48 Bücher" else "131 Bücher", Modifier.offset(104.dp, 25.dp), color = inks.soft, style = Typed(12.5f, 16f, spacing = -0.6f))
                    Stamp(if (name == "Anna") "Seit Mai 2026" else "Seit Nov 2026", Modifier.align(Alignment.TopEnd).offset((-44).dp, 26.dp), colour = Color(0xFF3D4F8A), size = 11.5f, tilt = -4f)
                }
            }
            Slip(Modifier.offset(38.dp, 438.dp).size(284.dp, 176.dp), tilt = 0.7f) {
                Stamp("23. Dez. 2026", Modifier.offset(150.dp, 60.dp), colour = inks.stampRed, size = 12.5f, tilt = -2.4f)
                Stamp("14. Jan. 2027", Modifier.offset(150.dp, 93.dp), size = 12.5f, tilt = 1.6f)
                Stamp("Überfällig", Modifier.offset(14.dp, 120.dp), colour = inks.stampRed, size = 14.5f, tilt = -7f, boxed = true)
            }
            Lamp(Modifier.matchParentSize())
            CardIndex(tabs, 4, { })
        }
    }

    /** Every part of the kit on one long desk. */
    @Composable
    private fun Kit() {
        val inks = inks()
        Box(Modifier.fillMaxSize()) {
            Desk(Modifier.matchParentSize())
            Column(Modifier.padding(top = 10.dp)) {
                TitleSlip("Meine Daten") {
                    SmallHeading("Schrift")
                    Text("Print: Jemand musste Josef K. verleumdet haben", style = Print(17f, 22f))
                    Text("Cover: Der Prozess", style = Cover(20f, 25f))
                    Text("Typed: 21 Bücher", style = Typed(15f, 18f, bold = true))
                    Text("Hand: Guten Tag, Ivy", color = inks.hand, style = Hand(26f, 30f))
                    Text("Pencil: Bester erster Satz überhaupt!", color = inks.lead, style = Pencil())
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Word({ }) { Text("Speichern") }; Word({ }, quiet = true) { Text("Abbrechen") }; Word({ }, enabled = false) { Text("Schläft") } }
                    RuledField("Franz Kafka", { }, label = "Autor", singleLine = true)
                    Spacer(Modifier.height(10.dp))
                    RuledField("", { }, label = "Verlag", placeholder = "Wer hat es gedruckt?", supportingText = "Steht auf der Rückseite", singleLine = true)
                    Spacer(Modifier.height(10.dp))
                    RuledField("Wüste, Politik, Würmer. Nochmal lesen, aber diesmal mit der Karte daneben.", { }, label = "Rezension", byHand = true)
                    TickLine("Status zeigen", "Freunde sehen, was du gerade liest", true, "tick", onChange = { })
                    TickLine("Bewertungen zeigen", null, false, "tick2", onChange = { })
                }
                SlipSection("Liste", kind = Paper.CARD) {
                    Choices { listOf("Wunschliste", "Ungelesen", "Am Lesen", "Gelesen", "Abgebrochen").forEachIndexed { i, name -> Choice(i == 2, { }, label = { Text(name) }) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) { TickWord("Am Lesen", true, { }); TickWord("Fantasy", false, { }); TickWord("Lieblinge", true, { }) }
                    Spacer(Modifier.height(14.dp))
                    PageBar(0.34f, cover = Color(0xFF1F5D52), size = BarSize.LARGE, label = "Seite 301 von 896", end = "34 %")
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { Stars(3.5f); Spacer(Modifier.weight(1f)); Chillies(2) }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { Tally(23, id = 6); Tally(6, id = 7); Tally(31) }
                }
                SlipSection(null, kind = Paper.BOOK, tack = Tacked.CORNERS) {
                    Marked("Jemand musste Josef K. verleumdet haben, denn ohne dass er etwas Böses getan hätte, wurde er eines Morgens verhaftet.", Highlighters[0].first, id = 11)
                    Marked("It is not down in any map; true places never are.", Highlighters[2].first, id = 12)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { Stamp("5. Dez. 2026", size = 16f, tilt = -2f); Stamp("Überfällig", colour = inks.stampRed, boxed = true, tilt = -4f) }
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { ExLibris("Ivy"); BarCode("K7PQM-3XTRA") }
                }
                SlipSection("Siegel") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Seal(1, true); Seal(50, true); Seal(100, true); Seal(500, false); Seal(25_000, false) }
                }
                Row(Modifier.padding(start = 6.dp)) { LeatherButton({ }) { Text("Einlagern") }; Knob({ }) { Icon(Icons.Rounded.LocalFlorist, contentDescription = null) }; Ribbon({ }) }
                LeatherButton({ }, Modifier.padding(start = 6.dp)) { Text("Einlagern und gleich weiterlesen") }
                LeatherButton(text = { Text("Buch hinzufügen") }, icon = { Icon(Icons.Rounded.Add, contentDescription = null) }, onClick = { }, modifier = Modifier.padding(start = 6.dp), enabled = false)
                Row(verticalAlignment = Alignment.CenterVertically) { MarkerButton(text = { Text("Zitat hinzufügen") }, onClick = { }); BrassPlate({ }) { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)); Text("Neue Liste") } }
                Row { BrassLabel("Am Lesen", count = 3) { }; BrassLabel("Ferien", own = true, count = 12) { } }
                BrassLabel("Bücher über die Seefahrt im Mittelmeer", count = 104) { }
                Slip(Modifier.padding(start = 30.dp, top = 16.dp, bottom = 20.dp).size(300.dp, 90.dp), Paper.BOOK, tilt = 0.9f, cut = Cut(4)) { Text("Ausgeschnitten", Modifier.padding(20.dp)) }
                Slip(Modifier.padding(start = 30.dp, bottom = 20.dp).size(300.dp, 60.dp), Paper.MANILA, tilt = tiltOf("a pocket")) { Text("AUSLEIHEN", Modifier.fillMaxWidth().padding(20.dp), textAlign = TextAlign.Center, color = Color(0xFF5B3C17), style = Print(15f, 18f, weight = 600, spacing = 2.2f)) }
            }
            Lamp(Modifier.matchParentSize())
            CardIndex(tabs, 2, { }, strip = { TimerStrip("Middlemarch", "0:42:10", { }) })
        }
    }

    // ---- what they are ----

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun config(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config
    private fun role(tag: String) = config(tag).getOrNull(SemanticsProperties.Role)

    @Test fun aWordToChooseIsARadioButtonAndWithSeveralACheckBox() {
        var chosen by mutableStateOf(0)
        var ticked by mutableStateOf(setOf(1))
        show {
            PaperTheme {
                Column {
                    Choices { repeat(3) { i -> Choice(chosen == i, { chosen = i }, label = { Text("eins $i") }, modifier = Modifier.testTag("one$i"), count = i) } }
                    Choices(several = true) { repeat(3) { i -> Choice(i in ticked, { ticked = if (i in ticked) ticked - i else ticked + i }, label = { Text("viele $i") }, modifier = Modifier.testTag("many$i")) } }
                }
            }
        }
        compose.onNodeWithTag("one0").assertIsSelected()
        assertEquals(Role.RadioButton, role("one0"))
        compose.onNodeWithText("eins 2", substring = true, useUnmergedTree = true).performClick()
        compose.onNodeWithTag("one2").performClick().assertIsSelected()
        assertEquals(2, chosen)
        assertEquals(Role.Checkbox, role("many1"))
        compose.onNodeWithTag("many2").performClick().assertIsSelected()
        compose.onNodeWithTag("many1").assertIsSelected()
    }

    @Test fun aLineToTickIsTheSwitchItWas() {
        var on by mutableStateOf(false)
        show { PaperTheme { TickLine("Bewegung", "Die Kerze flackert", on, "motion") { on = it } } }
        compose.onNodeWithTag("motion").assertIsOff().performClick().assertIsOn()
        assertEquals(Role.Switch, role("motion"))
        assertTrue(on)
    }

    @Test fun aFieldIsHeardWithItsLabelAndTakesWhatIsTyped() {
        var text by mutableStateOf("")
        show { PaperTheme { RuledField(text, { text = it }, Modifier.testTag("field"), label = "Name", singleLine = true) } }
        compose.onNodeWithTag("field").performTextInput("Ivy")
        compose.waitForIdle()
        assertEquals("Ivy", text)
        assertEquals("Ivy", config("field")[SemanticsProperties.EditableText].text)
        // Its label is printed in capitals and heard as it is written.
        assertTrue(config("field")[SemanticsProperties.Text].any { it.text == "Name" })
    }

    @Test fun starsAndChilliesSayAndDoWhatTheyDidBefore() {
        var rating by mutableStateOf(0f)
        var spice by mutableStateOf(0)
        show { PaperTheme { Column { Stars(rating, onChange = { rating = it }); Chillies(spice, onChange = { spice = it }) } } }
        compose.onNodeWithTag("star4").performClick()
        assertEquals(4f, rating)
        compose.onNodeWithTag("star4").performClick()
        assertEquals(3.5f, rating)
        compose.onNodeWithTag("ratingBar").performSemanticsAction(SemanticsActions.SetProgress) { it(2.4f) }
        assertEquals(2.5f, rating)
        compose.onNodeWithTag("spice3").performClick()
        assertEquals(3, spice)
        compose.onNodeWithTag("spice3").performClick()
        assertEquals(0, spice)
        assertEquals(Role.Button, role("star1"))
    }

    @Test fun theCardComesWithItsTabAndGoesInEveryWayThereIs() {
        var opened = -1
        show { Box(Modifier.fillMaxSize()) { CardIndex(tabs, 0, { opened = it }) { LibraryCard() } } }
        assertEquals(Role.Tab, role("tabLibrary"))
        compose.onNodeWithTag("tabLibrary").assertIsSelected()
        assertTrue(!has("librarySearch"))
        fun pull() { compose.onNodeWithTag("tabLibrary").performClick(); compose.waitForIdle(); assertTrue(has("librarySearch")) }
        fun down(how: String) { compose.waitForIdle(); assertTrue(how, !has("librarySearch")) }
        // The tab itself, and by name for a screen reader.
        pull()
        compose.onNodeWithTag("tabLibrary").performClick()
        down("its tab")
        compose.onNodeWithTag("tabLibrary").performSemanticsAction(SemanticsActions.Expand)
        compose.waitForIdle()
        assertTrue(has("librarySearch"))
        compose.onNodeWithTag("tabLibrary").performSemanticsAction(SemanticsActions.Collapse)
        down("by name")
        // A tap beside it.
        pull()
        compose.onNodeWithTag("pulledCard").performTouchInput { click(Offset(centerX, -200f)) }
        down("beside it")
        // A swipe up from the tab, and down again.
        compose.onNodeWithTag("tabLibrary").performTouchInput { swipeUp(startY = centerY, endY = centerY - 900f, durationMillis = 200) }
        compose.waitForIdle()
        assertTrue(has("librarySearch"))
        compose.onNodeWithTag("pulledCard").performTouchInput { swipeDown(startY = 60f, endY = 1100f, durationMillis = 200) }
        down("a swipe")
        // Escape.
        pull()
        compose.onNodeWithTag("librarySearch").requestFocus()
        compose.onNodeWithTag("librarySearch").performKeyInput { pressKey(Key.Escape) }
        down("Escape")
        // The other tabs lead to their pages, and the flag says what waits there.
        compose.onNodeWithTag("tabFriends").performClick()
        assertEquals(4, opened)
        assertEquals(listOf("Freunde, 2"), config("tabFriends")[SemanticsProperties.ContentDescription])
        compose.onNodeWithTag("loansBadge", useUnmergedTree = true).assertExists()
        // A tab says how many are waiting, once.
        compose.onNodeWithTag("tabFriends").fetchSemanticsNode().config.let {
            assertEquals(listOf("Freunde, 2"), it[SemanticsProperties.ContentDescription])
            assertTrue("$it", SemanticsProperties.Text !in it)
        }
    }

    // ---- what they cost ----

    @Test fun aSlipThatScrollsIsNotDrawnAgain() {
        show {
            DeskPage("Seite") { padding ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("page").padding(padding)) {
                    repeat(12) { i -> SlipSection("Zettel $i", tack = Tacked.MIDDLE) { Text("Was darauf steht"); Stamp("5. Dez. 2026") } }
                }
            }
        }
        compose.waitForIdle()
        val before = PaperStats.drawn
        repeat(8) { compose.onNodeWithTag("page").performTouchInput { swipeUp(startY = 1500f, endY = 1200f, durationMillis = 120) }; compose.waitForIdle() }
        assertEquals("papers drawn", 0, PaperStats.drawn - before)
    }

    @Test fun everyPieceHasItsPicturesAndIsReadOnce() {
        assertEquals(Parts.keys.filterNot { it.startsWith("paper") || it == "ink" }.toSet(), pictured)
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        Pieces.forget()
        for (night in listOf(false, true)) for ((name, part) in Parts) {
            val picture = Pieces.get(resources, name, night, 3f)
            assertEquals(name, part.width / part.height, picture.width / picture.height.toFloat(), 0.06f * part.width / part.height)
        }
        val decoded = Pieces.decoded
        repeat(3) { Pieces.get(resources, "knob", true, 3f) }
        assertTrue("${Pieces.decoded}", Pieces.decoded - decoded <= 1)
        // On a coarser screen it is read as small as it is drawn.
        assertEquals(100, Pieces.get(resources, "knob", false, 2f).width)
    }

    @Test fun theGrainOfLeatherAndTheInkOfAStampAreReadOnce() {
        Pieces.forget()
        show {
            Column {
                repeat(3) { i -> Stamp("Stempel $i") }
                repeat(3) { i -> LeatherButton({}) { Text("Knopf $i") } }
            }
        }
        compose.waitForIdle()
        // The ink, the grain, the white leather and its gold: nothing of it once more for the second and the third.
        assertEquals(4, Pieces.decoded)
    }

    // ---- what they are made of ----

    @Test fun everyInkCanBeReadOnThePapersItIsUsedOn() {
        for (night in listOf(false, true)) {
            val inks = if (night) NightInks else DayInks
            val papers = listOf(Paper.WHITE, Paper.BOOK, Paper.CARD)
            for (paper in papers) for ((name, ink) in listOf("ink" to inks.ink, "soft" to inks.soft, "faint" to inks.faint, "hand" to inks.hand, "red" to inks.red, "green" to inks.green, "lead" to inks.lead, "stampBlue" to inks.stampBlue, "stampRed" to inks.stampRed)) {
                val ratio = contrast(ink, paper.colour(night))
                assertTrue("$name on $paper, night $night: $ratio", ratio >= 4.5f)
            }
            TabColour.entries.forEach { assertTrue("$it", contrast(inks.ink, it.of(night)) >= 4.5f) }
        }
    }

    @Test fun theBindingGoesWithTheTheme() {
        val colours = ThemePresets.associate { it.key to bindingOf(schemeOf(it)) }
        assertEquals(Color(126, 29, 25), colours["ember"])
        assertEquals(Color(30, 78, 52), colours["forest"])
        assertEquals(Color(28, 44, 92), colours["midnight"])
        assertEquals(Color(54, 52, 58), colours["graphite"])
        assertEquals(Color(134, 32, 66), colours["rose"])
        // One of one's own: the hue of its accent, and coal without one.
        assertEquals(Color(54, 52, 58), bindingFor(Color(0xFF808488)))
        val green = bindingFor(Color(0xFF20C040))
        assertTrue("$green", green.green > green.red && green.green > green.blue)
    }

    @Test fun chanceFallsAsOnTheWebsite() {
        // s = s x 16807 mod 2147483647, beginning with |hash| mod 2147483646 + 1.
        val chance = Chance(10)
        var s = 11L
        repeat(5) {
            s = s * 16807L % 2147483647L
            assertEquals((s / 2147483647.0).toFloat(), chance.next())
        }
        assertEquals(-0.9f, tiltOf(21), 1e-6f)
        assertEquals(0.9f, tiltOf(20), 1e-6f)
        assertTrue(listOf("a", "Middlemarch", "").all { tiltOf(it) in -0.9f..0.9f })
    }

    @Test fun theBarCodeIsOneACameraCanRead() {
        val code = "K7PQM-3XTRA"
        show { Box(Modifier.background(Color.White).padding(20.dp).testTag("code")) { BarCode(code) } }
        val picture = compose.onNodeWithTag("code").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        val read = Code39Reader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, pixels))))
        assertEquals(code, read.text)
    }
}
