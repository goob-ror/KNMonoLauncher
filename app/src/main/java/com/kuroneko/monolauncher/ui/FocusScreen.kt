package com.kuroneko.monolauncher.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.FOCUS_MINUTES
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.mmss
import com.kuroneko.monolauncher.minutesLeft
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the focus timer shows right now. */
class FocusNow(val running: Boolean, val done: Boolean, val time: String, val total: Int, val left: Int)

/** Follows the timer, ticking once a second only while a session is running. */
@Composable
fun rememberFocus(vm: MonoViewModel): FocusNow {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(vm.timerEnd, vm.tick) {
        now = System.currentTimeMillis()
        while (vm.timerEnd > now) {
            delay(1000 - (vm.timerEnd - now) % 1000)
            now = System.currentTimeMillis()
        }
    }
    val running = vm.timerEnd > now
    val done = vm.timerEnd in 1..now
    val total = if (running || done) vm.timerLength else vm.timerMinutes
    val leftMs = if (running) vm.timerEnd - now else if (done) 0L else total * 60_000L
    return FocusNow(running, done, if (done) "done" else mmss(leftMs.coerceAtMost(total * 60_000L)), total, minutesLeft(leftMs, total))
}

/** Starts a session and then calls [started]; asks for notifications first if that's still needed. */
@Composable
fun rememberStartFocus(vm: MonoViewModel, started: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.startTimer() // start either way; without permission there is just no notification
        started()
    }
    return {
        if (needsNotifications(ctx)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else { vm.startTimer(); started() }
    }
}

private fun needsNotifications(ctx: Context) = Build.VERSION.SDK_INT >= 33 &&
    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

@Composable
fun FocusScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val f = rememberFocus(vm)
    val start = rememberStartFocus(vm) {}
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        PageHeader("focus", back)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                TickRing(f.total, f.left, Modifier.fillMaxSize())
                // Sized in dp so a large system font can't push it into the ring.
                Text(f.time, color = White, fontSize = with(LocalDensity.current) { 68.dp.toSp() },
                    fontWeight = FontWeight.ExtraLight, maxLines = 1, softWrap = false)
            }
            Text(
                when {
                    f.running -> "ends at " + SimpleDateFormat(
                        if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm", Locale.getDefault(),
                    ).format(Date(vm.timerEnd))
                    f.done -> "take a short break"
                    else -> "one tick for each minute"
                },
                color = White, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp),
            )
            if (f.running && vm.distracting.isNotEmpty()) {
                Text("distracting apps will ask first", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (!f.running && !f.done) {
            Segments(FOCUS_MINUTES.map { "$it min" }, "${vm.timerMinutes} min", { choice ->
                FOCUS_MINUTES.firstOrNull { "$it min" == choice }?.let { vm.updateMinutes(it) }
            }, Modifier.padding(bottom = 4.dp))
        }
        BigButton(
            if (f.running) "stop" else if (f.done) "ok" else "start",
            Modifier.padding(top = 8.dp, bottom = 16.dp),
        ) { if (f.running || f.done) { vm.stopTimer(); back() } else start() }
    }
}

/** One tick per minute in a row; minutes that are over go dark. */
@Composable
fun TickRow(total: Int, left: Int, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(12.dp).semantics { contentDescription = "$left of $total minutes left" }) {
        val step = size.width / total
        for (i in 0 until total) {
            val x = step * (i + 0.5f)
            drawLine(if (i < total - left) Faint else White, Offset(x, 1.dp.toPx()), Offset(x, size.height - 1.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** The same ticks as a ring, going dark clockwise from the top. */
@Composable
fun TickRing(total: Int, left: Int, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "$left of $total minutes left" }) {
        val c = size.minDimension / 2
        val outer = c * 0.94f
        val inner = c * 0.83f
        for (i in 0 until total) {
            val a = 2 * PI.toFloat() * i / total - PI.toFloat() / 2
            drawLine(
                if (i < total - left) Faint else White,
                Offset(c + inner * cos(a), c + inner * sin(a)), Offset(c + outer * cos(a), c + outer * sin(a)),
                3.dp.toPx(), StrokeCap.Round,
            )
        }
    }
}
