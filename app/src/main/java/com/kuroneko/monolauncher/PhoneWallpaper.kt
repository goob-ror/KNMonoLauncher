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
 * The phone's own wallpapers, following KN's wallpaper setting. The lock screen and the recents
 * screen belong to the phone, so this is the only way KN can color them: black, or KN's picture,
 * darkened and grey as on home.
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

    /** Paints home and lock screen: black, or [picture] darkened and grey as on home. Slow: call it off the main thread. */
    fun apply(ctx: Context, picture: Bitmap?, dim: Int, gray: Boolean): Boolean {
        val wm = WallpaperManager.getInstance(ctx)
        if (!wm.isWallpaperSupported || !wm.isSetWallpaperAllowed) return false
        val (w, h) = screenSize(ctx)
        return try {
            render(w, h, picture, dim, gray).let {
                wm.setBitmap(it, null, true, WallpaperManager.FLAG_SYSTEM)
                wm.setBitmap(it, null, true, WallpaperManager.FLAG_LOCK)
                it.recycle()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "couldn't set the wallpaper", e)
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }
}
