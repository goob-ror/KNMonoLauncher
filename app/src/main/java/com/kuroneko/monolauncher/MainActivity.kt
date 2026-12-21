package com.kuroneko.monolauncher

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.layout.ContentScale
import com.kuroneko.monolauncher.ui.GrayFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.kuroneko.monolauncher.ui.LookScreen
import com.kuroneko.monolauncher.ui.FocusScreen
import com.kuroneko.monolauncher.ui.SwipesScreen
import com.kuroneko.monolauncher.ui.HiddenScreen
import com.kuroneko.monolauncher.ui.BackupScreen
import com.kuroneko.monolauncher.ui.MoreScreen
import com.kuroneko.monolauncher.ui.TodosScreen
import com.kuroneko.monolauncher.ui.DrawerScreen
import com.kuroneko.monolauncher.ui.FocusBlockDialog
import com.kuroneko.monolauncher.ui.HomeScreen
import com.kuroneko.monolauncher.ui.MonoTheme
import com.kuroneko.monolauncher.ui.SettingsScreen
import com.kuroneko.monolauncher.ui.SetupScreen
import com.kuroneko.monolauncher.ui.WidgetsScreen
import com.kuroneko.monolauncher.ui.UninstallScreen
import com.kuroneko.monolauncher.ui.TasksScreen

enum class Screen { Home, Drawer, Tasks, Settings, Setup, Widgets, Uninstall, Look, Focus, Swipes, Hidden, Backup, More, Todos }

/** Pages reached from a button on one of several pages: Back returns to the one it was. */
private val FROM_ANYWHERE = setOf(Screen.Widgets, Screen.Tasks, Screen.Setup)

/** Where Back leads from each page. Home stays put: a launcher never closes. */
private fun parentOf(s: Screen) = when (s) {
    Screen.Look, Screen.Swipes, Screen.Hidden, Screen.Backup, Screen.More, Screen.Todos -> Screen.Settings
    Screen.Uninstall -> Screen.More
    else -> Screen.Home
}

class MainActivity : ComponentActivity() {
    private val vm: MonoViewModel by viewModels()
    private val screen = mutableStateOf(Screen.Home)
    private val fromBelow = mutableStateOf(false)
    private val cameFrom = mutableStateOf(Screen.Home)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("screen")?.let { name -> Screen.entries.firstOrNull { it.name == name } }
            ?.let { screen.value = it }
        if (!vm.setupDone) screen.value = Screen.Setup
        window.setFormat(PixelFormat.TRANSLUCENT)
        showPhoneWallpaper(vm.wallpaper == "phone")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        setContent {
            MonoTheme(font = vm.font, size = vm.textSize) {
                LaunchedEffect(vm.wallpaper == "phone") { showPhoneWallpaper(vm.wallpaper == "phone") }
                // Black unless a wallpaper is actually showing (also while a chosen picture loads).
                val showingWall = vm.wallpaper == "phone" || (vm.wallpaper == "image" && vm.wallImage != null)
                Surface(
                    Modifier.fillMaxSize(),
                    color = if (showingWall) ComposeColor.Transparent else ComposeColor.Black,
                ) {
                    if (showingWall) {
                        vm.wallImage?.takeIf { vm.wallpaper == "image" }?.let { img ->
                            Image(
                                img, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                colorFilter = if (vm.wallGray) GrayFilter else null,
                            )
                        }
                        // Home uses the darken setting as is. Other pages add more on top so text stays
                        // readable, but still follow the setting; "hold to preview" shows the home level.
                        val dim by animateFloatAsState(
                            wallDim(vm.wallDim, home = screen.value == Screen.Home || vm.previewWall),
                            tween(240), label = "dim",
                        )
                        Box(Modifier.fillMaxSize().background(ComposeColor.Black.copy(alpha = dim)))
                    }
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        // fromBelow: the app list was opened by swiping up, so it also leaves downwards.
                        val go: (Screen) -> Unit = { s ->
                            if (s != Screen.Home) fromBelow.value = false
                            if (s in FROM_ANYWHERE) cameFrom.value = screen.value
                            screen.value = s
                        }
                        val goBack: () -> Unit = {
                            screen.value = if (screen.value in FROM_ANYWHERE) cameFrom.value else parentOf(screen.value)
                        }
                        BackHandler { if (screen.value != Screen.Setup || vm.setupDone) goBack() }
                        // Pages slide in from the side they were swiped from: apps from the right
                        // (or from below after a swipe up), settings from the left; others fade.
                        AnimatedContent(
                            targetState = screen.value, label = "page",
                            transitionSpec = {
                                val t = 240
                                val from = targetState
                                val back = initialState
                                when {
                                    from == Screen.Drawer && fromBelow.value ->
                                        (slideInVertically(tween(t)) { it / 4 } + fadeIn(tween(t))) togetherWith fadeOut(tween(120))
                                    back == Screen.Drawer && from == Screen.Home && fromBelow.value ->
                                        fadeIn(tween(t)) togetherWith (slideOutVertically(tween(t)) { it / 4 } + fadeOut(tween(160)))
                                    else -> {
                                        val dir = when {
                                            from == Screen.Drawer -> 1
                                            from == Screen.Settings && back == Screen.Home -> -1
                                            back == Screen.Drawer && from == Screen.Home -> -1
                                            back == Screen.Settings && from == Screen.Home -> 1
                                            else -> 0
                                        }
                                        if (dir == 0) fadeIn(tween(200)) togetherWith fadeOut(tween(120))
                                        else (slideInHorizontally(tween(t)) { w -> dir * w / 3 } + fadeIn(tween(t))) togetherWith
                                            (slideOutHorizontally(tween(t)) { w -> -dir * w / 3 } + fadeOut(tween(160)))
                                    }
                                }
                            },
                        ) { page ->
                            when (page) {
                                Screen.Home -> HomeScreen(vm, go, goUp = { fromBelow.value = true; screen.value = it })
                                Screen.Drawer -> Box(Modifier.fillMaxSize().swipeAway(toRight = true) { go(Screen.Home) }) {
                                    DrawerScreen(vm) { go(Screen.Home) }
                                }
                                Screen.Tasks -> TasksScreen(vm, goBack)
                                Screen.Settings -> Box(Modifier.fillMaxSize().swipeAway(toRight = false) { go(Screen.Home) }) {
                                    SettingsScreen(vm, go, goBack)
                                }
                                Screen.Setup -> SetupScreen(vm) {
                                    val again = vm.setupDone
                                    vm.finishSetup()
                                    if (again) goBack() else go(Screen.Home)
                                }
                                Screen.Widgets -> WidgetsScreen(vm, goBack)
                                Screen.Look -> LookScreen(vm, goBack)
                                Screen.Focus -> FocusScreen(vm, goBack)
                                Screen.Swipes -> SwipesScreen(vm, goBack)
                                Screen.Hidden -> HiddenScreen(vm, goBack)
                                Screen.Backup -> BackupScreen(vm, goBack)
                                Screen.Todos -> TodosScreen(vm, goBack)
                                Screen.More -> MoreScreen(vm, go, goBack)
                                Screen.Uninstall -> UninstallScreen(vm, goBack)
                            }
                        }
                        // Pages asked for by the view model (e.g. tapping KN in its own app list).
                        LaunchedEffect(vm.openPage) {
                            vm.openPage?.let { go(it); vm.openPage = null }
                        }
                        vm.blocked?.let { app ->
                            FocusBlockDialog(app, vm.timerEnd, onStay = { vm.stayFocused() }) {
                                vm.openAnyway(this@MainActivity)
                                go(Screen.Home)
                            }
                        }
                    }
                }
            }
        }
    }

    /** Lets the system draw the phone wallpaper behind KN, or stops it (KN then paints black). */
    private fun showPhoneWallpaper(show: Boolean) {
        if (show) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.value.name)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    // Pressing the Home button while already in the launcher
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home during the first-run setup keeps you on it (e.g. right after picking KN as home).
        if (screen.value != Screen.Setup) screen.value = Screen.Home
    }
}

/** Swiping back the way the page came in closes it: apps to the right, settings to the left. */
private fun Modifier.swipeAway(toRight: Boolean, close: () -> Unit) = pointerInput(toRight) {
    var moved = 0f
    detectHorizontalDragGestures(
        onDragStart = { moved = 0f },
        onDragEnd = { if ((if (toRight) moved else -moved) > 80.dp.toPx()) close() },
    ) { _, by -> moved += by }
}
