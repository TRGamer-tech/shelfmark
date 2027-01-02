package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.DayPickerDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.ledgerRow
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Numbers
import java.util.Currency
import java.util.Locale

/** "14.90 CHF", or just the number when no currency was entered. */
fun formatPrice(price: Double, currency: String): String =
    (String.format(Locale.getDefault(), "%.2f", price) + " " + currency.trim()).trim()

/** The currency of the phone's region, as a sensible first guess. */
private fun localCurrency(): String = runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("")

/** What was paid for the book, where and when, typed as on a receipt. A book can have several entries, e.g. a second copy. [onEdit] opens one of them, or a new one. */
@Composable
internal fun Purchases(bookId: Long, purchases: List<Purchase>, onEdit: (Purchase) -> Unit) {
    val inks = inks()
    purchases.forEach { purchase ->
        Column(
            Modifier.fillMaxWidth().testTag("purchase")
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit)) { onEdit(purchase) }
                .ledgerRow().padding(vertical = 7.dp),
        ) {
            Text(
                listOfNotNull(formatPrice(purchase.price, purchase.currency).takeIf { purchase.price > 0 }, purchase.store.takeIf { it.isNotBlank() }).joinToString(" · ")
                    .ifBlank { stringResource(R.string.purchase_title) },
                color = inks.ink, style = Typed(14f, 18f, bold = true),
            )
            Text(listOfNotNull(Dates.format(purchase.day), purchase.note.takeIf { it.isNotBlank() }).joinToString(" · "), color = inks.soft, style = Typed(12f, 16f))
        }
    }
    RedWord(stringResource(R.string.purchase_add), "addPurchase") { onEdit(Purchase(bookId = bookId, day = Dates.today(), currency = localCurrency())) }
}

@Composable
internal fun PurchaseDialog(purchase: Purchase, onClose: () -> Unit) {
    val container = LocalContainer.current
    var price by rememberSaveable { mutableStateOf(purchase.price.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.2f", it) }.orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(purchase.currency) }
    var store by rememberSaveable { mutableStateOf(purchase.store) }
    var note by rememberSaveable { mutableStateOf(purchase.note) }
    var day by rememberSaveable { mutableStateOf(purchase.day) }
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    if (deleting) {
        ConfirmDelete(stringResource(R.string.delete_purchase_title), onDismiss = { deleting = false }) {
            deleting = false
            onClose()
            container.launch { container.library.deletePurchase(purchase.id) }
        }
    }
    PaperDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (purchase.id == 0L) R.string.purchase_add else R.string.purchase_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    RuledField(
                        value = price,
                        // A key that would spoil the number is refused, as with the position in a series: else it would be kept as no price at all, without a word.
                        // Of a price that is pasted with its currency the number is taken.
                        onValueChange = { new ->
                            val plain = new.filter { it.isDigit() || it == '.' || it == ',' }
                            if (Numbers.typablePrice(plain) || plain.length < price.length) price = plain.take(12)
                        },
                        label = stringResource(R.string.purchase_price),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(2f).testTag("purchasePrice"),
                    )
                    RuledField(currency, { currency = it.take(4).uppercase() }, Modifier.weight(1f).testTag("purchaseCurrency"), label = stringResource(R.string.purchase_currency), singleLine = true)
                }
                RuledField(
                    value = store,
                    onValueChange = { store = it.take(60) },
                    label = stringResource(R.string.purchase_store),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().testTag("purchaseStore"),
                )
                RuledField(note, { note = it.take(120) }, Modifier.fillMaxWidth().testTag("purchaseNote"), label = stringResource(R.string.quote_note), singleLine = true)
                Word(onClick = { pickingDay = true }, modifier = Modifier.offset(x = (-8).dp).testTag("purchaseDay")) { Text(stringResource(R.string.purchase_date, Dates.format(day))) }
            }
        },
        confirmButton = {
            Word(onClick = {
                onClose()
                val saved = purchase.copy(price = Numbers.price(price) ?: 0.0, currency = currency.trim(), store = store.trim(), note = note.trim(), day = day)
                container.launch { container.library.savePurchase(saved) }
            }, modifier = Modifier.testTag("purchaseSave")) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            if (purchase.id != 0L) Word(onClick = { deleting = true }, modifier = Modifier.testTag("deletePurchase")) { Text(stringResource(R.string.action_delete)) }
            Word(onClick = onClose) { Text(stringResource(R.string.action_cancel)) }
        },
    )
    if (pickingDay) DayPickerDialog(day, { pickingDay = false }, clearable = false) { picked -> pickingDay = false; if (picked != null) day = picked }
}
