package com.kuroneko.monolauncher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

// ---------- Models ----------

data class AppEntry(
    val label: String,          // shown label (custom name if renamed)
    val originalLabel: String,  // label from the app itself
    val packageName: String,
    val activityName: String,
) {
    val key get() = "$packageName/$activityName"
}

/**
 * [eventId] is its calendar entry when to-dos are linked: 0 = none yet, -1 = deleted in the calendar.
 * [synced] is the title both sides last agreed on and [day] the entry's day.
 */
data class Todo(
    val id: Long, val text: String, val done: Boolean,
    val eventId: Long = 0, val synced: String = "", val day: Long = 0,
) {
    /** Forgets the entry but keeps the planned day for a new one. */
    fun unlinked() = copy(eventId = 0, synced = "")
}

data class UsageItem(val packageName: String, val label: String, val foregroundMs: Long, val lastUsed: Long)

data class Mem(val avail: Long, val total: Long) {
    val used get() = total - avail
}

data class Resources(
    val batteryPct: Int,
    val charging: Boolean,
    val tempC: Float?,
    val mem: Mem,
    val storageUsed: Long,
    val storageTotal: Long,
    val cpuMhz: Int?,
)

const val TASK_MANAGER_PACKAGE = "com.kuroneko.taskmanager"

// ---------- Saved settings ----------


fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

val FONTS = listOf("sans", "mono", "serif")
val TEXT_SIZES = listOf("small", "normal", "large")

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("mono", Context.MODE_PRIVATE)

    fun loadTodos(): List<Todo> = parseTodos(sp.getString("todos", "[]")!!)

    fun saveTodos(list: List<Todo>) = sp.edit().putString("todos", todosJson(list, links = true).toString()).apply()

    var favorites: List<String>
        get() = sp.getString("favorites", "")!!.split(',').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favorites", v.joinToString(",")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet("hidden", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("hidden", v).apply()

    /** The calendar to-dos are kept in, or 0 when that's off. */
    var todoCalendar: Long
        get() = sp.getLong("todoCalendar", 0)
        set(v) = sp.edit().putLong("todoCalendar", v).apply()

    /** False until something was pinned or unpinned, so a fresh install can start with the basics. */
    val hasFavorites: Boolean get() = sp.contains("favorites")

    /** Where things are on the home grid. What isn't in here gets a place by itself. */
    var cells: Map<String, Cell>
        get() = try { parseCells(JSONObject(sp.getString("cells", "{}")!!)) } catch (e: Exception) { emptyMap() }
        set(v) = sp.edit().putString("cells", cellsJson(v).toString()).apply()

    private fun cellsJson(cells: Map<String, Cell>) = JSONObject().apply {
        cells.forEach { (k, c) -> put(k, JSONArray().put(c.x).put(c.y)) }
    }
    private fun parseCells(o: JSONObject): Map<String, Cell> = o.keys().asSequence().filter(::isGridKey).mapNotNull { k ->
        val a = o.optJSONArray(k) ?: return@mapNotNull null
        k to Cell(a.optInt(0).coerceIn(0, COLUMNS - 1), a.optInt(1).coerceIn(0, MAX_ROW))
    }.toMap()

    /** Widgets shown at half width. */
    var small: Set<String>
        get() = sp.getString("small", "")!!.split(',').filter { it in SMALL_WIDGETS }.toSet()
        set(v) = sp.edit().putString("small", v.joinToString(",")).apply()

    /** Home widgets in order, top to bottom. Older versions saved an on/off set instead. */
    var layout: List<String>
        get() = when {
            sp.contains("layout") -> sanitizeLayout(sp.getString("layout", "")!!.split(','))
            sp.contains("widgets") -> layoutFromOldSet(sp.getStringSet("widgets", emptySet())!!)
            else -> DEFAULT_LAYOUT
        }
        set(v) = sp.edit().putString("layout", sanitizeLayout(v).joinToString(",")).apply()

    /** App icons in the drawer and pinned apps: off / mono / color. */
    var iconMode: String
        get() = sp.getString("iconMode", "off")!!.takeIf { it in ICON_MODES } ?: "off"
        set(v) = sp.edit().putString("iconMode", v).apply()

    /** black / phone (the system wallpaper) / image (a picture you chose, kept in app storage). */
    var wallpaper: String
        get() = sp.getString("wallpaper", "black")!!.takeIf { it in WALLPAPER_MODES } ?: "black"
        set(v) = sp.edit().putString("wallpaper", v).apply()

    var wallDim: Int
        get() = sp.getInt("wallDim", 50).takeIf { it in DIM_LEVELS } ?: 50
        set(v) = sp.edit().putInt("wallDim", v).apply()

    /** The phone's lock screen / home wallpapers are KN's (see PhoneWallpaper.kt). */
    var lockWall: Boolean
        get() = sp.getBoolean("lockWall", false)
        set(v) = sp.edit().putBoolean("lockWall", v).apply()
    var homeWall: Boolean
        get() = sp.getBoolean("homeWall", false)
        set(v) = sp.edit().putBoolean("homeWall", v).apply()
    var lockLook: String
        get() = sp.getString("lockLook", "black")!!.takeIf { it in LOCK_LOOKS } ?: "black"
        set(v) = sp.edit().putString("lockLook", v).apply()

    var wallGray: Boolean
        get() = sp.getBoolean("wallGray", true)
        set(v) = sp.edit().putBoolean("wallGray", v).apply()

    var countdownTitle: String
        get() = sp.getString("countdownTitle", "")!!
        set(v) = sp.edit().putString("countdownTitle", v.take(MAX_LABEL_LENGTH)).apply()

    /** Epoch day of the countdown target, Long.MIN_VALUE when not set. */
    var countdownDay: Long
        get() = sp.getLong("countdownDay", Long.MIN_VALUE)
        set(v) = sp.edit().putLong("countdownDay", v).apply()

    /** Time zone id for the world clock widget, empty when not chosen yet. */
    var worldZone: String
        get() = sp.getString("worldZone", "")!!
        set(v) = sp.edit().putString("worldZone", v).apply()

    /** Length of the running focus session, so the stats count what was actually started. */
    var timerLength: Int
        get() = sp.getInt("timerLength", timerMinutes)
        set(v) = sp.edit().putInt("timerLength", v).apply()

    /** Finished focus sessions: epoch day -> (sessions, minutes). Kept for 400 days. */
    var focusLog: Map<Long, Pair<Int, Int>>
        get() = try {
            val o = JSONObject(sp.getString("focusLog", "{}")!!)
            o.keys().asSequence().mapNotNull { k ->
                val a = o.optJSONArray(k) ?: return@mapNotNull null
                k.toLongOrNull()?.let { it to (a.optInt(0) to a.optInt(1)) }
            }.toMap()
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) {
            val today = todayEpochDay()
            val o = JSONObject()
            v.filterKeys { it in (today - 399)..today }
                .forEach { (d, p) -> o.put(d.toString(), JSONArray().put(p.first).put(p.second)) }
            sp.edit().putString("focusLog", o.toString()).apply()
        }

    fun recordFocus(minutes: Int) {
        val day = todayEpochDay()
        val log = focusLog
        val (n, m) = log[day] ?: (0 to 0)
        focusLog = log + (day to (n + 1 to m + minutes))
    }

    /** app key ("package/activity") -> custom label */
    var renames: Map<String, String>
        get() = try {
            val o = JSONObject(sp.getString("renames", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) = sp.edit().putString("renames", JSONObject(v).toString()).apply()

    var font: String
        get() = sp.getString("font", "sans")!!
        set(v) = sp.edit().putString("font", v).apply()

    var textSize: String
        get() = sp.getString("textSize", "normal")!!
        set(v) = sp.edit().putString("textSize", v).apply()

    /** Open the keyboard automatically when the app list opens. Off by default. */
    var autoKeyboard: Boolean
        get() = sp.getBoolean("autoKeyboard", false)
        set(v) = sp.edit().putBoolean("autoKeyboard", v).apply()

    var timerEnd: Long
        get() = sp.getLong("timerEnd", 0L)
        set(v) = sp.edit().putLong("timerEnd", v).apply()

    var timerMinutes: Int
        get() = sp.getInt("timerMinutes", 25)
        set(v) = sp.edit().putInt("timerMinutes", v).apply()

    /** Toggles one to-do by id (used by the One UI Home widget). */
    fun toggleTodo(id: Long) =
        saveTodos(loadTodos().map { if (it.id == id) it.copy(done = !it.done) else it })

    fun loadHabits(): List<Habit> = parseHabits(sp.getString("habits", "[]")!!)

    fun saveHabits(list: List<Habit>) = sp.edit().putString("habits", habitsJson(list).toString()).apply()

    var note: String
        get() = sp.getString("note", "")!!
        set(v) = sp.edit().putString("note", v.take(MAX_NOTE_LENGTH)).apply()

    /** Daily screen-time goal in minutes, 0 = off. */
    var goalMinutes: Int
        get() = sp.getInt("goalMinutes", 0)
        set(v) = sp.edit().putInt("goalMinutes", v).apply()

    /** Epoch day the "over your goal" notification was last shown, so it fires once a day. */
    var goalNotifiedDay: Long
        get() = sp.getLong("goalNotifiedDay", -1L)
        set(v) = sp.edit().putLong("goalNotifiedDay", v).apply()

    /** Packages that ask "stay focused?" before opening during a focus session. */
    var distracting: Set<String>
        get() = sp.getStringSet("distracting", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("distracting", v).apply()

    /** Apps disabled through Shizuku from KN: package -> label (so they can be found again). */
    var disabledApps: Map<String, String>
        get() = try {
            val o = JSONObject(sp.getString("disabledApps", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) = sp.edit().putString("disabledApps", JSONObject(v).toString()).apply()

    /** False until the first-run setup has been finished or skipped. */
    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) = sp.edit().putBoolean("setupDone", v).apply()

    var doubleTapLock: Boolean
        get() = sp.getBoolean("doubleTapLock", true)
        set(v) = sp.edit().putBoolean("doubleTapLock", v).apply()

    // ----- Backup -----

    fun exportJson(): String = JSONObject()
        .put("app", "kn-mono-launcher")
        .put("version", 3)
        .put("todos", todosJson(loadTodos()))
        .put("favorites", JSONArray(favorites))
        .put("hidden", JSONArray(hidden.toList()))
        .put("renames", JSONObject(renames))
        .put("layout", JSONArray(layout))
        .put("small", JSONArray(small.toList()))
        .put("cells", cellsJson(cells))
        .put("iconMode", iconMode)
        .put("wallpaper", if (wallpaper == "image") "black" else wallpaper) // the picture itself isn't in the backup
        .put("wallDim", wallDim)
        .put("wallGray", wallGray)
        .put("lockWall", lockWall)
        .put("homeWall", homeWall)
        .put("lockLook", lockLook)
        .put("countdownTitle", countdownTitle)
        .put("countdownDay", countdownDay)
        .put("worldZone", worldZone)
        .put("timerMinutes", timerMinutes)
        .put("font", font)
        .put("autoKeyboard", autoKeyboard)
        .put("textSize", textSize)
        .put("habits", habitsJson(loadHabits()))
        .put("note", note)
        .put("goalMinutes", goalMinutes)
        .put("distracting", JSONArray(distracting.toList()))
        .put("doubleTapLock", doubleTapLock)
        .toString(2)

    /** Restores a backup. Everything is validated; unknown or bad values are skipped. Returns false if the file isn't a KN backup. */
    fun importJson(text: String): Boolean {
        val o = try { JSONObject(text) } catch (e: Exception) { return false }
        if (o.optString("app") != "kn-mono-launcher") return false

        o.optJSONArray("todos")?.let { saveTodos(parseTodos(it.toString()).map { t -> t.unlinked() }) }
        o.optJSONArray("favorites")?.let { a ->
            favorites = (0 until a.length()).map { a.optString(it) }.filter(::isValidPackage).take(MAX_FAVORITES)
        }
        o.optJSONArray("hidden")?.let { a ->
            hidden = (0 until a.length()).map { a.optString(it) }.filter(::isValidPackage).toSet()
        }
        o.optJSONObject("renames")?.let { r ->
            renames = r.keys().asSequence()
                .filter(::isValidAppKey)
                .associateWith { r.optString(it).trim().take(MAX_LABEL_LENGTH) }
                .filterValues { it.isNotEmpty() }
        }
        val layoutArr = o.optJSONArray("layout")
        if (layoutArr != null) {
            layout = (0 until layoutArr.length()).map { layoutArr.optString(it) }
        } else o.optJSONArray("widgets")?.let { a ->
            layout = layoutFromOldSet((0 until a.length()).map { a.optString(it) }.toSet())
        }
        // Backups from before the grid have no places: things line up in order again.
        if (o.has("layout") || o.has("widgets")) cells = o.optJSONObject("cells")?.let(::parseCells) ?: emptyMap()
        o.optJSONArray("small")?.let { a -> small = (0 until a.length()).map { a.optString(it) }.filter { it in SMALL_WIDGETS }.toSet() }
        o.optString("iconMode").takeIf { it in ICON_MODES }?.let { iconMode = it }
        o.optString("wallpaper").takeIf { it == "black" || it == "phone" }?.let { wallpaper = it }
        o.optInt("wallDim", -1).takeIf { it in DIM_LEVELS }?.let { wallDim = it }
        if (o.has("wallGray")) wallGray = o.optBoolean("wallGray", true)
        if (o.has("lockWall")) lockWall = o.optBoolean("lockWall", false)
        if (o.has("homeWall")) homeWall = o.optBoolean("homeWall", false)
        o.optString("lockLook").takeIf { it in LOCK_LOOKS }?.let { lockLook = it }
        if (o.has("countdownTitle")) countdownTitle = o.optString("countdownTitle").trim().take(MAX_LABEL_LENGTH)
        if (o.has("countdownDay")) countdownDay = o.optLong("countdownDay", Long.MIN_VALUE)
        o.optString("worldZone").takeIf { it.isEmpty() || isValidZone(it) }?.let { worldZone = it }
        o.optInt("timerMinutes", 25).takeIf { it in listOf(15, 25, 50) }?.let { timerMinutes = it }
        o.optString("font").takeIf { it in FONTS }?.let { font = it }
        if (o.has("autoKeyboard")) autoKeyboard = o.optBoolean("autoKeyboard", false)
        o.optString("textSize").takeIf { it in TEXT_SIZES }?.let { textSize = it }
        o.optJSONArray("habits")?.let { saveHabits(parseHabits(it.toString())) }
        if (o.has("note")) note = o.optString("note").take(MAX_NOTE_LENGTH)
        o.optInt("goalMinutes", -1).takeIf { it in GOAL_OPTIONS }?.let { goalMinutes = it }
        o.optJSONArray("distracting")?.let { a ->
            distracting = (0 until a.length()).map { a.optString(it) }.filter(::isValidPackage).toSet()
        }
        if (o.has("doubleTapLock")) doubleTapLock = o.optBoolean("doubleTapLock", true)
        return true
    }

    /** Calendar [links] only mean something on this phone, so they stay out of backups. */
    private fun todosJson(list: List<Todo>, links: Boolean = false) = JSONArray().apply {
        list.forEach {
            val o = JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)
            if (links && (it.eventId != 0L || it.day != 0L)) o.put("event", it.eventId).put("synced", it.synced).put("day", it.day)
            put(o)
        }
    }

    private fun habitsJson(list: List<Habit>) = JSONArray().apply {
        list.forEach { h ->
            put(JSONObject().put("id", h.id).put("name", h.name).put("days", JSONArray(h.days.sorted())))
        }
    }

    private fun parseHabits(raw: String): List<Habit> = try {
        val arr = JSONArray(raw)
        val today = todayEpochDay()
        (0 until arr.length()).mapNotNull {
            val o = arr.optJSONObject(it) ?: return@mapNotNull null
            val name = o.optString("name").trim().take(MAX_HABIT_LENGTH)
            val d = o.optJSONArray("days") ?: JSONArray()
            val days = (0 until d.length()).map { i -> d.optLong(i, Long.MIN_VALUE) }.toSet()
            if (name.isEmpty()) null else Habit(o.optLong("id", it.toLong()), name, pruneDays(days, today))
        }.take(MAX_HABITS)
    } catch (e: Exception) {
        emptyList()
    }

    private fun parseTodos(raw: String): List<Todo> = try {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull {
            val o = arr.optJSONObject(it) ?: return@mapNotNull null
            val text = o.optString("text").trim().take(MAX_TODO_LENGTH)
            if (text.isEmpty()) null else Todo(
                o.optLong("id", it.toLong()), text, o.optBoolean("done"),
                o.optLong("event"), o.optString("synced"), o.optLong("day"),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}

// ---------- Apps ----------

object Apps {
    suspend fun load(context: Context, renames: Map<String, String>): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
            .map {
                val original = it.loadLabel(pm).toString()
                val pkg = it.activityInfo.packageName
                val act = it.activityInfo.name
                AppEntry(renames["$pkg/$act"] ?: original, original, pkg, act)
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    fun launch(context: Context, app: AppEntry) {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        start(context, i)
    }

    fun openInfo(context: Context, pkg: String) =
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    fun uninstall(context: Context, pkg: String) =
        start(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))

    /**
     * The phone's own home app (One UI Home on Samsung), which Android switches back to when KN is
     * uninstalled: a system app if there is one, otherwise any other home app. Null if KN is the only one.
     */
    fun systemHome(context: Context): Pair<String, String>? {
        val pm = context.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val all = pm.queryIntentActivities(home, 0)
            // FallbackHome (in the Settings app) only shows while the phone boots.
            .filter { it.activityInfo.packageName != context.packageName && it.priority >= 0 }
        val pick = all.firstOrNull { (it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            ?: all.firstOrNull() ?: return null
        return pick.activityInfo.packageName to pick.loadLabel(pm).toString()
    }

    /** Opens KN Task Manager if installed. Returns false when it isn't. */
    fun openTaskManager(context: Context): Boolean {
        val i = context.packageManager.getLaunchIntentForPackage(TASK_MANAGER_PACKAGE) ?: return false
        start(context, i)
        return true
    }

    fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "Couldn't open that", Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(context, "Not allowed", Toast.LENGTH_SHORT).show()
        }
    }

    /** Pulls down the notification panel (used by the swipe-down gesture). */
    @SuppressLint("WrongConstant")
    fun expandNotifications(context: Context) {
        try {
            val sbm = context.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbm)
        } catch (e: Exception) {
            // Not supported on this phone; ignore.
        }
    }

    /** Phone, messages, camera and maps, whichever this phone has: pinned on a fresh install. */
    fun basics(context: Context, apps: List<AppEntry>): List<String> {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        fun handler(i: Intent): String? = pm.resolveActivity(i, 0)?.activityInfo?.packageName
        val wanted = listOf(
            handler(Intent(Intent.ACTION_DIAL)),
            android.provider.Telephony.Sms.getDefaultSmsPackage(context),
            handler(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            handler(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))),
        )
        // A package of "android" means the system would ask which app to use; skip those.
        return wanted.filterNotNull().distinct().filter { pkg -> apps.any { it.packageName == pkg } }
    }
}

// ---------- Screen time (needs Usage access) ----------

object Usage {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        // Deprecated in API 36 but still the supported way to read this app-op on Android 10+.
        @Suppress("DEPRECATION")
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Foreground time per app since [start], worked out from resume/pause events. */
    suspend fun since(context: Context, start: Long): List<UsageItem> = withContext(Dispatchers.IO) {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val raw = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val events = ArrayList<UsageEvent>()
        while (raw.hasNextEvent()) {
            raw.getNextEvent(e)
            val pkg = e.packageName ?: continue
            val type = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> EV_RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> EV_PAUSED
                else -> continue
            }
            events += UsageEvent(pkg, type, e.timeStamp)
        }

        val pm = context.packageManager
        aggregateUsage(events, start, end)
            .filterKeys { it != context.packageName && pm.getLaunchIntentForPackage(it) != null }
            .map { (pkg, t) ->
                val label = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (ex: Exception) {
                    pkg
                }
                UsageItem(pkg, label, t.foregroundMs, t.lastUsed)
            }
    }
}

// ---------- Battery / memory / storage / CPU ----------

object Device {
    fun memory(context: Context): Mem {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return Mem(mi.availMem, mi.totalMem)
    }

    fun battery(context: Context): Pair<Int, Boolean> {
        val bm = context.getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to bm.isCharging
    }

    /** Battery temperature in °C, from the sticky battery broadcast. */
    fun batteryTemp(context: Context): Float? {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return if (t == Int.MIN_VALUE) null else t / 10f
    }

    /** Used / total bytes of internal storage. */
    fun storage(): Pair<Long, Long> {
        val s = StatFs(Environment.getDataDirectory().path)
        return (s.totalBytes - s.availableBytes) to s.totalBytes
    }

    /** Highest current CPU core speed in MHz, or null if the phone hides it. */
    fun cpuMhz(): Int? {
        var best = -1
        for (i in 0 until 16) {
            val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            if (!f.exists()) continue
            val khz = try { f.readText().trim().toInt() } catch (e: Exception) { continue }
            if (khz > best) best = khz
        }
        return if (best > 0) best / 1000 else null
    }

    suspend fun resources(context: Context): Resources = withContext(Dispatchers.IO) {
        val (pct, charging) = battery(context)
        val (used, total) = storage()
        Resources(pct, charging, batteryTemp(context), memory(context), used, total, cpuMhz())
    }

    /** Closes cached background processes. Can't touch apps on screen or running foreground services. */
    suspend fun closeBackground(context: Context, packages: List<String>) = withContext(Dispatchers.IO) {
        val am = context.getSystemService(ActivityManager::class.java)
        packages.filter { it != context.packageName }.forEach {
            try { am.killBackgroundProcesses(it) } catch (e: Exception) { }
        }
    }
}
