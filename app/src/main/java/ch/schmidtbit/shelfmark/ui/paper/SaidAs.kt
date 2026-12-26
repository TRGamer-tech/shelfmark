package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString

/** For a Text whose letters are printed in capitals: a screen reader still says it as it is written ([words]), and not letter by letter. */
fun Modifier.saidAs(words: String): Modifier = semantics { text = AnnotatedString(words) }

/** The same for a thing put together of several parts, a stamp say: all that is heard of it is [words]. */
fun Modifier.onlySaidAs(words: String): Modifier = clearAndSetSemantics { text = AnnotatedString(words) }
