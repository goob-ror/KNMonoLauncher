package com.kuroneko.monolauncher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A picture chosen as the home wallpaper, copied into app storage and scaled to the screen. */
object Wallpaper {
    private const val FILE = "wallpaper.jpg"

    fun hasImage(ctx: Context) = File(ctx.filesDir, FILE).exists()
    /** Changes whenever a new picture is saved. */
    fun stamp(ctx: Context) = File(ctx.filesDir, FILE).lastModified()

    /** Decodes [uri] at about screen size (so a 50 MP photo doesn't use 200 MB) and saves it. */
    suspend fun save(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val dm = ctx.resources.displayMetrics
            val maxSide = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(720)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@withContext false
            File(ctx.filesDir, FILE).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bmp.recycle()
            true
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }

    suspend fun load(ctx: Context): Bitmap? = withContext(Dispatchers.IO) {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) null else try { BitmapFactory.decodeFile(f.path) } catch (e: Throwable) { null }
    }
}

/**
 * Small app icons for the drawer and pinned apps, loaded off the main thread and kept in a
 * size-limited cache (about 3 MB) so scrolling stays smooth on a low-end phone.
 */
object AppIcons {
    private val cache = object : LruCache<String, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(app: AppEntry): Bitmap? = cache.get(app.key)

    suspend fun load(ctx: Context, app: AppEntry, sizePx: Int): Bitmap? {
        cache.get(app.key)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val d = ctx.packageManager.getActivityIcon(ComponentName(app.packageName, app.activityName))
                d.toBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also { cache.put(app.key, it) }
            } catch (e: Exception) {
                null
            }
        }
    }

    fun clear() = cache.evictAll()
}
