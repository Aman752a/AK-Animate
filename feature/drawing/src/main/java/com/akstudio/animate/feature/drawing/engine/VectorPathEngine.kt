package com.akstudio.animate.feature.drawing.engine

import android.graphics.Path
import android.graphics.PathMeasure
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.feature.drawing.selection.VectorSelectionEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object VectorPathEngine {

  /**
   * Builds an Android [Path] from [PathPoint] nodes supporting linear, quadratic, and cubic Bezier segments.
   */
  fun toAndroidPath(points: List<PathPoint>, closed: Boolean): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
      val prev = points[i - 1]
      val curr = points[i]
      val cOutX = prev.controlOutX
      val cOutY = prev.controlOutY
      val cInX = curr.controlInX
      val cInY = curr.controlInY
      when {
        cOutX != null && cOutY != null && cInX != null && cInY != null ->
          path.cubicTo(cOutX, cOutY, cInX, cInY, curr.x, curr.y)
        cOutX != null && cOutY != null ->
          path.quadTo(cOutX, cOutY, curr.x, curr.y)
        cInX != null && cInY != null ->
          path.quadTo(cInX, cInY, curr.x, curr.y)
        else ->
          path.lineTo(curr.x, curr.y)
      }
    }
    if (closed && points.size > 2) {
      val last = points.last()
      val first = points.first()
      val cOutX = last.controlOutX
      val cOutY = last.controlOutY
      val cInX = first.controlInX
      val cInY = first.controlInY
      when {
        cOutX != null && cOutY != null && cInX != null && cInY != null ->
          path.cubicTo(cOutX, cOutY, cInX, cInY, first.x, first.y)
        cOutX != null && cOutY != null ->
          path.quadTo(cOutX, cOutY, first.x, first.y)
        cInX != null && cInY != null ->
          path.quadTo(cInX, cInY, first.x, first.y)
      }
      path.close()
    }
    return path
  }

  fun measurePathLength(points: List<PathPoint>, closed: Boolean = false): Float {
    if (points.size < 2) return 0f
    val pm = PathMeasure(toAndroidPath(points, closed), closed)
    return pm.length
  }

  /**
   * Smooths raw freehand points via Douglas-Peucker simplification followed by Catmull-Rom cubic Bezier handle synthesis.
   */
  fun smoothFreehandPath(
    rawPoints: List<PathPoint>,
    smoothing: Float,
    generateCubicHandles: Boolean = true,
  ): List<PathPoint> {
    if (rawPoints.size <= 2) return rawPoints
    val s = smoothing.coerceIn(0f, 1f)
    if (s <= 0.05f) return rawPoints

    val epsilon = 0.8f + s * 6.5f
    val simplified = simplifyRdp(rawPoints, epsilon)
    if (!generateCubicHandles || simplified.size < 3) return simplified

    val tension = 0.18f + s * 0.16f
    return simplified.mapIndexed { idx, pt ->
      val prev = simplified.getOrNull(idx - 1)
      val next = simplified.getOrNull(idx + 1)
      when {
        prev != null && next != null -> {
          val tx = (next.x - prev.x) * tension
          val ty = (next.y - prev.y) * tension
          pt.copy(
            controlInX = pt.x - tx,
            controlInY = pt.y - ty,
            controlOutX = pt.x + tx,
            controlOutY = pt.y + ty,
          )
        }
        prev == null && next != null -> {
          pt.copy(
            controlOutX = pt.x + (next.x - pt.x) * tension,
            controlOutY = pt.y + (next.y - pt.y) * tension,
          )
        }
        prev != null && next == null -> {
          pt.copy(
            controlInX = pt.x - (pt.x - prev.x) * tension,
            controlInY = pt.y - (pt.y - prev.y) * tension,
          )
        }
        else -> pt
      }
    }
  }

  private fun simplifyRdp(points: List<PathPoint>, epsilon: Float): List<PathPoint> {
    if (points.size < 3) return points
    var maxDist = 0f
    var index = 0
    val start = points.first()
    val end = points.last()
    for (i in 1 until points.lastIndex) {
      val d = perpendicularDistance(points[i], start, end)
      if (d > maxDist) {
        maxDist = d
        index = i
      }
    }
    return if (maxDist > epsilon) {
      val left = simplifyRdp(points.subList(0, index + 1), epsilon)
      val right = simplifyRdp(points.subList(index, points.size), epsilon)
      left.dropLast(1) + right
    } else {
      listOf(start, end)
    }
  }

  private fun perpendicularDistance(p: PathPoint, a: PathPoint, b: PathPoint): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 0.0001f) return hypot(p.x - a.x, p.y - a.y)
    val t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq
    val projX = a.x + t * dx
    val projY = a.y + t * dy
    return hypot(p.x - projX, p.y - projY)
  }

  /**
   * Computes bounding box [x, y, width, height] from a list of anchor/control points.
   */
  fun computeBounds(points: List<PathPoint>): FloatArray {
    if (points.isEmpty()) return floatArrayOf(0f, 0f, 4f, 4f)
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (pt in points) {
      minX = min(minX, pt.x)
      minY = min(minY, pt.y)
      maxX = max(maxX, pt.x)
      maxY = max(maxY, pt.y)
      pt.controlInX?.let { minX = min(minX, it); maxX = max(maxX, it) }
      pt.controlInY?.let { minY = min(minY, it); maxY = max(maxY, it) }
      pt.controlOutX?.let { minX = min(minX, it); maxX = max(maxX, it) }
      pt.controlOutY?.let { minY = min(minY, it); maxY = max(maxY, it) }
    }
    return floatArrayOf(minX, minY, max(4f, maxX - minX), max(4f, maxY - minY))
  }

  /**
   * Converts shapes (RECTANGLE, OVAL, POLYGON, LINE) to editable [ObjectType.PEN_PATH] Bezier points
   * so Subselection can edit nodes on any shape!
   */
  fun ensureEditableVectorPoints(obj: AnimationObject): AnimationObject {
    if (obj.points.isNotEmpty()) return obj
    val pts =
      when (obj.objectType) {
        ObjectType.RECTANGLE -> {
          val x = obj.x
          val y = obj.y
          val r = obj.x + obj.width
          val b = obj.y + obj.height
          listOf(
            PathPoint(x, y, isCorner = true),
            PathPoint(r, y, isCorner = true),
            PathPoint(r, b, isCorner = true),
            PathPoint(x, b, isCorner = true),
          )
        }
        ObjectType.OVAL -> {
          val cx = obj.x + obj.width / 2f
          val cy = obj.y + obj.height / 2f
          val rx = obj.width / 2f
          val ry = obj.height / 2f
          val k = 0.5522848f
          listOf(
            PathPoint(cx, obj.y, controlInX = cx - rx * k, controlInY = obj.y, controlOutX = cx + rx * k, controlOutY = obj.y),
            PathPoint(obj.x + obj.width, cy, controlInX = obj.x + obj.width, controlInY = cy - ry * k, controlOutX = obj.x + obj.width, controlOutY = cy + ry * k),
            PathPoint(cx, obj.y + obj.height, controlInX = cx + rx * k, controlInY = obj.y + obj.height, controlOutX = cx - rx * k, controlOutY = obj.y + obj.height),
            PathPoint(obj.x, cy, controlInX = obj.x, controlInY = cy + ry * k, controlOutX = obj.x, controlOutY = cy - ry * k),
          )
        }
        ObjectType.POLYGON -> {
          val cx = obj.x + obj.width / 2f
          val cy = obj.y + obj.height / 2f
          val rx = obj.width / 2f
          val ry = obj.height / 2f
          val sides = obj.polygonSides.coerceIn(3, 24)
          val totalVerts = if (obj.isStarShape) sides * 2 else sides
          val innerRatio = obj.starInnerRatio.coerceIn(0.15f, 0.9f)
          (0 until totalVerts).map { i ->
            val angle = -PI / 2.0 + (2.0 * PI * i / totalVerts)
            val scale = if (obj.isStarShape && i % 2 == 1) innerRatio else 1f
            PathPoint(
              x = cx + (rx * scale * cos(angle)).toFloat(),
              y = cy + (ry * scale * sin(angle)).toFloat(),
              isCorner = true,
            )
          }
        }
        ObjectType.LINE -> listOf(PathPoint(obj.x, obj.y, isCorner = true), PathPoint(obj.x + obj.width, obj.y + obj.height, isCorner = true))
        else -> emptyList()
      }
    if (pts.isEmpty()) return obj
    return obj.copy(
      objectType = if (obj.objectType == ObjectType.LINE) ObjectType.LINE else ObjectType.PEN_PATH,
      points = pts,
      isClosedPath = obj.objectType != ObjectType.LINE,
    )
  }

  /**
   * Partial stroke eraser: samples curve with [PathMeasure] (or points directly) and splits a stroke into surviving chunks
   * outside the eraser circle. Returns null if the object wasn't hit, emptyList() if fully erased, or 1..N split strokes.
   */
  fun partialEraseStroke(
    obj: AnimationObject,
    eraseX: Float,
    eraseY: Float,
    eraseRadius: Float,
  ): List<AnimationObject>? {
    if (obj.objectType !in setOf(ObjectType.BRUSH_STROKE, ObjectType.PENCIL_STROKE, ObjectType.PEN_PATH, ObjectType.LINE)) {
      return null
    }
    val sourcePoints =
      if (obj.points.size >= 2) obj.points
      else listOf(PathPoint(obj.x, obj.y), PathPoint(obj.x + obj.width, obj.y + obj.height))

    val (localEraseX, localEraseY) = VectorSelectionEngine.toObjectLocal(obj, eraseX, eraseY)
    val sampled = sampleDensePointsForErase(sourcePoints, obj.isClosedPath)
    var touched = false
    val chunks = mutableListOf<MutableList<PathPoint>>()
    var currentChunk = mutableListOf<PathPoint>()

    for (pt in sampled) {
      val hit = hypot(pt.x - localEraseX, pt.y - localEraseY) <= eraseRadius
      if (hit) {
        touched = true
        if (currentChunk.size >= 2) {
          chunks.add(currentChunk)
        }
        currentChunk = mutableListOf()
      } else {
        currentChunk.add(pt)
      }
    }
    if (currentChunk.size >= 2) {
      chunks.add(currentChunk)
    }

    if (!touched) return null
    if (chunks.isEmpty()) return emptyList()

    return chunks.mapIndexed { idx, pts ->
      val bounds = computeBounds(pts)
      obj.copy(
        objectId = if (idx == 0) obj.objectId else IdGenerator.newId("obj"),
        x = bounds[0],
        y = bounds[1],
        width = bounds[2],
        height = bounds[3],
        points = pts,
        isClosedPath = false,
      )
    }
  }

  private fun sampleDensePointsForErase(points: List<PathPoint>, closed: Boolean): List<PathPoint> {
    val hasCurves = points.any { it.controlInX != null || it.controlOutX != null }
    if (!hasCurves) {
      // Subdivide long straight segments so erasing middle of a line works cleanly
      val dense = mutableListOf<PathPoint>()
      val edgeCount = if (closed && points.size > 2) points.size else points.lastIndex
      for (i in 0 until edgeCount) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        dense.add(a)
        val dist = hypot(b.x - a.x, b.y - a.y)
        val steps = (dist / 8f).toInt().coerceIn(0, 64)
        for (s in 1 until steps) {
          val t = s.toFloat() / steps.toFloat()
          dense.add(
            PathPoint(
              x = a.x + (b.x - a.x) * t,
              y = a.y + (b.y - a.y) * t,
              pressure = a.pressure + (b.pressure - a.pressure) * t,
            ),
          )
        }
      }
      if (closed && points.size > 2) dense.add(points.first()) else dense.add(points.last())
      return dense
    }

    val pm = PathMeasure(toAndroidPath(points, closed), closed)
    val len = pm.length
    if (len <= 1f) return points
    val step = max(6f, len / 180f)
    val pos = FloatArray(2)
    val result = mutableListOf<PathPoint>()
    var d = 0f
    while (d <= len) {
      pm.getPosTan(d, pos, null)
      result.add(PathPoint(pos[0], pos[1], points.firstOrNull()?.pressure ?: 1f))
      d += step
    }
    pm.getPosTan(len, pos, null)
    result.add(PathPoint(pos[0], pos[1], points.lastOrNull()?.pressure ?: 1f))
    return result
  }

  fun hitDistanceToObject(obj: AnimationObject, x: Float, y: Float): Float {
    if (obj.points.size < 2) {
      val cx = obj.x + obj.width / 2f
      val cy = obj.y + obj.height / 2f
      return if (x in obj.x..(obj.x + obj.width) && y in obj.y..(obj.y + obj.height)) 0f else hypot(x - cx, y - cy)
    }
    val pm = PathMeasure(toAndroidPath(obj.points, obj.isClosedPath), obj.isClosedPath)
    val len = pm.length
    if (len <= 0.5f) return hypot(x - obj.points[0].x, y - obj.points[0].y)
    val step = max(6f, len / 80f)
    val pos = FloatArray(2)
    var minDist = Float.POSITIVE_INFINITY
    var d = 0f
    while (d <= len) {
      pm.getPosTan(d, pos, null)
      minDist = min(minDist, hypot(x - pos[0], y - pos[1]))
      d += step
    }
    return abs(minDist)
  }
}
