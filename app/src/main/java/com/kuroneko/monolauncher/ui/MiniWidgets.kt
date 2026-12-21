package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.MonoViewModel

/** What a half-size widget shows: a label, one big value and at most one detail beside it. */
@Composable
fun Mini(label: String, value: String, side: String? = null, big: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Label(label)
        // One line: the detail is left out when there is no room for all of it.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), maxLines = 1) {
            Text(
                value, color = if (big) White else Dim, fontSize = if (big) 24.sp else 15.sp,
                fontWeight = if (big) HeadWeight else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline(),
            )
            if (side != null) {
                Text(side, color = Dim, fontSize = 13.sp, letterSpacing = 0.sp, maxLines = 1, softWrap = false,
                    modifier = Modifier.alignByBaseline())
            }
        }
    }
}

/** A half-size widget that opens its [full] version in a popup. [mini] gets the function that opens it. */
@Composable
fun Expandable(vm: MonoViewModel, full: @Composable () -> Unit, mini: @Composable (open: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    mini { open = true }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = Panel,
        text = {
            // The popup is its own window: holds in it have nothing to do with the home grid.
            CompositionLocalProvider(LocalSmall provides false, LocalGridDrag provides null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    full()
                    // The undo bar on home is behind the popup.
                    vm.undo?.let { u ->
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("deleted \u201c${u.todo.text}\u201d", color = Dim, fontSize = 15.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.undoDelete() }) { Text("undo", color = White) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("done", color = White) } },
    )
}

@Composable
fun MiniTodo(vm: MonoViewModel, open: () -> Unit) {
    val left = vm.todos.filter { !it.done }
    val next = left.firstOrNull()
    if (next == null) {
        Mini("to do", if (vm.todos.isEmpty()) "+ add a task" else "all done", big = false, onClick = open)
        return
    }
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = open)) {
        Label(if (left.size > 1) "to do · ${left.size}" else "to do")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clickable { vm.toggleTodo(next.id) }.padding(top = 8.dp, bottom = 8.dp, end = 10.dp)
                    .semantics { contentDescription = "check off ${next.text}" },
            ) { CheckTile(false) }
            Text(next.text, color = White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun MiniFocus(vm: MonoViewModel, openFocus: () -> Unit) {
    val f = rememberFocus(vm)
    val start = rememberStartFocus(vm, openFocus)
    MonoCard(Modifier.clickable(enabled = f.running, onClick = openFocus)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(enabled = !f.running && !f.done) { vm.cycleMinutes() },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Label("focus")
                Text(f.time, color = White, fontSize = 24.sp, fontWeight = HeadWeight, maxLines = 1)
            }
            val (glyph, says) = when {
                f.running -> Glyphs.Stop to "stop"
                f.done -> Glyphs.Check to "ok"
                else -> Glyphs.Play to "start"
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(White)
                    .clickable(role = Role.Button) { if (f.running || f.done) vm.stopTimer() else start() }
                    .semantics { contentDescription = says },
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(glyph, Black, 20.dp, 2.6f) }
        }
    }
}
