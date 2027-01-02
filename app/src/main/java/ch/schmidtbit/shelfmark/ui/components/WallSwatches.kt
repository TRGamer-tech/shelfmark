@file:OptIn(ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The small pictures to choose a wall by, 152 by 152 pixels each: decoded away from the main
 * thread when one is shown, and kept for the next time, as many as fit into three megabytes.
 * The walls themselves are never read for a swatch.
 */
internal object WallSwatches {
    private val kept = object : LruCache<Int, ImageBitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: ImageBitmap) = value.width * value.height * 4
    }

    fun known(@DrawableRes picture: Int): ImageBitmap? = kept[picture]

    fun get(resources: Resources, @DrawableRes picture: Int): ImageBitmap? = kept[picture]
        ?: BitmapFactory.decodeResource(resources, picture, BitmapFactory.Options().apply { inScaled = false })?.asImageBitmap()?.also { kept.put(picture, it) }

    fun forget() = kept.evictAll()
}

/**
 * One wall to choose: a rounded square, [side] wide, with a piece of it: the wall of [kind], a
 * wallpaper in this [colour], its plain colour until the picture is there. The chosen one has a
 * ring and a check in the accent colour. A radio button called [name], which stands under it.
 */
@Composable
internal fun WallSwatch(kind: WallKind, colour: Wall, name: String, selected: Boolean, side: Dp, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val accent = MaterialTheme.colorScheme.primary
    val resources = LocalContext.current.resources
    val id = kind.swatch(colour)
    val picture by produceState(WallSwatches.known(id), id, resources) { value = withContext(Dispatchers.IO) { WallSwatches.get(resources, id) } }
    Column(
        modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(vertical = 4.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(side)
                .clip(shape)
                .background(kind.plain(colour))
                .border(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant, shape),
        ) {
            picture?.let { Image(BitmapPainter(it), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().testTag("wallPicture")) }
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(3.dp).size(18.dp).clip(CircleShape).background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
        // Its name to read under it; heard once, as the name of the button.
        Text(
            name,
            // Long names in German are one word: they are divided where they may be.
            style = MaterialTheme.typography.labelSmall.copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph, letterSpacing = 0.2.sp),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, top = 4.dp, end = 2.dp).clearAndSetSemantics { },
        )
    }
}

/** How large the swatch of a colour is, and that of a kind of wall. */
private val COLOUR_SIDE = 48.dp
internal val KIND_SIDE = 76.dp

/**
 * The ten colours of the wallpaper [kind] to choose from, in a row: with [themeWall] first "like
 * the theme" (null), showing the colour the theme comes with. [selected] is the colour chosen, null
 * for "like the theme". Each is a radio button named by its colour; the row is named by [label].
 * With [wrap] the row breaks into lines instead of scrolling sideways, as it does in a dialog,
 * which is narrow and scrolls up and down already.
 */
@Composable
fun WallpaperPicker(
    selected: Wall?,
    themeWall: Wall?,
    label: String,
    onPick: (Wall?) -> Unit,
    modifier: Modifier = Modifier,
    kind: WallKind = WallKind.WILLOW,
    tag: String = "wallpaper",
    wrap: Boolean = false,
) {
    val group = Modifier.selectableGroup().semantics { contentDescription = label }.testTag("${tag}Row")
    val colours: @Composable () -> Unit = {
        if (themeWall != null) {
            WallSwatch(kind, themeWall, stringResource(R.string.settings_wallpaper_theme), selected == null, COLOUR_SIDE, "${tag}_theme", Modifier.width(64.dp)) { onPick(null) }
        }
        Wall.entries.forEach { wall ->
            WallSwatch(kind, wall, stringResource(wall.label), selected == wall, COLOUR_SIDE, "${tag}_${wall.key}", Modifier.width(64.dp)) { onPick(wall) }
        }
    }
    if (wrap) {
        FlowRow(modifier.then(group), horizontalArrangement = Arrangement.spacedBy(8.dp)) { colours() }
    } else {
        // It begins where the chosen one can be seen.
        val at = if (selected == null) 0 else selected.ordinal + (if (themeWall != null) 1 else 0)
        val before = with(LocalDensity.current) { (72.dp * (at - 2).coerceAtLeast(0)).toPx().roundToInt() }
        Row(modifier.horizontalScroll(rememberScrollState(before)).then(group), horizontalArrangement = Arrangement.spacedBy(8.dp)) { colours() }
    }
}
