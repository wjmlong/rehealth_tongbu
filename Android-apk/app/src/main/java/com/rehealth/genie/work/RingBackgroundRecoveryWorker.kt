package com.rehealth.genie.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.RingBackgroundCollectionPolicy
import com.rehealth.genie.ring.RingBackgroundCollectionSettings
import com.rehealth.genie.service.RingForegroundService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

class RingBackgroundRecoveryWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val userId = (applicationContext as? ReHealthApplication)?.sessionStore?.userId
        if (!RingBackgroundCollectionSettings.isActive(applicationContext, userId)) {
            Log.i(TAG, "ring background recovery inactive")
            return Result.success()
        }
        return try {
            val outcome = RingForegroundService.recover(applicationContext)
            recoveryWorkerResult(outcome)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Log.w(TAG, "ring background recovery failed", error)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "RingRecoveryWorker"
        private const val UNIQUE_WORK_NAME = "ring_background_recovery"

        internal fun recoveryWorkerResult(
            outcome: RingForegroundService.Companion.StartAttemptOutcome,
        ): Result = when (outcome) {
            RingForegroundService.Companion.StartAttemptOutcome.RESTRICTED_BY_OS,
            RingForegroundService.Companion.StartAttemptOutcome.FAILED,
            -> Result.retry()
            RingForegroundService.Companion.StartAttemptOutcome.STARTED,
            RingForegroundService.Companion.StartAttemptOutcome.SKIPPED_NON_BLE,
            RingForegroundService.Companion.StartAttemptOutcome.SKIPPED_MISSING_PERMISSION,
            -> Result.success()
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<RingBackgroundRecoveryWorker>(
                RingBackgroundCollectionPolicy.RECOVERY_INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
