package com.kuroneko.monolauncher.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kuroneko.monolauncher.Apps
import com.kuroneko.monolauncher.COLUMNS
import com.kuroneko.monolauncher.Cell
import com.kuroneko.monolauncher.MonoViewModel
import com.kuroneko.monolauncher.GridItem
import com.kuroneko.monolauncher.SMALL_WIDGETS
import com.kuroneko.monolauncher.appOf
import com.kuroneko.monolauncher.layHome
import com.kuroneko.monolauncher.makeRoom
import com.kuroneko.monolauncher.widgetInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import com.kuroneko.monolauncher.Box as GridBox

/** True inside a widget that is shown at half width. */
val LocalSmall = compositionLocalOf { false }

private val GAP = 14.dp
private val MARGIN = 24.dp
/** Less than [GAP], so something a little too tall doesn't take another row. */
private val MIN_GAP = 6.dp

/**
 * Moving things on the home grid. What's lifted follows the finger; the place it would go to is
 * outlined, and whatever is in the way makes room. Near the top or bottom edge the page scrolls along.
 * [finger] is in the visible area, everything else in the scrolled content.
 */
class GridDrag(
    private val vm: MonoViewModel,
    private val scroll: ScrollState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val edge: Float,
) {
    private val spots = HashMap<String, Offset>()
    private val sizes = HashMap<String, IntSize>()
    private val shifts = HashMap<String, MutableState<Offset>>()
    private val slides = HashMap<String, Job>()
    private val ownHolds = HashMap<Any, LayoutCoordinates>()
    private var area: LayoutCoordinates? = null

    // Set while the grid is laid out.
    internal var margin = 0f
    internal var pitchX = 1f
    internal var pitchY = 1f

    var lifted by mutableStateOf<String?>(null); private set
    /** The places while something is being moved, or null. */
    internal var preview by mutableStateOf<List<GridBox>?>(null); private set
    private var before: List<GridBox> = emptyList()
    private var at by mutableStateOf(Offset.Zero)
    private var placed by mutableStateOf(Offset.Zero)
    private var finger = Offset.Zero
    private var grab = Offset.Zero
    private var start = Offset.Zero
    private var moving = false

    private fun inContent(p: Offset) = Offset(p.x, p.y + scroll.value)

    fun itemAt(p: Offset): String? {
        if (p.y > scroll.viewportSize) return null // the bar below the grid
        val c = inContent(p)
        return vm.placed.firstOrNull { b ->
            val s = spots[b.key] ?: return@firstOrNull false
            val size = sizes[b.key] ?: return@firstOrNull false
            c.x >= s.x && c.x <= s.x + size.width && c.y >= s.y && c.y <= s.y + size.height
        }?.key
    }

    /** True where holding already means something else, such as deleting a to-do or selecting text. */
    fun hasOwnHold(at: Offset): Boolean {
        val here = area?.takeIf { it.isAttached }?.localToRoot(at) ?: return false
        return ownHolds.values.any { it.isAttached && it.boundsInRoot().contains(here) }
    }

    fun lift(key: String, p: Offset) {
        placed = spots[key] ?: return
        before = vm.placed
        if (before.none { it.key == key }) return
        finger = p
        start = p
        moving = false
        at = placed
        grab = inContent(p) - placed
        lifted = key
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun follow(p: Offset) {
        finger = p
        // Holding still near an edge must not scroll or move anything.
        if ((p - start).getDistance() > edge / 8) moving = true
    }

    fun drop() {
        val key = lifted ?: return
        lifted = null
        slide(key, at - placed)
        preview?.let { vm.saveMove(before, it) }
        preview = null
    }

    /** Runs while something is lifted. */
    internal suspend fun run() {
        while (true) withFrameNanos { step() }
    }

    private fun step() {
        val key = lifted?.takeIf { moving } ?: return
        val over = when {
            finger.y < edge -> finger.y - edge
            finger.y > scroll.viewportSize - edge -> finger.y - (scroll.viewportSize - edge)
            else -> 0f
        }
        if (over != 0f) scroll.dispatchRawDelta(over.coerceIn(-edge, edge) * 0.2f)
        at = inContent(finger) - grab

        val now = (preview ?: before).firstOrNull { it.key == key } ?: return
        // In grid steps. It has to be clearly past the middle, so it doesn't flicker between two places.
        val x = (at.x - margin) / pitchX
        val y = at.y / pitchY
        val end = before.filter { it.key != key }.maxOfOrNull { it.bottom } ?: 0
        val seen = ((scroll.value + scroll.viewportSize) / pitchY).toInt() - now.h
        val nx = (if (abs(x - now.x) > 0.6f) x.roundToInt() else now.x).coerceIn(0, COLUMNS - now.w)
        val ny = (if (abs(y - now.y) > 0.6f) y.roundToInt() else now.y).coerceIn(0, maxOf(end + 4, seen))
        if (nx == now.x && ny == now.y) return
        // Always worked out from how it was before, so things go back once they're out of the way.
        preview = makeRoom(before, key, nx, ny)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    private fun shift(key: String) = shifts.getOrPut(key) { mutableStateOf(Offset.Zero) }

    /** Draws [key] away from its new place by [from] and lets it glide there. */
    private fun slide(key: String, from: Offset) {
        val s = shift(key)
        val begin = s.value + from
        s.value = begin
        slides[key]?.cancel()
        slides[key] = scope.launch { animate(1f, 0f) { v, _ -> s.value = begin * v } }
    }

    internal fun place(key: String, spot: Offset, size: IntSize) {
        val old = spots.put(key, spot)
        sizes[key] = size
        if (key == lifted) placed = spot
        else if (lifted != null && old != null && old != spot) slide(key, old - spot)
    }

    internal fun forget(key: String) {
        spots.remove(key); sizes.remove(key); slides.remove(key)?.cancel(); shifts.remove(key)
    }

    internal fun offset(key: String) = if (key == lifted) at - placed else shift(key).value
    internal fun setArea(c: LayoutCoordinates) { area = c }
    internal fun ownHold(id: Any, c: LayoutCoordinates?) { if (c == null) ownHolds.remove(id) else ownHolds[id] = c }
}

val LocalGridDrag = staticCompositionLocalOf<GridDrag?> { null }

@Composable
fun rememberGridDrag(vm: MonoViewModel, scroll: ScrollState): GridDrag {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val drag = remember { GridDrag(vm, scroll, scope, haptics, edge) }
    LaunchedEffect(drag.lifted != null) { if (drag.lifted != null) drag.run() }
    return drag
}

/** Put on the box that receives the touches; its top must be the top of the scrolled content. */
fun Modifier.dragArea(drag: GridDrag) = onGloballyPositioned { drag.setArea(it) }

/** Marks a part of a widget where a hold keeps its own meaning. */
@Composable
fun Modifier.ownHold(): Modifier {
    val drag = LocalGridDrag.current ?: return this
    val id = remember { Any() }
    DisposableEffect(id) { onDispose { drag.ownHold(id, null) } }
    return onGloballyPositioned { drag.ownHold(id, it) }
}

/** Home: [keys] (widgets and apps) on the free grid from Grid.kt. [names] = apps without icons, which need more width. */
@Composable
fun HomeGrid(vm: MonoViewModel, drag: GridDrag, keys: List<String>, names: Boolean, item: @Composable (String) -> Unit) {
    val small = vm.small
    val outline = Faint
    Layout(
        modifier = Modifier.drawBehind {
            val b = drag.preview?.firstOrNull { it.key == drag.lifted } ?: return@drawBehind
            val gap = GAP.toPx()
            drawRoundRect(
                outline, Offset(drag.margin + b.x * drag.pitchX, b.y * drag.pitchY),
                Size(b.w * drag.pitchX - gap, b.h * drag.pitchY - gap), CornerRadius(26.dp.toPx()), alpha = 0.6f,
            )
        },
        content = {
            keys.forEach { k -> key(k) {
                DisposableEffect(k) { onDispose { drag.forget(k) } }
                Box(
                    Modifier.layoutId(k)
                        .zIndex(if (drag.lifted == k) 1f else 0f)
                        .onPlaced { drag.place(k, it.positionInParent(), it.size) }
                        .graphicsLayer {
                            val shift = drag.offset(k)
                            translationX = shift.x
                            translationY = shift.y
                            if (drag.lifted == k) { scaleX = 1.04f; scaleY = 1.04f; alpha = 0.92f }
                        }
                        // Dark cards on black need an edge to look picked up.
                        .drawWithContent {
                            drawContent()
                            if (drag.lifted == k && appOf(k) == null) {
                                drawRoundRect(White, cornerRadius = CornerRadius(26.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                            }
                        },
                    propagateMinConstraints = true,
                ) { CompositionLocalProvider(LocalSmall provides (k in small)) { item(k) } }
            } }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = GAP.toPx()
        val margin = MARGIN.toPx()
        val pitchX = (width - 2 * margin + gap) / COLUMNS
        val pitchY = pitchX / 4
        drag.margin = margin
        drag.pitchX = pitchX
        drag.pitchY = pitchY

        fun columns(k: String) = if (appOf(k) != null) (if (names) 2 else 1) else if (k in small) 2 else COLUMNS
        val placeables = measurables.map { m ->
            val k = m.layoutId as String
            val w = columns(k)
            val wide = when {
                appOf(k) != null -> (w * pitchX).toInt() // apps may use the gaps, for longer names
                else -> (w * pitchX - gap).roundToInt()
            }
            val tall = if (k in small) (pitchX - gap).roundToInt() else 0
            m.measure(Constraints(minWidth = wide, maxWidth = wide, minHeight = tall))
        }
        val items = measurables.zip(placeables) { m, p ->
            val k = m.layoutId as String
            GridItem(k, columns(k), ceil((p.height + MIN_GAP.toPx()) / pitchY).toInt().coerceAtLeast(1))
        }
        val cells: Map<String, Cell> = drag.preview?.associate { it.key to it.cell } ?: vm.cells
        val boxes = layHome(items, cells)
        if (drag.lifted == null) vm.placed = boxes
        val at = boxes.associateBy { it.key }
        val height = ((boxes.maxOfOrNull { it.bottom } ?: 0) * pitchY).roundToInt()
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val b = at.getValue(items[i].key)
                val x = when {
                    appOf(b.key) != null -> margin + b.x * pitchX - gap / 2
                    else -> margin + b.x * pitchX
                }
                // A wide widget that doesn't fill its rows sits in the middle of them.
                val spare = if (b.w == COLUMNS) (b.h * pitchY - gap - p.height).coerceAtLeast(0f) / 2 else 0f
                p.place(x.roundToInt(), (b.y * pitchY + spare).roundToInt())
            }
        }
    }
}

/** What you get after holding something on home and letting go without moving it. */
@Composable
fun ItemMenu(vm: MonoViewModel, key: String, openWidgets: () -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current
    val pkg = appOf(key)
    val title = if (pkg != null) vm.apps.firstOrNull { it.packageName == pkg }?.label ?: pkg else widgetInfo(key).name
    AlertDialog(
        onDismissRequest = close,
        containerColor = Panel,
        title = { Text(title, color = White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("hold and drag to move it anywhere", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
                if (key in SMALL_WIDGETS) SizeChoice(vm, key)
                if (pkg != null) MenuRow("app info") { Apps.openInfo(ctx, pkg); close() }
                MenuRow("remove from home") { if (pkg != null) vm.toggleFavorite(pkg) else vm.removeWidget(key); close() }
                MenuRow("close empty gaps") { vm.closeHomeGaps(); close() }
                MenuRow("all widgets") { close(); openWidgets() }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("done", color = White) } },
    )
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    Text(
        text, color = White, fontSize = 18.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically),
    )
}
