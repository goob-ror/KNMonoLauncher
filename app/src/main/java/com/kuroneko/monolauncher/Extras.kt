package com.kuroneko.monolauncher

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- Upcoming calendar events (needs READ_CALENDAR) ----------

data class CalEvent(val eventId: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean)

object CalendarEvents {
    private const val DAYS_AHEAD = 90L

    fun hasAccess(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /**
     * Events from today up to [DAYS_AHEAD] days on, in start order; a repeating one only once, with its
     * next date. Uses Julian days so all-day events land on the right day.
     */
    suspend fun upcoming(context: Context): List<CalEvent> = withContext(Dispatchers.IO) {
        if (!hasAccess(context)) return@withContext emptyList()
        val today = todayEpochDay()
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_BY_DAY_URI.buildUpon()
            .appendPath(julianDay(today).toString()).appendPath(julianDay(today + DAYS_AHEAD).toString()).build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
        )
        val out = ArrayList<CalEvent>()
        try {
            context.contentResolver.query(
                uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                val seen = HashSet<Long>()
                while (c.moveToNext() && out.size < 60) {
                    val title = c.getString(1)?.trim().orEmpty().ifEmpty { "(no title)" }
                    val e = CalEvent(c.getLong(0), title.take(80), c.getLong(2), c.getLong(3), c.getInt(4) == 1)
                    if (!e.over(now, today) && seen.add(e.eventId)) out += e
                }
            }
        } catch (e: Exception) {
            // Calendar provider missing or permission revoked mid-query.
        }
        out
    }

    fun open(context: Context, e: CalEvent) {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId)
        Apps.start(
            context,
            Intent(Intent.ACTION_VIEW, uri)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end),
        )
    }
}

// ---------- Daily screen-time goal ----------

/**
 * Checks screen time about every 30 minutes while the phone is awake (inexact, non-waking alarm,
 * so it costs almost nothing) and warns once a day when the goal is passed.
 */
object GoalCheck {
    private const val CHANNEL = "goal"

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 2, Intent(ctx, GoalReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Call whenever the goal changes or the launcher resumes; safe to call repeatedly. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (Prefs(ctx).goalMinutes <= 0) {
            am.cancel(pending(ctx))
            return
        }
        am.setInexactRepeating(
            AlarmManager.RTC, System.currentTimeMillis() + AlarmManager.INTERVAL_HALF_HOUR,
            AlarmManager.INTERVAL_HALF_HOUR, pending(ctx),
        )
    }

    /** Posts the warning if today's screen time is over the goal and we haven't warned today. */
    fun check(ctx: Context, usedMs: Long) {
        val prefs = Prefs(ctx)
        val over = overGoalMs(usedMs, prefs.goalMinutes)
        val today = todayEpochDay()
        if (over <= 0 || prefs.goalNotifiedDay == today) return
        prefs.goalNotifiedDay = today
        notify(ctx, prefs.goalMinutes, usedMs)
    }

    private fun notify(ctx: Context, goal: Int, usedMs: Long) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Screen-time goal", NotificationManager.IMPORTANCE_DEFAULT)
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle("Screen-time goal passed")
            .setContentText("${duration(usedMs)} today · your goal is ${goalLabel(goal)}. Time to put the phone down.")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(8, n)
    }
}

class GoalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (Prefs(app).goalMinutes <= 0 || !Usage.hasAccess(app)) return
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val used = Usage.since(app, Usage.startOfToday()).sumOf { it.foregroundMs }
                GoalCheck.check(app, used)
            } finally {
                done.finish()
            }
        }
    }
}
