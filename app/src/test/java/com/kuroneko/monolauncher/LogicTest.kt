package com.kuroneko.monolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    // ---------- aggregateUsage ----------

    @Test
    fun simpleResumePause() {
        val r = aggregateUsage(
            listOf(UsageEvent("a.b", EV_RESUMED, 1_000), UsageEvent("a.b", EV_PAUSED, 61_000)),
            start = 0, end = 100_000,
        )
        assertEquals(60_000L, r.getValue("a.b").foregroundMs)
        assertEquals(61_000L, r.getValue("a.b").lastUsed)
    }

    @Test
    fun appOpenBeforeWindowCountsFromStart() {
        val r = aggregateUsage(listOf(UsageEvent("a.b", EV_PAUSED, 30_000)), start = 10_000, end = 100_000)
        assertEquals(20_000L, r.getValue("a.b").foregroundMs)
    }

    @Test
    fun appStillOpenCountsToEnd() {
        val r = aggregateUsage(listOf(UsageEvent("a.b", EV_RESUMED, 90_000)), start = 0, end = 100_000)
        assertEquals(10_000L, r.getValue("a.b").foregroundMs)
        assertEquals(100_000L, r.getValue("a.b").lastUsed)
    }

    @Test
    fun multipleSessionsAndApps() {
        val r = aggregateUsage(
            listOf(
                UsageEvent("x.y", EV_RESUMED, 0), UsageEvent("x.y", EV_PAUSED, 10),
                UsageEvent("p.q", EV_RESUMED, 10), UsageEvent("p.q", EV_PAUSED, 15),
                UsageEvent("x.y", EV_RESUMED, 20), UsageEvent("x.y", EV_PAUSED, 50),
            ),
            start = 0, end = 100,
        )
        assertEquals(40L, r.getValue("x.y").foregroundMs)
        assertEquals(5L, r.getValue("p.q").foregroundMs)
    }

    @Test
    fun secondPauseWithoutResumeIsIgnored() {
        val r = aggregateUsage(
            listOf(UsageEvent("a.b", EV_RESUMED, 0), UsageEvent("a.b", EV_PAUSED, 10), UsageEvent("a.b", EV_PAUSED, 50)),
            start = 0, end = 100,
        )
        assertEquals(10L, r.getValue("a.b").foregroundMs)
    }

    // ---------- A–Z index ----------

    @Test
    fun letterIndexFindsFirstOfEachLetter() {
        val idx = letterIndex(listOf("1Password", "Camera", "Chrome", "gmail", "Maps"))
        assertEquals(0, idx['#'])
        assertEquals(1, idx['C'])
        assertEquals(3, idx['G'])
        assertEquals(4, idx['M'])
        assertEquals(listOf('#', 'C', 'G', 'M'), idx.keys.toList())
    }

    @Test
    fun indexLetterHandlesBlankAndSymbols() {
        assertEquals('#', indexLetter(""))
        assertEquals('#', indexLetter("@home"))
        assertEquals('W', indexLetter("  whatsapp"))
    }

    // ---------- Validation ----------

    @Test
    fun packageValidation() {
        assertTrue(isValidPackage("com.whatsapp"))
        assertTrue(isValidPackage("com.sec.android.app.camera"))
        assertFalse(isValidPackage("whatsapp"))
        assertFalse(isValidPackage("com.evil; rm -rf /"))
        assertFalse(isValidPackage(""))
    }

    @Test
    fun appKeyValidation() {
        assertTrue(isValidAppKey("com.whatsapp/com.whatsapp.Main"))
        assertTrue(isValidAppKey("a.b/.Inner\$Activity"))
        assertFalse(isValidAppKey("com.whatsapp"))
        assertFalse(isValidAppKey("com.a/b c"))
    }

    // ---------- Formatting ----------

    @Test
    fun durationFormat() {
        assertEquals("<1m", duration(59_000))
        assertEquals("5m", duration(5 * 60_000L))
        assertEquals("2h 3m", duration((2 * 60 + 3) * 60_000L))
    }

    @Test
    fun mmssFormat() {
        assertEquals("25:00", mmss(25 * 60_000L))
        assertEquals("00:01", mmss(1))
        assertEquals("00:00", mmss(-500))
    }

    @Test
    fun agoFormat() {
        assertEquals("just now", ago(1_000, now = 30_000))
        assertEquals("5m ago", ago(0, now = 5 * 60_000L))
        assertEquals("2h ago", ago(0, now = 2 * 3_600_000L))
    }

    @Test
    fun sizeFormat() {
        assertEquals("1.5", gb(1_610_612_736))
        assertEquals("1.8", ghz(1800))
    }

    // ---------- habits ----------

    @Test
    fun streakCountsBackFromToday() {
        assertEquals(3, streak(setOf(8L, 9L, 10L), today = 10))
    }

    @Test
    fun streakStillAliveWhenTodayNotDoneYet() {
        assertEquals(2, streak(setOf(8L, 9L), today = 10))
    }

    @Test
    fun streakBrokenByGap() {
        assertEquals(0, streak(setOf(5L, 6L), today = 10))
        assertEquals(1, streak(setOf(5L, 6L, 10L), today = 10))
    }

    @Test
    fun pruneDropsOldAndFutureDays() {
        assertEquals(setOf(98L, 100L), pruneDays(setOf(1L, 98L, 100L, 101L), today = 100, keep = 5))
    }

    // ---------- calendar / goal ----------

    @Test
    fun julianDayOfUnixEpoch() {
        assertEquals(2_440_588, julianDay(0))
    }

    @Test
    fun overGoal() {
        assertEquals(0L, overGoalMs(10 * 3_600_000L, 0))
        assertEquals(0L, overGoalMs(30 * 60_000L, 60))
        assertEquals(15 * 60_000L, overGoalMs(75 * 60_000L, 60))
        assertEquals("off", goalLabel(0))
        assertEquals("2h", goalLabel(120))
    }

    // ---------- Shizuku commands ----------

    @Test
    fun commandsOnlyForValidPackages() {
        assertEquals(listOf("am", "force-stop", "com.example.app"), forceStopCommand("com.example.app")?.toList())
        assertNull(forceStopCommand("com.example; reboot"))
        assertNull(disableCommand("../x"))
        assertNull(enableCommand(""))
        assertEquals(listOf("pm", "disable-user", "--user", "0", "a.b"), disableCommand("a.b")?.toList())
    }

    // ---------- home layout ----------

    @Test
    fun layoutDropsUnknownAndDuplicates() {
        assertEquals(listOf(W_CLOCK, W_TODO), sanitizeLayout(listOf(W_CLOCK, "weather", W_TODO, W_CLOCK, "")))
    }

    @Test
    fun oldOnOffSetKeepsOrderWithClockFirst() {
        assertEquals(listOf(W_CLOCK, W_STATUS, W_TODO, W_USAGE), layoutFromOldSet(setOf(W_USAGE, W_TODO, W_STATUS)))
    }

    @Test
    fun moveItemClamps() {
        val l = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), moveItem(l, 1, -1))
        assertEquals(listOf("a", "c", "b"), moveItem(l, 1, 1))
        assertEquals(l, moveItem(l, 0, -1))
        assertEquals(l, moveItem(l, 5, 1))
    }

    @Test
    fun catalogCoversDefaultLayout() {
        assertTrue(DEFAULT_LAYOUT.all { it in WIDGET_KEYS })
        assertEquals(WIDGET_CATALOG.size, WIDGET_KEYS.size)
    }

    // ---------- new widgets ----------

    @Test
    fun progressAtNoonMonday() {
        val p = progress(java.time.LocalDateTime.of(2026, 1, 5, 12, 0)) // a Monday
        assertEquals(0.5f, p.day, 0.001f)
        assertEquals(0.5f / 7, p.week, 0.001f)
        assertEquals((4 + 0.5f) / 31, p.month, 0.001f)
        assertEquals((4 + 0.5f) / 365, p.year, 0.001f)
    }

    @Test
    fun countdownWords() {
        assertEquals("today", countdownText(10, 10))
        assertEquals("tomorrow", countdownText(11, 10))
        assertEquals("12 days", countdownText(22, 10))
        assertEquals("yesterday", countdownText(9, 10))
        assertEquals("3 days ago", countdownText(7, 10))
    }

    @Test
    fun focusStatsSumsWeekAndStreak() {
        val log = mapOf(10L to (2 to 50), 9L to (1 to 25), 3L to (4 to 100))
        val s = focusStats(log, today = 10)
        assertEquals(2, s.todaySessions)
        assertEquals(50, s.todayMinutes)
        assertEquals(75, s.weekMinutes)
        assertEquals(2, s.streakDays)
    }

    @Test
    fun zoneOffsets() {
        val t = java.time.Instant.parse("2026-01-15T00:00:00Z")
        val local = java.time.ZoneId.of("Asia/Makassar") // UTC+8
        assertEquals("+1h", zoneOffsetText("Asia/Tokyo", t, local))
        assertEquals("same time", zoneOffsetText("Asia/Singapore", t, local))
        assertEquals("-2h 30m", zoneOffsetText("Asia/Kolkata", t, local))
        assertTrue(WORLD_CITIES.all { isValidZone(it.second) })
        assertFalse(isValidZone("Mars/Base"))
    }

    @Test
    fun wallpaperDarkenFollowsSettingEverywhere() {
        assertEquals(0f, wallDim(0, home = true), 0.001f)
        assertEquals(0.5f, wallDim(50, home = true), 0.001f)
        assertEquals(0.6f, wallDim(0, home = false), 0.001f)
        assertEquals(0.8f, wallDim(50, home = false), 0.001f)
        assertTrue(wallDim(75, home = false) > wallDim(50, home = false)) // still changes off home
    }

    @Test
    fun homeSwipes() {
        fun sw(dx: Float, dy: Float, x: Float = 500f, top: Boolean = true, bottom: Boolean = true) =
            homeSwipe(dx, dy, x, 1080f, top, bottom, distance = 200f, edge = 80f)
        assertEquals(HomeSwipe.APPS, sw(-600f, 40f))
        assertEquals(HomeSwipe.SETTINGS, sw(600f, -40f))
        assertNull(sw(600f, 0f, x = 20f))            // from the edge: phone's Back gesture
        assertNull(sw(100f, 0f))                     // too short
        assertNull(sw(400f, 300f))                   // diagonal
        assertEquals(HomeSwipe.APPS, sw(0f, -800f))
        assertNull(sw(0f, -800f, bottom = false))    // was scrolling the list
        assertEquals(HomeSwipe.NOTIFICATIONS, sw(10f, 800f))
        assertNull(sw(10f, 800f, top = false))
    }

    @Test
    fun sideSwipeDistanceOrFlick() {
        assertEquals(HomeSwipe.APPS, sideSwipe(-300f, 0f, 200f, 1500f))
        assertEquals(HomeSwipe.SETTINGS, sideSwipe(300f, 0f, 200f, 1500f))
        assertEquals(HomeSwipe.APPS, sideSwipe(-60f, -3000f, 200f, 1500f))   // short, fast flick
        assertNull(sideSwipe(-60f, -500f, 200f, 1500f))                      // short and slow
        assertNull(sideSwipe(-60f, 3000f, 200f, 1500f))                      // flicked back
    }


    @Test
    fun letterSectionsAndHeadings() {
        val labels = listOf("1Password", "Calendar", "Camera", "Chrome", "Maps")
        val sections = letterSections(labels) { it }
        assertEquals(listOf('#', 'C', 'M'), sections.map { it.first })
        val headings = headingPositions(sections)
        // rows: #, 1Password, C, Calendar, Camera, Chrome, M, Maps
        assertEquals(mapOf('#' to 0, 'C' to 2, 'M' to 6), headings)
        assertEquals('#', letterAtRow(1, headings))
        assertEquals('C', letterAtRow(5, headings))
        assertEquals('M', letterAtRow(7, headings))
        assertNull(letterAtRow(0, emptyMap()))
    }

    @Test
    fun ticksCountStartedMinutes() {
        assertEquals(25, minutesLeft(25 * 60_000L, 25))
        assertEquals(25, minutesLeft(24 * 60_000L + 1, 25))
        assertEquals(24, minutesLeft(24 * 60_000L, 25))
        assertEquals(1, minutesLeft(1, 25))
        assertEquals(0, minutesLeft(-5_000, 25))
        assertEquals(15, minutesLeft(99 * 60_000L, 15)) // never more than the session has
    }

    @Test
    fun smallWidgetsExist() {
        assertEquals(WIDGET_KEYS.toSet() - W_FAVORITES, SMALL_WIDGETS)
    }

    private fun List<Box>.at(key: String) = first { it.key == key }.cell
    private fun List<Box>.tidy() = all { a -> none { it !== a && it.hits(a) } && a.x >= 0 && a.x + a.w <= COLUMNS && a.y >= 0 }

    @Test
    fun aNewHomeFillsInOrder() {
        val a = appKey("com.a"); val b = appKey("com.b")
        val items = listOf(GridItem(W_CLOCK, 4, 7), GridItem(a, 1, 2), GridItem(b, 1, 2), GridItem(W_ALARM, 2, 4), GridItem(W_WORLD, 2, 4), GridItem(W_TODO, 4, 3))
        val home = layHome(items, emptyMap())
        assertTrue(home.tidy())
        assertEquals(listOf(Cell(0, 0), Cell(0, 7), Cell(1, 7), Cell(2, 7), Cell(0, 9), Cell(0, 13)), home.map { it.cell })
        assertEquals(emptyList<Box>(), layHome(emptyList(), emptyMap()))
        assertEquals(listOf("x", a, b, "y"), homeKeys(listOf("x", W_FAVORITES, "y"), listOf(a, b)))
    }

    @Test
    fun savedPlacesAndGapsStay() {
        val a = appKey("com.a"); val b = appKey("com.b"); val c = appKey("com.c")
        val cells = mapOf(a to Cell(3, 20), W_TODO to Cell(0, 4), W_NOTE to Cell(0, 7), b to Cell(0, 0))
        fun items(todo: Int) = listOf(GridItem(W_TODO, 4, todo), GridItem(W_NOTE, 4, 3), GridItem(b, 1, 2), GridItem(a, 1, 2))
        layHome(items(3), cells).let { h -> cells.forEach { (k, v) -> assertEquals(v, h.at(k)) } }
        // A longer list pushes what's below it, but not the app with room above it.
        layHome(items(6), cells).let { h ->
            assertTrue(h.tidy())
            assertEquals(Cell(0, 10), h.at(W_NOTE)); assertEquals(Cell(3, 20), h.at(a))
        }
        // New: an app goes near the last one, a widget to the end.
        val more = layHome(items(3) + GridItem(c, 1, 2) + GridItem(W_ALARM, 2, 2), cells)
        assertEquals(Cell(0, 20), more.at(c)); assertEquals(Cell(0, 22), more.at(W_ALARM))
    }

    @Test
    fun droppingMakesRoom() {
        val home = listOf(Box("a", 0, 0, 1, 4), Box("b", 1, 0, 1, 4), Box("s", 2, 0, 2, 8), Box("w", 0, 8, 4, 5))
        // An empty place: nothing else moves.
        makeRoom(home, "a", 0, 4).let { assertEquals(Cell(0, 4), it.at("a")); assertEquals(home.drop(1).toSet(), (it - it.first { b -> b.key == "a" }).toSet()) }
        // Onto another app: they trade places.
        makeRoom(home, "a", 1, 0).let { assertEquals(Cell(1, 0), it.at("a")); assertEquals(Cell(0, 0), it.at("b")) }
        // Far away, with a gap that stays.
        assertEquals(Cell(2, 30), makeRoom(home, "a", 2, 30).at("a"))
        assertEquals(Cell(2, 0), makeRoom(home, "s", 9, -4).at("s"))
        // Whatever goes wherever: nothing ever overlaps or gets lost.
        for (b in home) for (x in 0..3) for (y in 0..20) makeRoom(home, b.key, x, y).let {
            assertTrue("$b to $x,$y: $it", it.tidy())
            assertEquals(4, it.size)
            assertEquals(Cell(x.coerceAtMost(4 - b.w), y), it.at(b.key))
        }
        assertEquals(home, makeRoom(home, "gone", 0, 0))
    }

    @Test
    fun gapsCloseAndTheListSorts() {
        val home = listOf(Box("a", 1, 3, 1, 2), Box("w", 0, 9, 4, 3), Box("v", 0, 14, 4, 2))
        assertEquals(listOf(Cell(1, 0), Cell(0, 2), Cell(0, 5)), closeGaps(home).map { it.cell })
        val up = moveBefore(home, "v", "w")
        assertTrue(up.tidy())
        assertEquals(Cell(0, 9), up.at("v")); assertEquals(Cell(0, 11), up.at("w")); assertEquals(Cell(1, 3), up.at("a"))
        val down = moveBefore(home, "w", null)
        assertTrue(down.tidy())
        assertEquals(Cell(0, 11), down.at("v")); assertEquals(Cell(0, 13), down.at("w"))

        val rows = listOf(60f, 60f, 60f)
        assertEquals(0, listIndex(rows, 60f, -50f))
        assertEquals(1, listIndex(rows, 60f, 60f))
        assertEquals(2, listIndex(rows, 60f, 95f))
        assertEquals(3, listIndex(rows, 60f, 500f))
    }

    @Test
    fun hiddenWidgetsKeepTheirPlace() {
        assertEquals(listOf("c", "x", "a", "b"), mergeOrder(listOf("a", "x", "b", "c"), listOf("c", "a", "b")))
        assertEquals(listOf("a", "b"), mergeOrder(listOf("a", "b"), listOf("b", "gone")))
    }
    @Test
    fun todosFollowTheCalendar() {
        val t = Todo(1, "milk", false, eventId = 9, synced = "milk", day = 100)
        fun entry(title: String, day: Long = 100, allDay: Boolean = true) = TodoEntry(title, day, allDay)
        assertEquals(TodoStep(t, null, null), reconcile(t, entry("milk"), 100))
        // Changed in KN.
        val done = reconcile(t.copy(done = true), entry("milk"), 100)
        assertEquals("\u2713 milk", done.title)
        assertEquals("\u2713 milk", done.todo.synced)
        // Changed in the calendar.
        assertEquals("oat milk", reconcile(t, entry("oat milk"), 100).todo.text)
        assertTrue(reconcile(t, entry("\u2713 milk"), 100).todo.done)
        assertEquals("milk", reconcile(t, entry(""), 100).todo.text)
        // Changed in both: KN wins.
        assertEquals("tea", reconcile(t.copy(text = "tea"), entry("oat milk"), 100).title)
        // A long title from the calendar is cut in KN but never written back.
        val long = reconcile(t, entry("m".repeat(5_000)), 100)
        assertEquals(null, long.title)
        assertEquals(null, reconcile(long.todo, entry("m".repeat(5_000)), 100).title)
        // Open ones move along; done, later and timed ones stay.
        assertEquals(102L, reconcile(t, entry("milk"), 102).day)
        assertEquals(null, reconcile(t.copy(done = true, synced = "\u2713 milk"), entry("\u2713 milk"), 102).day)
        assertEquals(105L, reconcile(t, entry("milk", 105), 102).todo.day)
        assertEquals(null, reconcile(t, entry("milk", 100, allDay = false), 102).day)
    }

    @Test
    fun nextEventsSkipWhatIsOverAndLookAhead() {
        val zone = java.time.ZoneId.of("Asia/Manila") // ahead of UTC, where all-day events are stored
        val hour = 3_600_000L
        val midnight = java.time.LocalDate.ofEpochDay(100).atStartOfDay(zone).toInstant().toEpochMilli()
        val now = midnight + 10 * hour
        fun timed(id: Long, from: Long, to: Long) = CalEvent(id, "e$id", midnight + from * hour, midnight + to * hour, false)
        fun allDay(id: Long, day: Long) = CalEvent(id, "e$id", day * DAY_MS, (day + 1) * DAY_MS, true)
        val list = listOf(allDay(1, 99), allDay(2, 100), timed(3, 8, 9), timed(4, 9, 11), timed(5, 15, 16), allDay(6, 101), timed(7, 33, 34))
        assertEquals(listOf(4L, 5L, 2L, 7L, 6L), nextEvents(list, now, zone).map { it.eventId })
        // Nothing left today: the next one is tomorrow's.
        assertEquals(7L, nextEvents(listOf(timed(3, 8, 9), timed(7, 33, 34)), now, zone).first().eventId)
        assertEquals(100L, timed(8, -30, 40).day(100, zone)) // still running since yesterday
        assertEquals(101L, timed(7, 33, 34).day(100, zone))
        assertEquals("today", dayName(100, 100))
        assertEquals("tomorrow", dayName(101, 100))
        assertEquals("sun 12 apr", dayName(101, 90, java.util.Locale.ENGLISH))
    }

    @Test
    fun pictureFillsTheLockScreen() {
        // Wide photo on a tall screen: cut on the sides, centered.
        assertEquals(listOf(1050, 0, 1950, 2000), coverCrop(3000, 2000, 720, 1600))
        // Tall photo: cut top and bottom.
        assertEquals(listOf(0, 1100, 720, 2700), coverCrop(720, 3800, 720, 1600))
        // Same shape: all of it.
        assertEquals(listOf(0, 0, 1440, 3200), coverCrop(1440, 3200, 720, 1600))
        assertEquals(listOf(0, 0, 0, 0), coverCrop(0, 0, 720, 1600))
    }

    @Test
    fun phoneWallpaperFollowsTheSetting() {
        assertEquals(null, phoneWallKey("phone", "black", 50, false, 7))
        assertEquals(phoneWallKey("black", "black", 0, false, 0), phoneWallKey("black", "black", 90, true, 9))
        val base = phoneWallKey("image", "black", 50, false, 7)
        listOf(phoneWallKey("image", "black", 75, false, 7), phoneWallKey("image", "black", 50, true, 7), phoneWallKey("image", "black", 50, false, 8))
            .forEach { assertTrue(it != base) }
        assertTrue(base != phoneWallKey("black", "black", 50, false, 7))
    }
}
