package com.akstudio.animate.feature.drawing.renderer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.feature.drawing.engine.VectorPathEngine

/**
 * Standalone Android Canvas vector overlay helper for custom preview gizmos and path inspection
 * outside Compose UI composables.
 */
class VectorOverlayRenderer {
  private val guidePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.5f
      color = 0xFF00D2FF.toInt()
      pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    }

  private val anchorPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.WHITE
    }

  private val scratchPath = Path()

  fun drawEditablePathOutline(
    canvas: Canvas,
    obj: AnimationObject,
    zoomScale: Float = 1f,
  ) {
    if (obj.points.isEmpty()) return
    val inv = 1f / zoomScale.coerceAtLeast(0.2f)
    guidePaint.strokeWidth = 1.5f * inv
    scratchPath.set(VectorPathEngine.toAndroidPath(obj.points, obj.isClosedPath))
    canvas.drawPath(scratchPath, guidePaint)

    val half = 4.5f * inv
    obj.points.forEach { pt: PathPoint ->
      canvas.drawRect(pt.x - half, pt.y - half, pt.x + half, pt.y + half, anchorPaint)
      canvas.drawRect(pt.x - half, pt.y - half, pt.x + half, pt.y + half, guidePaint)
    }
  }
}
