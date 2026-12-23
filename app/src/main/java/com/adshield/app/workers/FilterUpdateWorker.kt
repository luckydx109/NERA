package com.adshield.app.workers

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.adshield.app.AdShieldApp
import com.adshield.app.notifications.AdShieldNotifications
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class FilterUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AdShieldApp ?: return Result.failure()
        val settings = app.container.settingsRepository.settings.first()
        if (!settings.autoUpdateFilters) return Result.success()

        val summary = app.container.filterRepository.updateAllEnabledLists()
        if (summary.updatedCount > 0 || summary.failedCount > 0) {
            val msg = buildString {
                append("Updated ${summary.updatedCount} list(s)")
                if (summary.failedCount > 0) append(", ${summary.failedCount} failed")
                append(".")
            }
            AdShieldNotifications.notifyFilterUpdate(applicationContext, msg)
        }
        return if (summary.failedCount > 0 && summary.updatedCount == 0) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "adshield_periodic_filter_update"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<FilterUpdateWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
