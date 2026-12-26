package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString

/** As [saidAs], for a thing put together of several parts, a stamp say: all that is heard of it is [words]. */
fun Modifier.onlySaidAs(words: String): Modifier = clearAndSetSemantics { text = AnnotatedString(words) }
