package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import ch.schmidtbit.shelfmark.ui.theme.presetFor
import ch.schmidtbit.shelfmark.ui.theme.toPreset
import ch.schmidtbit.shelfmark.ui.theme.wall
import ch.schmidtbit.shelfmark.ui.theme.wallFor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which wall hangs behind the shelves, checked against "The wall" in supabase/README.md: the
 * tables are read from the contract itself, so the app and the contract cannot drift apart.
 */
class WallTest {
    /** The lines of the section "The wall" of the contract. */
    private val section: List<String> = File("../supabase/README.md").readLines()
        .dropWhile { it.trim() != "## The wall" }.drop(1).takeWhile { !it.startsWith("## ") }

    /** The cells of the rows of the tables in the section, each cell without its backticks. */
    private val rows: List<List<String>> = section
        .filter { it.startsWith("|") && !it.startsWith("|---") }
        .map { line -> line.trim().trim('|').split('|').map { it.trim().removePrefix("`").removeSuffix("`") } }

    @Test fun theTenWallsAreTheOnesOfTheContract() {
        // | `sage`, `rose`, `sky`, `sand`, `lavender` | light |
        val tones = rows.filter { it.size == 2 && it[1] in setOf("light", "dark") }
        assertEquals(2, tones.size)
        tones.forEach { (keys, tone) ->
            val named = keys.split(',').map { it.trim().removePrefix("`").removeSuffix("`") }
            assertEquals(tone, Wall.entries.filter { it.dark == (tone == "dark") }.map { it.key }, named)
        }
        assertEquals(10, Wall.entries.size)
    }

    @Test fun theKindsOfWallAreTheOnesOfTheContract() {
        // | `""` or `willow` | wallpaper with willow boughs | the ten below |, and the others several to a line.
        val kinds = rows.filter { it.size == 3 && it[0] != "Key" }
        val keys = kinds.flatMap { row -> Regex("[a-z_]+").findAll(row[0].replace(" or ", " ")).map { it.value to row[2] } }.toMap()
        assertEquals(WallKind.entries.map { it.key }.toSet(), keys.keys)
        WallKind.entries.forEach { kind ->
            assertEquals(kind.key, keys.getValue(kind.key) == "the ten below", kind.paper)
            if (!kind.paper) assertEquals(kind.key, keys.getValue(kind.key).endsWith("dark"), kind.face(Wall.SAGE).dark)
            assertEquals(kind, WallKind.of(kind.key))
        }
        // No choice, and one that a newer app made, are the willow.
        assertEquals(WallKind.WILLOW, WallKind.of(""))
        assertEquals(WallKind.WILLOW, WallKind.of("aurora"))
        // Only a wallpaper has a colour, and its tone from that. The sky takes no light and has no relief.
        assertEquals(WallKind.BRICK.face(Wall.SAGE), WallKind.BRICK.face(Wall.PLUM))
        assertEquals(listOf(false, true), listOf(Wall.SAGE, Wall.PLUM).map { WallKind.MARBLE.face(it).dark })
        assertEquals(listOf(WallKind.NIGHT_SKY), WallKind.entries.filter { it.face(Wall.SAGE).open })
        assertNull(WallKind.NIGHT_SKY.face(Wall.SAGE).normal)
    }

    @Test fun everyThemeHangsTheWallTheContractGivesIt() {
        // | `paper` | `sage` | `ember` | `cocoa` |: two themes and their walls on every line.
        val table = rows.filter { it.size == 4 && it[0] != "Theme" }.flatMap { listOf(it[0] to it[1], it[2] to it[3]) }.toMap()
        assertEquals(18, table.size)
        assertEquals(ThemePresets.map { it.key }.toSet(), table.keys)
        ThemePresets.forEach { preset -> assertEquals(preset.key, table.getValue(preset.key), preset.wall.key) }
        // Without a choice of one's own the theme's wall hangs; system stands for Paper or Ember.
        ThemePresets.forEach { preset -> assertEquals(preset.wall, wallFor("", preset)) }
        assertEquals(Wall.SAGE, wallFor("", presetFor("system", systemDark = false)))
        assertEquals(Wall.COCOA, wallFor("", presetFor("system", systemDark = true)))
    }

    @Test fun aWallOfOnesOwnHangsWhateverTheTheme() {
        ThemePresets.forEach { preset ->
            Wall.entries.forEach { wall -> assertEquals(wall, wallFor(wall.key, preset)) }
        }
        val paper = presetFor("paper", systemDark = false)
        // A key from a newer app, or none at all, is the theme's wall.
        assertEquals(Wall.SAGE, wallFor("", paper))
        assertEquals(Wall.SAGE, wallFor("aurora", paper))
        assertEquals(Wall.SAGE, wallFor("Midnight", paper))
        assertNull(Wall.of(""))
        assertNull(Wall.of("aurora"))
    }

    @Test fun aThemeOfOnesOwnHangsItsOwnWallOrTheOneForItsTone() {
        // The custom theme of the contract's sample: dark, with the midnight wall of its own.
        val moor = CustomTheme("moor", "Moor", -15723248, -14932964, -8665985, -1511192, wallpaper = "midnight")
        assertEquals(Wall.MIDNIGHT, moor.wall())
        assertEquals(Wall.MIDNIGHT, wallFor("", presetFor(moor.key, systemDark = false, custom = listOf(moor))))
        // The reader's own choice comes first.
        assertEquals(Wall.ROSE, wallFor("rose", presetFor(moor.key, systemDark = false, custom = listOf(moor))))
        // Without a wall of its own: forest for a dark theme, sage for a light one, as "light" is
        // meant there: its background is lighter than its text. A key it does not know is no choice.
        assertEquals(Wall.FOREST, moor.copy(wallpaper = "").wall())
        assertEquals(Wall.FOREST, moor.copy(wallpaper = "aurora").wall())
        val day = CustomTheme("day", "Tag", 0xFFF4EAD5.toInt(), 0xFFFFF8E7.toInt(), 0xFFB5651D.toInt(), 0xFF2B2118.toInt())
        assertEquals(Wall.SAGE, day.wall())
        assertEquals(Wall.SAGE, day.toPreset().wall)
        // Even a grey one that is barely lighter than its text counts as light.
        val grey = CustomTheme("grey", "Grau", 0xFF707070.toInt(), 0xFF808080.toInt(), 0xFF2060C0.toInt(), 0xFF6A6A6A.toInt())
        assertEquals(Wall.SAGE, grey.wall())
        // A theme that was deleted is replaced by the system's, and its wall with it.
        assertEquals(Wall.SAGE, wallFor("", presetFor(moor.key, systemDark = false)))
        assertEquals(Wall.COCOA, wallFor("", presetFor(moor.key, systemDark = true)))
    }
}
