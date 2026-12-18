package com.kuroneko.monolauncher.ui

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
import androidx.compose.foundation.horizontalScroll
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

@Composable
fun SettingsScreen(vm: MonoViewModel, openSetup: () -> Unit, openWidgets: () -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasUsage = remember(vm.tick) { Usage.hasAccess(ctx) }
    val hasTaskManager = remember(vm.tick) {
        ctx.packageManager.getLaunchIntentForPackage(TASK_MANAGER_PACKAGE) != null
    }
    var crashTick by remember { mutableIntStateOf(0) }
    val crashLog = remember(vm.tick, crashTick) { CrashLog.read(ctx) }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.pickWallpaper(uri)
    }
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

    Column(
        Modifier.fillMaxSize().alpha(if (vm.previewWall) 0.08f else 1f)
            .padding(horizontal = 28.dp).verticalScroll(rememberScrollState()),
    ) {
        PageHeader("settings", back)

        Label("home", Modifier.padding(bottom = 4.dp))
        LinkRow("widgets", "${vm.layout.size} on home \u203a", openWidgets)

        Label("screen-time goal", Modifier.padding(top = 28.dp, bottom = 0.dp))
        ChoiceRow(GOAL_OPTIONS.map(::goalLabel), goalLabel(vm.goalMinutes)) { label ->
            GOAL_OPTIONS.firstOrNull { goalLabel(it) == label }?.let { vm.updateGoal(it) }
        }
        Text("you get one reminder the day you pass it", color = Faint, fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp))

        Label("focus mode", Modifier.padding(top = 28.dp, bottom = 4.dp))
        val distractingApps = vm.apps.filter { it.packageName in vm.distracting }
        if (distractingApps.isEmpty()) {
            Text("hold an app in the drawer › mark distracting. during a focus session it asks before opening.",
                color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        distractingApps.forEach { app ->
            LinkRow(app.label, "remove") { vm.toggleDistracting(app.packageName) }
        }

        Label("shizuku · no root needed", Modifier.padding(top = 28.dp, bottom = 4.dp))
        when (vm.shizuku) {
            ShizukuState.NotInstalled -> LinkRow("install Shizuku", "not installed") { Shell.openShizuku(ctx) }
            ShizukuState.NotRunning -> LinkRow("start Shizuku", "not running") { Shell.openShizuku(ctx) }
            ShizukuState.NoPermission -> LinkRow("allow KN to use Shizuku", "ask") { vm.requestShizuku() }
            ShizukuState.Ready -> LinkRow("Shizuku", "ready") {}
        }
        Text("lets KN force-stop and disable apps and lock the screen. after a restart, open Shizuku and start it again.",
            color = Faint, fontSize = 12.sp, lineHeight = 17.sp)
        SwitchRow("double-tap home to lock", vm.doubleTapLock) { vm.updateDoubleTapLock(!vm.doubleTapLock) }

        if (vm.disabledApps.isNotEmpty()) {
            Label("disabled apps", Modifier.padding(top = 28.dp, bottom = 4.dp))
            vm.disabledApps.forEach { (pkg, label) ->
                LinkRow(label, "enable") {
                    if (vm.shizuku == ShizukuState.Ready) vm.enableApp(pkg) else toast("start Shizuku first")
                }
            }
        }

        Label("look", Modifier.padding(top = 28.dp, bottom = 10.dp))
        Text("font", color = White, fontSize = 17.sp)
        ChoiceRow(FONTS, vm.font) { vm.updateFont(it) }
        Text("text size", color = White, fontSize = 17.sp, modifier = Modifier.padding(top = 16.dp))
        ChoiceRow(TEXT_SIZES, vm.textSize) { vm.updateTextSize(it) }
        SwitchRow("open keyboard in app list", vm.autoKeyboard) { vm.updateAutoKeyboard(!vm.autoKeyboard) }
        Text("app icons", color = White, fontSize = 17.sp, modifier = Modifier.padding(top = 16.dp))
        ChoiceRow(ICON_MODES, vm.iconMode) { vm.updateIconMode(it) }
        Text("mono shows icons in black & white", color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        Text("wallpaper", color = White, fontSize = 17.sp, modifier = Modifier.padding(top = 16.dp))
        ChoiceRow(WALLPAPER_MODES, vm.wallpaper) { mode ->
            if (mode == "image" && !Wallpaper.hasImage(ctx)) {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } else vm.updateWallpaper(mode)
        }
        if (vm.wallpaper == "image") {
            LinkRow("choose another picture", null) {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
        if (vm.wallpaper != "black") {
            Text("darken wallpaper", color = White, fontSize = 17.sp, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(DIM_LEVELS.map { "$it%" }, "${vm.wallDim}%") { label ->
                label.removeSuffix("%").toIntOrNull()?.let { vm.updateWallDim(it) }
            }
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
            color = Faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp),
        )

        Label("gestures", Modifier.padding(top = 28.dp, bottom = 4.dp))
        Text("swipe up or right-to-left on home: open apps\nswipe left-to-right on home: settings\nswipe down on home: notifications\nhold an empty spot on home: edit widgets\ndouble-tap home: lock (with Shizuku)\nhold an app: pin, rename, hide, distracting",
            color = Dim, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 8.dp))

        Label("setup", Modifier.padding(top = 28.dp, bottom = 4.dp))
        LinkRow("first-time setup", "open", openSetup)
        LinkRow("make KN your home screen", null) {
            Apps.start(ctx, Intent(Settings.ACTION_HOME_SETTINGS))
        }
        LinkRow("usage access", if (hasUsage) "on" else "off") {
            Apps.start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        LinkRow("KN Task Manager", if (hasTaskManager) "installed" else "not installed") {
            if (!Apps.openTaskManager(ctx)) toast("KN Task Manager isn't installed yet")
        }
        LinkRow("uninstall KN", "›") { vm.openPage = Screen.Uninstall }

        Label("hidden apps", Modifier.padding(top = 28.dp, bottom = 4.dp))
        val hiddenApps = vm.apps.filter { it.packageName in vm.hidden }
        if (hiddenApps.isEmpty()) {
            Text("none · hold an app in the drawer to hide it", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        hiddenApps.forEach { app ->
            LinkRow(app.label, "unhide") { vm.setHidden(app.packageName, false) }
        }

        Label("backup", Modifier.padding(top = 28.dp, bottom = 4.dp))
        LinkRow("export settings & to-dos", null) {
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exportLauncher.launch("kn-mono-backup-$day.json")
        }
        LinkRow("restore from file", null) {
            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        Text("the backup file contains your to-dos, habits, note and app list settings", color = Faint, fontSize = 12.sp)

        Label("about", Modifier.padding(top = 28.dp, bottom = 4.dp))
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
        Spacer(Modifier.padding(bottom = 32.dp))
    }
}

@Composable
private fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { Pill(it, selected = it == selected) { onSelect(it) } }
    }
}

@Composable
private fun SwitchRow(name: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = White, fontSize = 17.sp)
        Spacer(Modifier.weight(1f))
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
internal fun LinkRow(title: String, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = White, fontSize = 17.sp)
        Spacer(Modifier.weight(1f))
        if (value != null) Text(value, color = Dim, fontSize = 15.sp)
    }
}
