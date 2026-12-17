package com.kuroneko.monolauncher.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.MonoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Safe uninstall. Android's own "uninstall?" question opens while KN is still in front (Android won't
 * let a hidden app open it). When the user confirms, Android removes KN and makes the phone's own
 * launcher the home screen again by itself; when they cancel, nothing changes.
 */
@Composable
fun UninstallScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    val target = remember { Apps.systemHome(ctx)?.second } ?: "your phone's home app"
    val isHome = remember(vm.tick) { isDefaultHome(ctx) }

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

    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp).verticalScroll(rememberScrollState())) {
        PageHeader("uninstall KN", back)
        Text(
            "your phone is never left without a home screen: when KN is removed, Android switches back to " +
                "$target by itself.",
            color = Dim, fontSize = 15.sp, lineHeight = 22.sp,
        )

        Label("1 · back up · optional", Modifier.padding(top = 28.dp, bottom = 4.dp))
        LinkRow("export settings & to-dos", null) {
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            exportLauncher.launch("kn-mono-backup-$day.json")
        }
        Text("restore it later from settings › backup if you reinstall KN", color = Faint, fontSize = 12.sp)

        Label("2 · uninstall", Modifier.padding(top = 28.dp, bottom = 12.dp))
        Pill("uninstall KN") { Apps.uninstall(ctx, ctx.packageName) }
        Text(
            "android asks “uninstall?”. OK removes KN and gives the home screen back to $target. " +
                "cancel changes nothing.",
            color = Faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 14.dp),
        )

        Label("or just switch home screens", Modifier.padding(top = 28.dp, bottom = 4.dp))
        LinkRow(if (isHome) "use $target as home, keep KN" else "make KN your home screen", null) {
            Apps.start(ctx, Intent(Settings.ACTION_HOME_SETTINGS))
        }
        Text(
            if (isHome) "KN stays installed and you can switch back any time." else "KN isn't your home screen right now.",
            color = Faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 32.dp),
        )
    }
}
