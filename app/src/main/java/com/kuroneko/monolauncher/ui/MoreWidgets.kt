package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import android.content.Context
import androidx.compose.material3.LocalTextStyle
import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.AppEntry
import com.kuroneko.monolauncher.CalendarEvents
import com.kuroneko.monolauncher.Habit
import com.kuroneko.monolauncher.MAX_HABITS
import com.kuroneko.monolauncher.MAX_HABIT_LENGTH
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.CalEvent
import com.kuroneko.monolauncher.day
import com.kuroneko.monolauncher.dayName
import com.kuroneko.monolauncher.nextEvents
import com.kuroneko.monolauncher.W_TODO
import com.kuroneko.monolauncher.mmss
import com.kuroneko.monolauncher.streak
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- Calendar ----------

/** The next few events, under the day they're on. */
@Composable
fun CalendarWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.loadEvents() }
    val events = vm.notTodos()
    val now = rememberMinute(vm.tick)
    val next = nextEvents(events.orEmpty(), now).take(5)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (next.isEmpty()) Label("next")
        when {
            events == null -> Text(
                "tap to show calendar events", color = Dim, fontSize = 15.sp,
                modifier = Modifier.clickable { ask.launch(Manifest.permission.READ_CALENDAR) },
            )
            next.isEmpty() -> Text("nothing scheduled", color = Dim, fontSize = 15.sp)
            else -> next.groupBy { it.day(vm.todayDay) }.entries.forEachIndexed { i, (day, list) ->
                val name = dayName(day, vm.todayDay)
                Label(if (i == 0) "next · $name" else name, if (i == 0) Modifier else Modifier.padding(top = 6.dp))
                list.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clickable { CalendarEvents.open(ctx, e) }.padding(vertical = 2.dp),
                    ) {
                        Text(eventTime(ctx, e, now), color = Dim, fontSize = 15.sp, modifier = Modifier.width(64.dp))
                        Text(e.title, color = White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun eventTime(ctx: Context, e: CalEvent, now: Long): String = when {
    e.allDay -> "all day"
    e.begin <= now -> "now"
    else -> SimpleDateFormat(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(e.begin))
}

/** The next event that isn't over yet, today or later. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MiniCalendar(vm: MonoViewModel, open: () -> Unit) {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.loadEvents() }
    val events = vm.notTodos()
    if (events == null) {
        Mini("next", "tap to allow", big = false) { ask.launch(Manifest.permission.READ_CALENDAR) }
        return
    }
    val now = rememberMinute(vm.tick)
    val next = nextEvents(events, now).firstOrNull()
    if (next == null) {
        Mini("next", "no events", big = false, onClick = open)
        return
    }
    val time = eventTime(ctx, next, now)
    val day = next.day(vm.todayDay)
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = open), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The time is left out when it doesn't fit next to the day.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), maxLines = 1) {
            if (day != vm.todayDay) Label(dayName(day, vm.todayDay))
            if (day == vm.todayDay || !next.allDay) Label(time)
        }
        Text(next.title, color = White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Coming events, without the to-do entries when the to-do list is on home too (not twice on home). */
private fun MonoViewModel.notTodos(): List<CalEvent>? {
    if (todoCalendar == 0L || W_TODO !in layout) return events
    val linked = todos.map { it.eventId }.toSet()
    return events?.filter { it.eventId !in linked }
}

// ---------- Habits ----------

@Composable
fun MiniHabits(vm: MonoViewModel, open: () -> Unit) {
    if (vm.habits.isEmpty()) Mini("habits", "+ add a habit", big = false, onClick = open)
    else Mini("habits", "${vm.habits.count { vm.todayDay in it.days }}/${vm.habits.size}", "today", onClick = open)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HabitsWidget(vm: MonoViewModel) {
    var input by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Habit?>(null) }
    val today = vm.todayDay
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Label("habits", Modifier.padding(bottom = 6.dp))
        vm.habits.forEach { h ->
            val done = today in h.days
            Row(
                Modifier.fillMaxWidth().ownHold()
                    .combinedClickable(onClick = { vm.toggleHabitToday(h.id) }, onLongClick = { deleting = h })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckTile(done)
                Spacer(Modifier.width(14.dp))
                Text(h.name, color = White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                // Last 7 days, oldest first.
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(horizontal = 10.dp)) {
                    for (d in today - 6..today) {
                        Box(Modifier.size(5.dp).background(if (d in h.days) White else Faint, CircleShape))
                    }
                }
                Text("${streak(h.days, today)}d", color = Dim, fontSize = 14.sp, modifier = Modifier.width(36.dp))
            }
        }
        if (vm.habits.size < MAX_HABITS) {
            BasicTextField(
                value = input,
                onValueChange = { input = it.take(MAX_HABIT_LENGTH) },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = White, fontSize = 17.sp),
                cursorBrush = SolidColor(White),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = {
                    if (input.isNotBlank()) { vm.addHabit(input); input = "" }
                }),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (input.isEmpty()) Text("+ add a habit", color = Dim, fontSize = 17.sp)
                        inner()
                    }
                },
            )
        }
        if (vm.habits.isNotEmpty()) Text("tap when done today · hold to delete", color = Dim, fontSize = 13.sp)
    }

    deleting?.let { h ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Panel,
            title = { Text("delete habit?", color = White) },
            text = { Text("“${h.name}” and its ${streak(h.days, today)}-day streak will be gone.", color = Dim) },
            confirmButton = {
                TextButton(onClick = { vm.deleteHabit(h.id); deleting = null }) { Text("delete", color = White) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("cancel", color = Dim) } },
        )
    }
}

// ---------- Quick note ----------

@Composable
fun NoteWidget(vm: MonoViewModel) {
    val small = LocalSmall.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("note")
        BasicTextField(
            value = vm.note,
            onValueChange = { vm.updateNote(it) },
            maxLines = if (small) 2 else Int.MAX_VALUE,
            textStyle = LocalTextStyle.current.copy(color = White, fontSize = 16.sp, lineHeight = 22.sp),
            cursorBrush = SolidColor(White),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            // Holding written text selects it; an empty note can be picked up anywhere.
            modifier = Modifier.fillMaxWidth().then(if (vm.note.isEmpty()) Modifier else Modifier.ownHold()),
            decorationBox = { inner ->
                Box {
                    if (vm.note.isEmpty()) Text(if (small) "write here" else "write something down", color = Dim, fontSize = 16.sp)
                    inner()
                }
            },
        )
    }
}

// ---------- Focus mode ----------

/** Shown when a distracting app is opened during a focus session. */
@Composable
fun FocusBlockDialog(app: AppEntry, timerEnd: Long, onStay: () -> Unit, onOpen: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timerEnd) {
        while (timerEnd > now) { delay(1000); now = System.currentTimeMillis() }
    }
    AlertDialog(
        onDismissRequest = onStay,
        containerColor = Panel,
        title = { Text("you're focusing", color = White) },
        text = {
            Text(
                "${mmss(timerEnd - now)} left in this session.\n${app.label} is on your distracting list.",
                color = Dim, lineHeight = 22.sp,
            )
        },
        confirmButton = { TextButton(onClick = onStay) { Text("stay focused", color = White) } },
        dismissButton = { TextButton(onClick = onOpen) { Text("open anyway", color = Dim) } },
    )
}
