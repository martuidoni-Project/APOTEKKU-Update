package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar
import java.util.Locale

/**
 * Schedules a battery-friendly daily morning alert check using inexact repeating alarms.
 * Does not require SCHEDULE_EXACT_ALARM and performs zero background network/Firestore calls.
 */
object DailyAlertScheduler {
    private const val ACTION_DAILY_ALERT_CHECK = "com.example.ACTION_DAILY_ALERT_CHECK"
    private const val REQUEST_CODE = 4201
    private const val DEFAULT_HOUR = 8
    private const val DEFAULT_MINUTE = 0

    fun schedule(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, DailyAlertReceiver::class.java).apply {
            action = ACTION_DAILY_ALERT_CHECK
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAt = nextMorningTriggerMillis()
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, DailyAlertReceiver::class.java).apply {
            action = ACTION_DAILY_ALERT_CHECK
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    internal fun nextMorningTriggerMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, DEFAULT_HOUR)
            set(Calendar.MINUTE, DEFAULT_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis + 60_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    internal fun todayKey(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}

class DailyAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            val snapshot = DailyAlertSnapshotStore.load(context)
            if (snapshot?.autoNotifyEnabled != false) {
                DailyAlertScheduler.schedule(context)
            }
            return
        }
        val snapshot = DailyAlertSnapshotStore.load(context) ?: return
        if (!snapshot.autoNotifyEnabled || !snapshot.hasAnyAlert) return

        val dayKey = DailyAlertScheduler.todayKey()
        if (DailyAlertSnapshotStore.hasFiredToday(context, dayKey)) return

        val notifier = LowStockNotifier(context)
        if (!notifier.hasNotificationPermission()) return

        notifier.notifyDailySnapshot(snapshot)
        DailyAlertSnapshotStore.markFiredToday(context, dayKey)
    }
}
