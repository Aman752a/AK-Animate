package com.akstudio.animate.core.rendering

import com.akstudio.animate.core.model.MotionPathData
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.PathPoint
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

data class MotionPathSample(
  val x: Float,
  val y: Float,
  val tangentAngleDegrees: Float,
)

object MotionPathEvaluator {

  fun createDefaultPath(
    mode: MotionPathMode,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    orientToPath: Boolean = false,
  ): MotionPathData {
    val dx = endX - startX
    val dy = endY - startY
    val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    // Perpendicular offset so CURVED / BEZIER starts with a visible curve rather than degenerate flat line
    val nx = -dy / len
    val ny = dx / len
    val arcLift = (len * 0.28f).coerceIn(36f, 160f)
    val midX = (startX + endX) * 0.5f + nx * arcLift
    val midY = (startY + endY) * 0.5f + ny * arcLift

    val points =
      when (mode) {
        MotionPathMode.STRAIGHT ->
          listOf(PathPoint(x = startX, y = startY), PathPoint(x = endX, y = endY))
        MotionPathMode.CURVED ->
          listOf(
            PathPoint(x = startX, y = startY),
            PathPoint(x = midX, y = midY),
            PathPoint(x = endX, y = endY),
          )
        MotionPathMode.BEZIER ->
          listOf(
            PathPoint(
              x = startX,
              y = startY,
              controlOutX = startX + dx * 0.33f + nx * arcLift,
              controlOutY = startY + dy * 0.33f + ny * arcLift,
            ),
            PathPoint(
              x = endX,
              y = endY,
              controlInX = startX + dx * 0.67f - nx * arcLift * 0.45f,
              controlInY = startY + dy * 0.67f - ny * arcLift * 0.45f,
            ),
          )
      }
    return MotionPathData(mode = mode, points = points, orientToPath = orientToPath)
  }

  fun convertMode(
    existing: MotionPathData,
    newMode: MotionPathMode,
    fallbackStartX: Float,
    fallbackStartY: Float,
    fallbackEndX: Float,
    fallbackEndY: Float,
  ): MotionPathData {
    val startPt = existing.points.firstOrNull() ?: PathPoint(fallbackStartX, fallbackStartY)
    val endPt = existing.points.lastOrNull() ?: PathPoint(fallbackEndX, fallbackEndY)
    if (existing.mode == newMode && existing.points.size >= 2) return existing
    return createDefaultPath(
      mode = newMode,
      startX = startPt.x,
      startY = startPt.y,
      endX = endPt.x,
      endY = endPt.y,
      orientToPath = existing.orientToPath,
    )
  }

  fun updateEndpoints(
    existing: MotionPathData,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
  ): MotionPathData {
    if (existing.points.size < 2) {
      return createDefaultPath(existing.mode, startX, startY, endX, endY, existing.orientToPath)
    }
    val oldFirst = existing.points.first()
    val oldLast = existing.points.last()
    val startDx = startX - oldFirst.x
    val startDy = startY - oldFirst.y
    val endDx = endX - oldLast.x
    val endDy = endY - oldLast.y

    val updated =
      existing.points.mapIndexed { idx, pt ->
        when (idx) {
          0 ->
            pt.copy(
              x = startX,
              y = startY,
              controlOutX = pt.controlOutX?.plus(startDx),
              controlOutY = pt.controlOutY?.plus(startDy),
            )
          existing.points.lastIndex ->
            pt.copy(
              x = endX,
              y = endY,
              controlInX = pt.controlInX?.plus(endDx),
              controlInY = pt.controlInY?.plus(endDy),
            )
          else ->
            pt.copy(
              x = pt.x + (startDx + endDx) * 0.5f,
              y = pt.y + (startDy + endDy) * 0.5f,
            )
        }
      }
    return existing.copy(points = updated)
  }

  fun evaluate(path: MotionPathData, rawT: Float): MotionPathSample {
    val pts = path.points
    if (pts.isEmpty()) return MotionPathSample(0f, 0f, 0f)
    if (pts.size == 1) return MotionPathSample(pts[0].x, pts[0].y, 0f)
    val t = rawT.coerceIn(0f, 1f)

    return when (path.mode) {
      MotionPathMode.STRAIGHT -> {
        val p0 = pts.first()
        val p1 = pts.last()
        val x = p0.x + (p1.x - p0.x) * t
        val y = p0.y + (p1.y - p0.y) * t
        val angle = Math.toDegrees(atan2((p1.y - p0.y).toDouble(), (p1.x - p0.x).toDouble())).toFloat()
        MotionPathSample(x, y, angle)
      }
      MotionPathMode.CURVED -> {
        if (pts.size == 3) {
          evaluateQuadratic(pts[0], pts[1], pts[2], t)
        } else {
          evaluateMultiSegment(pts, t)
        }
      }
      MotionPathMode.BEZIER -> evaluateMultiSegment(pts, t)
    }
  }

  fun samplePreview(path: MotionPathData, steps: Int = 32): List<MotionPathSample> {
    if (path.points.size < 2) return emptyList()
    val safeSteps = steps.coerceIn(4, 120)
    return (0..safeSteps).map { i ->
      evaluate(path, i / safeSteps.toFloat())
    }
  }

  private fun evaluateQuadratic(p0: PathPoint, p1: PathPoint, p2: PathPoint, t: Float): MotionPathSample {
    val u = 1f - t
    val x = u * u * p0.x + 2f * u * t * p1.x + t * t * p2.x
    val y = u * u * p0.y + 2f * u * t * p1.y + t * t * p2.y
    val dx = 2f * u * (p1.x - p0.x) + 2f * t * (p2.x - p1.x)
    val dy = 2f * u * (p1.y - p0.y) + 2f * t * (p2.y - p1.y)
    val angle =
      if (dx == 0f && dy == 0f) {
        Math.toDegrees(atan2((p2.y - p0.y).toDouble(), (p2.x - p0.x).toDouble())).toFloat()
      } else {
        Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
      }
    return MotionPathSample(x, y, angle)
  }

  private fun evaluateMultiSegment(pts: List<PathPoint>, t: Float): MotionPathSample {
    val segCount = pts.lastIndex
    if (segCount <= 0) return MotionPathSample(pts[0].x, pts[0].y, 0f)
    val scaled = (t * segCount).coerceIn(0f, segCount.toFloat())
    val segIndex = scaled.toInt().coerceIn(0, segCount - 1)
    val localT = (scaled - segIndex).coerceIn(0f, 1f)
    val a = pts[segIndex]
    val b = pts[segIndex + 1]
    val c1x = a.controlOutX ?: (a.x + (b.x - a.x) * 0.33f)
    val c1y = a.controlOutY ?: (a.y + (b.y - a.y) * 0.33f)
    val c2x = b.controlInX ?: (a.x + (b.x - a.x) * 0.67f)
    val c2y = b.controlInY ?: (a.y + (b.y - a.y) * 0.67f)

    val u = 1f - localT
    val x = u * u * u * a.x + 3f * u * u * localT * c1x + 3f * u * localT * localT * c2x + localT * localT * localT * b.x
    val y = u * u * u * a.y + 3f * u * u * localT * c1y + 3f * u * localT * localT * c2y + localT * localT * localT * b.y
    val dx = 3f * u * u * (c1x - a.x) + 6f * u * localT * (c2x - c1x) + 3f * localT * localT * (b.x - c2x)
    val dy = 3f * u * u * (c1y - a.y) + 6f * u * localT * (c2y - c1y) + 3f * localT * localT * (b.y - c2y)
    val angle =
      if (dx == 0f && dy == 0f) {
        (atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()) * 180.0 / PI).toFloat()
      } else {
        (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
      }
    return MotionPathSample(x, y, angle)
  }
}
