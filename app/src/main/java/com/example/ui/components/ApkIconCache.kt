package com.example.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight in-memory LRU cache for extracting real application icons from local `.apk` files
 * using `PackageManager.getPackageArchiveInfo`, keeping dual-pane scrolling smooth.
 */
object ApkIconCache {

    private val cache = LruCache<String, ImageBitmap>(120)

    private fun cacheKey(path: String, sizeBytes: Long, lastModified: Long): String =
        "$path|$sizeBytes|$lastModified"

    fun getCached(path: String, sizeBytes: Long, lastModified: Long): ImageBitmap? =
        cache.get(cacheKey(path, sizeBytes, lastModified))

    suspend fun loadApkIcon(
        context: Context,
        path: String,
        sizeBytes: Long,
        lastModified: Long
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = cacheKey(path, sizeBytes, lastModified)
        cache.get(key)?.let { return@withContext it }

        val bmp = runCatching {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val pkgInfo = pm.getPackageArchiveInfo(path, PackageManager.GET_META_DATA)
                ?: return@runCatching null
            val appInfo = pkgInfo.applicationInfo ?: return@runCatching null
            appInfo.sourceDir = path
            appInfo.publicSourceDir = path
            val drawable = runCatching { appInfo.loadIcon(pm) }.getOrNull()
                ?: runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                ?: return@runCatching null
            drawableToBitmap(drawable, maxSizePx = 128).asImageBitmap()
        }.getOrNull()

        if (bmp != null) {
            cache.put(key, bmp)
        }
        bmp
    }

    private fun drawableToBitmap(drawable: Drawable, maxSizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            return if (src.width > maxSizePx || src.height > maxSizePx) {
                Bitmap.createScaledBitmap(src, maxSizePx, maxSizePx, true)
            } else {
                src
            }
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
