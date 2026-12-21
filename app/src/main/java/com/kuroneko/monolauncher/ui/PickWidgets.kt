package com.kuroneko.monolauncher.ui

import androidx.compose.material3.LocalTextStyle
import android.app.AlarmManager
import android.content.Intent
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.MAX_LABEL_LENGTH
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.WORLD_CITIES
import com.kuroneko.monolauncher.cityLabel
import com.kuroneko.monolauncher.countdownText
import com.kuroneko.monolauncher.duration
import com.kuroneko.monolauncher.focusStats
import com.kuroneko.monolauncher.progress
import com.kuroneko.monolauncher.zoneOffsetText
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Current time, updated right after each minute changes (and whenever the launcher resumes). */
@Composable
fun rememberMinute(tick: Int): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tick) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 50)
        }
    }
    return now
}

// ---------- Day progress ----------

@Composable
fun DayProgressWidget(vm: MonoViewModel) {
    val now = rememberMinute(vm.tick)
    val p = remember(now) { progress(LocalDateTime.now()) }
    fun pct(f: Float) = "${(f * 100).toInt()}%"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label("progress")
        Meter("day", pct(p.day), p.day)
        Meter("week", pct(p.week), p.week)
        Meter("month", pct(p.month), p.month)
        Meter("year", pct(p.year), p.year)
    }
}

@Composable
fun MiniProgress(vm: MonoViewModel, open: () -> Unit) {
    val now = rememberMinute(vm.tick)
    val p = remember(now) { progress(LocalDateTime.now()) }
    Mini("day", "${(p.day * 100).toInt()}%", "year ${(p.year * 100).toInt()}%", onClick = open)
}

// ---------- Countdown ----------

@Composable
fun CountdownWidget(vm: MonoViewModel) {
    var editing by remember { mutableStateOf(false) }
    val set = vm.countdownDay != Long.MIN_VALUE
    Column(Modifier.fillMaxWidth().clickable { editing = true }, verticalArrangement = Arrangement.spacedBy(if (LocalSmall.current) 2.dp else 6.dp)) {
        val small = LocalSmall.current
        Label(if (small && vm.countdownTitle.isNotBlank()) vm.countdownTitle else "countdown")
        if (!set) {
            Text(if (small) "tap to set" else "tap to count down to a date", color = Dim, fontSize = 15.sp)
        } else {
            Text(countdownText(vm.countdownDay, vm.todayDay), color = White, fontSize = if (small) 24.sp else 32.sp, fontWeight = HeadWeight)
            if (small) return@Column
            val date = LocalDate.ofEpochDay(vm.countdownDay)
                .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())).lowercase(Locale.getDefault())
            Text(
                listOf(vm.countdownTitle, date).filter { it.isNotBlank() }.joinToString(" · "),
                color = Dim, fontSize = 14.sp,
            )
        }
    }
    if (editing) CountdownDialog(vm) { editing = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountdownDialog(vm: MonoViewModel, close: () -> Unit) {
    var title by remember { mutableStateOf(vm.countdownTitle) }
    var picking by remember { mutableStateOf(false) }
    val initial = if (vm.countdownDay != Long.MIN_VALUE) vm.countdownDay else vm.todayDay + 30
    var day by remember { mutableLongStateOf(initial) }

    AlertDialog(
        onDismissRequest = close,
        containerColor = Panel,
        title = { Text("countdown", color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it.take(MAX_LABEL_LENGTH) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = White, fontSize = 18.sp),
                    cursorBrush = SolidColor(White),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (title.isEmpty()) Text("what's it for? (e.g. exam)", color = Dim, fontSize = 18.sp)
                        inner()
                    },
                )
                Row(Modifier.fillMaxWidth().clickable { picking = true }.padding(vertical = 6.dp)) {
                    Text("date", color = White, fontSize = 16.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
                            .lowercase(Locale.getDefault()) + "  ›",
                        color = Dim, fontSize = 16.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.setCountdown(title, day); close() }) { Text("save", color = White) }
        },
        dismissButton = {
            Row {
                if (vm.countdownDay != Long.MIN_VALUE) {
                    TextButton(onClick = { vm.setCountdown("", Long.MIN_VALUE); close() }) { Text("clear", color = Dim) }
                }
                TextButton(onClick = close) { Text("cancel", color = Dim) }
            }
        },
    )

    if (picking) {
        // DatePicker works in UTC midnights; epoch day * 1 day converts both ways exactly.
        val state = rememberDatePickerState(initialSelectedDateMillis = day * 86_400_000L)
        val colors = DatePickerDefaults.colors(
            containerColor = Panel, titleContentColor = Dim, headlineContentColor = White,
            weekdayContentColor = Dim, navigationContentColor = White, yearContentColor = White,
            currentYearContentColor = White, selectedYearContentColor = Black, selectedYearContainerColor = White,
            dayContentColor = White, selectedDayContentColor = Black, selectedDayContainerColor = White,
            todayContentColor = White, todayDateBorderColor = White,
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            colors = colors,
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = Math.floorDiv(it, 86_400_000L) }
                    picking = false
                }) { Text("ok", color = White) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("cancel", color = Dim) } },
        ) {
            DatePicker(state = state, colors = colors, showModeToggle = false)
        }
    }
}

// ---------- World clock ----------

@Composable
fun WorldClockWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    val now = rememberMinute(vm.tick)
    var picking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { picking = true }, verticalArrangement = Arrangement.spacedBy(if (LocalSmall.current) 2.dp else 6.dp)) {
        val small = LocalSmall.current
        Label(if (small && vm.worldZone.isNotEmpty()) cityLabel(vm.worldZone) else "world clock")
        if (vm.worldZone.isEmpty()) {
            Text("tap to pick a city", color = Dim, fontSize = 15.sp)
        } else {
            val instant = Instant.ofEpochMilli(now)
            val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
            val time = instant.atZone(ZoneId.of(vm.worldZone))
                .format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())).lowercase(Locale.getDefault())
            if (small) { Text(time, color = White, fontSize = 24.sp, fontWeight = HeadWeight, maxLines = 1); return@Column }
            Row {
                Text(time, color = White, fontSize = 32.sp, fontWeight = HeadWeight)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    Text(cityLabel(vm.worldZone), color = White, fontSize = 15.sp)
                    Text(zoneOffsetText(vm.worldZone, instant, ZoneId.systemDefault()), color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            containerColor = Panel,
            title = { Text("pick a city", color = White) },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(WORLD_CITIES) { (label, zone) ->
                        Text(
                            label, color = if (zone == vm.worldZone) White else Dim, fontSize = 18.sp,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { vm.updateWorldZone(zone); picking = false }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("close", color = Dim) } },
        )
    }
}

// ---------- Next alarm ----------

@Composable
fun NextAlarmWidget(vm: MonoViewModel) {
    val ctx = LocalContext.current
    val now = rememberMinute(vm.tick)
    val next = remember(now) { ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }
    Column(
        Modifier.fillMaxWidth().clickable { Apps.start(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
        verticalArrangement = Arrangement.spacedBy(if (LocalSmall.current) 2.dp else 6.dp),
    ) {
        Label("next alarm")
        if (next == null) {
            Text("no alarm set", color = Dim, fontSize = 15.sp)
        } else {
            val pattern = if (DateFormat.is24HourFormat(ctx)) "EEE HH:mm" else "EEE h:mm a"
            val text = Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())).lowercase(Locale.getDefault())
            if (LocalSmall.current) { Text(text, color = White, fontSize = 20.sp, fontWeight = HeadWeight, maxLines = 1); return@Column }
            Row {
                Text(text, color = White, fontSize = 24.sp, fontWeight = HeadWeight)
                Spacer(Modifier.weight(1f))
                Text("in ${duration(next - now)}", color = Dim, fontSize = 15.sp)
            }
        }
    }
}

// ---------- Focus stats ----------

@Composable
fun FocusStatsWidget(vm: MonoViewModel) {
    val s = remember(vm.focusLog, vm.todayDay) { focusStats(vm.focusLog, vm.todayDay) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("focus stats")
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Stat("${s.todaySessions}", "sessions today")
            Stat(duration(s.todayMinutes * 60_000L).let { if (s.todayMinutes == 0) "0m" else it }, "focused today")
            Stat("${s.streakDays}d", "streak")
        }
        Text("this week: ${if (s.weekMinutes == 0) "0m" else duration(s.weekMinutes * 60_000L)}",
            color = Dim, fontSize = 13.sp)
    }
}

@Composable
fun MiniFocusStats(vm: MonoViewModel, open: () -> Unit) {
    val s = remember(vm.focusLog, vm.todayDay) { focusStats(vm.focusLog, vm.todayDay) }
    Mini("focus today", if (s.todayMinutes == 0) "0m" else duration(s.todayMinutes * 60_000L), "${s.streakDays}d streak", onClick = open)
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, color = White, fontSize = 26.sp, fontWeight = HeadWeight)
        Text(label, color = Dim, fontSize = 14.sp)
    }
}
