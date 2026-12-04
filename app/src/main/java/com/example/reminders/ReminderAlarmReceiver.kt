package com.example.reminders

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.FieldFleetApplication
import com.example.MainActivity
import com.example.R
import com.example.util.ExternalIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FieldFleetApplication ?: return
        val container = app.container
        val jobId = intent.getLongExtra(EXTRA_JOB_ID, -1L)
        if (jobId <= 0L) return

        when (intent.action) {
            ACTION_SNOOZE_10_MIN -> {
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, jobId.toInt())
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(notificationId)
                container.reminderScheduler.scheduleSnooze(jobId, snoozeMinutes = 10)
            }

            ACTION_TRIGGER_REMINDER -> {
                val offsetMinutes = intent.getIntExtra(EXTRA_OFFSET_MINUTES, 30)
                val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val job = container.database.jobDao().getJobById(jobId)
                        if (job != null && job.status.isActive) {
                            showDepartureNotification(context, job, offsetMinutes, isSnooze)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun showDepartureNotification(
        context: Context,
        job: com.example.data.db.JobEntity,
        offsetMinutes: Int,
        isSnooze: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val notificationId = ((job.id * 100L) + offsetMinutes).toInt()
        val (title, body) = ReminderTimeCalculator.buildNotificationContent(
            job = job,
            offsetMinutes = if (isSnooze) {
                val minsLeft = ((job.effectiveDepartureMillis - System.currentTimeMillis()) / 60_000L)
                    .toInt()
                    .coerceAtLeast(0)
                minsLeft
            } else {
                offsetMinutes
            }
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

        val snoozeIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_SNOOZE_10_MIN
            putExtra(EXTRA_JOB_ID, job.id)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fleet)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, context.getString(R.string.reminder_action_navigate), navPendingIntent)
            .addAction(0, context.getString(R.string.reminder_action_snooze), snoozePendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.example.action.TRIGGER_REMINDER"
        const val ACTION_SNOOZE_10_MIN = "com.example.action.SNOOZE_10_MIN"
        const val EXTRA_JOB_ID = "extra_job_id"
        const val EXTRA_OFFSET_MINUTES = "extra_offset_minutes"
        const val EXTRA_IS_SNOOZE = "extra_is_snooze"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
