package com.kuroneko.monolauncher

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Fires a notification when a focus session ends, even if the phone is locked. */
object FocusAlarm {
    private const val CHANNEL = "focus"

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 1, Intent(ctx, FocusReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun schedule(ctx: Context, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
        }
    }

    fun cancel(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))

    /** Starts a session of [minutes]; shared by the launcher and the One UI Home widget. Returns the end time. */
    fun start(ctx: Context, minutes: Int): Long {
        val end = System.currentTimeMillis() + minutes * 60_000L
        Prefs(ctx).apply { timerEnd = end; timerLength = minutes }
        schedule(ctx, end)
        KNWidget.updateAll(ctx)
        return end
    }

    fun stop(ctx: Context) {
        Prefs(ctx).timerEnd = 0L
        cancel(ctx)
        KNWidget.updateAll(ctx)
    }

    fun notifyDone(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Focus timer", NotificationManager.IMPORTANCE_HIGH)
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle("Focus session done")
            .setContentText("Nice work. Take a short break.")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(7, n)
    }
}

class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (prefs.timerEnd != 0L) prefs.recordFocus(prefs.timerLength) // finished, not stopped early
        prefs.timerEnd = 0L
        FocusAlarm.notifyDone(context)
        KNWidget.updateAll(context)
    }
}
