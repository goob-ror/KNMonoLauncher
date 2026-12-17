package com.kuroneko.monolauncher.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.CalendarEvents
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.Shell
import com.kuroneko.monolauncher.ShizukuState
import com.kuroneko.monolauncher.Usage

/** Is KN the phone's default home app? */
fun isDefaultHome(ctx: Context): Boolean {
    val rm = ctx.getSystemService(RoleManager::class.java)
    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    @Suppress("DEPRECATION")
    return ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName == ctx.packageName
}

private fun notificationsOn(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33)
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    else ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

/** Is the phone's own theme dark (One UI dark mode)? */
private fun darkModeOn(ctx: Context): Boolean =
    (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

private fun exactAlarmsOn(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/**
 * First-run setup: asks for each permission KN uses, one tap each, and to make KN the default
 * home app. Status is re-read every time the launcher comes back (e.g. from a Settings page).
 */
@Composable
fun SetupScreen(vm: MonoViewModel, done: () -> Unit) {
    val ctx = LocalContext.current
    val recheck = remember { mutableIntStateOf(0) }
    val key = vm.tick to recheck.intValue
    val home = remember(key) { isDefaultHome(ctx) }
    val notify = remember(key) { notificationsOn(ctx) }
    val usage = remember(key) { Usage.hasAccess(ctx) }
    val calendar = remember(key) { CalendarEvents.hasAccess(ctx) }
    val alarms = remember(key) { exactAlarmsOn(ctx) }
    val dark = remember(key) { darkModeOn(ctx) }

    val openHomeSettings = { Apps.start(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) }
    // System "set as default home app" dialog. If the phone won't show it (e.g. denied twice before),
    // fall back to the Default apps > Home app page.
    val askHome = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        recheck.intValue++
        if (!isDefaultHome(ctx)) openHomeSettings()
    }
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        recheck.intValue++
        vm.loadEvents()
    }
    val askOne = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        recheck.intValue++
        vm.loadEvents()
        // Android stops showing the dialog after two "don't allow"s; send them to the app's page instead.
        if (!granted) Apps.start(ctx, appDetails(ctx))
    }

    fun requestHome() {
        val rm = ctx.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
            try { askHome.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)); return } catch (e: Exception) { }
        }
        openHomeSettings()
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) askOne.launch(Manifest.permission.POST_NOTIFICATIONS)
        else Apps.start(
            ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
        )
    }

    fun allowBasics() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33 && !notify) add(Manifest.permission.POST_NOTIFICATIONS)
            if (!calendar) add(Manifest.permission.READ_CALENDAR)
        }
        if (wanted.isNotEmpty()) askPermissions.launch(wanted.toTypedArray())
        else if (!notify) requestNotifications()
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp).verticalScroll(rememberScrollState()),
    ) {
        Text("welcome to KN", color = White, fontSize = 34.sp, fontWeight = FontWeight.Light,
            modifier = Modifier.padding(top = 40.dp))
        Text("a quiet black & white home screen. a few things to set up first; tap each one.",
            color = Dim, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp, bottom = 28.dp))

        Label("home screen", Modifier.padding(bottom = 4.dp))
        Step(
            "make KN your home screen",
            "so the home button opens KN instead of your old home screen",
            home, required = true, onClick = ::requestHome,
        )

        Step(
            "phone dark mode",
            "makes your phone's settings, keyboard and notification panel black to match KN",
            dark, required = false, todoText = "turn on",
        ) {
            // One UI keeps the Dark mode switch at the top of Settings > Display.
            Apps.start(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS))
        }

        Label("permissions", Modifier.padding(top = 24.dp, bottom = 4.dp))
        Step("notifications", "focus timer done, screen-time goal reminder", notify, required = true,
            onClick = ::requestNotifications)
        Step("usage access", "screen time widget and the tasks page", usage, required = true) {
            Apps.start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Step("alarms & reminders", "focus timer ends exactly on time, even when locked", alarms, required = false) {
                Apps.start(ctx, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
            }
        }
        Step("calendar", "shows today's events on home (read only)", calendar, required = false) {
            askOne.launch(Manifest.permission.READ_CALENDAR)
        }
        if (!notify || !calendar) {
            Row(Modifier.padding(top = 12.dp)) { Pill("allow notifications & calendar") { allowBasics() } }
        }

        Label("optional · power features", Modifier.padding(top = 24.dp, bottom = 4.dp))
        Step(
            "Shizuku",
            "force stop, disable apps, double-tap to lock. no root",
            vm.shizuku == ShizukuState.Ready, required = false,
            doneText = "ready",
            todoText = when (vm.shizuku) {
                ShizukuState.NotInstalled -> "install"
                ShizukuState.NotRunning -> "start"
                else -> "allow"
            },
        ) {
            if (vm.shizuku == ShizukuState.NoPermission) vm.requestShizuku() else Shell.openShizuku(ctx)
        }

        Spacer(Modifier.height(32.dp))
        val missing = !home || !notify || !usage
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (missing) "finish later" else "start using KN", selected = !missing, onClick = done)
        }
        Text(
            if (missing) "you can come back here any time: settings › first-time setup"
            else "all set. swipe left for apps, right for settings, down for notifications. hold an empty spot to change widgets.",
            color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp, bottom = 40.dp),
        )
    }
}

private fun appDetails(ctx: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

@Composable
private fun Step(
    title: String,
    why: String,
    ok: Boolean,
    required: Boolean,
    doneText: String = "on",
    todoText: String = "allow",
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !ok, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title + if (required) "" else "  · optional", color = if (ok) Dim else White, fontSize = 17.sp)
            Text(why, color = Dim, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.padding(start = 12.dp))
        if (ok) Text("✓ $doneText", color = Dim, fontSize = 14.sp)
        else Pill(todoText, onClick = onClick)
    }
}
