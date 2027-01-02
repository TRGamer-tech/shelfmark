package ch.schmidtbit.shelfmark

import android.app.Application
import ch.schmidtbit.shelfmark.ui.components.letPicturesGo
import ch.schmidtbit.shelfmark.work.DailyCheckWorker
import ch.schmidtbit.shelfmark.work.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class ShelfmarkApp : Application() {
    /** Replaceable so tests can run against an in-memory database and a fake catalogue. */
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        if (!::container.isInitialized) container = AppContainer(this, showsAround = true)
        // The channel for news from friends is there from the start, also for a look in the background that finds some.
        runCatching { Notifier.prepare(this) }
        // A build that comes with a server looks at it in the background, for news from friends: often for somebody who has an account.
        if (BuildConfig.SERVER_URL.isNotBlank()) container.scope.launch(Dispatchers.IO) {
            container.settings.settings.map { it.signedIn }.distinctUntilChanged().collect { signedIn -> runCatching { DailyCheckWorker.schedule(this@ShelfmarkApp, signedIn) } }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        letPicturesGo(level)
    }
}
