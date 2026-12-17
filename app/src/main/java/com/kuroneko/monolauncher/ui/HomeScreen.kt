package com.kuroneko.monolauncher.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import com.kuroneko.monolauncher.sideSwipe
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import com.kuroneko.monolauncher.HomeSwipe
import com.kuroneko.monolauncher.homeSwipe
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.W_ALARM
import com.kuroneko.monolauncher.W_CALENDAR
import com.kuroneko.monolauncher.W_CLOCK
import com.kuroneko.monolauncher.W_COUNTDOWN
import com.kuroneko.monolauncher.W_FAVORITES
import com.kuroneko.monolauncher.W_FOCUS
import com.kuroneko.monolauncher.W_FOCUS_STATS
import com.kuroneko.monolauncher.W_HABITS
import com.kuroneko.monolauncher.W_NOTE
import com.kuroneko.monolauncher.W_PROGRESS
import com.kuroneko.monolauncher.W_STATUS
import com.kuroneko.monolauncher.W_TODO
import com.kuroneko.monolauncher.W_USAGE
import com.kuroneko.monolauncher.W_WORLD
import com.kuroneko.monolauncher.Device
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.Resources
import com.kuroneko.monolauncher.Screen
import com.kuroneko.monolauncher.goalLabel
import com.kuroneko.monolauncher.overGoalMs
import com.kuroneko.monolauncher.duration
import com.kuroneko.monolauncher.gb
import com.kuroneko.monolauncher.ghz
import com.kuroneko.monolauncher.mmss
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(vm: MonoViewModel, go: (Screen) -> Unit, goUp: (Screen) -> Unit = go) {
    val ctx = LocalContext.current
    val openTasks = { if (!Apps.openTaskManager(ctx)) go(Screen.Tasks) }

    // Home swipes:
    //  right-to-left -> apps, left-to-right -> settings. Home follows the finger. Once a touch is
    //  clearly sideways it belongs to the swipe, so a widget under the finger doesn't also get tapped.
    //  Taps, holds and up/down scrolling are left alone.
    //  up (list already at the bottom) -> apps, down (already at the top) -> notifications.
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val onSwipe by rememberUpdatedState { s: HomeSwipe, vertical: Boolean ->
        when (s) {
            HomeSwipe.APPS -> if (vertical) goUp(Screen.Drawer) else go(Screen.Drawer)
            HomeSwipe.SETTINGS -> go(Screen.Settings)
            HomeSwipe.NOTIFICATIONS -> Apps.expandNotifications(ctx)
        }
    }
    Box(
        Modifier.fillMaxSize().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                val distance = with(density) { 80.dp.toPx() }
                val edge = with(density) { 32.dp.toPx() }
                val fling = with(density) { 600.dp.toPx() }  // per second
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val atTop = scroll.value == 0
                    val atBottom = scroll.value >= scroll.maxValue
                    val canSide = down.position.x > edge && down.position.x < size.width - edge
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var last = down.position
                    var sideways = false   // this touch is a side swipe and is ours
                    var other = false      // this touch is a scroll, tap or hold: leave it alone
                    var multi = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1) multi = true
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = c.position
                        tracker.addPosition(c.uptimeMillis, c.position)
                        val dx = last.x - down.position.x
                        val dy = last.y - down.position.y
                        if (!sideways && !other && !multi) {
                            if (canSide && abs(dx) > slop && abs(dx) > abs(dy) * 1.5f) sideways = true
                            else if (abs(dy) > slop || abs(dx) > slop) other = true
                        }
                        if (sideways) {
                            // Taking the movement cancels the tap / hold of whatever is underneath.
                            c.consume()
                            scope.launch { drag.snapTo(dx) }
                        }
                        if (!c.pressed) break
                    }
                    val dx = last.x - down.position.x
                    val dy = last.y - down.position.y
                    if (sideways) {
                        val target = if (multi) null else sideSwipe(dx, tracker.calculateVelocity().x, distance, fling)
                        scope.launch {
                            if (target == null) {
                                drag.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                            } else {
                                val out = if (target == HomeSwipe.APPS) -size.width.toFloat() else size.width.toFloat()
                                drag.animateTo(out, tween(140))
                                onSwipe(target, false)
                                drag.snapTo(0f)
                            }
                        }
                    } else if (!multi) {
                        homeSwipe(
                            dx = dx, dy = dy, startX = down.position.x, width = size.width.toFloat(),
                            atTop = atTop, atBottom = atBottom, distance = distance, edge = edge,
                        )?.takeIf { it != HomeSwipe.SETTINGS && (it == HomeSwipe.NOTIFICATIONS || abs(dy) > abs(dx)) }
                            ?.let { onSwipe(it, true) }
                    }
                }
            }
    ) {
    // Hints that fade in at the side the page is heading to.
    val pull = (abs(drag.value) / (width * 0.35f)).coerceIn(0f, 1f)
    if (drag.value < 0f) SwipeHint("apps ›", pull, Modifier.align(Alignment.CenterEnd).padding(end = 28.dp))
    if (drag.value > 0f) SwipeHint("‹ settings", pull, Modifier.align(Alignment.CenterStart).padding(start = 28.dp))
    Column(
        Modifier.fillMaxSize()
            .graphicsLayer {
                translationX = drag.value
                alpha = 1f - 0.7f * (abs(drag.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
            .padding(horizontal = 28.dp),
    ) {
        Column(
            Modifier.weight(1f)
                // Double-tap an empty spot to lock the phone (needs Shizuku; see Settings).
                // Hold an empty spot to edit the home widgets.
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { vm.lockScreen() }, onLongPress = { go(Screen.Widgets) })
                }
                .verticalScroll(scroll)
                .padding(top = 40.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            vm.layout.forEach { key ->
                when (key) {
                    W_CLOCK -> ClockWidget(vm.tick)
                    W_STATUS -> ResourceWidget(vm.tick, openTasks)
                    W_CALENDAR -> CalendarWidget(vm)
                    W_FAVORITES -> if (vm.favoriteApps.isNotEmpty()) FavoritesWidget(vm)
                    W_FOCUS -> FocusWidget(vm)
                    W_FOCUS_STATS -> FocusStatsWidget(vm)
                    W_TODO -> TodoWidget(vm)
                    W_HABITS -> HabitsWidget(vm)
                    W_NOTE -> NoteWidget(vm)
                    W_COUNTDOWN -> CountdownWidget(vm)
                    W_PROGRESS -> DayProgressWidget(vm)
                    W_WORLD -> WorldClockWidget(vm)
                    W_ALARM -> NextAlarmWidget(vm)
                    W_USAGE -> UsageWidget(vm)
                }
            }
            if (vm.layout.isEmpty()) {
                Text("no widgets · hold here to add some", color = Dim, fontSize = 15.sp)
            }
        }
        vm.undo?.let { u ->
            LaunchedEffect(u) { delay(4000); vm.dismissUndo() }
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "deleted \u201c${u.todo.text}\u201d", color = Dim, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text("undo", color = White, fontSize = 14.sp,
                    modifier = Modifier.clickable { vm.undoDelete() }.padding(start = 16.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            BarItem("apps") { go(Screen.Drawer) }
            BarItem("tasks") { openTasks() }
            BarItem("settings") { go(Screen.Settings) }
        }
    }
    }
}

/** "apps ›" / "‹ settings": shows where a side swipe on home is going. */
@Composable
private fun SwipeHint(text: String, amount: Float, modifier: Modifier) {
    Text(text, color = White, fontSize = 18.sp, modifier = modifier.graphicsLayer { alpha = amount })
}

@Composable
private fun BarItem(text: String, onClick: () -> Unit) {
    Text(text, color = White, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onClick).padding(8.dp))
}

// ---------- Clock ----------

@Composable
private fun ClockWidget(tick: Int) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tick) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 50) // wake right after the minute changes
        }
    }
    val is24 = DateFormat.is24HourFormat(ctx)
    val time = SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now))
    val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now))

    Column {
        Text(
            time, color = White, fontSize = 76.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-2).sp,
            modifier = Modifier.clickable { Apps.start(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
        )
        Text(
            date.lowercase(Locale.getDefault()), color = Dim, fontSize = 17.sp,
            modifier = Modifier.clickable {
                val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                    .appendPath(System.currentTimeMillis().toString()).build()
                Apps.start(ctx, Intent(Intent.ACTION_VIEW, uri))
            },
        )
    }
}

// ---------- Resources ----------

@Composable
private fun ResourceWidget(tick: Int, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    var r by remember { mutableStateOf<Resources?>(null) }
    LaunchedEffect(tick) {
        while (true) {
            r = Device.resources(ctx)
            delay(10_000)
        }
    }
    val res = r ?: return
    Column(Modifier.fillMaxWidth().clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label("resources")
        val battery = buildString {
            append("${res.batteryPct}%")
            res.tempC?.let { append(" · ${it.toInt()}°c") }
            if (res.charging) append(" · charging")
        }
        Meter("battery", battery, res.batteryPct / 100f)
        Meter("ram", "${gb(res.mem.used)} / ${gb(res.mem.total)} gb", res.mem.used.toFloat() / res.mem.total)
        Meter("storage", "${gb(res.storageUsed)} / ${gb(res.storageTotal)} gb",
            res.storageUsed.toFloat() / res.storageTotal.coerceAtLeast(1))
        res.cpuMhz?.let {
            Row(Modifier.fillMaxWidth()) {
                Text("cpu", color = White, fontSize = 15.sp)
                Spacer(Modifier.weight(1f))
                Text("${ghz(it)} ghz", color = Dim, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun Meter(name: String, value: String, fraction: Float) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(name, color = White, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            Text(value, color = Dim, fontSize = 15.sp)
        }
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(Faint)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0.01f, 1f)).height(2.dp).background(White))
        }
    }
}

// ---------- Pinned apps ----------

@Composable
private fun FavoritesWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        vm.favoriteApps.forEach { app ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.open(ctx, app) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (vm.iconMode != "off") {
                    AppIcon(app, vm.iconMode, 30.dp)
                    Spacer(Modifier.width(16.dp))
                }
                Text(app.label, color = White, fontSize = 24.sp, fontWeight = FontWeight.Light)
            }
        }
    }
}

// ---------- Focus timer ----------

@Composable
private fun FocusWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vm.timerEnd, vm.tick) {
        now = System.currentTimeMillis()
        while (vm.timerEnd > now) {
            delay(1000 - (vm.timerEnd - now) % 1000)
            now = System.currentTimeMillis()
        }
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.startTimer() // start either way; without permission there is just no notification
    }
    val running = vm.timerEnd > now
    val done = vm.timerEnd in 1..now

    Column {
        Label("focus")
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    running -> mmss(vm.timerEnd - now)
                    done -> "done"
                    else -> mmss(vm.timerMinutes * 60_000L)
                },
                color = White, fontSize = 40.sp, fontWeight = FontWeight.Light,
                modifier = Modifier.clickable(enabled = !running && !done) { vm.cycleMinutes() },
            )
            Spacer(Modifier.weight(1f))
            when {
                running || done -> Pill(if (done) "ok" else "stop") { vm.stopTimer() }
                else -> Pill("start") {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else vm.startTimer()
                }
            }
        }
        Text(
            when {
                running -> "ends at " + SimpleDateFormat(
                    if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a", Locale.getDefault()
                ).format(Date(vm.timerEnd)) +
                    if (vm.distracting.isNotEmpty()) " · distracting apps will ask first" else ""
                done -> "take a short break"
                else -> "tap the time to switch 15 / 25 / 50 min"
            },
            color = Dim, fontSize = 13.sp,
        )
    }
}

// ---------- To-do ----------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodoWidget(vm: MonoViewModel) {
    var input by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Label("to do")
            Spacer(Modifier.weight(1f))
            if (vm.todos.any { it.done }) {
                Text("clear done", color = Dim, fontSize = 12.sp, modifier = Modifier.clickable { vm.clearDone() })
            }
        }
        vm.todos.forEach { t ->
            Row(
                Modifier.fillMaxWidth()
                    .combinedClickable(onClick = { vm.toggleTodo(t.id) }, onLongClick = { vm.deleteTodo(t.id) })
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(14.dp)
                        .border(1.dp, if (t.done) Dim else White, CircleShape)
                        .background(if (t.done) Dim else Color.Transparent, CircleShape)
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    t.text, fontSize = 17.sp,
                    color = if (t.done) Dim else White,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                )
            }
        }
        BasicTextField(
            value = input,
            onValueChange = { input = it.take(com.kuroneko.monolauncher.MAX_TODO_LENGTH) },
            singleLine = true,
            textStyle = TextStyle(color = White, fontSize = 17.sp),
            cursorBrush = SolidColor(White),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = {
                if (input.isNotBlank()) { vm.addTodo(input); input = "" }
            }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
            decorationBox = { inner ->
                Box {
                    if (input.isEmpty()) Text("+ add a task", color = Dim, fontSize = 17.sp)
                    inner()
                }
            },
        )
        if (vm.todos.isNotEmpty()) Text("tap to check · hold to delete", color = Faint, fontSize = 11.sp)
    }
}

// ---------- Screen time ----------

@Composable
private fun UsageWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Label("screen time today")
        val items = vm.today
        if (items == null) {
            Text(
                "tap to allow usage access", color = Dim, fontSize = 15.sp,
                modifier = Modifier.clickable { Apps.start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            )
        } else {
            val total = items.sumOf { it.foregroundMs }
            Text(duration(total), color = White, fontSize = 32.sp, fontWeight = FontWeight.Light)
            if (vm.goalMinutes > 0) {
                val over = overGoalMs(total, vm.goalMinutes)
                Meter(
                    "goal ${goalLabel(vm.goalMinutes)}",
                    if (over > 0) "over by ${duration(over)}" else "${duration(vm.goalMinutes * 60_000L - total)} left",
                    total.toFloat() / (vm.goalMinutes * 60_000L),
                )
            }
            val top = items.take(3)
            val max = (top.firstOrNull()?.foregroundMs ?: 1L).coerceAtLeast(1L)
            top.forEach { u -> Meter(u.label, duration(u.foregroundMs), u.foregroundMs.toFloat() / max) }
        }
    }
}
