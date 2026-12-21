# KN Mono Launcher: minimal black & white launcher

A text-only home screen for productivity, built for the Galaxy A12 (Android 10+).

## What's on the home screen
- **Clock & date**: tap the time for alarms, tap the date for the calendar
- **Resources**: battery %, temperature, RAM, storage, CPU speed (tap → KN Task Manager)
- **Apps**: hold an app in the app list, choose "pin to home" (max 24)
- **Focus timer**: tap the time to switch between 15, 25 and 50 minutes; while it runs, tap the card for the full page. You get a notification when it ends
- **To-do list**: type and press Done to add, tap to check off, hold to delete. Optional: settings > to-dos in Google Calendar keeps them as all-day entries in your calendar, synced both ways. Google Tasks isn't supported: it needs internet access, and KN has none.
- **Screen time today**: total time and your top 3 apps, plus your daily goal if you set one
- **Calendar**: your next events, today or later, under the day they're on (tap to allow calendar access)
- **Habits**: tap to tick today; shows the streak and last 7 days
- **Note**: one quick scratch note

**Customize home**: hold any widget or app and drag it anywhere; hold and let go for its size, remove and more. Settings > widgets (or hold an empty spot on home) lists them all: drag to sort, add, remove, or make some half as wide. Each one says what it uses.
Extra widgets you can add: countdown, day progress, world clock, next alarm, focus stats.

**Look**: settings > look for font, text size, app icons (off / mono / color) and wallpaper (black / phone wallpaper / your own picture, with darken and black & white options).

**Lock screen and recents**: settings > look > phone wallpaper. The phone draws those screens itself over its own wallpaper, so KN can set that wallpaper to black, and the lock screen to black or your KN picture. Off by default; KN asks before replacing your wallpaper.

Focus mode: hold an app in the drawer > **mark distracting**. During a focus session it asks before opening.

Home screen widget: on One UI Home, long-press the home screen > Widgets > KN Mono Launcher for the focus timer and to-dos.

Swipe **up** or **right-to-left** for apps, **left-to-right** for settings, **down** for notifications. Start side swipes away from the screen edge (the edges are the phone's Back gesture).

Bottom bar: **apps** (search + A–Z bar; hold an app to pin, rename, hide, see app info or uninstall), **tasks**, **settings** (widgets, look, swipes, hidden apps, backup, more).

## Shizuku (optional, no root)
[Shizuku](https://shizuku.rikka.app/) gives KN ADB-level access, which enables **force stop** (drawer and tasks page), **disable / enable apps**, and **double-tap home to lock**.
1. Install Shizuku from the Play Store.
2. Developer options > turn on **Wireless debugging** (Android 11+), then open Shizuku and start it. On Android 10, start it once per restart from a PC with the adb command shown in Shizuku.
3. KN > settings > more > **allow KN to use Shizuku**.
Shizuku stops when the phone restarts; start it again from the Shizuku app.

## Task manager
- RAM in use (live)
- Apps used in the last 24h with time on screen
- "close" ends an app's background process; "info" opens the system page with **Force stop**
- "close background apps" does it for all of them


## Build & install
1. Open the `KNMonoLauncher` folder in Android Studio and let Gradle sync.
2. On the phone: Settings > About phone > Software information > tap **Build number** 7 times,
   then Developer options > turn on **USB debugging**. Plug in the USB cable.
3. For best speed on the A12, install the **release** build:
   Build > Select Build Variant > `release`, then press Run.
   (Debug builds of Compose apps feel laggy on low-end phones; release does not.)
4. Open KN Mono Launcher. The **first-time setup** screen walks you through everything, one tap each:
   make KN your home screen (system "default home app" prompt), phone dark mode, notifications,
   usage access, alarms & reminders, calendar, and (optional) Shizuku. Reopen it any time from settings > first-time setup.

To go back to Samsung's home screen: Settings > Apps > Choose default apps > Home app > One UI Home.

## Release signing
Release builds use your own key when a `keystore.properties` file is in the project folder:
```
storeFile=kn-upload.jks
storePassword=...
keyAlias=kn-upload
keyPassword=...
```
Both files are in `.gitignore`; keep a backup of the key and its password. Without them, `assembleRelease`
falls back to the debug key, and `bundleRelease` (the app bundle for app stores) stops with an error.

## Tests
- Unit tests: `gradlew testDebugUnitTest` (or right-click `app/src/test` > Run tests in Android Studio)
- Lint: `gradlew lintRelease`
