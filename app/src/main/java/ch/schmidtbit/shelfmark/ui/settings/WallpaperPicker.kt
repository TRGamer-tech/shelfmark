@file:OptIn(ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.settings

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.theme.Wall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The swatch of a wall: a piece of its picture, decoded a quarter of its size (256 by 256
 * instead of 1024 by 1024) and cut to the half of that where the boughs and blossoms are.
 * Never the whole wall for a swatch.
 */
private fun swatchOf(resources: Resources, wall: Wall): ImageBitmap? {
    val small = BitmapFactory.decodeResource(resources, wall.picture, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return null
    val side = minOf(SWATCH_PX, small.width, small.height)
    val x = ((small.width - side) * 0.55f).toInt()
    val y = ((small.height - side) * 0.30f).toInt()
    val piece = Bitmap.createBitmap(small, x, y, side, side)
    if (piece !== small) small.recycle()
    return piece.asImageBitmap()
}

/** How many pixels of the small picture a swatch shows across. */
private const val SWATCH_PX = 128

/**
 * The swatches of all ten walls, decoded away from the main thread once the settings are open,
 * and let go of with them: one decoding for the settings and the theme editor in them. Empty
 * until they are there.
 */
@Composable
fun rememberWallSwatches(): Map<Wall, ImageBitmap> {
    val resources = LocalContext.current.resources
    val swatches by produceState(emptyMap<Wall, ImageBitmap>(), resources) {
        value = withContext(Dispatchers.IO) { Wall.entries.mapNotNull { wall -> swatchOf(resources, wall)?.let { wall to it } }.toMap() }
    }
    return swatches
}

/**
 * The walls to choose from, in a row: with [themeWall] first "like the theme" (null), showing the
 * wall the theme comes with, then the ten walls. [selected] is the wall chosen, null for "like
 * the theme". Each is a radio button named by its wall; the row is named by [label]. [swatches]
 * are the pictures, from [rememberWallSwatches]. With [wrap] the row breaks into lines instead
 * of scrolling sideways, as it does in a dialog, which is narrow and scrolls up and down already.
 */
@Composable
fun WallpaperPicker(
    selected: Wall?,
    themeWall: Wall?,
    label: String,
    swatches: Map<Wall, ImageBitmap>,
    onPick: (Wall?) -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "wallpaper",
    wrap: Boolean = false,
) {
    val group = Modifier.selectableGroup().semantics { contentDescription = label }.testTag("${tag}Row")
    val swatchRow: @Composable () -> Unit = {
        if (themeWall != null) {
            WallSwatch(themeWall, swatches[themeWall], stringResource(R.string.settings_wallpaper_theme), selected == null, "${tag}_theme") { onPick(null) }
        }
        Wall.entries.forEach { wall ->
            WallSwatch(wall, swatches[wall], stringResource(wall.label), selected == wall, "${tag}_${wall.key}") { onPick(wall) }
        }
    }
    if (wrap) {
        FlowRow(modifier.then(group), horizontalArrangement = Arrangement.spacedBy(8.dp)) { swatchRow() }
    } else {
        Row(modifier.horizontalScroll(rememberScrollState()).then(group), horizontalArrangement = Arrangement.spacedBy(8.dp)) { swatchRow() }
    }
}

/**
 * One swatch: a rounded square of 48 dp with a piece of the wall in it, its plain paper until
 * the picture is there; the chosen one has a ring and a check in the accent colour.
 */
@Composable
private fun WallSwatch(wall: Wall, picture: ImageBitmap?, name: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .width(64.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .padding(vertical = 4.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(shape)
                .background(wall.paper)
                .border(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant, shape),
        ) {
            if (picture != null) {
                Image(BitmapPainter(picture), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().testTag("wallPicture"))
            }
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
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
        )
    }
}
