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
 * whether it is no wall at all but [open], as the night sky is: it has no relief, nothing shades it
 * and no light falls on it. [plain] is its colour where the picture is not there yet, and [shine] how
 * much more it shines than its relief says.
 */
@Immutable
data class WallFace(
    @param:DrawableRes val picture: Int, @param:DrawableRes val normal: Int?, val tile: Float, val dark: Boolean, val open: Boolean, val plain: Color, val shine: Float = 0f,
)

/**
 * The colours a wallpaper comes in (see "The wall" in supabase/README.md), five light and five
 * dark. [key] is the word the vault stores, [paper] the plain paper, for where a picture is not
 * there yet. The pictures are those of a [WallKind].
 */
enum class Wall(val key: String, val dark: Boolean, @StringRes val label: Int, val paper: Color) {
    SAGE("sage", false, R.string.wall_sage, Color(232, 223, 202)),
    ROSE("rose", false, R.string.wall_rose, Color(240, 226, 224)),
    SKY("sky", false, R.string.wall_sky, Color(226, 233, 238)),
    SAND("sand", false, R.string.wall_sand, Color(238, 226, 200)),
    LAVENDER("lavender", false, R.string.wall_lavender, Color(236, 230, 240)),
    FOREST("forest", true, R.string.wall_forest, Color(31, 41, 34)),
    MIDNIGHT("midnight", true, R.string.wall_midnight, Color(24, 30, 48)),
    PLUM("plum", true, R.string.wall_plum, Color(38, 26, 44)),
    COCOA("cocoa", true, R.string.wall_cocoa, Color(40, 30, 24)),
    CHARCOAL("charcoal", true, R.string.wall_charcoal, Color(30, 31, 32)),
    ;

    /** The wallpaper with the willow in this colour, as everything sees it that draws it or is lit in front of it. */
    val face: WallFace get() = WallKind.WILLOW.face(this)

    companion object {
        /** The wall with this key. Null for "" and for a key this app does not know (from a newer one, say): both mean the theme's wall. */
        fun of(key: String?): Wall? = entries.firstOrNull { it.key == key }
    }
}

/**
 * What hangs or stands behind the shelves (see "The wall" in supabase/README.md and
 * web/public/shelf/walls.json, painted by tools/wallpaper). Four are wallpapers that come in the ten
 * colours of [Wall], the others have one look of their own. [key] is the word the vault stores.
 */
enum class WallKind(
    val key: String,
    @StringRes val label: Int,
    /** Its relief. The night sky has none. */
    @DrawableRes private val normal: Int?,
    /** Its pictures and the small ones to choose it by: one for each colour of a wallpaper, in the order of [Wall], or a single one. */
    private val pictures: IntArray,
    private val swatches: IntArray,
    /** For a wall with a look of its own whether it counts as a dark one, and its plain colour. A wallpaper has that from its colour. */
    private val dark: Boolean = false,
    private val plain: Color = Color.Unspecified,
    private val tile: Float = 320f,
    private val open: Boolean = false,
    /** How much more it shines than its relief says, in steps of a byte. */
    private val shine: Int = 0,
) {
    WILLOW(
        "willow", R.string.wall_kind_willow, R.drawable.shelf_wall_normal,
        pictures = intArrayOf(
            R.drawable.shelf_wall_sage, R.drawable.shelf_wall_rose, R.drawable.shelf_wall_sky, R.drawable.shelf_wall_sand, R.drawable.shelf_wall_lavender,
            R.drawable.shelf_wall_forest, R.drawable.shelf_wall_midnight, R.drawable.shelf_wall_plum, R.drawable.shelf_wall_cocoa, R.drawable.shelf_wall_charcoal,
        ),
        swatches = intArrayOf(
            R.drawable.shelf_swatch_willow_sage, R.drawable.shelf_swatch_willow_rose, R.drawable.shelf_swatch_willow_sky, R.drawable.shelf_swatch_willow_sand,
            R.drawable.shelf_swatch_willow_lavender, R.drawable.shelf_swatch_willow_forest, R.drawable.shelf_swatch_willow_midnight, R.drawable.shelf_swatch_willow_plum,
            R.drawable.shelf_swatch_willow_cocoa, R.drawable.shelf_swatch_willow_charcoal,
        ),
    ),
    MARBLE(
        "marble", R.string.wall_kind_marble, R.drawable.shelf_wall_marble_normal,
        pictures = intArrayOf(
            R.drawable.shelf_wall_marble_sage, R.drawable.shelf_wall_marble_rose, R.drawable.shelf_wall_marble_sky, R.drawable.shelf_wall_marble_sand, R.drawable.shelf_wall_marble_lavender,
            R.drawable.shelf_wall_marble_forest, R.drawable.shelf_wall_marble_midnight, R.drawable.shelf_wall_marble_plum, R.drawable.shelf_wall_marble_cocoa, R.drawable.shelf_wall_marble_charcoal,
        ),
        swatches = intArrayOf(
            R.drawable.shelf_swatch_marble_sage, R.drawable.shelf_swatch_marble_rose, R.drawable.shelf_swatch_marble_sky, R.drawable.shelf_swatch_marble_sand,
            R.drawable.shelf_swatch_marble_lavender, R.drawable.shelf_swatch_marble_forest, R.drawable.shelf_swatch_marble_midnight, R.drawable.shelf_swatch_marble_plum,
            R.drawable.shelf_swatch_marble_cocoa, R.drawable.shelf_swatch_marble_charcoal,
        ),
    ),
    STRIPES(
        "stripes", R.string.wall_kind_stripes, R.drawable.shelf_wall_stripes_normal,
        pictures = intArrayOf(
            R.drawable.shelf_wall_stripes_sage, R.drawable.shelf_wall_stripes_rose, R.drawable.shelf_wall_stripes_sky, R.drawable.shelf_wall_stripes_sand, R.drawable.shelf_wall_stripes_lavender,
            R.drawable.shelf_wall_stripes_forest, R.drawable.shelf_wall_stripes_midnight, R.drawable.shelf_wall_stripes_plum, R.drawable.shelf_wall_stripes_cocoa, R.drawable.shelf_wall_stripes_charcoal,
        ),
        swatches = intArrayOf(
            R.drawable.shelf_swatch_stripes_sage, R.drawable.shelf_swatch_stripes_rose, R.drawable.shelf_swatch_stripes_sky, R.drawable.shelf_swatch_stripes_sand,
            R.drawable.shelf_swatch_stripes_lavender, R.drawable.shelf_swatch_stripes_forest, R.drawable.shelf_swatch_stripes_midnight, R.drawable.shelf_swatch_stripes_plum,
            R.drawable.shelf_swatch_stripes_cocoa, R.drawable.shelf_swatch_stripes_charcoal,
        ),
    ),
    FOREST_FLOOR(
        "forest_floor", R.string.wall_kind_forest_floor, R.drawable.shelf_wall_forest_floor_normal,
        pictures = intArrayOf(
            R.drawable.shelf_wall_forest_floor_sage, R.drawable.shelf_wall_forest_floor_rose, R.drawable.shelf_wall_forest_floor_sky,
            R.drawable.shelf_wall_forest_floor_sand, R.drawable.shelf_wall_forest_floor_lavender, R.drawable.shelf_wall_forest_floor_forest,
            R.drawable.shelf_wall_forest_floor_midnight, R.drawable.shelf_wall_forest_floor_plum, R.drawable.shelf_wall_forest_floor_cocoa,
            R.drawable.shelf_wall_forest_floor_charcoal,
        ),
        swatches = intArrayOf(
            R.drawable.shelf_swatch_forest_floor_sage, R.drawable.shelf_swatch_forest_floor_rose, R.drawable.shelf_swatch_forest_floor_sky,
            R.drawable.shelf_swatch_forest_floor_sand, R.drawable.shelf_swatch_forest_floor_lavender, R.drawable.shelf_swatch_forest_floor_forest,
            R.drawable.shelf_swatch_forest_floor_midnight, R.drawable.shelf_swatch_forest_floor_plum, R.drawable.shelf_swatch_forest_floor_cocoa,
            R.drawable.shelf_swatch_forest_floor_charcoal,
        ),
    ),
    PANELLING_OAK(
        "panelling_oak", R.string.wall_kind_panelling_oak, R.drawable.shelf_wall_panelling_oak_normal, intArrayOf(R.drawable.shelf_wall_panelling_oak), intArrayOf(R.drawable.shelf_swatch_panelling_oak),
        dark = false, plain = Color(182, 133, 83),
    ),
    PANELLING_WALNUT(
        "panelling_walnut", R.string.wall_kind_panelling_walnut, R.drawable.shelf_wall_panelling_walnut_normal, intArrayOf(R.drawable.shelf_wall_panelling_walnut), intArrayOf(R.drawable.shelf_swatch_panelling_walnut),
        dark = true, plain = Color(111, 70, 44),
    ),
    BRICK(
        "brick", R.string.wall_kind_brick, R.drawable.shelf_wall_brick_normal, intArrayOf(R.drawable.shelf_wall_brick), intArrayOf(R.drawable.shelf_swatch_brick),
        dark = true, plain = Color(147, 81, 58),
    ),
    BRICK_WHITE(
        // It is laid of the same bricks as the red one and has their relief, only that its paint shines a little.
        "brick_white", R.string.wall_kind_brick_white, R.drawable.shelf_wall_brick_normal, intArrayOf(R.drawable.shelf_wall_brick_white), intArrayOf(R.drawable.shelf_swatch_brick_white),
        dark = false, plain = Color(206, 190, 176), shine = 15,
    ),
    CUBES(
        "cubes", R.string.wall_kind_cubes, R.drawable.shelf_wall_cubes_normal, intArrayOf(R.drawable.shelf_wall_cubes), intArrayOf(R.drawable.shelf_swatch_cubes),
        dark = true, plain = Color(131, 99, 58),
    ),
    PAGES(
        "pages", R.string.wall_kind_pages, R.drawable.shelf_wall_pages_normal, intArrayOf(R.drawable.shelf_wall_pages), intArrayOf(R.drawable.shelf_swatch_pages),
        dark = false, plain = Color(217, 198, 158),
    ),
    NIGHT_SKY(
        "night_sky", R.string.wall_kind_night_sky, null, intArrayOf(R.drawable.shelf_wall_night_sky), intArrayOf(R.drawable.shelf_swatch_night_sky),
        dark = true, plain = Color(22, 27, 48), tile = 640f, open = true,
    ),
    ;

    /** Whether it is a wallpaper, which has the colour of the theme or one the reader chose. */
    val paper: Boolean get() = pictures.size > 1

    private fun IntArray.of(colour: Wall): Int = this[if (paper) colour.ordinal else 0]

    /** What this wall is, a wallpaper in this [colour], to everything that draws it or is lit in front of it. */
    fun face(colour: Wall): WallFace = WallFace(pictures.of(colour), normal, tile, if (paper) colour.dark else dark, open, plain(colour), shine / 255f)

    /** The small picture to choose it by, a wallpaper in this [colour]. The wall itself is never loaded for that. */
    @DrawableRes
    fun swatch(colour: Wall): Int = swatches.of(colour)

    /** Its plain colour, a wallpaper's in this [colour], for where its picture is not there yet. */
    fun plain(colour: Wall): Color = if (paper) colour.paper else plain

    companion object {
        /** The wall with this key. "" and a key this app does not know (from a newer one, say) are the willow. */
        fun of(key: String?): WallKind = entries.firstOrNull { it.key == key } ?: WILLOW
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
 * The colour a wallpaper behind the shelves has, the first that applies: the reader's own choice
 * ([wallpaper], the pref of that name), then the one of the theme ([ThemePreset.wall], which
 * for a theme of one's own is that theme's choice or its default).
 */
fun wallFor(wallpaper: String, theme: ThemePreset): Wall = Wall.of(wallpaper) ?: theme.wall

/** The wall behind the shelves. Snow, fireworks and confetti take their light or dark colours from it, not from the theme. */
val LocalWall = staticCompositionLocalOf { Wall.SAGE.face }
