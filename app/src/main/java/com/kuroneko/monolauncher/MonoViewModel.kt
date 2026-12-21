package com.kuroneko.monolauncher

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** Minutes in the running session (the choice above can change meanwhile). */
    var timerLength by mutableIntStateOf(prefs.timerLength); private set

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
        timerLength = prefs.timerLength
        timerEnd = prefs.timerEnd // may have been cleared by the alarm while away
        focusLog = prefs.focusLog
        // The One UI Home widget can check to-dos off while the launcher is in the background.
        val saved = prefs.loadTodos()
        if (saved != todos.toList()) { todos.clear(); todos.addAll(saved) }
        syncTodos()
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
        viewModelScope.launch {
            val loaded = Apps.load(ctx, renames)
            // Only during the first-time setup: an update must not add apps to a home that has none.
            if (!prefs.hasFavorites && !setupDone) {
                favorites = withContext(Dispatchers.IO) { Apps.basics(ctx, loaded) }
                prefs.favorites = favorites
            }
            apps = loaded
        }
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
            events = if (CalendarEvents.hasAccess(ctx)) CalendarEvents.upcoming(ctx) else null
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
        val t = todos.removeAt(i)
        undo = UndoTodo(i, t.unlinked())
        saveTodos()
        dropEntries(listOf(t))
    }
    fun undoDelete() {
        val u = undo ?: return
        todos.add(u.index.coerceIn(0, todos.size), u.todo)
        undo = null
        saveTodos()
    }
    fun dismissUndo() { undo = null }
    fun clearDone() {
        val done = todos.filter { it.done }
        todos.removeAll(done)
        saveTodos()
        dropEntries(done)
    }
    private fun saveTodos() {
        prefs.saveTodos(todos.toList())
        KNWidget.updateAll(ctx)
        syncTodos()
    }

    // --- to-dos in the calendar (optional) ---
    /** The calendar in use, or 0 when to-dos stay in KN only. */
    var todoCalendar by mutableLongStateOf(prefs.todoCalendar); private set
    var calendars by mutableStateOf<List<CalendarTarget>>(emptyList()); private set
    private val calendarLock = Mutex()

    private fun syncTodos() {
        if (todoCalendar == 0L) return
        viewModelScope.launch {
            calendarLock.withLock {
                val calendar = todoCalendar
                if (calendar == 0L) return@withLock
                val before = todos.toList()
                val changed = TodoCalendar.sync(ctx, calendar, before)
                if (changed.isEmpty()) return@withLock
                val gone = ArrayList<Todo>()
                changed.forEach { new ->
                    val old = before.first { it.id == new.id }
                    val i = todos.indexOfFirst { it.id == new.id }
                    if (i < 0) { gone += new; return@forEach } // deleted in KN while syncing
                    val now = todos[i]
                    todos[i] = if (now.text == old.text && now.done == old.done) new
                    else now.copy(eventId = new.eventId, synced = new.synced, day = new.day)
                }
                prefs.saveTodos(todos.toList())
                KNWidget.updateAll(ctx)
                TodoCalendar.remove(ctx, calendar, gone)
                loadEvents()
            }
        }
    }

    private fun dropEntries(list: List<Todo>) {
        val calendar = todoCalendar
        if (calendar == 0L || list.isEmpty()) return
        viewModelScope.launch { calendarLock.withLock { TodoCalendar.remove(ctx, calendar, list); loadEvents() } }
    }

    fun loadCalendars() { viewModelScope.launch { calendars = TodoCalendar.calendars(ctx) } }

    /** Turns the link on with the main Google calendar (or whatever the phone has). */
    fun linkTodos() {
        viewModelScope.launch {
            calendars = TodoCalendar.calendars(ctx)
            val first = calendars.firstOrNull()
            if (first == null) toast("no calendar on this phone to write to") else useCalendar(first.id)
        }
    }

    /** Moves the entries to calendar [id]; 0 takes them out and turns the link off. */
    fun useCalendar(id: Long) {
        if (id == todoCalendar) return
        viewModelScope.launch {
            calendarLock.withLock {
                if (todoCalendar != 0L) TodoCalendar.remove(ctx, todoCalendar, todos.toList())
                for (i in todos.indices) todos[i] = todos[i].unlinked()
                prefs.saveTodos(todos.toList())
                todoCalendar = id
                prefs.todoCalendar = id
            }
            syncTodos()
            loadEvents()
        }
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
    /** Puts an app on home or takes it off. */
    fun toggleFavorite(pkg: String) {
        if (pkg !in favorites && favorites.size >= MAX_FAVORITES) { toast("home holds $MAX_FAVORITES apps"); return }
        keepPlaces()
        if (pkg in favorites) favorites = favorites - pkg
        else {
            returnTo(appKey(pkg))
            favorites = favorites + pkg
            if (W_FAVORITES !in layout) { layout = layout + W_FAVORITES; prefs.layout = layout }
        }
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
    /** Saved places on the home grid (see Grid.kt). */
    var cells by mutableStateOf(prefs.cells); private set
    /** Where everything on home is right now; written by the grid when it's laid out. */
    var placed: List<Box> = emptyList()

    private fun updateCells(new: Map<String, Cell>) {
        cells = new
        prefs.cells = new
    }

    /** After moving something: saves its place and that of whatever made room. */
    fun saveMove(before: List<Box>, after: List<Box>) {
        val old = before.associate { it.key to it.cell }
        // What didn't move keeps its saved place, also when it's only shown lower for now.
        updateCells(cells + after.filter { it.key !in cells || it.cell != old[it.key] }.associate { it.key to it.cell })
    }

    /** Pins the places of everything as shown, so a change to one thing leaves the rest alone. */
    private fun keepPlaces() {
        val new = placed.filter { it.key !in cells }
        if (new.isNotEmpty()) updateCells(cells + new.associate { it.key to it.cell })
    }

    /** Something that comes back gets its old place again, if that is still free. */
    private fun returnTo(key: String) {
        val c = cells[key] ?: return
        val w = if (appOf(key) != null) 1 else if (key in small) 2 else COLUMNS
        val back = Box(key, c.x, c.y, w, placed.firstOrNull { it.key == key }?.h ?: 4)
        if (placed.any { it.key != key && it.hits(back) }) updateCells(cells - key)
    }

    fun addWidget(key: String) {
        if (key !in WIDGET_KEYS || key in layout) return
        keepPlaces()
        returnTo(key)
        layout = layout + key
        prefs.layout = layout
    }
    fun removeWidget(key: String) {
        keepPlaces()
        layout = layout - key
        prefs.layout = layout
    }
    fun closeHomeGaps() = updateCells(cells + closeGaps(placed).associate { it.key to it.cell })

    /** For the widgets page: puts its list in the order things have on home. */
    fun sortLayout() {
        keepPlaces()
        val order = placed.filter { it.key in layout }.sortedWith(compareBy({ it.y }, { it.x })).map { it.key }
        layout = mergeOrder(layout, order)
        prefs.layout = layout
    }
    fun moveWidget(key: String, delta: Int) {
        val list = layout - W_FAVORITES
        arrangeWidgets(moveItem(list, list.indexOf(key), delta))
        saveOrder(key)
    }
    /** Sorting in the list: shown right away, and done on home by [saveOrder] when the row is let go. */
    fun arrangeWidgets(shown: List<String>) { layout = mergeOrder(layout, shown) }
    fun saveOrder(key: String) {
        prefs.layout = layout
        val list = layout - W_FAVORITES
        val now = placed.filter { it.key in list }.sortedWith(compareBy({ it.y }, { it.x })).map { it.key }
        if (now == list.filter { it in now }) return
        placed = moveBefore(placed, key, list.drop(list.indexOf(key) + 1).firstOrNull { it in now })
        updateCells(cells + placed.associate { it.key to it.cell })
    }

    /** Widgets at half width, so two fit side by side. */
    var small by mutableStateOf(prefs.small); private set
    fun updateSmall(key: String, on: Boolean) {
        if (key !in SMALL_WIDGETS) return
        keepPlaces()
        small = if (on) small + key else small - key
        prefs.small = small
    }
    /** Every widget half size (or wide again), lined up from the top in the order they have now. */
    fun updateAllSmall(on: Boolean) {
        sortLayout()
        small = if (on) SMALL_WIDGETS else emptySet()
        prefs.small = small
        updateCells(emptyMap())
    }
    fun resetLayout() {
        updateCells(emptyMap())
        small = emptySet()
        prefs.small = small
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
    fun updateWallDim(d: Int) { if (d in DIM_LEVELS) { wallDim = d; prefs.wallDim = d; repaintLockPicture() } }
    fun updateWallGray(on: Boolean) { wallGray = on; prefs.wallGray = on; repaintLockPicture() }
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
                repaintLockPicture()
            } else toast("couldn't use that picture")
        }
    }

    init { loadWallImage() }

    // --- the phone's own wallpapers: lock screen, and home (which recents shows) ---
    var lockWall by mutableStateOf(prefs.lockWall); private set
    var homeWall by mutableStateOf(prefs.homeWall); private set
    var lockLook by mutableStateOf(prefs.lockLook); private set
    private var paintJob: kotlinx.coroutines.Job? = null

    fun updatePhoneWall(lock: Boolean = lockWall, home: Boolean = homeWall, look: String = lockLook) {
        if (look !in LOCK_LOOKS) return
        if (look == "picture" && !Wallpaper.hasImage(ctx)) return // pick a picture first
        val wasLock = lockWall; val wasHome = homeWall
        lockWall = lock; homeWall = home; lockLook = look
        prefs.lockWall = lock; prefs.homeWall = home; prefs.lockLook = look
        paintPhoneWall(wasLock, wasHome, delayMs = 300)
    }
    /** The lock screen shows KN's picture: paint it again after it changed. */
    private fun repaintLockPicture() {
        if (lockWall && lockLook == "picture") paintPhoneWall(lockWall, homeWall, delayMs = 700)
    }
    /** Paints the phone's wallpapers as set now; [wasLock] / [wasHome] were KN's before. */
    private fun paintPhoneWall(wasLock: Boolean, wasHome: Boolean, delayMs: Long) {
        paintJob?.cancel()
        paintJob = viewModelScope.launch {
            kotlinx.coroutines.delay(delayMs) // quick changes in a row: only the last one is painted
            val picture = if (lockWall && lockLook == "picture") Wallpaper.load(ctx) else null
            val ok = withContext(Dispatchers.Default) {
                PhoneWallpaper.apply(ctx, lockWall, homeWall, picture, wallDim, wallGray, wasLock, wasHome).also { picture?.recycle() }
            }
            if (!ok) toast("this phone didn't let KN set the wallpaper")
        }
    }

    // --- look ---
    fun updateFont(f: String) { if (f in FONTS) { font = f; prefs.font = f } }
    fun updateTextSize(s: String) { if (s in TEXT_SIZES) { textSize = s; prefs.textSize = s } }
    fun updateAutoKeyboard(on: Boolean) { autoKeyboard = on; prefs.autoKeyboard = on }

    // --- focus timer ---
    fun cycleMinutes() {
        val i = FOCUS_MINUTES.indexOf(timerMinutes)
        updateMinutes(FOCUS_MINUTES[(i + 1) % FOCUS_MINUTES.size])
    }
    fun updateMinutes(m: Int) {
        if (m !in FOCUS_MINUTES) return
        timerMinutes = m
        prefs.timerMinutes = m
        KNWidget.updateAll(ctx)
    }
    fun startTimer() {
        timerLength = timerMinutes
        timerEnd = FocusAlarm.start(ctx, timerMinutes)
    }
    fun stopTimer() {
        timerEnd = 0L
        FocusAlarm.stop(ctx)
        focusLog = prefs.focusLog
    }

    // --- backup ---
    fun exportJson(): String = prefs.exportJson()

    /** Returns false if the file is not a KN Mono Launcher backup. */
    suspend fun importJson(text: String): Boolean {
        val old = todos.toList()
        val ok = withContext(Dispatchers.IO) { prefs.importJson(text) }
        if (ok) {
            small = prefs.small
            cells = prefs.cells
            favorites = prefs.favorites
            hidden = prefs.hidden
            layout = prefs.layout
            iconMode = prefs.iconMode
            wallpaper = prefs.wallpaper
            wallDim = prefs.wallDim
            wallGray = prefs.wallGray
            val wasLock = lockWall; val wasHome = homeWall
            lockWall = prefs.lockWall; homeWall = prefs.homeWall
            lockLook = prefs.lockLook.takeIf { it == "black" || Wallpaper.hasImage(ctx) } ?: "black"
            if (lockWall || homeWall || wasLock || wasHome) paintPhoneWall(wasLock, wasHome, delayMs = 0)
            countdownTitle = prefs.countdownTitle
            countdownDay = prefs.countdownDay
            worldZone = prefs.worldZone
            loadWallImage()
            renames = prefs.renames
            font = prefs.font
            autoKeyboard = prefs.autoKeyboard
            textSize = prefs.textSize
            timerMinutes = prefs.timerMinutes
            val restored = prefs.loadTodos()
            todos.clear(); todos.addAll(restored)
            // A file without to-dos leaves them (and their links) alone.
            if (restored != old) { dropEntries(old); syncTodos() }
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
