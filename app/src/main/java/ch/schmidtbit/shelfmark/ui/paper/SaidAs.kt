package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString

/** What is printed in capitals is heard, and looked for, as it is written: [text]. It goes before all other modifiers of the words. */
fun Modifier.saidAs(text: String): Modifier = semantics { this.text = AnnotatedString(text) }

/** The same for a thing put together of several parts, a stamp say: all that is heard of it is [text]. */
fun Modifier.onlySaidAs(text: String): Modifier = clearAndSetSemantics { this.text = AnnotatedString(text) }
