package ch.schmidtbit.shelfmark.ui.friends

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.FriendWithCount
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.paper.BarCode
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.LibraryCard
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperMenuItem
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedDots
import ch.schmidtbit.shelfmark.ui.paper.PrintedSign
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.onlySaidAs
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.stampMonth
import ch.schmidtbit.shelfmark.ui.paper.tiltOf
import ch.schmidtbit.shelfmark.util.Dates
import java.text.DateFormat
import java.util.Date
import kotlin.math.absoluteValue

// The cards on the page of the friends: the reader's own library card, and one for every friend.

/** The signs on the reader's own card are printed darker than other ones. */
private val SignInk = Color(0xFF3B2F26)

/**
 * The reader's own library card: name and friend code at the left, the same code as bars at the right, and signs to copy it, to hand it on, and with a new code
 * behind three dots. Whoever types it in is a friend.
 */
@Composable
internal fun OwnCard(settings: Settings, onShare: () -> Unit, onNewCode: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val inks = inks()
    val code = displayCode(settings.friendCode)
    val known = settings.friendCode.isNotBlank()
    LibraryCard(modifier.fillMaxWidth().testTag("onlineCard"), tilt = -0.6f) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 9.4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f, fill = false).widthIn(max = 150.dp).semantics(mergeDescendants = true) { }) {
                val name = stringResource(R.string.lists_name)
                Text(name.uppercase(), Modifier.saidAs(name), color = inks.faint, style = Label())
                Box(Modifier.width(150.dp).drawBehind { drawRect(Color(80, 60, 40), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = 0.45f) }) {
                    // Its letters go below the line, as they do on every line.
                    Text(settings.profileName, Modifier.overItsLine(1.dp).fitted(), color = inks.hand, style = Hand(29f, 30f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (known) BarCode(code, Modifier.padding(start = 14.dp, top = 3.dp))
        }
        CodeAndSigns(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 16.dp, end = 19.dp, top = 9.dp, bottom = 18.dp)) {
            Column(Modifier.testTag("friendCode").semantics(mergeDescendants = true) { }) {
                val label = stringResource(R.string.server_your_code)
                Text(label.uppercase(), Modifier.saidAs(label).fitted(), color = inks.faint, style = Label(), maxLines = 1, softWrap = false)
                // Until the first answer of the server there is no code to show yet.
                Text(if (known) code else "…", Modifier.fitted(), color = inks.ink, style = Typed(21f, 23f, bold = true, spacing = 0.6f), maxLines = 1, softWrap = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                PrintedSign(Icons.Rounded.ContentCopy, stringResource(R.string.server_copy_code), {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Shelfmark", code))
                    Toast.makeText(context, R.string.server_code_copied, Toast.LENGTH_SHORT).show()
                }, Modifier.testTag("copyCode"), tint = SignInk, enabled = known)
                PrintedSign(Icons.Rounded.Share, stringResource(R.string.server_share_code), onShare, Modifier.testTag("shareCode"), tint = SignInk, enabled = known)
                PrintedDots(Icons.Rounded.MoreVert, stringResource(R.string.action_more), tint = SignInk, tag = "codeMenu") { close ->
                    PaperMenuItem({ Text(stringResource(R.string.server_new_code)) }, { close(); onNewCode() }, Modifier.testTag("newCode"), { Icon(Icons.Rounded.Refresh, contentDescription = null) }, enabled = known)
                }
            }
        }
    }
}

/** Takes [by] less room below than it is high: the line it stands on is at its own lower edge. */
private fun Modifier.overItsLine(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - by.roundToPx()).coerceAtLeast(0)) { placeable.place(0, 0) }
}

/** The code at the left and the signs at the lower right, or below it where the letters are so large that the two would meet: every letter of the code has to be read. */
@Composable
private fun CodeAndSigns(modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { (code, signs), constraints ->
    val wide = constraints.maxWidth
    val pressed = signs.measure(Constraints())
    val written = code.measure(Constraints(maxWidth = wide))
    val beside = written.width + APART.dp.roundToPx() + pressed.width <= wide
    val high = maxOf(constraints.minHeight, if (beside) maxOf(written.height, pressed.height) else written.height + APART.dp.roundToPx() + pressed.height)
    layout(wide, high) {
        written.place(0, 0)
        pressed.place(wide - pressed.width, high - pressed.height)
    }
}

/** A friend's card is so high at least, and the band at its left so wide. */
private val CARD_HIGH = 66.dp
private const val BAND_WIDE = 11f

/** A blue for since when somebody is a friend that has nothing of the violet of the dates. */
private val SinceInk = Color(0xFF3D4F8A)

/** Each card lies a little further to one side than the next one: so far from the left, and what is left of this at the right. */
private const val BESIDE = 38

/**
 * The card of a friend: a band in their colour, their name by hand, how many books they have, and stamped since when they are one. A friend whose shelf came as a file has
 * no stamp, only the day it was shared on. All of it opens their library, but for the three dots.
 */
@Composable
internal fun FriendCard(item: FriendWithCount, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val friend = item.friend
    val inks = inks()
    val left = remember(friend.id) { 16 + 2 * (friend.id.hashCode().toLong().absoluteValue % 3).toInt() }
    val cloth = remember(friend.id) { bookColor(friend.id) }
    val online = stringResource(R.string.server_friend_online)
    Slip(modifier.padding(start = left.dp, end = (BESIDE - left).dp).fillMaxWidth(), Paper.CARD, tilt = tiltOf(friend.id)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = CARD_HIGH).drawWithCache {
                val round = CornerRadius(Paper.CARD.corner.toPx())
                val band = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, Size(BAND_WIDE.dp.toPx(), size.height)), topLeft = round, bottomLeft = round)) }
                onDrawBehind { drawPath(band, lerp(Color.White, cloth, 0.9f), blendMode = BlendMode.Multiply) }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            CardWords(
                Modifier.testTag("friendCard")
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.import_library_open), onClick = onClick)
                    .fillMaxWidth().heightIn(min = CARD_HIGH).padding(start = 26.dp, end = 44.dp, top = 6.dp, bottom = 6.dp),
                name = { Text(friend.name, Modifier.fitted(), color = inks.hand, style = Hand(28f, 32f), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                books = { Text(pluralStringResource(R.plurals.book_count, item.bookCount, item.bookCount), color = inks.soft, style = Typed(12.5f, 16f, spacing = -0.6f), maxLines = 1) },
                since = {
                    Box {
                        // A friend through the server is always up to date: that is only said, not written.
                        if (friend.online) Spacer(Modifier.matchParentSize().testTag("friendOnline").semantics { contentDescription = online })
                        if (friend.online && friend.since > 0) {
                            val since = stringResource(R.string.friends_since, stampMonth(friend.since, appLanguage()))
                            Stamp(since, Modifier.offset(y = (-1).dp).testTag("friendSince").onlySaidAs(since), colour = SinceInk, size = 11.5f, tilt = -4f)
                        }
                        // For the others it counts from when their shelf is.
                        if (!friend.online && friend.sharedAt > 0) Text(
                            stringResource(R.string.friends_shared_on, DateFormat.getDateInstance(DateFormat.MEDIUM, Dates.locale()).format(Date(friend.sharedAt))), color = inks.soft, style = Print(13f, 16f), maxLines = 1,
                        )
                    }
                },
            )
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)) { FriendMenu(friend) }
        }
    }
}

/** Where the number of books begins, however short a name is, and how far apart things are at least. */
private const val BOOKS_FROM = 78f
private const val APART = 9f

/** The words on a friend's card: beside each other as in the picture as long as they fit, and else the name over the rest. */
@Composable
private fun CardWords(modifier: Modifier, name: @Composable () -> Unit, books: @Composable () -> Unit, since: @Composable () -> Unit) {
    Layout(contents = listOf(name, books, since), modifier = modifier) { (names, counts, days), constraints ->
        val wide = constraints.maxWidth
        val free = Constraints(maxWidth = wide)
        val who = names.first()
        val whole = who.maxIntrinsicWidth(Constraints.Infinity)
        val count = counts.first().measure(free)
        val last = days.first().measure(free)
        val day = last.takeIf { it.width > 0 }
        val apart = APART.dp.roundToPx()
        val from = maxOf(BOOKS_FROM.dp.roundToPx(), whole + apart)
        val dayWide = if (day == null) 0 else apart + day.width
        if (from + count.width + dayWide <= wide) {
            val label = who.measure(free)
            val high = maxOf(constraints.minHeight, label.height, count.height, day?.height ?: 0)
            layout(wide, high) {
                label.place(0, (high - label.height) / 2)
                count.place(from, (high - count.height) / 2)
                last.place(wide - last.width, (high - last.height) / 2)
            }
        } else {
            val label = who.measure(free)
            // Large letters: then the day gets a line of its own as well.
            val below = day != null && count.width + dayWide > wide
            val rest = if (below) count.height + day.height else maxOf(count.height, day?.height ?: 0)
            val high = maxOf(constraints.minHeight, label.height + rest)
            layout(wide, high) {
                val y = (high - label.height - rest) / 2
                label.place(0, y)
                count.place(0, y + label.height)
                last.place(if (below) 0 else wide - last.width, y + label.height + if (below) count.height else 0)
            }
        }
    }
}
