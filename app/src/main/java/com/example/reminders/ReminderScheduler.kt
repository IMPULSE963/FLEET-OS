package com.example.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.db.JobEntity

class ReminderScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun ensureNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val departureChannel = NotificationChannel(
            CHANNEL_ID,
            "Departure Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts before it is time to leave for a removals or field job."
            enableVibration(true)
        }
        val arrivalChannel = NotificationChannel(
            CHANNEL_ROUTE_ARRIVAL,
            "Next Stop Arrival Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts 15 minutes before the estimated arrival time for the next job on your optimized route."
            enableVibration(true)
        }
        manager.createNotificationChannel(departureChannel)
        manager.createNotificationChannel(arrivalChannel)
    }

    fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

    fun scheduleForJob(job: JobEntity, nowMillis: Long = System.currentTimeMillis()) {
        cancelForJob(job)
        if (!job.status.isActive || job.id <= 0L) return

        val triggers = ReminderTimeCalculator.computeFutureTriggers(job, nowMillis)
        for (trigger in triggers) {
            val pendingIntent = buildAlarmPendingIntent(
                jobId = trigger.jobId,
                offsetMinutes = trigger.offsetMinutes,
                requestCode = trigger.requestCode
            )
            scheduleAlarmInternal(trigger.triggerAtMillis, pendingIntent)
        }
    }

    fun scheduleSnooze(jobId: Long, snoozeMinutes: Int = 10) {
        val triggerAt = System.currentTimeMillis() + snoozeMinutes * 60_000L
        val pendingIntent = buildAlarmPendingIntent(
            jobId = jobId,
            offsetMinutes = snoozeMinutes,
            requestCode = ReminderTimeCalculator.snoozeRequestCodeFor(jobId),
            isSnooze = true
        )
        scheduleAlarmInternal(triggerAt, pendingIntent)
    }

    fun cancelForJob(job: JobEntity) {
        val offsetsToCancel = (
            ReminderTimeCalculator.parseOffsetsMinutes(job.reminderOffsetsMinutes) +
                COMMON_OFFSETS_TO_CANCEL
            ).distinct()
        for (offset in offsetsToCancel) {
            val reqCode = ReminderTimeCalculator.requestCodeFor(job.id, offset)
            cancelPendingIntent(job.id, offset, reqCode)
        }
        cancelPendingIntent(job.id, 10, ReminderTimeCalculator.snoozeRequestCodeFor(job.id))
    }

    fun cancelById(jobId: Long, offsetsRaw: String? = null) {
        val offsets = (
            ReminderTimeCalculator.parseOffsetsMinutes(offsetsRaw) +
                COMMON_OFFSETS_TO_CANCEL
            ).distinct()
        for (offset in offsets) {
            cancelPendingIntent(jobId, offset, ReminderTimeCalculator.requestCodeFor(jobId, offset))
        }
        cancelPendingIntent(jobId, 10, ReminderTimeCalculator.snoozeRequestCodeFor(jobId))
    }

    fun rescheduleAll(jobs: List<JobEntity>) {
        val now = System.currentTimeMillis()
        jobs.forEach { job ->
            if (job.status.isActive) {
                scheduleForJob(job, now)
            } else {
                cancelForJob(job)
            }
        }
    }

    private fun scheduleAlarmInternal(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        if (canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                return
            } catch (_: SecurityException) {
                // Fall back to inexact alarm below
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent
        )
    }

    private fun cancelPendingIntent(jobId: Long, offsetMinutes: Int, requestCode: Int) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderAlarmReceiver.EXTRA_JOB_ID, jobId)
            putExtra(ReminderAlarmReceiver.EXTRA_OFFSET_MINUTES, offsetMinutes)
        }
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun buildAlarmPendingIntent(
        jobId: Long,
        offsetMinutes: Int,
        requestCode: Int,
        isSnooze: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderAlarmReceiver.EXTRA_JOB_ID, jobId)
            putExtra(ReminderAlarmReceiver.EXTRA_OFFSET_MINUTES, offsetMinutes)
            putExtra(ReminderAlarmReceiver.EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "departure_reminders"
        const val CHANNEL_ROUTE_ARRIVAL = "route_arrival_alerts"
        private val COMMON_OFFSETS_TO_CANCEL = listOf(0, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 1440)
    }
}
