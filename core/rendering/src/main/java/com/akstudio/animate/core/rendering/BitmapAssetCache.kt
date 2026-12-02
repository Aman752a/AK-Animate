package com.akstudio.animate.core.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

class BitmapAssetCache(maxMemoryBytes: Int = (Runtime.getRuntime().maxMemory() / 8L).toInt().coerceAtLeast(8 * 1024 * 1024)) {
  private val cache =
    object : LruCache<String, Bitmap>(maxMemoryBytes) {
      override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

  fun getOrLoad(key: String, file: File?, maxDimensionPx: Int = 2048): Bitmap? {
    cache.get(key)?.let { if (!it.isRecycled) return it }
    if (file == null || !file.exists()) return null

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimensionPx || bounds.outHeight / sampleSize > maxDimensionPx) {
      sampleSize *= 2
    }
    val opts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    cache.put(key, decoded)
    return decoded
  }

  fun clear() {
    cache.evictAll()
  }
}
