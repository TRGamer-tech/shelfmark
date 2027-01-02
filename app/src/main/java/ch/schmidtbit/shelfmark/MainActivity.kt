package ch.schmidtbit.shelfmark

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.BundleCompat
import ch.schmidtbit.shelfmark.ui.ShelfmarkRoot
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : AppCompatActivity() {
    /** The intent that still has to be looked at: a shared file, shared text, or nothing. */
    private val incoming = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        incoming.value = when {
            // After a rotation the old intent has been handled already, unless nobody came to it yet: the introduction goes first.
            savedInstanceState != null -> BundleCompat.getParcelable(savedInstanceState, WAITING, Intent::class.java)
            // Opened from the recent apps, the app is handed what it was started with the last time. That was handled then.
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 -> null
            else -> intent
        }
        setContent { ShelfmarkRoot((application as ShelfmarkApp).container, incoming) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        incoming.value?.let { outState.putParcelable(WAITING, it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deliver(intent)
    }

    /** Queues a shared file or text for the UI to pick up. */
    fun deliver(intent: Intent) {
        incoming.value = intent
    }

    private companion object {
        const val WAITING = "waiting"
    }
}
