package ch.schmidtbit.shelfmark.ui.theme

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.repo.CustomTheme

/**
 * Everything about a wall that matters to what is drawn: its [picture] and the relief of it, its
 * normal map ([normal]), how many dp wide a tile of both is, whether it counts as a [dark] wall, and
 * whether it is no wall at all but [open], as the night sky is: nothing shades it and no light falls on it.
 */
@Immutable
data class WallFace(@param:DrawableRes val picture: Int, @param:DrawableRes val normal: Int, val tile: Float, val dark: Boolean, val open: Boolean)

/**
 * The colourways of the painted wall behind the shelves (see "The wall" in supabase/README.md):
 * one picture of willow boughs (tools/wallpaper/make_wall.py), five light and five dark. [key]
 * is the word the vault stores, [paper] the plain colour of its paper, for where the picture is
 * not there yet.
 */
enum class Wall(val key: String, val dark: Boolean, @DrawableRes val picture: Int, @StringRes val label: Int, val paper: Color) {
    SAGE("sage", false, R.drawable.shelf_wall_sage, R.string.wall_sage, Color(232, 223, 202)),
    ROSE("rose", false, R.drawable.shelf_wall_rose, R.string.wall_rose, Color(240, 226, 224)),
    SKY("sky", false, R.drawable.shelf_wall_sky, R.string.wall_sky, Color(226, 233, 238)),
    SAND("sand", false, R.drawable.shelf_wall_sand, R.string.wall_sand, Color(238, 226, 200)),
    LAVENDER("lavender", false, R.drawable.shelf_wall_lavender, R.string.wall_lavender, Color(236, 230, 240)),
    FOREST("forest", true, R.drawable.shelf_wall_forest, R.string.wall_forest, Color(31, 41, 34)),
    MIDNIGHT("midnight", true, R.drawable.shelf_wall_midnight, R.string.wall_midnight, Color(24, 30, 48)),
    PLUM("plum", true, R.drawable.shelf_wall_plum, R.string.wall_plum, Color(38, 26, 44)),
    COCOA("cocoa", true, R.drawable.shelf_wall_cocoa, R.string.wall_cocoa, Color(40, 30, 24)),
    CHARCOAL("charcoal", true, R.drawable.shelf_wall_charcoal, R.string.wall_charcoal, Color(30, 31, 32)),
    ;

    /** What this wall is to everything that draws it or is lit in front of it. */
    val face: WallFace get() = WallFace(picture, R.drawable.shelf_wall_normal, 320f, dark, open = false)

    companion object {
        /** The wall with this key. Null for "" and for a key this app does not know (from a newer one, say): both mean the theme's wall. */
        fun of(key: String?): Wall? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The wall a theme of one's own comes with: its own choice, or else sage for a light theme and
 * forest for a dark one. Light means its background is lighter than its text.
 */
fun CustomTheme.wall(): Wall = Wall.of(wallpaper) ?: defaultWall(background, text)

/** The wall of a theme of one's own that has no choice of its own, from its background and its text. */
fun defaultWall(background: Int, text: Int): Wall =
    if (Color(background).luminance() > Color(text).luminance()) Wall.SAGE else Wall.FOREST

/**
 * The wall that hangs behind the shelves, the first that applies: the reader's own choice
 * ([wallpaper], the pref of that name), then the wall of the theme ([ThemePreset.wall], which
 * for a theme of one's own is that theme's choice or its default).
 */
fun wallFor(wallpaper: String, theme: ThemePreset): Wall = Wall.of(wallpaper) ?: theme.wall

/** The wall that hangs. Snow, fireworks and confetti take their light or dark colours from it, not from the theme. */
val LocalWall = staticCompositionLocalOf { Wall.SAGE }
