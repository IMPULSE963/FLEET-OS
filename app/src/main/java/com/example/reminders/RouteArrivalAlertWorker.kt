package com.example.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FieldFleetApplication
import com.example.MainActivity
import com.example.R
import com.example.data.db.JobEntity
import com.example.util.ExternalIntents
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager [CoroutineWorker] that monitors the current persisted optimized route
 * and triggers a high-priority notification 15 minutes before the estimated arrival time (ETA)
 * for the next active job on the route list.
 */
class RouteArrivalAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FieldFleetApplication ?: return Result.success()
        val container = app.container

        return try {
            val nowMillis = System.currentTimeMillis()
            val snapshot = container.optimizedRouteStore.getSnapshotOnce()
            if (snapshot == null) {
                return Result.success()
            }

            val liveJobs = container.database.jobDao().getAllJobsOnce()
            val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
                snapshot = snapshot,
                liveJobs = liveJobs,
                nowMillis = nowMillis
            )

            when (decision) {
                ArrivalAlertDecision.None -> {
                    // All stops completed, cancelled, or past today — no further alert needed
                }

                is ArrivalAlertDecision.Schedule -> {
                    enqueueDelayed(applicationContext, decision.delayMillis)
                }

                is ArrivalAlertDecision.NotifyNow -> {
                    container.reminderScheduler.ensureNotificationChannel()
                    postArrivalNotification(applicationContext, decision.candidate, nowMillis)
                    container.optimizedRouteStore.markStopNotified(
                        jobId = decision.candidate.job.id,
                        arrivalMillis = decision.candidate.stop.estimatedArrivalMillis
                    )
                    // Automatically chain scheduling for the next stop on the optimized route
                    decision.followUp?.let { nextUp ->
                        enqueueDelayed(applicationContext, nextUp.delayMillis)
                    }
                }
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun postArrivalNotification(
        context: Context,
        candidate: NextArrivalCandidate,
        nowMillis: Long
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val job = candidate.job
        val notificationId = NOTIFICATION_ID_BASE + ((job.id % 10_000L).toInt())
        val (title, body) = RouteArrivalAlertCalculator.buildArrivalNotificationContent(
            candidate = candidate,
            nowMillis = nowMillis
        )

        val openDetailIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_JOB_ID, job.id)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openDetailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val navIntent = ExternalIntents.buildNavigationIntent(
            address = job.pickupAddress,
            lat = job.pickupLat,
            lng = job.pickupLng
        )
        val navPendingIntent = PendingIntent.getActivity(
            context,
            notificationId + 1,
            navIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ROUTE_ARRIVAL)
            .setSmallIcon(R.drawable.ic_stat_fleet)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, context.getString(R.string.reminder_action_navigate), navPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "field_fleet_next_job_arrival_alert"
        const val WORK_TAG = "route_arrival_alert"
        private const val NOTIFICATION_ID_BASE = 82_000

        /**
         * Evaluates [snapshot] against [liveJobs] and schedules, immediately triggers, or cancels
         * the unique background arrival alert Worker. Returns the computed [ArrivalAlertDecision]
         * so UI callers can show a live confirmation badge.
         */
        fun syncWithCurrentRoute(
            context: Context,
            snapshot: OptimizedRouteSnapshot?,
            liveJobs: List<JobEntity>,
            nowMillis: Long = System.currentTimeMillis()
        ): ArrivalAlertDecision {
            val decision = RouteArrivalAlertCalculator.evaluateNextAlert(
                snapshot = snapshot,
                liveJobs = liveJobs,
                nowMillis = nowMillis
            )
            when (decision) {
                ArrivalAlertDecision.None -> cancel(context)
                is ArrivalAlertDecision.Schedule -> enqueueDelayed(context, decision.delayMillis)
                is ArrivalAlertDecision.NotifyNow -> enqueueDelayed(context, 0L)
            }
            return decision
        }

        fun enqueueDelayed(context: Context, delayMillis: Long) {
            val safeDelay = delayMillis.coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<RouteArrivalAlertWorker>()
                .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
                .addTag(WORK_TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
