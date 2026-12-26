package ch.schmidtbit.shelfmark.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import ch.schmidtbit.shelfmark.R

/**
 * Opens the app that picks a picture or a file, or a place to save one. It can be switched off
 * or missing on a phone, and then this says so instead of taking Shelfmark down with it.
 */
fun <I> ActivityResultLauncher<I>.launchOrSay(context: Context, input: I) {
    try {
        launch(input)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_file_app, Toast.LENGTH_LONG).show()
    }
}
