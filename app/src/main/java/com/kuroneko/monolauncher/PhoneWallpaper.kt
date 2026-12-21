package com.kuroneko.monolauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.WindowManager

/**
 * The phone's own wallpaper in KN's look. The lock screen and the recents screen belong to the
 * phone, so this is the only way KN can color them: the home one black (recents shows it behind
 * the open apps), the lock one black or KN's own picture, darkened and grey as on home.
 */
object PhoneWallpaper {
    private const val TAG = "PhoneWallpaper"

    private fun screenSize(ctx: Context): Pair<Int, Int> {
        val wm = ctx.getSystemService(WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    /** Black, or [picture] filling the screen, made grey if [gray] and darkened by [dim] percent. */
    fun render(w: Int, h: Int, picture: Bitmap?, dim: Int, gray: Boolean): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        if (picture != null) {
            val (l, t, r, b) = coverCrop(picture.width, picture.height, w, h)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            if (gray) paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            canvas.drawBitmap(picture, Rect(l, t, r, b), Rect(0, 0, w, h), paint)
            canvas.drawColor(Color.argb(dim.coerceIn(0, 100) * 255 / 100, 0, 0, 0))
        }
        return out
    }

    /**
     * Sets or clears the phone's wallpapers. [lock] / [home] say which ones are KN's; one that was
     * KN's before ([wasLock] / [wasHome]) and isn't any more goes back to the phone's standard one.
     * [picture] is null for a black lock screen. Slow, so call it off the main thread.
     */
    fun apply(ctx: Context, lock: Boolean, home: Boolean, picture: Bitmap?, dim: Int, gray: Boolean, wasLock: Boolean, wasHome: Boolean): Boolean {
        val wm = WallpaperManager.getInstance(ctx)
        if (!wm.isWallpaperSupported || !wm.isSetWallpaperAllowed) return false
        val (w, h) = screenSize(ctx)
        return try {
            if (home) render(w, h, null, 0, false).let { wm.setBitmap(it, null, true, WallpaperManager.FLAG_SYSTEM); it.recycle() }
            else if (wasHome) wm.clear(WallpaperManager.FLAG_SYSTEM)
            if (lock) render(w, h, picture, dim, gray).let { wm.setBitmap(it, null, true, WallpaperManager.FLAG_LOCK); it.recycle() }
            else if (wasLock) wm.clear(WallpaperManager.FLAG_LOCK)
            true
        } catch (e: Exception) {
            Log.w(TAG, "couldn't set the wallpaper", e)
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }
}
