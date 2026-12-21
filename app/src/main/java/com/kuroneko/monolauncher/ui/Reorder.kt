package com.kuroneko.monolauncher.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kuroneko.monolauncher.listIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Sorting the list on the widgets page by hand. A row is lifted, follows the finger, and the others
 * slide out of its way; near the top or bottom edge the page scrolls along. Positions are in the
 * scrolled content, [finger] is in the visible area.
 */
class Reorder(
    private val scroll: ScrollState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val edge: Float,
    private val order: () -> List<String>,
    private val onMove: (List<String>) -> Unit,
    private val onDrop: (key: String) -> Unit,
) {
    private val tops = HashMap<String, Float>()
    private val heights = HashMap<String, Float>()
    private val shifts = HashMap<String, MutableFloatState>()
    private val slides = HashMap<String, Job>()

    var lifted by mutableStateOf<String?>(null); private set
    private var top by mutableFloatStateOf(0f)
    private var placed by mutableFloatStateOf(0f)
    private var finger = 0f
    private var grab = 0f
    private var wait = 0
    private var start = 0f
    private var moving = false

    private fun height(key: String) = heights[key] ?: 0f

    fun itemAt(y: Float): String? {
        val c = y + scroll.value
        return order().firstOrNull { k -> tops[k]?.let { c >= it && c <= it + height(k) } == true }
    }

    fun lift(key: String, y: Float) {
        finger = y
        start = y
        moving = false
        placed = tops[key] ?: return
        top = placed
        grab = y + scroll.value - placed
        wait = 0
        lifted = key
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun follow(y: Float) {
        finger = y
        // Holding still near an edge must not scroll or move anything.
        if (abs(y - start) > edge / 8) moving = true
    }

    fun drop() {
        val key = lifted ?: return
        lifted = null
        slide(key, top - placed)
        onDrop(key)
    }

    /** Runs while something is lifted. */
    internal suspend fun run() {
        while (true) withFrameNanos { step() }
    }

    private fun step() {
        val key = lifted?.takeIf { moving } ?: return
        val shown = order().filter { it in tops }
        val start = shown.minOfOrNull { tops[it] ?: 0f } ?: return
        val end = shown.maxOf { (tops[it] ?: 0f) + height(it) }
        val over = when {
            finger < edge -> finger - edge
            finger > scroll.viewportSize - edge && scroll.value + scroll.viewportSize < end + edge ->
                finger - (scroll.viewportSize - edge)
            else -> 0f
        }
        if (over != 0f) scroll.dispatchRawDelta(over.coerceIn(-edge, edge) * 0.2f)
        // Stays with the list, also when there's more below it on the page.
        top = (finger + scroll.value - grab).coerceIn(start - edge / 4, maxOf(start, end - height(key)) + edge / 4)
        // After a change, give the page a moment to lay out before comparing again.
        if (wait > 0) { wait--; return }
        val others = shown - key
        val to = listIndex(others.map { height(it) }, height(key), top - start)
        if (to == shown.indexOf(key)) return
        wait = 2
        onMove(others.toMutableList().apply { add(to, key) })
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    private fun shift(key: String) = shifts.getOrPut(key) { mutableFloatStateOf(0f) }

    /** Draws [key] away from its new place by [from] and lets it glide there. */
    private fun slide(key: String, from: Float) {
        val s = shift(key)
        s.floatValue += from
        slides[key]?.cancel()
        slides[key] = scope.launch { animate(s.floatValue, 0f) { v, _ -> s.floatValue = v } }
    }

    internal fun place(key: String, newTop: Float, height: Float) {
        val old = tops.put(key, newTop)
        heights[key] = height
        if (key == lifted) placed = newTop
        else if (lifted != null && old != null && old != newTop) slide(key, old - newTop)
    }

    internal fun forget(key: String) {
        tops.remove(key); heights.remove(key); slides.remove(key)?.cancel(); shifts.remove(key)
    }

    internal fun offset(key: String) = if (key == lifted) top - placed else shift(key).floatValue
}

@Composable
fun rememberReorder(
    scroll: ScrollState, order: () -> List<String>, onMove: (List<String>) -> Unit, onDrop: (String) -> Unit,
): Reorder {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val state = remember { Reorder(scroll, scope, haptics, edge, order, onMove, onDrop) }
    LaunchedEffect(state.lifted != null) { if (state.lifted != null) state.run() }
    return state
}

/** Put on every row, directly inside the scrolled column. */
@Composable
fun Modifier.reorderItem(state: Reorder, key: String): Modifier {
    DisposableEffect(key) { onDispose { state.forget(key) } }
    return this
        .zIndex(if (state.lifted == key) 1f else 0f)
        .onPlaced { state.place(key, it.positionInParent().y, it.size.height.toFloat()) }
        .graphicsLayer {
            translationY = state.offset(key)
            if (state.lifted == key) { scaleX = 1.03f; scaleY = 1.03f; alpha = 0.92f }
        }
        .drawWithContent {
            drawContent()
            if (state.lifted == key) drawRoundRect(White, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        }
}

/** Hold a row, or just drag it by the first [handle] px, to move it. */
@Composable
fun Modifier.reorderGesture(state: Reorder, handle: Float): Modifier {
    val s by rememberUpdatedState(state)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val key = s.itemAt(down.position.y) ?: return@awaitEachGesture
            if (down.position.x > handle) {
                val stopped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) break
                        val d = c.position - down.position
                        if (abs(d.x) > viewConfiguration.touchSlop || abs(d.y) > viewConfiguration.touchSlop) break
                    }
                    true
                }
                if (stopped == true) return@awaitEachGesture
            }
            s.lift(key, down.position.y)
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    s.follow(c.position.y)
                    if (!c.pressed) break
                }
            } finally {
                s.drop()
            }
        }
    }
}
