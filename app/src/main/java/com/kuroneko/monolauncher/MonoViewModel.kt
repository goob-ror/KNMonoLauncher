package com.kuroneko.monolauncher

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.Locale

/** A deleted to-do that can still be brought back. */
data class UndoTodo(val index: Int, val todo: Todo)

class MonoViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val prefs = Prefs(app)

    /** Goes up every time the launcher comes back on screen; widgets use it to refresh. */
    var tick by mutableIntStateOf(0); private set

    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var favorites by mutableStateOf(prefs.favorites); private set
    var hidden by mutableStateOf(prefs.hidden); private set
    var layout by mutableStateOf(prefs.layout); private set
    var renames by mutableStateOf(prefs.renames); private set
    var font by mutableStateOf(prefs.font); private set
    var autoKeyboard by mutableStateOf(prefs.autoKeyboard); private set
    var textSize by mutableStateOf(prefs.textSize); private set
    val todos = mutableStateListOf<Todo>().apply { addAll(prefs.loadTodos()) }
    var undo by mutableStateOf<UndoTodo?>(null); private set

    var timerEnd by mutableLongStateOf(prefs.timerEnd); private set
    var timerMinutes by mutableIntStateOf(prefs.timerMinutes); private set

    /** null = usage access not granted */
    var today by mutableStateOf<List<UsageItem>?>(null); private set
    var recent by mutableStateOf<List<UsageItem>?>(null); private set

    // Phase 3
    val habits = mutableStateListOf<Habit>().apply { addAll(prefs.loadHabits()) }
    var todayDay by mutableLongStateOf(todayEpochDay()); private set
    var note by mutableStateOf(prefs.note); private set
    var goalMinutes by mutableIntStateOf(prefs.goalMinutes); private set
    var distracting by mutableStateOf(prefs.distracting); private set
    /** null = calendar permission not granted */
    var events by mutableStateOf<List<CalEvent>?>(null); private set
    /** A distracting app the user tried to open during a focus session. */
    var blocked by mutableStateOf<AppEntry?>(null); private set

    // Phase 4 (Shizuku)
    var shizuku by mutableStateOf(ShizukuState.NotInstalled); private set
    var disabledApps by mutableStateOf(prefs.disabledApps); private set
    var doubleTapLock by mutableStateOf(prefs.doubleTapLock); private set

    /** Shows the first-run setup until it's finished or skipped. */
    var setupDone by mutableStateOf(prefs.setupDone); private set
    fun finishSetup() { setupDone = true; prefs.setupDone = true }

    private val shizukuChanged = { refreshShizuku() }
    private val binderReceived = Shizuku.OnBinderReceivedListener { refreshShizuku() }
    private val binderDead = Shizuku.OnBinderDeadListener { refreshShizuku() }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, _ -> shizukuChanged() }

    init {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permissionResult)
        } catch (e: Throwable) { }
    }

    override fun onCleared() {
        try {
            Shizuku.removeBinderReceivedListener(binderReceived)
            Shizuku.removeBinderDeadListener(binderDead)
            Shizuku.removeRequestPermissionResultListener(permissionResult)
        } catch (e: Throwable) { }
    }

    val favoriteApps: List<AppEntry>
        get() = favorites.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }

    fun onResume() {
        tick++
        todayDay = todayEpochDay()
        timerEnd = prefs.timerEnd // may have been cleared by the alarm while away
        focusLog = prefs.focusLog
        // The One UI Home widget can check to-dos off while the launcher is in the background.
        val saved = prefs.loadTodos()
        if (saved != todos.toList()) { todos.clear(); todos.addAll(saved) }
        reloadApps()
        refreshShizuku()
        GoalCheck.schedule(ctx)
        viewModelScope.launch {
            today = if (Usage.hasAccess(ctx))
                Usage.since(ctx, Usage.startOfToday()).filter { it.foregroundMs > 0 }
                    .sortedByDescending { it.foregroundMs }
            else null
            today?.let { list -> GoalCheck.check(ctx, list.sumOf { it.foregroundMs }) }
        }
        loadEvents()
    }

    private fun reloadApps() {
        viewModelScope.launch { apps = Apps.load(ctx, renames) }
    }

    fun loadRecent() {
        viewModelScope.launch {
            recent = if (Usage.hasAccess(ctx))
                Usage.since(ctx, System.currentTimeMillis() - 24 * 3_600_000L)
                    .sortedByDescending { it.lastUsed }
            else null
        }
    }

    fun loadEvents() {
        viewModelScope.launch {
            events = if (CalendarEvents.hasAccess(ctx)) CalendarEvents.today(ctx) else null
        }
    }

    // --- opening apps (focus mode) ---

    /** Opens [app], unless it's on the distracting list during a focus session. Returns true if opened. */
    /** A page the launcher should switch to (set from places that can't navigate themselves). */
    var openPage by mutableStateOf<Screen?>(null)

    fun open(context: Context, app: AppEntry): Boolean {
        // KN in its own list: opening it again would do nothing, so show its settings.
        if (app.packageName == context.packageName) {
            openPage = Screen.Settings
            return false
        }
        if (app.packageName in distracting && prefs.timerEnd > System.currentTimeMillis()) {
            blocked = app
            return false
        }
        Apps.launch(context, app)
        return true
    }

    fun openAnyway(context: Context) {
        blocked?.let { Apps.launch(context, it) }
        blocked = null
    }

    fun stayFocused() { blocked = null }

    fun toggleDistracting(pkg: String) {
        distracting = if (pkg in distracting) distracting - pkg else distracting + pkg
        prefs.distracting = distracting
    }

    // --- to-do ---
    fun addTodo(text: String) {
        val t = text.trim().take(MAX_TODO_LENGTH)
        if (t.isEmpty()) return
        todos.add(Todo(System.currentTimeMillis(), t, false))
        saveTodos()
    }
    fun toggleTodo(id: Long) {
        val i = todos.indexOfFirst { it.id == id }
        if (i >= 0) { todos[i] = todos[i].copy(done = !todos[i].done); saveTodos() }
    }
    fun deleteTodo(id: Long) {
        val i = todos.indexOfFirst { it.id == id }
        if (i < 0) return
        undo = UndoTodo(i, todos.removeAt(i))
        saveTodos()
    }
    fun undoDelete() {
        val u = undo ?: return
        todos.add(u.index.coerceIn(0, todos.size), u.todo)
        undo = null
        saveTodos()
    }
    fun dismissUndo() { undo = null }
    fun clearDone() { todos.removeAll { it.done }; saveTodos() }
    private fun saveTodos() {
        prefs.saveTodos(todos.toList())
        KNWidget.updateAll(ctx)
    }

    // --- habits ---
    fun addHabit(name: String) {
        val n = name.trim().take(MAX_HABIT_LENGTH)
        if (n.isEmpty() || habits.size >= MAX_HABITS) return
        habits.add(Habit(System.currentTimeMillis(), n, emptySet()))
        prefs.saveHabits(habits.toList())
    }
    fun toggleHabitToday(id: Long) {
        val i = habits.indexOfFirst { it.id == id }
        if (i < 0) return
        val h = habits[i]
        val day = todayEpochDay()
        val days = if (day in h.days) h.days - day else h.days + day
        habits[i] = h.copy(days = pruneDays(days, day))
        prefs.saveHabits(habits.toList())
    }
    fun deleteHabit(id: Long) {
        habits.removeAll { it.id == id }
        prefs.saveHabits(habits.toList())
    }

    // --- quick note ---
    fun updateNote(text: String) {
        note = text.take(MAX_NOTE_LENGTH)
        prefs.note = note
    }

    // --- screen-time goal ---
    fun updateGoal(minutes: Int) {
        if (minutes !in GOAL_OPTIONS) return
        goalMinutes = minutes
        prefs.goalMinutes = minutes
        prefs.goalNotifiedDay = -1L // a new goal may warn again today
        GoalCheck.schedule(ctx)
    }

    // --- apps ---
    fun toggleFavorite(pkg: String) {
        favorites = if (pkg in favorites) favorites - pkg else (favorites + pkg).takeLast(7)
        prefs.favorites = favorites
    }
    fun setHidden(pkg: String, hide: Boolean) {
        hidden = if (hide) hidden + pkg else hidden - pkg
        prefs.hidden = hidden
        if (hide && pkg in favorites) toggleFavorite(pkg)
    }
    /** Empty name = back to the app's own label. */
    fun rename(app: AppEntry, name: String) {
        val n = name.trim().take(MAX_LABEL_LENGTH)
        renames = if (n.isEmpty() || n == app.originalLabel) renames - app.key else renames + (app.key to n)
        prefs.renames = renames
        apps = apps.map { if (it.key == app.key) it.copy(label = renames[it.key] ?: it.originalLabel) else it }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    // --- Shizuku ---
    fun refreshShizuku() { shizuku = Shell.state(ctx) }

    fun requestShizuku() = Shell.requestPermission()

    private fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    fun forceStop(pkg: String, label: String, after: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = Shell.forceStop(ctx, pkg)
            toast(if (ok) "stopped $label" else "couldn't stop $label")
            after(ok)
        }
    }

    fun disableApp(app: AppEntry) {
        viewModelScope.launch {
            if (Shell.disable(ctx, app.packageName)) {
                disabledApps = disabledApps + (app.packageName to app.originalLabel)
                prefs.disabledApps = disabledApps
                if (app.packageName in favorites) toggleFavorite(app.packageName)
                toast("disabled ${app.label}")
                reloadApps()
            } else toast("couldn't disable ${app.label}")
        }
    }

    fun enableApp(pkg: String) {
        val label = disabledApps[pkg] ?: pkg
        viewModelScope.launch {
            val ok = Shell.enable(ctx, pkg)
            // Also forget it if it was re-enabled elsewhere or uninstalled.
            val gone = !ok && withContext(Dispatchers.IO) { !isDisabled(pkg) }
            if (ok || gone) {
                disabledApps = disabledApps - pkg
                prefs.disabledApps = disabledApps
                reloadApps()
            }
            toast(if (ok) "enabled $label" else if (gone) "already enabled" else "couldn't enable it")
        }
    }

    private fun isDisabled(pkg: String) = try {
        !ctx.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun updateDoubleTapLock(on: Boolean) {
        doubleTapLock = on
        prefs.doubleTapLock = on
    }

    fun lockScreen() {
        if (!doubleTapLock || shizuku != ShizukuState.Ready) return
        viewModelScope.launch { Shell.lockScreen(ctx) }
    }

    // --- home layout ---
    fun addWidget(key: String) {
        if (key !in WIDGET_KEYS || key in layout) return
        layout = layout + key
        prefs.layout = layout
    }
    fun removeWidget(key: String) {
        layout = layout - key
        prefs.layout = layout
    }
    fun moveWidget(key: String, delta: Int) {
        layout = moveItem(layout, layout.indexOf(key), delta)
        prefs.layout = layout
    }
    fun resetLayout() {
        layout = DEFAULT_LAYOUT
        prefs.layout = layout
    }

    // --- new widgets ---
    var countdownTitle by mutableStateOf(prefs.countdownTitle); private set
    var countdownDay by mutableLongStateOf(prefs.countdownDay); private set
    var worldZone by mutableStateOf(prefs.worldZone); private set
    var focusLog by mutableStateOf(prefs.focusLog); private set

    fun setCountdown(title: String, day: Long) {
        countdownTitle = title.trim().take(MAX_LABEL_LENGTH)
        countdownDay = day
        prefs.countdownTitle = countdownTitle
        prefs.countdownDay = day
    }
    fun updateWorldZone(zone: String) {
        if (!isValidZone(zone)) return
        worldZone = zone
        prefs.worldZone = zone
    }

    // --- look: icons and wallpaper ---
    var iconMode by mutableStateOf(prefs.iconMode); private set
    var wallpaper by mutableStateOf(prefs.wallpaper); private set
    var wallDim by mutableIntStateOf(prefs.wallDim); private set
    var wallGray by mutableStateOf(prefs.wallGray); private set
    /** The chosen picture when wallpaper == "image", loaded off the main thread. */
    var wallImage by mutableStateOf<ImageBitmap?>(null); private set

    /** True while "hold to preview" is pressed in settings: shows the wallpaper as home will. */
    var previewWall by mutableStateOf(false)

    fun updateIconMode(m: String) { if (m in ICON_MODES) { iconMode = m; prefs.iconMode = m } }
    fun updateWallDim(d: Int) { if (d in DIM_LEVELS) { wallDim = d; prefs.wallDim = d } }
    fun updateWallGray(on: Boolean) { wallGray = on; prefs.wallGray = on }
    fun updateWallpaper(m: String) {
        if (m !in WALLPAPER_MODES) return
        if (m == "image" && !Wallpaper.hasImage(ctx)) return // pick a picture first
        wallpaper = m
        prefs.wallpaper = m
        loadWallImage()
    }
    private fun loadWallImage() {
        viewModelScope.launch {
            wallImage = if (wallpaper == "image") Wallpaper.load(ctx)?.asImageBitmap() else null
        }
    }
    /** Copies the picked picture into app storage (scaled to the screen) and switches to it. */
    fun pickWallpaper(uri: android.net.Uri) {
        viewModelScope.launch {
            if (Wallpaper.save(ctx, uri)) {
                wallpaper = "image"
                prefs.wallpaper = "image"
                loadWallImage()
            } else toast("couldn't use that picture")
        }
    }

    init { loadWallImage() }

    // --- look ---
    fun updateFont(f: String) { if (f in FONTS) { font = f; prefs.font = f } }
    fun updateTextSize(s: String) { if (s in TEXT_SIZES) { textSize = s; prefs.textSize = s } }
    fun updateAutoKeyboard(on: Boolean) { autoKeyboard = on; prefs.autoKeyboard = on }

    // --- focus timer ---
    fun cycleMinutes() {
        timerMinutes = when (timerMinutes) { 15 -> 25; 25 -> 50; else -> 15 }
        prefs.timerMinutes = timerMinutes
        KNWidget.updateAll(ctx)
    }
    fun startTimer() { timerEnd = FocusAlarm.start(ctx, timerMinutes) }
    fun stopTimer() {
        timerEnd = 0L
        FocusAlarm.stop(ctx)
        focusLog = prefs.focusLog
    }

    // --- backup ---
    fun exportJson(): String = prefs.exportJson()

    /** Returns false if the file is not a KN Mono Launcher backup. */
    suspend fun importJson(text: String): Boolean {
        val ok = withContext(Dispatchers.IO) { prefs.importJson(text) }
        if (ok) {
            favorites = prefs.favorites
            hidden = prefs.hidden
            layout = prefs.layout
            iconMode = prefs.iconMode
            wallpaper = prefs.wallpaper
            wallDim = prefs.wallDim
            wallGray = prefs.wallGray
            countdownTitle = prefs.countdownTitle
            countdownDay = prefs.countdownDay
            worldZone = prefs.worldZone
            loadWallImage()
            renames = prefs.renames
            font = prefs.font
            autoKeyboard = prefs.autoKeyboard
            textSize = prefs.textSize
            timerMinutes = prefs.timerMinutes
            todos.clear(); todos.addAll(prefs.loadTodos())
            habits.clear(); habits.addAll(prefs.loadHabits())
            note = prefs.note
            goalMinutes = prefs.goalMinutes
            distracting = prefs.distracting
            doubleTapLock = prefs.doubleTapLock
            undo = null
            GoalCheck.schedule(ctx)
            KNWidget.updateAll(ctx)
            reloadApps()
        }
        return ok
    }
}
