package com.kuroneko.monolauncher.ui

import androidx.compose.runtime.LaunchedEffect
import com.kuroneko.monolauncher.W_FAVORITES
import com.kuroneko.monolauncher.SMALL_WIDGETS
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.key
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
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
 * Home widget editor: the widgets on home in order (drag to sort, remove) and the ones you can
 * add, each saying what it uses. Opened from settings or by holding an empty spot on home.
 */
@Composable
fun WidgetsScreen(vm: MonoViewModel, back: () -> Unit) {
    val scroll = rememberScrollState()
    val sorting = rememberReorder(scroll, { vm.layout - W_FAVORITES }, { vm.arrangeWidgets(it) }, { vm.saveOrder(it) })
    LaunchedEffect(Unit) { vm.sortLayout() } // the same order as on home
    // The handle is the left 24 dp margin plus the lines themselves.
    val handle = with(LocalDensity.current) { 66.dp.toPx() }
    Column(
        Modifier.fillMaxSize().reorderGesture(sorting, handle)
            .padding(horizontal = 24.dp).verticalScroll(scroll),
    ) {
        PageHeader("widgets", back)

        Label("on your home, hold and drag to sort", Modifier.padding(bottom = 4.dp))
        if (vm.layout.isEmpty()) {
            Text("nothing yet · add some below", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        val list = vm.layout - W_FAVORITES // apps are moved on home itself
        list.forEachIndexed { i, key -> key(key) {
            val w = widgetInfo(key)
            Row(
                Modifier.reorderItem(sorting, key).padding(vertical = 4.dp).fillMaxWidth()
                    .background(Panel, RoundedCornerShape(22.dp)).heightIn(min = 60.dp)
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                    .semantics(mergeDescendants = true) {
                        customActions = listOf(
                            CustomAccessibilityAction("move up") { vm.moveWidget(key, -1); i > 0 },
                            CustomAccessibilityAction("move down") { vm.moveWidget(key, 1); i < list.lastIndex },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphIcon(Glyphs.Handle, Dim, 22.dp, 2.4f)
                // The size goes under a name that's too long to sit beside it.
                FlowRow(
                    Modifier.weight(1f).padding(start = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(w.name, color = White, fontSize = 17.sp, modifier = Modifier.padding(end = 8.dp))
                    if (key in SMALL_WIDGETS) SizeChoice(vm, key)
                }
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { vm.removeWidget(key) }
                        .semantics { contentDescription = "remove ${w.name}" },
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyphs.Close, Dim, 16.dp, 2.4f) }
            }
        } }

        val apps = vm.favoriteApps.size
        if (W_FAVORITES in vm.layout) Text(
            (if (apps == 0) "no apps on home yet." else "and $apps ${if (apps == 1) "app" else "apps"}.") + " hold an app in the app list to pin it to home.",
            color = Dim, fontSize = 14.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp),
        )
        val sizes = vm.layout.filter { it in SMALL_WIDGETS }
        if (sizes.isNotEmpty()) {
            val all = sizes.all { it in vm.small }
            Text(if (all) "make all widgets wide" else "make all widgets half size", color = White, fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth().clickable { vm.updateAllSmall(!all) }.padding(vertical = 12.dp))
        }
        Text("close empty gaps on home", color = White, fontSize = 16.sp,
            modifier = Modifier.padding(top = 6.dp).clickable { vm.closeHomeGaps() }.padding(vertical = 12.dp))

        val available = WIDGET_CATALOG.filter { it.key !in vm.layout }
        Label("add a widget", Modifier.padding(top = 28.dp, bottom = 4.dp))
        if (available.isEmpty()) {
            Text("every widget is on your home", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        available.forEach { w -> AddRow(w) { vm.addWidget(w.key) } }

        if (vm.layout != DEFAULT_LAYOUT || vm.small.isNotEmpty() || vm.cells.isNotEmpty()) {
            Text("reset to the default layout", color = Dim, fontSize = 14.sp,
                modifier = Modifier.padding(top = 28.dp).clickable { vm.resetLayout() }.padding(vertical = 8.dp))
        }
        Text("tip: on home, hold anything and drag it wherever you like", color = Dim, fontSize = 14.sp,
            modifier = Modifier.padding(top = 16.dp, bottom = 40.dp))
    }
}

/** Wide, or small so something fits next to it. */
@Composable
fun SizeChoice(vm: MonoViewModel, key: String) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Black)) {
        listOf(false, true).forEach { small ->
            val on = (key in vm.small) == small
            Box(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (on) White else Black)
                    .clickable { vm.updateSmall(key, small) }
                    .semantics { selected = on; role = Role.RadioButton }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (small) "half" else "wide", color = if (on) Black else White, fontSize = 15.sp) }
        }
    }
}

@Composable
private fun AddRow(w: WidgetInfo, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onAdd).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(w.name, color = White, fontSize = 17.sp)
            Text(w.about, color = Dim, fontSize = 14.sp, lineHeight = 19.sp)
            Text("uses: ${w.uses}", color = Dim, fontSize = 14.sp)
        }
        Spacer(Modifier.padding(start = 12.dp))
        Pill("add", selected = false, onClick = onAdd)
    }
}
