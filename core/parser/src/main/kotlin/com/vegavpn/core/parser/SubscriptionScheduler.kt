package com.vegavpn.core.parser

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object SubscriptionScheduler {
    fun schedulePeriodic(context: Context, subscriptionId: String, intervalHours: Int, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        val uniqueName = "vega_sub_refresh_$subscriptionId"
        if (intervalHours <= 0) {
            wm.cancelUniqueWork(uniqueName)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<SubscriptionRefreshWorker>(
            intervalHours.toLong().coerceAtLeast(1L),
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .setInputData(workDataOf(SubscriptionRefreshWorker.KEY_SUB_ID to subscriptionId))
            .build()
        wm.enqueueUniquePeriodicWork(uniqueName, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(context: Context, subscriptionId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("vega_sub_refresh_$subscriptionId")
    }
}

class SubscriptionRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    interface EntryPoint {
        fun manager(): ImportAndSubscriptionManager
    }

    override suspend fun doWork(): Result {
        val subId = inputData.getString(KEY_SUB_ID) ?: return Result.failure()
        val entry = runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(
                applicationContext,
                SubscriptionWorkerEntryPoint::class.java,
            )
        }.getOrNull() ?: return Result.retry()
        return runCatching {
            entry.importManager().refreshSubscription(subId)
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        const val KEY_SUB_ID = "sub_id"
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface SubscriptionWorkerEntryPoint {
    fun importManager(): ImportAndSubscriptionManager
}
