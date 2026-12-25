package ch.schmidtbit.shelfmark

import androidx.compose.ui.geometry.Offset
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.BOARD_INSET_DP
import ch.schmidtbit.shelfmark.ui.components.BOOK_DEPTH
import ch.schmidtbit.shelfmark.ui.components.BURST_GLOW
import ch.schmidtbit.shelfmark.ui.components.BlockShape
import ch.schmidtbit.shelfmark.ui.components.CASE_DEPTH
import ch.schmidtbit.shelfmark.ui.components.CaseShape
import ch.schmidtbit.shelfmark.ui.components.EYE_AWAY
import ch.schmidtbit.shelfmark.ui.components.Eye
import ch.schmidtbit.shelfmark.ui.components.FLICKER_MAX
import ch.schmidtbit.shelfmark.ui.components.Footprint
import ch.schmidtbit.shelfmark.ui.components.FrameWatch
import ch.schmidtbit.shelfmark.ui.components.GAIN
import ch.schmidtbit.shelfmark.ui.components.LIGHT_CEILING
import ch.schmidtbit.shelfmark.ui.components.LightColour
import ch.schmidtbit.shelfmark.ui.components.LightKind
import ch.schmidtbit.shelfmark.ui.components.LightRoom
import ch.schmidtbit.shelfmark.ui.components.LightSource
import ch.schmidtbit.shelfmark.ui.components.LitRow
import ch.schmidtbit.shelfmark.ui.components.Pace
import ch.schmidtbit.shelfmark.ui.components.STAND_BACK
import ch.schmidtbit.shelfmark.ui.components.Burst
import ch.schmidtbit.shelfmark.ui.components.Shell
import ch.schmidtbit.shelfmark.ui.components.Stack
import ch.schmidtbit.shelfmark.ui.components.Standing
import ch.schmidtbit.shelfmark.ui.components.backScale
import ch.schmidtbit.shelfmark.ui.components.boardCut
import ch.schmidtbit.shelfmark.ui.components.ceilingCut
import ch.schmidtbit.shelfmark.ui.components.flicker
import ch.schmidtbit.shelfmark.ui.components.floorCut
import ch.schmidtbit.shelfmark.ui.components.gain
import ch.schmidtbit.shelfmark.ui.components.glow
import ch.schmidtbit.shelfmark.ui.components.lampOf
import ch.schmidtbit.shelfmark.ui.components.lampsCount
import ch.schmidtbit.shelfmark.ui.components.lightAt
import ch.schmidtbit.shelfmark.ui.components.nightOnWall
import ch.schmidtbit.shelfmark.ui.components.project
import ch.schmidtbit.shelfmark.ui.components.roomLight
import ch.schmidtbit.shelfmark.ui.components.scaleAt
import ch.schmidtbit.shelfmark.ui.components.sees
import ch.schmidtbit.shelfmark.ui.components.shadows
import ch.schmidtbit.shelfmark.ui.components.sideCut
import ch.schmidtbit.shelfmark.ui.components.star
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** The space and the light of the shelf, against the numbers the website is tested with as well (light-cases.json). */
class LightTest {
    private val cases = Json.parseToJsonElement(File("../tools/render/reference/light-cases.json").readText()).jsonObject
    private val eye = Eye(205.5f, 258f)

    private fun JsonElement.f(key: String) = jsonObject.getValue(key).jsonPrimitive.float
    private fun JsonElement.floats() = jsonArray.map { it.jsonPrimitive.float }
    private fun JsonElement.point() = floats().let { Offset(it[0], it[1]) }
    private fun list(key: String): JsonArray = cases.getValue(key).jsonArray
    private fun light(of: JsonElement) = LightSource(of.f("x"), of.f("y"), of.f("z"), of.f("far"), LightColour(1f, 1f, 1f), 1f, LightKind.BARE)

    @Test fun theNumbersAreThoseOfTheReference() {
        val numbers = cases.getValue("numbers")
        assertEquals(numbers.f("CASE"), CASE_DEPTH)
        assertEquals(numbers.f("EYE_AWAY"), EYE_AWAY)
        assertEquals(numbers.f("SET"), STAND_BACK)
        assertEquals(numbers.f("BOOK"), BOOK_DEPTH)
        assertEquals(numbers.f("G"), GAIN)
        assertEquals(numbers.f("CEILING"), LIGHT_CEILING)
    }

    @Test fun aPointIsSeenWhereTheReferenceSeesIt() = list("project").forEach { case ->
        val (x, y, z) = case.jsonObject.getValue("p").floats()
        val at = case.jsonObject.getValue("at").point()
        val seen = project(eye, x, y, z)
        assertEquals("$case", at.x, seen.x, 0.01f)
        assertEquals("$case", at.y, seen.y, 0.01f)
    }

    @Test fun lightBrightensAsMuchAsInTheReference() = list("gain").forEach { assertEquals("$it", it.f("dodge"), gain(it.f("light")), 0.0002f) }

    @Test fun everyPointGetsTheLightAndTheGlintOfTheReference() = list("points").forEach { case ->
        val (px, py, pz) = case.jsonObject.getValue("p").floats()
        val (nx, ny, nz) = case.jsonObject.getValue("n").floats()
        val out = FloatArray(2)
        lightAt(px, py, pz, nx, ny, nz, case.f("shine"), light(case.jsonObject.getValue("light")), eye, out)
        assertEquals("$case", case.f("dull"), out[0], 0.0005f)
        assertEquals("$case", case.f("glint"), out[1], 0.0008f)
    }

    private fun item(of: JsonElement) = Standing(of.f("x"), of.f("w"), of.f("h"))

    @Test fun aLightSeesTheWallBetweenAndOverWhatStandsBesideIt() = list("sees").forEach { case ->
        val from = case.jsonObject.getValue("light")
        val wedge = sees(Offset(from.f("x"), from.f("y")), case.jsonObject.getValue("items").jsonArray.map(::item), 20f, 391f, 0f, 238f)
        val expected = case.jsonObject.getValue("wedge").jsonArray.map { it.point() }
        assertEquals("$case", expected.size, wedge.size)
        expected.zip(wedge).forEach { (a, b) ->
            assertEquals("$case", a.x, b.x, 0.01f)
            assertEquals("$case", a.y, b.y, 0.01f)
        }
    }

    private fun inside(p: Offset, shape: List<Offset>): Boolean {
        var odd = false
        shape.indices.forEach { i ->
            val a = shape[i]
            val b = shape[(i + shape.size - 1) % shape.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) odd = !odd
        }
        return odd
    }

    @Test fun booksThrowTheirShadowsOnTheFloorAwayFromTheLight() {
        val floor = cases.getValue("floor").jsonObject
        val from = floor.getValue("light").let { Offset(it.f("x"), it.f("d")) }
        val boxes = floor.getValue("boxes").jsonArray.map { Footprint(it.f("x0"), it.f("x1"), it.f("d0"), it.f("d1")) }
        val dark = shadows(from, boxes)
        floor.getValue("points").jsonArray.forEach { case ->
            val p = case.jsonObject.getValue("p").point()
            assertEquals("$case", case.jsonObject.getValue("lit").jsonPrimitive.content.toBoolean(), dark.none { inside(p, it) })
        }
        // Every part of a shadow runs the same way round, so that filled together they have no holes.
        dark.forEach { quad ->
            var area = 0f
            quad.indices.forEach { i -> quad[(i + 1) % quad.size].let { area += quad[i].x * it.y - it.x * quad[i].y } }
            assertTrue("$quad", area >= 0f)
        }
    }

    @Test fun theShellsAreThoseOfTheReference() {
        val shells: JsonObject = cases.getValue("shells").jsonObject
        assertEquals(shells.keys, Shell.entries.map { it.name.lowercase() }.toSet())
        Shell.entries.forEach { shell ->
            val case = shells.getValue(shell.name.lowercase())
            assertEquals(case.jsonObject.getValue("stars").jsonPrimitive.int, shell.stars)
            assertEquals(case.jsonObject.getValue("seg").jsonPrimitive.int, shell.pieces)
            listOf("speed" to shell.speed, "drag" to shell.drag, "fall" to shell.fall, "burn" to shell.burn, "tail" to shell.tail, "width" to shell.width, "spread" to shell.spread)
                .forEach { (key, value) -> assertEquals("$shell $key", case.f(key), value) }
            listOf("from" to shell.from, "to" to shell.to).forEach { (key, value) ->
                val (r, g, b) = case.jsonObject.getValue(key).floats()
                assertEquals("$shell $key", LightColour(r / 255f, g / 255f, b / 255f), value)
            }
        }
    }

    @Test fun theirLightAndTheirStarsFollowTheReference() {
        fun shell(case: JsonElement) = Shell.valueOf(case.jsonObject.getValue("shell").jsonPrimitive.content.uppercase())
        list("glow").forEach { assertEquals("$it", it.f("value"), glow(shell(it), it.f("t")), 0.0003f) }
        list("star").forEach { case ->
            val at = star(shell(case), case.jsonObject.getValue("v").point(), case.f("t"))
            val expected = case.jsonObject.getValue("at").point()
            assertEquals("$case", expected.x, at.x, 0.02f)
            assertEquals("$case", expected.y, at.y, 0.02f)
        }
    }

    // ---- the box ----

    /**
     * Wood must line up: at every scroll position each edge of a face is the edge of its neighbour.
     * A compartment is moved past the eye in small steps, from below the screen to above it.
     */
    @Test fun atEveryScrollPositionTheFacesOfACompartmentMeetAtTheirEdges() {
        val width = 411f
        for (height in floatArrayOf(190f, 214f, 268f, 320f)) {
            val floor = height - 16f
            var top = -400f
            while (top < 1000f) {
                val shape = CaseShape(Eye(width / 2f, 0.30f * 760f - top), width, floor)
                val (ceilingLeft, ceilingRight, wallTopRight, wallTopLeft) = shape.ceilingFace
                val (floorLeft, floorRight, wallBottomRight, wallBottomLeft) = shape.floorFace
                // Along the front: the ceiling and the sides begin at the corners of the opening, the sides and the floor end there.
                assertEquals(listOf(Offset(BOARD_INSET_DP, 0f), Offset(width - BOARD_INSET_DP, 0f)), listOf(ceilingLeft, ceilingRight))
                assertEquals(listOf(Offset(BOARD_INSET_DP, floor), Offset(width - BOARD_INSET_DP, floor)), listOf(floorLeft, floorRight))
                // Into the depth: each side shares one whole edge with the ceiling, one with the wall and one with the floor.
                assertEquals(listOf(ceilingLeft, wallTopLeft, wallBottomLeft, floorLeft), shape.leftFace)
                assertEquals(listOf(ceilingRight, wallTopRight, wallBottomRight, floorRight), shape.rightFace)
                // The wall is an upright rectangle: its four corners are those of the faces around it.
                assertEquals(wallTopLeft.y, wallTopRight.y, 0f)
                assertEquals(wallBottomLeft.y, wallBottomRight.y, 0f)
                assertEquals(wallTopLeft.x, wallBottomLeft.x, 0f)
                assertTrue(wallTopLeft.x > BOARD_INSET_DP && wallTopRight.x < width - BOARD_INSET_DP)
                // A face that is not drawn is thinner than a line, so nothing is missing where it would be.
                if (!shape.ceilingShows) assertTrue("$top", wallTopLeft.y <= 0.7f)
                if (!shape.floorShows) assertTrue("$top", wallBottomLeft.y >= floor - 0.7f)
                // Above the eye the board hides the feet of what stands on it, below the eye there is a strip of board before them.
                val board = top + floor
                if (board > 0.30f * 760f) assertTrue(shape.lift >= 0f) else assertTrue(shape.lift <= 0f)
                top += 0.7f
            }
        }
    }

    @Test fun whatIsNextToEachOtherOnTheScreenIsTheSameWallAndTheSameTimber() {
        // The back of two neighbouring compartments shows the wall where it goes on: a point of the wall is at the
        // same place on the screen whichever compartment it is seen through.
        val eyeOnScreen = 228f
        for (top in listOf(-120f, 40f, 333f, 610f)) for (depth in listOf(0f, 77f, 200f)) {
            val height = 214f
            val here = top + project(Eye(205.5f, eyeOnScreen - top), 0f, height + depth, -CASE_DEPTH).y
            val next = top + height + project(Eye(205.5f, eyeOnScreen - top - height), 0f, depth, -CASE_DEPTH).y
            assertEquals(here, next, 0.001f)
        }
        // Neighbouring boards are sawn from other strips.
        for (n in 0 until 12) {
            assertTrue(ceilingCut(n + 1).strip != ceilingCut(n).strip && floorCut(n + 1).strip != floorCut(n).strip && boardCut(n + 1).strip != boardCut(n).strip)
            assertTrue(sideCut(n, true).along == sideCut(n, false).along && sideCut(n + 1, true).along != sideCut(n, true).along)
        }
        assertEquals(1 to 0f, ceilingCut(0).let { it.strip to it.along })
        assertEquals(0 to 200f / 3f, floorCut(0).let { it.strip to it.along })
        assertEquals(2 to 40f / 3f, boardCut(0).let { it.strip to it.along })
        assertEquals(20f + 200f / 3f, sideCut(2, true).along, 0.001f)
    }

    @Test fun everyCompartmentKnowsHowFarBelowTheCrownItIs() {
        val stack = Stack(listOf(500, 400, 400, 300))
        assertEquals(listOf(0, 500, 900, 1300, 1600), (0..4).map(stack::below))
        // One that turns out higher moves those below it, and only those.
        stack.measured(1, 460)
        assertEquals(listOf(0, 500, 960, 1360, 1660), (0..4).map(stack::below))
    }

    @Test fun aBookShowsTheSideThatLooksToTheMiddleAndItsTopBelowTheEye() {
        val left = BlockShape(Eye(205f, 100f), 40f, 200f, 34f, 150f, BOOK_DEPTH)
        assertTrue(left.toRight && left.topShows)
        // Its side begins at its right edge and goes back towards the middle, and shares its upper edge with the top.
        assertEquals(left.top[1], left.side[0])
        assertEquals(left.top[2], left.side[3])
        assertTrue(left.edgeBack > left.edge)
        val right = BlockShape(Eye(205f, 100f), 300f, 40f, 34f, 150f, BOOK_DEPTH)
        assertFalse(right.toRight || right.topShows)
        assertTrue(right.edgeBack < right.edge)
        assertEquals(scaleAt(-115f) / scaleAt(-18f), backScale(BOOK_DEPTH), 0.0001f)
    }

    // ---- the lights ----

    @Test fun theThingsThatGiveLightGiveWhatTheTableSays() {
        // Standing at 100 on a floor 238 down: the flame of the candle 11.5 in and 15.1 from the top of its 58.
        val candle = lampOf(OrnamentKind.CANDLE, 3, 100f, 238f, 1f)!!
        assertEquals(listOf(111.5f, 238f - 58f + 15.1f - 6f, 6f, 150f, 1.35f), listOf(candle.x, candle.y, candle.z, candle.far, candle.k))
        assertEquals(LightColour(1f, 0.64f, 0.33f) to 3, candle.colour to candle.at)
        val lamp = lampOf(OrnamentKind.LAMP, 0, 0f, 238f, 0.32f)!!
        assertEquals(listOf(6f, 160f, 1.25f * 0.32f), listOf(lamp.z, lamp.far, lamp.k))
        assertEquals(LightKind.SHADED, lamp.kind)
        val computer = lampOf(OrnamentKind.COMPUTER, 0, 0f, 238f, 1f)!!
        assertEquals(listOf(34f, 74f, 0.75f), listOf(computer.z, computer.far, computer.k))
        assertEquals(LightColour(0.42f, 1f, 0.52f), computer.colour)
        assertEquals(setOf(OrnamentKind.CANDLE, OrnamentKind.LAMP, OrnamentKind.COMPUTER), OrnamentKind.entries.filter { lampOf(it, 0, 0f, 0f, 1f) != null }.toSet())
        // How bright the room is, and how much a lamp counts in it.
        assertEquals(listOf(1f, 0.78f, 0.48f, 0.48f), listOf(roomLight(false, false), roomLight(true, false), roomLight(false, true), roomLight(true, true)))
        assertEquals(listOf(0.32f, 1f, 1f, 1f), listOf(lampsCount(false, false), lampsCount(true, false), lampsCount(false, true), lampsCount(true, true)))
        assertEquals(listOf(0.30f, 0.60f), listOf(nightOnWall(true), nightOnWall(false)))
    }

    @Test fun aBurstLightsWhatIsNearItAndTheRoomBehindTheReaderThrowsItsLightBack() {
        val burst = Burst(Shell.PEONY, 120f, 400f, 1, 0f)
        val (fire, bounce) = burst.lights(LightRoom(411f, 238f, 254f))
        assertEquals(listOf(120f, 146f, -140f, 170f, 7f * BURST_GLOW), listOf(fire.x, fire.y, fire.z, fire.far, fire.k))
        assertEquals(listOf(120f, 146f, 260f, 330f, 1.25f * BURST_GLOW), listOf(bounce.x, bounce.y, bounce.z, bounce.far, bounce.k))
        assertEquals(LightKind.FIRE to LightKind.BOUNCE, fire.kind to bounce.kind)
        // Its colour is 0.45 of how it begins and 0.55 of how it ends.
        assertEquals((255 * 0.45f + 255 * 0.55f) / 255f, fire.colour.r, 0.001f)
        assertEquals((246 * 0.45f + 52 * 0.55f) / 255f, fire.colour.g, 0.001f)
        // Two compartments away there is nothing of it to see.
        assertTrue(burst.lights(LightRoom(411f, 238f, 1200f)).isEmpty())
    }

    @Test fun aFlameIsNeverStillAndNeverFlashes() {
        var lowest = 2f
        var highest = 0f
        for (seed in listOf(0, 7, 134)) {
            var before = flicker(0f, seed)
            for (i in 1..12_000) {
                val now = flicker(i / 100f, seed)
                lowest = minOf(lowest, now)
                highest = maxOf(highest, now)
                // A hundredth of a second on it is nearly what it was.
                assertTrue("${i / 100f}", abs(now - before) < 0.03f)
                before = now
            }
        }
        assertTrue("$lowest $highest", lowest in 0.72f..0.84f && highest in 1.05f..FLICKER_MAX)
        // The dips are rare: nearly all the time it burns as it should.
        val dim = (0 until 60_000).count { flicker(it / 100f, 3) < 0.88f }
        assertTrue("$dim", dim in 100..3000)
    }

    @Test fun aBookThatIsAwayKeepsNoLightFromAnything() {
        val lamp = LitRow(listOf(Standing(40f, 30f, 150f), Standing(74f, 30f, 150f, away = true)), 411f)
        assertEquals(listOf(true, false), lamp.items.map { it.blocks })
        // A low ornament does not either, a tall one does.
        assertFalse(Standing(0f, 40f, 40f, kind = OrnamentKind.MUG).blocks)
        assertTrue(Standing(0f, 48f, 92f, kind = OrnamentKind.LAMP).blocks)
    }

    // ---- fast enough ----

    @Test fun aPhoneThatIsTooSlowGetsLessAndNeverMoreAgain() {
        val pace = Pace()
        var now = 1_000_000_000L
        fun second(ms: Long) = repeat((1000 / ms).toInt() + 1) { now += ms * 1_000_000L; pace.frame(now, 10f) }
        repeat(5) { second(17) }
        assertEquals(0, pace.step)
        // The app comes back from the background: that pause says nothing.
        now += 5_000_000_000L
        pace.frame(now, 10f)
        // Slow for a second: two bursts with half their stars. Still slow: they stand still. Still: no glints.
        second(24)
        assertTrue(pace.step == 1 && pace.halfFireworks && !pace.stillFireworks)
        second(24)
        assertTrue(pace.step == 2 && pace.stillFireworks && pace.glints)
        repeat(4) { second(24) }
        assertTrue(pace.step == 3 && !pace.glints)
        repeat(20) { second(8) }
        assertEquals(3, pace.step)
        // The first two seconds and a pause in the background do not count.
        val watch = FrameWatch()
        assertFalse(watch.frame(1))
        assertFalse(watch.frame(3_000_000_000L))
        val fresh = Pace()
        repeat(60) { now += 40_000_000L; fresh.frame(now, 1f) }
        assertEquals(0, fresh.step)
    }
}
