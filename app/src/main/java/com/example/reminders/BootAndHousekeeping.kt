package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FieldFleetApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class BootAndTimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val app = context.applicationContext as? FieldFleetApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val activeJobs = app.container.database.jobDao().getActiveJobsOnce()
                app.container.reminderScheduler.rescheduleAll(activeJobs)
                val snapshot = app.container.optimizedRouteStore.getSnapshotOnce()
                RouteArrivalAlertWorker.syncWithCurrentRoute(context, snapshot, activeJobs)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}

class HousekeepingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FieldFleetApplication ?: return Result.success()
        val container = app.container
        return try {
            val allJobs = container.database.jobDao().getAllJobsOnce()
            container.reminderScheduler.rescheduleAll(allJobs)
            val snapshot = container.optimizedRouteStore.getSnapshotOnce()
            RouteArrivalAlertWorker.syncWithCurrentRoute(applicationContext, snapshot, allJobs)
            val referencedPhotos = buildSet {
                allJobs.forEach { job ->
                    job.sourceImagePath?.let(::add)
                    job.inspectionPhotoPath?.let(::add)
                }
            }
            container.imageStorageHelper.cleanupOrphanedPhotos(referencedPhotos)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "field_fleet_daily_housekeeping"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<HousekeepingWorker>(24, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
