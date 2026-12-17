package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.AppEntry
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.MAX_LABEL_LENGTH
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.ShizukuState
import com.kuroneko.monolauncher.letterIndex
import kotlinx.coroutines.launch

@Composable
fun DrawerScreen(vm: MonoViewModel, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<AppEntry?>(null) }
    var disabling by remember { mutableStateOf<AppEntry?>(null) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val list = remember(vm.apps, vm.hidden, query) {
        vm.apps.filter { it.packageName !in vm.hidden && (query.isBlank() || it.label.contains(query.trim(), ignoreCase = true)) }
    }
    val index = remember(list) { letterIndex(list.map { it.label }) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 8.dp)) {
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(color = White, fontSize = 30.sp, fontWeight = FontWeight.Light),
            cursorBrush = SolidColor(White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                list.firstOrNull()?.let { if (vm.open(ctx, it)) close() }
            }),
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp, end = 20.dp).focusRequester(focus),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) Text("search", color = Dim, fontSize = 30.sp, fontWeight = FontWeight.Light)
                    inner()
                }
            },
        )
        Row(Modifier.weight(1f)) {
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                items(list, key = { it.key }) { app ->
                    AppRow(app, vm, onRename = { renaming = app }, onDisable = { disabling = app }) {
                        if (vm.open(ctx, app)) close()
                    }
                }
            }
            if (query.isBlank() && index.size > 1) {
                LetterBar(index.keys.toList()) { letter ->
                    index[letter]?.let { scope.launch { listState.scrollToItem(it) } }
                }
            }
        }
    }

    renaming?.let { app -> RenameDialog(app, onDismiss = { renaming = null }) { vm.rename(app, it); renaming = null } }
    disabling?.let { app ->
        AlertDialog(
            onDismissRequest = { disabling = null },
            containerColor = Panel,
            title = { Text("disable ${app.label}?", color = White) },
            text = {
                Text("it stops running and disappears from the drawer. turn it back on any time in settings › disabled apps.",
                    color = Dim)
            },
            confirmButton = {
                TextButton(onClick = { vm.disableApp(app); disabling = null }) { Text("disable", color = White) }
            },
            dismissButton = { TextButton(onClick = { disabling = null }) { Text("cancel", color = Dim) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(app: AppEntry, vm: MonoViewModel, onRename: () -> Unit, onDisable: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(vertical = if (vm.iconMode == "off") 11.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (vm.iconMode != "off") {
                AppIcon(app, vm.iconMode, 32.dp)
                Spacer(Modifier.width(16.dp))
            }
            Text(app.label, color = White, fontSize = 20.sp)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val pinned = app.packageName in vm.favorites
            DropdownMenuItem(
                text = { Text(if (pinned) "unpin from home" else "pin to home") },
                onClick = { vm.toggleFavorite(app.packageName); menu = false },
            )
            DropdownMenuItem(text = { Text("rename") }, onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text("hide") }, onClick = { vm.setHidden(app.packageName, true); menu = false })
            val distracting = app.packageName in vm.distracting
            DropdownMenuItem(
                text = { Text(if (distracting) "not distracting" else "mark distracting") },
                onClick = { vm.toggleDistracting(app.packageName); menu = false },
            )
            if (vm.shizuku == ShizukuState.Ready) {
                DropdownMenuItem(text = { Text("force stop") }, onClick = { vm.forceStop(app.packageName, app.label); menu = false })
                DropdownMenuItem(text = { Text("disable") }, onClick = { menu = false; onDisable() })
            }
            DropdownMenuItem(text = { Text("app info") }, onClick = { Apps.openInfo(ctx, app.packageName); menu = false })
            DropdownMenuItem(text = { Text("uninstall") }, onClick = { Apps.uninstall(ctx, app.packageName); menu = false })
        }
    }
}

/** Vertical A–Z strip. Tap or drag along it to jump through the list. */
@Composable
private fun LetterBar(letters: List<Char>, onLetter: (Char) -> Unit) {
    var height by remember { mutableIntStateOf(1) }
    var active by remember { mutableStateOf<Char?>(null) }
    fun pick(y: Float) {
        val i = (y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val c = letters[i]
        if (c != active) { active = c; onLetter(c) }
    }
    Column(
        Modifier.fillMaxHeight().width(28.dp)
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(letters) { detectTapGestures { pick(it.y); active = null } }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { pick(it.y) },
                    onDragEnd = { active = null },
                    onDragCancel = { active = null },
                ) { change, _ -> pick(change.position.y) }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach {
            Text(it.toString(), fontSize = 11.sp, color = if (it == active) White else Dim)
        }
    }
}

@Composable
private fun RenameDialog(app: AppEntry, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(app.label) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("rename", color = White) },
        text = {
            Column {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_LABEL_LENGTH) },
                    singleLine = true,
                    textStyle = TextStyle(color = White, fontSize = 20.sp),
                    cursorBrush = SolidColor(White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Text("original: ${app.originalLabel} · leave empty to reset", color = Dim, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("save", color = White) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel", color = Dim) } },
    )
}
