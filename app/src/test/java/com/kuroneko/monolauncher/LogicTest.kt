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
}
