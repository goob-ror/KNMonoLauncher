# Changelog: KN Mono Launcher

## 1.3.0 (customization + Google Play prep)
### Added
- **Customizable home**: settings › widgets (or hold an empty spot on home) to add, remove and reorder widgets. Each widget says what it uses (e.g. "calendar permission", "usage access"). The clock can be removed too.
- **New widgets to pick from**: countdown to a date, day/week/month/year progress, world clock, next alarm, focus stats (sessions, minutes, week total, streak).
- **App icons** (settings › look): off / mono (black & white) / color, in the drawer and pinned apps. Loaded in the background with a small cache.
- **Wallpaper** (settings › look): black / your phone's wallpaper / a picture you choose, with darken 0–90% (applies to either wallpaper), "hold to preview", and an optional black & white filter for the picture.
- **Side swipes** on home: right-to-left opens the app list, left-to-right opens settings. Home follows your finger with an "apps ›" / "‹ settings" hint; let go early and it springs back, or flick it. A swipe that starts on a widget no longer taps that widget.
- **Animated pages**: apps slide in from the right (or from below after a swipe up), settings from the left, other pages fade.
- **App list by letter**: apps are grouped under A, B, C… headings. The letter bar on the right lights up the letter you're on, and a big letter shows in the middle while you drag along it.
- **KN in its own app list**: tap it to open settings; hold it for pin, rename and "uninstall KN".
- **Safe uninstall** (settings › setup › uninstall KN): optional backup, then Android's own "uninstall?" question. When you confirm, Android removes KN and switches the home screen back to your phone's launcher by itself; cancel changes nothing. There's also a "keep KN, just switch home screens" option.
- Fixed: swipe up on home didn't open the app list. It now opens it once the home page is scrolled to the bottom (swipe down at the top still opens notifications).
- Fixed: "darken" only worked on the home page; it now darkens the wallpaper on every page.
- The keyboard no longer opens by itself when you open the app list; tap "search" to type. Turn it back on in settings › look › "open keyboard in app list". Included in backups.
### Google Play
- Targets Android 16 (API 36), the level Google Play requires for new apps and updates. Built with Android Gradle Plugin 8.13 / Gradle 8.13, Kotlin 2.2.21, Compose BOM 2025.10.01, activity 1.11, lifecycle 2.9.4, core 1.17 (the old Compose lint checks crashed in the new lint).
- Release builds: `gradlew bundleRelease` makes the signed app bundle with your own key and refuses to run without it.
- Native libraries checked: 16 KB page aligned.
- Setup texts no longer mention Samsung / One UI, so they read right on any phone.

## 1.2.0 (Phase 3 + 4)
### Added
- **Today's calendar** widget: today's events, tap one to open it. Asks for calendar access on first tap.
- **Habits** widget: tap to tick today, streak count and last 7 days. Hold to delete (asks first). Up to 8 habits.
- **Quick note** widget: one scratch note on home.
- **Screen-time goal** (settings): off / 1h–4h. Shown on the screen-time widget; one notification on the day you pass it.
- **Focus mode**: hold an app → "mark distracting". During a focus session it asks before opening.
- **Shizuku** support (no root): force stop from the drawer and tasks page, disable/enable apps, double-tap home to lock.
- **Home screen widget** for One UI Home: focus timer start/stop and the first 5 to-dos (tap to check off).
- **First-time setup** screen on first launch: asks to make KN the default home app (system prompt, with the Default apps page as fallback), suggests phone dark mode, and asks for notifications, usage access, alarms & reminders, calendar and Shizuku, each with a live on/off status. Reopen it from settings.
- New **Kuro Neko icons**: black cat against a white moon (app, themed and notification icons). SVG sources in `art/`.
- Backup format v2 also saves habits, note, goal, distracting apps and the double-tap setting (v1 files still import).

### Engineering
- Shizuku commands are built as argument arrays from validated package names (no shell string building).
- Widget taps go to a non-exported receiver so other apps can't fake them.
- Unit tests for streaks, day pruning, Julian days, the goal maths and Shizuku command validation.

## 1.1.0 (Phase 2)
### Added
- **Resources widget**: battery % / temperature / charging, RAM, storage, CPU speed. Tap opens KN Task Manager (or the built-in Tasks page if it isn't installed).
- **Gestures**: swipe up on home opens the app drawer; swipe down opens notifications.
- **A–Z bar** in the app drawer (tap or drag).
- **Rename apps** (hold an app → rename; empty name resets).
- **Font** (sans / mono / serif) and **text size** (small / normal / large).
- **Undo** after deleting a to-do (4 seconds).
- **Backup / restore** settings and to-dos as a JSON file. Imports are validated.
- **Crash log**: saved on the phone, shareable from Settings → about.
- Version shown in Settings.

### Engineering
- Release signing from `keystore.properties` (falls back to debug key).
- `allowBackup=false`; no INTERNET permission.
- StrictMode in debug builds.
- Unit tests for usage aggregation, A–Z index, validation, formatting (`app/src/test`).
- GitHub Actions: unit tests, lint, release APK on every push.

### Deferred
- Double-tap to lock: needs an Accessibility service; postponed until a separate, opt-in design (see KN_DESIGN.md §3.6).

## 1.0.0 (Phase 1)
- Text-only launcher, app drawer with search, pin/hide/uninstall
- Widgets: clock, battery/RAM line, pinned apps, focus timer, to-do, screen time
- Built-in task page (recently used apps, close background apps)
