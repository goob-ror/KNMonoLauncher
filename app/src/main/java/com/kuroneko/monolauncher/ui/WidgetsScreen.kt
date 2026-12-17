package com.kuroneko.monolauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuroneko.monolauncher.DEFAULT_LAYOUT
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.WIDGET_CATALOG
import com.kuroneko.monolauncher.WidgetInfo
import com.kuroneko.monolauncher.widgetInfo

/**
 * Home widget editor: the widgets on home in order (move up / down, remove) and the ones you can
 * add, each saying what it uses. Opened from settings or by holding an empty spot on home.
 */
@Composable
fun WidgetsScreen(vm: MonoViewModel, back: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp).verticalScroll(rememberScrollState())) {
        PageHeader("widgets", back)

        Label("on your home · top to bottom", Modifier.padding(bottom = 4.dp))
        if (vm.layout.isEmpty()) {
            Text("nothing yet · add some below", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        vm.layout.forEachIndexed { i, key ->
            val w = widgetInfo(key)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w.name, color = White, fontSize = 17.sp)
                    Text(w.about, color = Dim, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Arrow("↑", enabled = i > 0) { vm.moveWidget(key, -1) }
                Arrow("↓", enabled = i < vm.layout.lastIndex) { vm.moveWidget(key, 1) }
                Text("remove", color = Dim, fontSize = 14.sp,
                    modifier = Modifier.clickable { vm.removeWidget(key) }.padding(start = 10.dp, top = 8.dp, bottom = 8.dp))
            }
        }

        val available = WIDGET_CATALOG.filter { it.key !in vm.layout }
        Label("add a widget", Modifier.padding(top = 28.dp, bottom = 4.dp))
        if (available.isEmpty()) {
            Text("every widget is on your home", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        available.forEach { w -> AddRow(w) { vm.addWidget(w.key) } }

        if (vm.layout != DEFAULT_LAYOUT) {
            Text("reset to the default layout", color = Dim, fontSize = 14.sp,
                modifier = Modifier.padding(top = 28.dp).clickable { vm.resetLayout() }.padding(vertical = 8.dp))
        }
        Text("tip: hold an empty spot on home to open this page", color = Faint, fontSize = 12.sp,
            modifier = Modifier.padding(top = 16.dp, bottom = 40.dp))
    }
}

@Composable
private fun Arrow(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        symbol, color = if (enabled) White else Faint, fontSize = 20.sp,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun AddRow(w: WidgetInfo, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onAdd).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(w.name, color = White, fontSize = 17.sp)
            Text(w.about, color = Dim, fontSize = 12.sp, lineHeight = 16.sp)
            Text("uses: ${w.uses}", color = Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.padding(start = 12.dp))
        Pill("add", onClick = onAdd)
    }
}
