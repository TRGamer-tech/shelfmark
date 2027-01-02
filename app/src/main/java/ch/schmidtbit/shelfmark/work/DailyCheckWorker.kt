package ch.schmidtbit.shelfmark.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ch.schmidtbit.shelfmark.ShelfmarkApp
import ch.schmidtbit.shelfmark.data.repo.ServerSync
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * The look at the server while the app is not open. There is no push service, so this is
 * how news gets to a phone that lies on the table: what a friend did to a loan, a book
 * that is due and somebody who joined are said by the app's container, which hears of
 * every such look.
 *
 * It is asked for every quarter of an hour, the shortest WorkManager allows, and only
 * with a network. When exactly it runs is Android's decision, not the app's: a phone that
 * is dozing or saving battery puts the runs off and bundles them, and an app that was not
 * opened for a long time gets fewer of them. Nothing here wakes the phone up for it. So
 * news is usually minutes late and can be much later.
 *
 * The sign of life that keeps a free server from being put to sleep rides along. It is
 * sent once a day however often this runs (see [ServerSync.dailyCheck]), which is where
 * the name of the class comes from. The name stays, because the work that phones already
 * have scheduled is stored under it.
 */
class DailyCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        check()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Nobody is looking, and nothing here is worth more than the app staying up. The next run tries again.
        Result.success()
    }

    private suspend fun check(): Result {
        val app = applicationContext as? ShelfmarkApp ?: return Result.success()
        return when (val result = app.container.server.dailyCheck(ask = false)) {
            is SyncResult.Done -> Result.success()
            // Android waits twice as long before each new try, hours in the end. The next regular look is never that far away.
            is SyncResult.Failed -> if (result.reason == ServerSync.NETWORK && runAttemptCount < TRIES) Result.retry() else Result.success()
            // A question for the user is asked when the app is open, not from the background.
            is SyncResult.Choose, SyncResult.Off -> Result.success()
        }
    }

    companion object {
        const val NAME = "daily-check"

        /** How often the look is asked for. Android allows no less. */
        const val EVERY_MINUTES = 15L

        /** Without an account there is no news, only the sign of life for the server, and that one is sent once a day. */
        const val WITHOUT_ACCOUNT_MINUTES = 24 * 60L

        /** How often a look without a connection is tried again before the next regular one. */
        private const val TRIES = 3

        private fun every(signedIn: Boolean) = if (signedIn) EVERY_MINUTES else WITHOUT_ACCOUNT_MINUTES

        fun request(signedIn: Boolean = true): PeriodicWorkRequest = PeriodicWorkRequestBuilder<DailyCheckWorker>(every(signedIn), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()

        /**
         * Asks for the look, under the one name it always had. A phone that still has the look
         * of earlier versions scheduled, twice a day, gets this one in its place: the old one is
         * updated, not kept and not joined by a second one. One that is as it should be is left alone: this runs with every
         * start of the app, also when Android starts it for this very look, and would call that off.
         *
         * Asks Android and waits for the answer, so it does not belong on the main thread.
         */
        fun schedule(context: Context, signedIn: Boolean = true) {
            val work = WorkManager.getInstance(context)
            val there = work.getWorkInfosForUniqueWork(NAME).get().firstOrNull { !it.state.isFinished }
            if (there?.periodicityInfo?.repeatIntervalMillis == TimeUnit.MINUTES.toMillis(every(signedIn))) return
            work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request(signedIn))
        }
    }
}
