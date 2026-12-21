package com.kuroneko.monolauncher

import kotlin.math.abs

/*
 * The home grid: four columns, and rows a quarter as tall as a column is wide. Everything on home has its
 * own place and gaps stay gaps. All of this is plain math, so it can be tested without a phone.
 */
const val COLUMNS = 4
const val MAX_ROW = 2_000

/** The saved place of something on home: its top left corner. */
data class Cell(val x: Int, val y: Int)

/** What has to go on the grid: [w] columns wide and [h] rows tall. */
data class GridItem(val key: String, val w: Int, val h: Int)

data class Box(val key: String, val x: Int, val y: Int, val w: Int, val h: Int) {
    val bottom get() = y + h
    val cell get() = Cell(x, y)
    fun hits(o: Box) = x < o.x + o.w && o.x < x + w && y < o.bottom && o.y < bottom
}

private const val APP = "app:"

/** Apps on home are grid items too, next to the widgets. */
fun appKey(pkg: String) = APP + pkg
fun appOf(key: String): String? = if (key.startsWith(APP)) key.removePrefix(APP) else null
fun isGridKey(key: String) = key in WIDGET_KEYS || appOf(key)?.let(::isValidPackage) == true

/** Everything on home in order, with the pinned [apps] where the layout has its "pinned apps" entry. */
fun homeKeys(layout: List<String>, apps: List<String>): List<String> =
    layout.flatMap { if (it == W_FAVORITES) apps else listOf(it) }

private fun List<Box>.bottom() = maxOfOrNull { it.bottom } ?: 0

/** Moves [box] down until nothing in [taken] is in its way. */
private fun lower(box: Box, taken: List<Box>): Box {
    var b = box
    while (true) b = b.copy(y = taken.filter { it.hits(b) }.minOfOrNull { it.bottom } ?: return b)
}

/** The first free place in reading order, from row [from] on. */
private fun firstFree(item: GridItem, taken: List<Box>, from: Int): Box {
    for (y in from..maxOf(from, taken.bottom())) for (x in 0..COLUMNS - item.w) {
        val b = Box(item.key, x, y, item.w, item.h)
        if (taken.none { it.hits(b) }) return b
    }
    return Box(item.key, 0, maxOf(from, taken.bottom()), item.w, item.h)
}

/**
 * Where everything goes. What has a saved cell stays there; only when something above grew over it
 * (a longer to-do list) it's shown lower for as long as that lasts. The rest is filled in: on a new
 * home everything in order, later on new apps near the other apps and new widgets at the end.
 */
fun layHome(items: List<GridItem>, cells: Map<String, Cell>): List<Box> {
    val placed = ArrayList<Box>()
    items.mapNotNull { i -> cells[i.key]?.let { Box(i.key, it.x.coerceIn(0, COLUMNS - i.w), it.y.coerceIn(0, MAX_ROW), i.w, i.h) } }
        .sortedWith(compareBy({ it.y }, { it.x }))
        .forEach { placed += lower(it, placed) }
    val fresh = placed.isEmpty()
    items.forEachIndexed { n, item ->
        if (placed.any { it.key == item.key }) return@forEachIndexed
        val before = items.getOrNull(n - 1)?.let { p -> placed.firstOrNull { it.key == p.key } }
        val from = if (fresh || appOf(item.key) != null) before?.y ?: 0 else placed.bottom()
        placed += firstFree(item, placed, from)
    }
    return placed
}

/**
 * Puts [key] at [x], [y]. What was there moves to a free place close by (often the one [key] just
 * left), or down if there is none. Everything else stays exactly where it is.
 */
fun makeRoom(boxes: List<Box>, key: String, x: Int, y: Int): List<Box> {
    val old = boxes.firstOrNull { it.key == key } ?: return boxes
    val moved = old.copy(x = x.coerceIn(0, COLUMNS - old.w), y = y.coerceIn(0, MAX_ROW))
    val (inWay, rest) = (boxes - old).partition { it.hits(moved) }
    val placed = (rest + moved).toMutableList()
    inWay.sortedWith(compareBy({ it.y }, { it.x })).forEach { b ->
        val near = (maxOf(0, b.y - 16)..b.y + 16).flatMap { ny -> (0..COLUMNS - b.w).map { b.copy(x = it, y = ny) } }
            .filter { c -> placed.none { it.hits(c) } }
            .minByOrNull { abs(it.x - b.x) * 4 + abs(it.y - b.y) }
        if (near == null) return pushDown(boxes - old, moved)
        placed += near
    }
    return placed
}

private fun pushDown(others: List<Box>, first: Box): List<Box> {
    val placed = arrayListOf(first)
    others.sortedWith(compareBy({ it.y }, { it.x })).forEach { placed += lower(it, placed) }
    return placed
}

/** Moves everything up as far as it goes, so no rows are left empty. */
fun closeGaps(boxes: List<Box>): List<Box> {
    val placed = ArrayList<Box>()
    boxes.sortedWith(compareBy({ it.y }, { it.x })).forEach { box ->
        var b = box
        while (b.y > 0 && placed.none { it.hits(b.copy(y = b.y - 1)) }) b = b.copy(y = b.y - 1)
        placed += b
    }
    return placed
}

/** Sorting in a list: [key] goes in front of [next] (or to the end), and the rows it left empty close. */
fun moveBefore(boxes: List<Box>, key: String, next: String?): List<Box> {
    val box = boxes.firstOrNull { it.key == key } ?: return boxes
    val others = boxes - box
    val empty = (box.y until box.bottom).filter { r -> others.none { r >= it.y && r < it.bottom } }
    val closed = others.map { o -> o.copy(y = o.y - empty.count { it < o.y }) }
    val y = closed.firstOrNull { it.key == next }?.y ?: closed.bottom()
    val placed = box.copy(y = y)
    return if (closed.none { it.hits(placed) }) closed + placed
    else pushDown(closed.map { if (it.y >= y) it.copy(y = it.y + box.h) else it }, placed)
}

/** For the sortable list: where an item of [height] with its top at [y] belongs among the [others]. */
fun listIndex(others: List<Float>, height: Float, y: Float): Int {
    var top = 0f
    others.forEachIndexed { i, h ->
        if (y < top + h / 2 && y + height / 2 < top + h + height / 2) return i
        top += h
    }
    return others.size
}

/** Puts [shown] back into [all] in its new order; what isn't shown keeps its place. */
fun mergeOrder(all: List<String>, shown: List<String>): List<String> {
    val set = shown.toSet()
    if (all.count { it in set } != shown.size) return all
    val next = shown.iterator()
    return all.map { if (it in set) next.next() else it }
}
