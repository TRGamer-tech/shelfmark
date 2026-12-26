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
import androidx.compose.runtime.remember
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

/** What was paid for the book, where and when, typed as on a receipt. A book can have several entries, e.g. a second copy. */
@Composable
internal fun Purchases(bookId: Long, purchases: List<Purchase>) {
    val inks = inks()
    var editing by remember { mutableStateOf<Purchase?>(null) }
    purchases.forEach { purchase ->
        Column(
            Modifier.fillMaxWidth().testTag("purchase")
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit)) { editing = purchase }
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
    RedWord(stringResource(R.string.purchase_add), "addPurchase") { editing = Purchase(bookId = bookId, day = Dates.today(), currency = localCurrency()) }
    editing?.let { purchase -> PurchaseDialog(purchase, onClose = { editing = null }) }
}

@Composable
private fun PurchaseDialog(purchase: Purchase, onClose: () -> Unit) {
    val container = LocalContainer.current
    var price by remember(purchase) { mutableStateOf(purchase.price.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.2f", it) }.orEmpty()) }
    var currency by remember(purchase) { mutableStateOf(purchase.currency) }
    var store by remember(purchase) { mutableStateOf(purchase.store) }
    var note by remember(purchase) { mutableStateOf(purchase.note) }
    var day by remember(purchase) { mutableStateOf(purchase.day) }
    var pickingDay by remember { mutableStateOf(false) }
    var deleting by remember(purchase) { mutableStateOf(false) }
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
                        onValueChange = { new -> price = new.filter { it.isDigit() || it == '.' || it == ',' }.take(9) },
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
                val saved = purchase.copy(price = Numbers.decimal(price) ?: 0.0, currency = currency.trim(), store = store.trim(), note = note.trim(), day = day)
                container.launch { container.library.savePurchase(saved) }
            }, modifier = Modifier.testTag("purchaseSave")) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            if (purchase.id != 0L) Word(onClick = { deleting = true }, modifier = Modifier.testTag("deletePurchase")) { Text(stringResource(R.string.action_delete)) }
            Word(onClick = onClose) { Text(stringResource(R.string.action_cancel)) }
        },
    )
    if (pickingDay) DayPickerDialog(day, { pickingDay = false }) { picked -> pickingDay = false; if (picked != null) day = picked }
}
