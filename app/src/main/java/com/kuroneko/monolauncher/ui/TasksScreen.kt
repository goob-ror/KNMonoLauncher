package com.kuroneko.monolauncher.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.Device
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.ShizukuState
import com.kuroneko.monolauncher.ago
import com.kuroneko.monolauncher.duration
import com.kuroneko.monolauncher.gb
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TasksScreen(vm: MonoViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mem by remember { mutableStateOf(Device.memory(ctx)) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vm.tick) {
        vm.loadRecent()
        while (true) { mem = Device.memory(ctx); delay(2000) }
    }

    fun close(packages: List<String>, what: String) {
        scope.launch {
            val before = Device.memory(ctx).avail
            Device.closeBackground(ctx, packages)
            delay(800)
            mem = Device.memory(ctx)
            val freedMb = (mem.avail - before) / 1_048_576
            message = if (freedMb > 0) "$what · freed $freedMb mb" else "$what · nothing left to free"
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        PageHeader("tasks", back)

        Label("memory")
        Text("${gb(mem.used)} of ${gb(mem.total)} gb used", color = White, fontSize = 22.sp,
            fontWeight = FontWeight.Light, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).background(Faint)) {
            Box(Modifier.fillMaxWidth((mem.used.toFloat() / mem.total).coerceIn(0f, 1f)).height(3.dp).background(White))
        }
        Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("close background apps") {
                close(vm.recent.orEmpty().map { it.packageName }, "closed background apps")
            }
        }
        message?.let { Text(it, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        val canStop = vm.shizuku == ShizukuState.Ready
        if (canStop) {
            Text("shizuku on · \"stop\" force-stops an app", color = Faint, fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp))
        }

        Label("recently used · last 24h", Modifier.padding(top = 32.dp, bottom = 6.dp))
        val recent = vm.recent
        if (recent == null) {
            Text(
                "allow usage access to see your apps", color = Dim, fontSize = 15.sp,
                modifier = Modifier.clickable { Apps.start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(recent, key = { it.packageName }) { u ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(u.label, color = White, fontSize = 17.sp)
                            Text("${duration(u.foregroundMs)} on screen · ${ago(u.lastUsed)}", color = Dim, fontSize = 12.sp)
                        }
                        if (canStop) {
                            Text("stop", color = White, fontSize = 14.sp,
                                modifier = Modifier.clickable {
                                    vm.forceStop(u.packageName, u.label) { scope.launch { delay(800); mem = Device.memory(ctx) } }
                                }.padding(8.dp))
                        } else {
                            Text("close", color = White, fontSize = 14.sp,
                                modifier = Modifier.clickable { close(listOf(u.packageName), "closed ${u.label}") }.padding(8.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("info", color = Dim, fontSize = 14.sp,
                            modifier = Modifier.clickable { Apps.openInfo(ctx, u.packageName) }.padding(8.dp))
                    }
                }
            }
        }
    }
}
