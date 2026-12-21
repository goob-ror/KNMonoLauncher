package com.kuroneko.monolauncher.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import com.kuroneko.monolauncher.LOCK_LOOKS
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.TodoCalendar
import androidx.compose.runtime.LaunchedEffect
import com.kuroneko.monolauncher.BuildConfig
import com.kuroneko.monolauncher.CrashLog
import com.kuroneko.monolauncher.FONTS
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.Screen
import com.kuroneko.monolauncher.TASK_MANAGER_PACKAGE
import com.kuroneko.monolauncher.TEXT_SIZES
import com.kuroneko.monolauncher.Usage
import com.kuroneko.monolauncher.DIM_LEVELS
import com.kuroneko.monolauncher.GOAL_OPTIONS
import com.kuroneko.monolauncher.ICON_MODES
import com.kuroneko.monolauncher.WALLPAPER_MODES
import com.kuroneko.monolauncher.Wallpaper
import com.kuroneko.monolauncher.Shell
import com.kuroneko.monolauncher.ShizukuState
import com.kuroneko.monolauncher.goalLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Main settings page: a few rows that open the other pages. */
@Composable
fun SettingsScreen(vm: MonoViewModel, go: (Screen) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val hiddenCount = vm.apps.count { it.packageName in vm.hidden }
    Page("settings", back) {
        Section("home") {
            LinkRow("widgets", "${vm.layout.size} on your home", chevron = true) { go(Screen.Widgets) }
            LinkRow("look", "${vm.font}, ${if (vm.iconMode == "off") "no icons" else "${vm.iconMode} icons"}", chevron = true) {
                go(Screen.Look)
            }
            LinkRow("to-dos in Google Calendar", if (vm.todoCalendar != 0L) "on" else "off", chevron = true) { go(Screen.Todos) }
            LinkRow("swipes", "apps, settings", chevron = true) { go(Screen.Swipes) }
        }
        Section("launcher") {
            LinkRow("hidden apps", if (hiddenCount == 0) "none" else "$hiddenCount", chevron = true) { go(Screen.Hidden) }
            LinkRow("first-time setup", if (remember(vm.tick) { isDefaultHome(ctx) }) "done" else "to do", chevron = true) {
                go(Screen.Setup)
            }
            LinkRow("back up and restore", "", chevron = true) { go(Screen.Backup) }
            LinkRow("more", "focus, goal, Shizuku", chevron = true) { go(Screen.More) }
        }
    }
}

/** The optional link between to-dos and a calendar on the phone. */
@Composable
fun TodosScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (TodoCalendar.hasAccess(ctx)) vm.linkTodos()
        else Toast.makeText(ctx, "KN needs calendar access for this", Toast.LENGTH_SHORT).show()
    }
    val on = vm.todoCalendar != 0L
    val access = remember(vm.tick, on) { TodoCalendar.hasAccess(ctx) }
    LaunchedEffect(vm.tick, access) { if (access) vm.loadCalendars() }
    Page("to-dos", back) {
        SwitchRow("show in my calendar", on) {
            when {
                on -> vm.useCalendar(0)
                access -> vm.linkTodos()
                else -> ask.launch(TodoCalendar.PERMISSIONS)
            }
        }
        if (on && !access) LinkRow("calendar access", "allow", chevron = true) { ask.launch(TodoCalendar.PERMISSIONS) }
        if (on && access) {
            Section("which calendar") {
                vm.calendars.forEach { c ->
                    LinkRow(c.name.ifEmpty { c.account }, when {
                        c.id == vm.todoCalendar -> "in use"
                        c.google -> c.account.takeIf { it != c.name }
                        else -> "not Google"
                    }) { vm.useCalendar(c.id) }
                }
            }
            if (vm.calendars.none { it.id == vm.todoCalendar }) Note("the calendar you picked isn't on this phone anymore. pick another one.")
            else if (vm.calendars.none { it.google }) Note("there's no Google calendar on this phone yet. add your Google account in the phone's settings.")
        }
        Section("how it works") {
            Note("each to-do becomes an all-day entry. checking it off adds a \u2713, and open ones move along to the next day.")
            Note("rename it or move it to another day in Google Calendar and KN follows. deleting it in KN, or turning this off, takes the entry out.")
            Note("your phone does the syncing with Google. KN itself still has no internet access, which is also why it can't use Google Tasks.")
        }
    }
}

/** Font, icons, text size and wallpaper. */
@Composable
fun LookScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.pickWallpaper(uri)
    }
    Page("look", back, Modifier.alpha(if (vm.previewWall) 0.08f else 1f)) {
        Section("font") {
            // Each choice is written in its own font.
            Segments(FONTS, vm.font, { vm.updateFont(it) }) { name ->
                val family = fontFamily(name)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("10:24", fontFamily = family, fontWeight = HeadWeight, fontSize = 24.sp, lineHeight = 28.sp)
                    Text(name, fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 18.sp)
                }
            }
        }
        Section("app icons") {
            Segments(ICON_MODES, vm.iconMode, { vm.updateIconMode(it) })
            Note("mono shows icons in black & white")
        }
        Section("text size") { Segments(TEXT_SIZES, vm.textSize, { vm.updateTextSize(it) }) }
        Section("wallpaper") {
            Segments(WALLPAPER_MODES, vm.wallpaper, { mode ->
                if (mode == "image" && !Wallpaper.hasImage(ctx)) {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } else vm.updateWallpaper(mode)
            })
            if (vm.wallpaper == "image") {
                LinkRow("choose another picture", null) {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            if (vm.wallpaper != "black") {
                Text("darken wallpaper", color = White, fontSize = 17.sp, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                Segments(DIM_LEVELS.map { "$it%" }, "${vm.wallDim}%", { label ->
                    label.removeSuffix("%").toIntOrNull()?.let { vm.updateWallDim(it) }
                })
                // Press and hold: hide this page and show the wallpaper exactly as home will.
                Text(
                    "hold to preview", color = White, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp)
                        .border(1.dp, White, RoundedCornerShape(50))
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = {
                                vm.previewWall = true
                                try { tryAwaitRelease() } finally { vm.previewWall = false }
                            })
                        }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
            if (vm.wallpaper == "image") {
                SwitchRow("black & white picture", vm.wallGray) { vm.updateWallGray(!vm.wallGray) }
            }
            Text(
                when (vm.wallpaper) {
                    "phone" -> "shows your phone's wallpaper behind KN, darkened as set above. pages other than home are a bit darker so text stays easy to read."
                    "image" -> "your picture is copied into KN's own storage, scaled to the screen. it isn't in backups."
                    else -> "pure black: easiest on the eyes and the battery on an AMOLED screen."
                },
                color = Dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        PhoneWallSection(vm)
    }
}

/** The phone's own lock screen and home wallpapers in KN's look. */
@Composable
private fun PhoneWallSection(vm: MonoViewModel) {
    val ctx = LocalContext.current
    // Replacing the phone's wallpaper can't be undone (KN can't read the old one), so ask once each.
    var asking by remember { mutableStateOf<String?>(null) }
    asking?.let { which ->
        AlertDialog(
            onDismissRequest = { asking = null },
            containerColor = Panel,
            title = { Text("use KN's look on the $which?", color = White) },
            text = {
                Text("this replaces your phone's $which wallpaper. KN can't keep a copy of the one you have now, so to get it back later, set it again from your gallery.",
                    color = Dim, fontSize = 15.sp, lineHeight = 20.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (which == "lock screen") vm.updatePhoneWall(lock = true) else vm.updatePhoneWall(home = true)
                    asking = null
                }) { Text("replace", color = White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("cancel", color = White) } },
        )
    }
    Section("phone wallpaper") {
        Text(
            "the lock screen and the recents screen belong to your phone, so KN colors them through the phone's own wallpaper.",
            color = Dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 4.dp),
        )
        SwitchRow("lock screen", vm.lockWall) { if (vm.lockWall) vm.updatePhoneWall(lock = false) else asking = "lock screen" }
        if (vm.lockWall) {
            val hasPicture = Wallpaper.hasImage(ctx)
            Segments(LOCK_LOOKS, vm.lockLook, { vm.updatePhoneWall(look = it) })
            Text(
                when {
                    vm.lockLook == "picture" -> "your picture from wallpaper above, darkened and black & white as set there."
                    hasPicture -> "pure black. picture uses the one you chose for wallpaper above."
                    else -> "pure black. to use a picture, choose one under wallpaper > image first."
                },
                color = Dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        SwitchRow("home screen, for recents", vm.homeWall) { if (vm.homeWall) vm.updatePhoneWall(home = false) else asking = "home screen" }
        Text(
            "pure black, which recents shows behind your open apps. turning either one off sets the phone's standard wallpaper.",
            color = Dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun SwipesScreen(vm: MonoViewModel, back: () -> Unit) {
    Page("swipes", back) {
        Section("on home") {
            InfoRow("right to left", "all apps")
            InfoRow("left to right", "settings")
            InfoRow("up, at the end of home", "all apps")
            InfoRow("down", "notifications")
            InfoRow("hold and drag anything", "move it")
            InfoRow("hold and let go", "size, remove")
            InfoRow("hold an empty spot", "widgets")
        }
        Section("lock") {
            SwitchRow("double-tap home to lock", vm.doubleTapLock) { vm.updateDoubleTapLock(!vm.doubleTapLock) }
            Note("needs Shizuku, set up in settings \u203a more")
        }
        Section("in the app list") {
            InfoRow("left to right", "back home")
            InfoRow("hold an app", "pin, rename, hide")
            SwitchRow("open the keyboard right away", vm.autoKeyboard) { vm.updateAutoKeyboard(!vm.autoKeyboard) }
        }
    }
}

@Composable
fun HiddenScreen(vm: MonoViewModel, back: () -> Unit) {
    Page("hidden apps", back) {
        val hiddenApps = vm.apps.filter { it.packageName in vm.hidden }
        if (hiddenApps.isEmpty()) {
            Text("none · hold an app in the app list to hide it", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        hiddenApps.forEach { app ->
            LinkRow(app.label, "unhide") { vm.setHidden(app.packageName, false) }
        }
    }
}

@Composable
fun BackupScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray()) } != null
                } catch (e: Exception) { false }
            }
            toast(if (ok) "backup saved" else "couldn't save backup")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { s ->
                        // Backups are small; refuse anything over 1 MB.
                        val bytes = s.readBytes()
                        if (bytes.size > 1_000_000) null else String(bytes)
                    }
                } catch (e: Exception) { null }
            }
            val ok = text != null && vm.importJson(text)
            toast(if (ok) "backup restored" else "not a KN Mono Launcher backup")
        }
    }

    Page("backup", back) {
        LinkRow("export settings & to-dos", null) {
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exportLauncher.launch("kn-mono-backup-$day.json")
        }
        LinkRow("restore from file", null) {
            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        Text("the backup file contains your to-dos, habits, note and app list settings", color = Dim, fontSize = 14.sp)
    }
}

/** Everything that rarely changes: goal, focus mode, Shizuku, other pages and about. */
@Composable
fun MoreScreen(vm: MonoViewModel, go: (Screen) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val hasUsage = remember(vm.tick) { Usage.hasAccess(ctx) }
    val hasTaskManager = remember(vm.tick) {
        ctx.packageManager.getLaunchIntentForPackage(TASK_MANAGER_PACKAGE) != null
    }
    var crashTick by remember { mutableIntStateOf(0) }
    val crashLog = remember(vm.tick, crashTick) { CrashLog.read(ctx) }
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    Page("more", back) {
        Section("screen-time goal") {
            Segments(GOAL_OPTIONS.map(::goalLabel), goalLabel(vm.goalMinutes), { label ->
                GOAL_OPTIONS.firstOrNull { goalLabel(it) == label }?.let { vm.updateGoal(it) }
            })
            Note("you get one reminder the day you pass it")
        }

        Label("focus mode", Modifier.padding(top = 24.dp, bottom = 4.dp))
        val distractingApps = vm.apps.filter { it.packageName in vm.distracting }
        if (distractingApps.isEmpty()) {
            Text("hold an app in the app list › mark distracting. during a focus session it asks before opening.",
                color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        distractingApps.forEach { app ->
            LinkRow(app.label, "remove") { vm.toggleDistracting(app.packageName) }
        }

        Label("Shizuku, no root needed", Modifier.padding(top = 24.dp, bottom = 4.dp))
        when (vm.shizuku) {
            ShizukuState.NotInstalled -> LinkRow("install Shizuku", "not installed") { Shell.openShizuku(ctx) }
            ShizukuState.NotRunning -> LinkRow("start Shizuku", "not running") { Shell.openShizuku(ctx) }
            ShizukuState.NoPermission -> LinkRow("allow KN to use Shizuku", "ask") { vm.requestShizuku() }
            ShizukuState.Ready -> LinkRow("Shizuku", "ready") {}
        }
        Text("lets KN force-stop and disable apps and lock the screen. after a restart, open Shizuku and start it again.",
            color = Dim, fontSize = 14.sp, lineHeight = 19.sp)

        if (vm.disabledApps.isNotEmpty()) {
            Label("disabled apps", Modifier.padding(top = 28.dp, bottom = 4.dp))
            vm.disabledApps.forEach { (pkg, label) ->
                LinkRow(label, "enable") {
                    if (vm.shizuku == ShizukuState.Ready) vm.enableApp(pkg) else toast("start Shizuku first")
                }
            }
        }

        Section("phone") {
            LinkRow("recent apps and memory", "tasks", chevron = true) { go(Screen.Tasks) }
            LinkRow("make KN your home screen", null) { Apps.start(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) }
            LinkRow("usage access", if (hasUsage) "on" else "off") {
                Apps.start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            LinkRow("KN Task Manager", if (hasTaskManager) "installed" else "not installed") {
                if (!Apps.openTaskManager(ctx)) toast("KN Task Manager isn't installed yet")
            }
        }

        Label("about", Modifier.padding(top = 24.dp, bottom = 4.dp))
        LinkRow("version", BuildConfig.VERSION_NAME) {}
        if (crashLog.isEmpty()) {
            LinkRow("crash log", "empty") {}
        } else {
            LinkRow("crash log", "share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "KN Mono Launcher crash log")
                    .putExtra(Intent.EXTRA_TEXT, crashLog.takeLast(50_000))
                Apps.start(ctx, Intent.createChooser(send, "share crash log"))
            }
            LinkRow("clear crash log", null) { CrashLog.clear(ctx); crashTick++ }
        }
        LinkRow("uninstall KN", "", chevron = true) { go(Screen.Uninstall) }
    }
}

// ---------- Building blocks ----------

@Composable
private fun Page(title: String, back: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(horizontal = 24.dp).verticalScroll(rememberScrollState())) {
        PageHeader(title, back)
        content()
        Spacer(Modifier.padding(bottom = 32.dp))
    }
}

@Composable
private fun Section(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 18.dp)) {
        Label(label, Modifier.padding(bottom = 6.dp))
        content()
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = Dim, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun InfoRow(what: String, does: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(what, color = White, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Text(does, color = Dim, fontSize = 15.sp, modifier = Modifier.align(Alignment.CenterVertically))
    }
}

@Composable
private fun SwitchRow(name: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = White, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Black, checkedTrackColor = White, checkedBorderColor = White,
                uncheckedThumbColor = Dim, uncheckedTrackColor = Black, uncheckedBorderColor = Dim,
            ),
        )
    }
}

@Composable
internal fun LinkRow(title: String, value: String?, chevron: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 50.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = White, fontSize = 18.sp, modifier = Modifier.weight(1f))
        if (!value.isNullOrEmpty()) {
            Text(value, color = Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp))
        }
        if (chevron) GlyphIcon(Glyphs.Right, Dim, 16.dp, 2.4f)
    }
}
