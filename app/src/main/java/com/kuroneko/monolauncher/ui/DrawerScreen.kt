package com.kuroneko.monolauncher.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.AppEntry
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.MAX_LABEL_LENGTH
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.Screen
import com.kuroneko.monolauncher.ShizukuState
import com.kuroneko.monolauncher.letterAtRow
import com.kuroneko.monolauncher.headingPositions
import com.kuroneko.monolauncher.letterSections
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
    // Without a search the list is grouped under letter headings; the bar on the right follows along.
    val grouped = query.isBlank()
    val sections = remember(list) { letterSections(list) { it.label } }
    val headings = remember(sections) { headingPositions(sections) }
    val current by remember(headings) { derivedStateOf { letterAtRow(listState.firstVisibleItemIndex, headings) } }
    var dragging by remember { mutableStateOf<Char?>(null) }
    // The letter last picked on the bar stays lit (even near the end, where the list can't scroll that
    // letter to the top) until you scroll the list yourself.
    var picked by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) picked = null }
    }
    // The keyboard only opens by itself if turned on in Settings; otherwise tap "search".
    LaunchedEffect(Unit) { if (vm.autoKeyboard) focus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = White, fontSize = 18.sp),
                cursorBrush = SolidColor(White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    list.firstOrNull()?.let { if (vm.open(ctx, it)) close() }
                }),
                modifier = Modifier.weight(1f).focusRequester(focus),
                decorationBox = { inner ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).background(Panel, RoundedCornerShape(26.dp))
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlyphIcon(Glyphs.Search, Dim, 20.dp, 2.5f)
                        Box(Modifier.padding(start = 12.dp).weight(1f)) {
                            if (query.isEmpty()) Text("search apps", color = Dim, fontSize = 18.sp)
                            inner()
                        }
                    }
                },
            )
            BackText(close)
        }
        Row(Modifier.weight(1f)) {
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (grouped) {
                        sections.forEach { (letter, apps) ->
                            item(key = "heading-$letter") { LetterHeading(letter) }
                            items(apps, key = { it.key }) { app ->
                                AppRow(app, vm, onRename = { renaming = app }, onDisable = { disabling = app }) {
                                    if (vm.open(ctx, app)) close()
                                }
                            }
                        }
                    } else {
                        items(list, key = { it.key }) { app ->
                            AppRow(app, vm, onRename = { renaming = app }, onDisable = { disabling = app }) {
                                if (vm.open(ctx, app)) close()
                            }
                        }
                    }
                }
                // Big letter in the middle while dragging along the bar, so you can see where you are.
                dragging?.let { c ->
                    Box(
                        Modifier.align(Alignment.Center).size(88.dp).background(White, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(c.toString(), color = Black, fontSize = 44.sp, fontWeight = HeadWeight, style = CenteredGlyph)
                    }
                }
            }
            if (grouped && headings.size > 1) {
                LetterBar(
                    headings.keys.toList(), highlighted = dragging ?: picked ?: current,
                    onDragging = { dragging = it },
                ) { letter -> picked = letter; headings[letter]?.let { scope.launch { listState.scrollToItem(it) } } }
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
                .padding(vertical = if (vm.iconMode == "off") 13.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (vm.iconMode != "off") {
                AppIcon(app, vm.iconMode, 40.dp)
                Spacer(Modifier.width(16.dp))
            }
            Text(app.label, color = White, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (app.packageName == ctx.packageName) {
                // KN itself: settings, pin, and the safe uninstall (gives home back first).
                DropdownMenuItem(text = { Text("settings") }, onClick = { vm.openPage = Screen.Settings; menu = false })
                val pinnedSelf = app.packageName in vm.favorites
                DropdownMenuItem(
                    text = { Text(if (pinnedSelf) "unpin from home" else "pin to home") },
                    onClick = { vm.toggleFavorite(app.packageName); menu = false },
                )
                DropdownMenuItem(text = { Text("rename") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("uninstall KN") }, onClick = { vm.openPage = Screen.Uninstall; menu = false })
                return@DropdownMenu
            }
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

/** Text style without the font's extra top/bottom padding, so a letter sits in the true middle of a circle. */
private val CenteredGlyph = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

/** Small letter above each group of apps. */
@Composable
private fun LetterHeading(letter: Char) {
    Text(
        letter.toString(), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
    )
}

/**
 * Vertical A–Z strip. Tap or drag along it to jump through the list. [highlighted] is the letter
 * you're on (shown in a filled circle); [onDragging] reports the letter under the finger, or null.
 */
@Composable
private fun LetterBar(
    letters: List<Char>, highlighted: Char?, onDragging: (Char?) -> Unit, onLetter: (Char) -> Unit,
) {
    var height by remember { mutableIntStateOf(1) }
    var active by remember { mutableStateOf<Char?>(null) }
    fun pick(y: Float) {
        val i = (y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
        val c = letters[i]
        if (c != active) { active = c; onDragging(c); onLetter(c) }
    }
    fun release() { active = null; onDragging(null) }
    Column(
        Modifier.fillMaxHeight().width(28.dp)
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(letters) { detectTapGestures { pick(it.y); release() } }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { pick(it.y) },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, _ -> pick(change.position.y) }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach {
            val on = it == highlighted
            Box(
                Modifier.size(20.dp).then(if (on) Modifier.background(White, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    it.toString(), fontSize = 13.sp, style = CenteredGlyph,
                    color = if (on) Black else Dim,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                )
            }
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
                    textStyle = LocalTextStyle.current.copy(color = White, fontSize = 20.sp),
                    cursorBrush = SolidColor(White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Text("original: ${app.originalLabel} · leave empty to reset", color = Dim, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("save", color = White) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel", color = Dim) } },
    )
}
