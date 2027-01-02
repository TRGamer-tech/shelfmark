@file:OptIn(ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import coil3.compose.AsyncImage
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Looks for covers of a book in every catalogue and lets the user pick the right one. */
@Composable
fun CoverPickerDialog(title: String, authors: String, isbn: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val container = LocalContainer.current
    var found by remember { mutableStateOf<List<String>?>(null) }
    var looking by remember { mutableStateOf(true) }
    LaunchedEffect(title, authors, isbn) {
        // The first ones are shown while the slower catalogues are still looking.
        found = runCatching {
            container.coverFinder.candidates(title, authors, isbn, Locale.getDefault().language.ifBlank { "en" }, container.settings.current().adultBooks) { sofar -> withContext(Dispatchers.Main.immediate) { found = sofar } }
        }.getOrDefault(emptyList())
        looking = false
    }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cover_search)) },
        text = {
            val covers = found
            when {
                covers == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { TurningPages() }
                covers.isEmpty() -> Text(stringResource(R.string.cover_none_found), style = MaterialTheme.typography.bodyLarge)
                else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.cover_pick), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                        covers.forEachIndexed { index, url ->
                            AsyncImage(
                                model = url,
                                contentDescription = stringResource(R.string.cover_candidate, index + 1, covers.size),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(84.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(role = Role.Button) { onPick(url) }
                                    .testTag("coverCandidate$index"),
                            )
                        }
                    }
                    if (looking) TurningPages(Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally), wide = 34.dp)
                }
            }
        },
        confirmButton = {},
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
