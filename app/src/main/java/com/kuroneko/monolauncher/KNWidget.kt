package com.kuroneko.monolauncher

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews

/**
 * Home screen widget for One UI Home (or any other launcher): focus timer with start/stop,
 * and the first five to-dos (tap to check). Updated only when something changes, never on a timer.
 */
class KNWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, render(context)) }
    }

    companion object {
        const val ACTION_TIMER = "com.kuroneko.monolauncher.widget.TIMER"
        const val ACTION_TODO = "com.kuroneko.monolauncher.widget.TODO"
        const val EXTRA_ID = "id"
        private val TODO_IDS = intArrayOf(R.id.todo_0, R.id.todo_1, R.id.todo_2, R.id.todo_3, R.id.todo_4)

        /** Redraws every placed widget. Cheap when none are placed. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, KNWidget::class.java))
            if (ids.isEmpty()) return
            val views = render(context)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun broadcast(context: Context, code: Int, intent: Intent) = PendingIntent.getBroadcast(
            context, code, intent.setClass(context, WidgetActionReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun render(context: Context): RemoteViews {
            val prefs = Prefs(context)
            val v = RemoteViews(context.packageName, R.layout.widget_kn)

            v.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                ),
            )

            // Focus timer: a counting-down Chronometer while running, the session length otherwise.
            val left = prefs.timerEnd - System.currentTimeMillis()
            if (left > 0) {
                v.setViewVisibility(R.id.timer_idle, View.GONE)
                v.setViewVisibility(R.id.timer_run, View.VISIBLE)
                v.setChronometer(R.id.timer_run, SystemClock.elapsedRealtime() + left, null, true)
                v.setChronometerCountDown(R.id.timer_run, true)
                v.setTextViewText(R.id.timer_button, "stop")
            } else {
                v.setChronometer(R.id.timer_run, SystemClock.elapsedRealtime(), null, false)
                v.setViewVisibility(R.id.timer_run, View.GONE)
                v.setViewVisibility(R.id.timer_idle, View.VISIBLE)
                v.setTextViewText(R.id.timer_idle, mmss(prefs.timerMinutes * 60_000L))
                v.setTextViewText(R.id.timer_button, "start")
            }
            v.setOnClickPendingIntent(R.id.timer_button, broadcast(context, 100, Intent(ACTION_TIMER)))

            // To-dos: unfinished first, then done ones.
            val todos = prefs.loadTodos().sortedBy { it.done }.take(TODO_IDS.size)
            v.setViewVisibility(R.id.todo_empty, if (todos.isEmpty()) View.VISIBLE else View.GONE)
            TODO_IDS.forEachIndexed { i, viewId ->
                val t = todos.getOrNull(i)
                if (t == null) {
                    v.setViewVisibility(viewId, View.GONE)
                    return@forEachIndexed
                }
                val text = SpannableString((if (t.done) "●  " else "○  ") + t.text)
                if (t.done) text.setSpan(StrikethroughSpan(), 3, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                v.setViewVisibility(viewId, View.VISIBLE)
                v.setTextViewText(viewId, text)
                v.setTextColor(viewId, if (t.done) 0xFF8A8A8A.toInt() else 0xFFFFFFFF.toInt())
                v.setOnClickPendingIntent(
                    viewId, broadcast(context, 200 + i, Intent(ACTION_TODO).putExtra(EXTRA_ID, t.id)),
                )
            }
            return v
        }
    }
}

/**
 * Handles taps on the widget. Kept separate from [KNWidget] (which must be exported for the system)
 * and not exported, so other apps can't send it fake taps.
 */
class WidgetActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            KNWidget.ACTION_TIMER -> {
                val prefs = Prefs(context)
                if (prefs.timerEnd > System.currentTimeMillis()) FocusAlarm.stop(context)
                else FocusAlarm.start(context, prefs.timerMinutes)
            }
            KNWidget.ACTION_TODO -> {
                val id = intent.getLongExtra(KNWidget.EXTRA_ID, Long.MIN_VALUE)
                if (id != Long.MIN_VALUE) {
                    Prefs(context).toggleTodo(id)
                    KNWidget.updateAll(context)
                }
            }
        }
    }
}
