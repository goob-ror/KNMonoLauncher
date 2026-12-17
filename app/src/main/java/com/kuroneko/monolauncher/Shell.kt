package com.kuroneko.monolauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val SHIZUKU_REQUEST = 4242

enum class ShizukuState { NotInstalled, NotRunning, NoPermission, Ready }

/**
 * Runs a few privileged commands (force stop, disable/enable an app, lock the screen) through
 * Shizuku, which gives ADB-level ("shell") access without root. Nothing here works until the user
 * has installed Shizuku, started it and allowed KN.
 */
object Shell {
    fun state(context: Context): ShizukuState {
        val running = try { Shizuku.pingBinder() && !Shizuku.isPreV11() } catch (e: Throwable) { false }
        if (!running) return if (isInstalled(context)) ShizukuState.NotRunning else ShizukuState.NotInstalled
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) {
            false
        }
        return if (granted) ShizukuState.Ready else ShizukuState.NoPermission
    }

    private fun isInstalled(context: Context) = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun requestPermission() {
        try { Shizuku.requestPermission(SHIZUKU_REQUEST) } catch (e: Throwable) { }
    }

    /** Opens the Shizuku app to start it, or its Play Store page when it isn't installed. */
    fun openShizuku(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launch != null) {
            Apps.start(context, launch)
            return
        }
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))
        if (market.resolveActivity(context.packageManager) != null) Apps.start(context, market)
        else Apps.start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")))
    }

    // Shizuku 13 keeps newProcess private (it wants a UserService for long-lived work). For a few
    // one-shot commands calling it directly is simpler; proguard-rules.pro keeps the method.
    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
        ).apply { isAccessible = true }
    }

    /** Runs [cmd] as the shell user. Returns true when it exited with 0. */
    suspend fun run(context: Context, cmd: Array<String>?): Boolean = withContext(Dispatchers.IO) {
        if (cmd == null || state(context) != ShizukuState.Ready) return@withContext false
        withTimeoutOrNull(10_000) {
            try {
                val p = newProcess.invoke(null, cmd, null, null) as Process
                val finished = p.waitFor(8, TimeUnit.SECONDS)
                if (!finished) p.destroy()
                finished && p.exitValue() == 0
            } catch (e: Throwable) {
                false
            }
        } ?: false
    }

    suspend fun forceStop(context: Context, pkg: String) =
        pkg != context.packageName && run(context, forceStopCommand(pkg))

    suspend fun disable(context: Context, pkg: String) =
        pkg != context.packageName && run(context, disableCommand(pkg))

    suspend fun enable(context: Context, pkg: String) = run(context, enableCommand(pkg))

    suspend fun lockScreen(context: Context) = run(context, LOCK_SCREEN_COMMAND)
}
