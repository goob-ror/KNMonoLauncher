package com.kuroneko.monolauncher

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** A calendar on the phone that KN may write to. */
data class CalendarTarget(val id: Long, val name: String, val account: String, val google: Boolean, val main: Boolean)

/**
 * Optional: keeps to-dos as all-day entries in a calendar on the phone. Android syncs that calendar
 * with Google by itself, so KN needs no internet access or Google sign-in. Off unless the user turns
 * it on, and KN only ever changes entries it made.
 */
object TodoCalendar {
    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun hasAccess(ctx: Context) =
        PERMISSIONS.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Calendars KN can write to, Google ones first. */
    suspend fun calendars(ctx: Context): List<CalendarTarget> = withContext(Dispatchers.IO) {
        if (!hasAccess(ctx)) return@withContext emptyList()
        val out = ArrayList<CalendarTarget>()
        try {
            ctx.contentResolver.query(
                Calendars.CONTENT_URI,
                arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE, Calendars.OWNER_ACCOUNT),
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}", null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val account = c.getString(2).orEmpty()
                    out += CalendarTarget(
                        c.getLong(0), c.getString(1).orEmpty().take(60), account.take(60),
                        google = c.getString(3) == "com.google", main = c.getString(4) == account,
                    )
                }
            }
        } catch (e: Exception) {
            // No calendar storage on this phone, or access taken back meanwhile.
        }
        out.sortedWith(compareBy({ !it.google }, { !it.main }, { it.name }))
    }

    /** Brings [todos] and their entries in line; returns the to-dos that changed. */
    suspend fun sync(ctx: Context, calendar: Long, todos: List<Todo>): List<Todo> = withContext(Dispatchers.IO) {
        if (!hasAccess(ctx)) return@withContext emptyList()
        try {
            if (!exists(ctx, calendar)) return@withContext emptyList() // account removed: leave everything as is
            todos.mapNotNull { t -> syncOne(ctx, calendar, t).takeIf { it != t } }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun syncOne(ctx: Context, calendar: Long, t: Todo): Todo {
        val today = todayEpochDay()
        if (t.eventId < 0) return t // its entry was deleted in the calendar; the to-do stays in KN only
        if (t.eventId == 0L) {
            if (t.done) return t
            val title = eventTitle(t)
            val day = maxOf(today, t.day)
            val values = days(day).apply {
                put(Events.CALENDAR_ID, calendar)
                put(Events.TITLE, title)
                put(Events.ALL_DAY, 1)
                put(Events.EVENT_TIMEZONE, "UTC") // what Android asks for with all-day entries
                put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
                put(Events.HAS_ALARM, 0)
            }
            val id = ctx.contentResolver.insert(Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) } ?: return t
            return t.copy(eventId = id, synced = title, day = day)
        }
        val entry = read(ctx, calendar, t.eventId) ?: return t.copy(eventId = -1, synced = "", day = 0)
        val step = reconcile(t, entry, today)
        if (step.title != null || step.day != null) {
            val values = step.day?.let { days(it) } ?: ContentValues()
            step.title?.let { values.put(Events.TITLE, it) }
            ctx.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, t.eventId), values, null, null)
        }
        return step.todo
    }

    /** Takes out the entries of [todos]. The title has to match too, so nothing else can be hit. */
    suspend fun remove(ctx: Context, calendar: Long, todos: List<Todo>) = withContext(Dispatchers.IO) {
        if (!hasAccess(ctx)) return@withContext
        todos.filter { it.eventId > 0 }.forEach { t ->
            try {
                if (read(ctx, calendar, t.eventId)?.title == t.synced) {
                    ctx.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, t.eventId), null, null)
                }
            } catch (e: Exception) {
                // Stays in the calendar; the user can delete it there.
            }
        }
    }

    private fun days(day: Long) = ContentValues().apply {
        put(Events.DTSTART, day * DAY_MS)
        put(Events.DTEND, (day + 1) * DAY_MS)
    }

    private fun exists(ctx: Context, calendar: Long): Boolean =
        ctx.contentResolver.query(ContentUris.withAppendedId(Calendars.CONTENT_URI, calendar), arrayOf(Calendars._ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false

    private fun read(ctx: Context, calendar: Long, id: Long): TodoEntry? = ctx.contentResolver.query(
        Events.CONTENT_URI, arrayOf(Events.TITLE, Events.DTSTART, Events.ALL_DAY),
        "${Events._ID} = ? AND ${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0", arrayOf("$id", "$calendar"), null,
    )?.use { c ->
        if (!c.moveToFirst()) return@use null
        val allDay = c.getInt(2) == 1
        val start = c.getLong(1)
        TodoEntry(
            c.getString(0).orEmpty(), allDay = allDay,
            day = if (allDay) Math.floorDiv(start, DAY_MS) else Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(),
        )
    }
}
