package com.rehealth.genie.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.data.GUEST_WINDOW_MS
import java.util.concurrent.TimeUnit

class GuestCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ReHealthApplication
        app.database.guestTelemetryDao().prune(System.currentTimeMillis() - GUEST_WINDOW_MS)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "guest_hband_cleanup", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<GuestCleanupWorker>(1, TimeUnit.HOURS).build(),
            )
        }
    }
}
