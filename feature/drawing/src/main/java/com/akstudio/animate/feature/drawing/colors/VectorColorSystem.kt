package com.akstudio.animate.feature.drawing.colors

import android.graphics.Color
import kotlin.math.roundToInt

object VectorColorSystem {

  fun parseHexArgb(input: String): Long? {
    val clean = input.trim().removePrefix("#").uppercase()
    return when (clean.length) {
      6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
      8 -> clean.toLongOrNull(16)
      else -> null
    }
  }

  fun formatHex(colorArgb: Long, includeAlpha: Boolean = true): String {
    val c = colorArgb.toInt()
    return if (includeAlpha) {
      String.format("#%08X", c)
    } else {
      String.format("#%06X", c and 0xFFFFFF)
    }
  }

  fun toRgbaComponents(colorArgb: Long): IntArray {
    val c = colorArgb.toInt()
    return intArrayOf(
      Color.red(c),
      Color.green(c),
      Color.blue(c),
      Color.alpha(c),
    )
  }

  fun fromRgba(r: Int, g: Int, b: Int, a: Int = 255): Long =
    (Color.argb(a.coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)).toLong() and 0xFFFFFFFFL)

  fun toHsv(colorArgb: Long): FloatArray {
    val hsv = FloatArray(3)
    Color.colorToHSV(colorArgb.toInt(), hsv)
    return hsv
  }

  fun fromHsv(hue: Float, saturation: Float, value: Float, alpha: Float = 1f): Long {
    val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val c = Color.HSVToColor(a, floatArrayOf(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))
    return c.toLong() and 0xFFFFFFFFL
  }

  fun pushRecentColor(recent: List<Long>, newColor: Long, maxSize: Int = 12): List<Long> =
    (listOf(newColor) + recent.filterNot { it == newColor }).take(maxSize)
}
