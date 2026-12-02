package com.akstudio.animate.core.rendering

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FillStyle
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StrokeStyle
import com.akstudio.animate.core.model.StrokeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class ShapeMorphCompatibility(
  val isCompatible: Boolean,
  val isExactMatch: Boolean,
  val reason: String? = null,
)

object ShapeMorphEvaluator {

  private val vectorMorphableTypes =
    setOf(
      ObjectType.RECTANGLE,
      ObjectType.OVAL,
      ObjectType.POLYGON,
      ObjectType.LINE,
      ObjectType.PEN_PATH,
      ObjectType.PENCIL_STROKE,
      ObjectType.BRUSH_STROKE,
    )

  fun analyzeCompatibility(
    startObjects: List<AnimationObject>,
    endObjects: List<AnimationObject>,
  ): ShapeMorphCompatibility {
    if (startObjects.isEmpty() || endObjects.isEmpty()) {
      return ShapeMorphCompatibility(
        isCompatible = false,
        isExactMatch = false,
        reason = "Shape Tween requires vector shapes on both start and end keyframes.",
      )
    }
    if (startObjects.size != endObjects.size) {
      return ShapeMorphCompatibility(
        isCompatible = false,
        isExactMatch = false,
        reason = "Object count mismatch (${startObjects.size} vs ${endObjects.size}); using safe fallback.",
      )
    }
    for (i in startObjects.indices) {
      val s = startObjects[i]
      val e = endObjects[i]
      if (s.objectType !in vectorMorphableTypes || e.objectType !in vectorMorphableTypes) {
        return ShapeMorphCompatibility(
          isCompatible = false,
          isExactMatch = false,
          reason = "Incompatible type for Shape Tween (${s.objectType} -> ${e.objectType}). Convert or use vector shapes.",
        )
      }
      val sClosed = isEffectivelyClosed(s)
      val eClosed = isEffectivelyClosed(e)
      if (sClosed != eClosed) {
        return ShapeMorphCompatibility(
          isCompatible = false,
          isExactMatch = false,
          reason = "Cannot cleanly morph open path with closed shape (${s.objectType} vs ${e.objectType}).",
        )
      }
    }
    val exact = startObjects.indices.all { i -> startObjects[i].objectType == endObjects[i].objectType }
    return ShapeMorphCompatibility(isCompatible = true, isExactMatch = exact, reason = null)
  }

  fun interpolateShapeObjects(
    startObjects: List<AnimationObject>,
    endObjects: List<AnimationObject>,
    t: Float,
  ): Pair<List<AnimationObject>, ShapeMorphCompatibility> {
    val compat = analyzeCompatibility(startObjects, endObjects)
    if (!compat.isCompatible) {
      // Safe fallback: cross-fade opacity cleanly without distorting incompatible topologies
      val safeObjs =
        if (t < 0.5f) {
          startObjects.map { it.copy(opacity = (it.opacity * (1f - t * 2f)).coerceIn(0f, 1f)) }
        } else {
          endObjects.map { it.copy(opacity = (it.opacity * ((t - 0.5f) * 2f)).coerceIn(0f, 1f)) }
        }
      return safeObjs to compat
    }

    val result =
      startObjects.indices.map { i ->
        morphSingleObject(startObjects[i], endObjects[i], t.coerceIn(0f, 1f))
      }
    return result to compat
  }

  private fun morphSingleObject(start: AnimationObject, end: AnimationObject, t: Float): AnimationObject {
    val fill = interpolateFillStyle(start.resolvedFillStyle(), end.resolvedFillStyle(), t)
    val stroke = interpolateStrokeStyle(start.resolvedStrokeStyle(), end.resolvedStrokeStyle(), t)
    val rot = lerp(start.rotationDegrees, end.rotationDegrees, t)
    val sx = lerp(start.scaleX, end.scaleX, t)
    val sy = lerp(start.scaleY, end.scaleY, t)
    val op = lerp(start.opacity, end.opacity, t).coerceIn(0f, 1f)
    val fillColor = if (fill.type == FillType.NONE) null else fill.colorArgb
    val strokeColor = if (stroke.type == StrokeType.NONE) null else stroke.colorArgb

    if (start.objectType == ObjectType.RECTANGLE && end.objectType == ObjectType.RECTANGLE) {
      return start.copy(
        x = lerp(start.x, end.x, t),
        y = lerp(start.y, end.y, t),
        width = lerp(start.width, end.width, t).coerceAtLeast(1f),
        height = lerp(start.height, end.height, t).coerceAtLeast(1f),
        cornerRadius = lerp(start.cornerRadius, end.cornerRadius, t).coerceAtLeast(0f),
        rotationDegrees = rot,
        scaleX = sx,
        scaleY = sy,
        opacity = op,
        fillColorArgb = fillColor,
        strokeColorArgb = strokeColor,
        strokeWidth = stroke.width,
        fillStyle = fill,
        strokeStyle = stroke,
      )
    }

    if (start.objectType == ObjectType.OVAL && end.objectType == ObjectType.OVAL) {
      return start.copy(
        x = lerp(start.x, end.x, t),
        y = lerp(start.y, end.y, t),
        width = lerp(start.width, end.width, t).coerceAtLeast(1f),
        height = lerp(start.height, end.height, t).coerceAtLeast(1f),
        rotationDegrees = rot,
        scaleX = sx,
        scaleY = sy,
        opacity = op,
        fillColorArgb = fillColor,
        strokeColorArgb = strokeColor,
        strokeWidth = stroke.width,
        fillStyle = fill,
        strokeStyle = stroke,
      )
    }

    val (rawStartPts, closed) = toCanonicalPathPoints(start)
    val (rawEndPts, _) = toCanonicalPathPoints(end)
    if (rawStartPts.isEmpty() || rawEndPts.isEmpty()) {
      return start.copy(opacity = op, fillStyle = fill, strokeStyle = stroke)
    }

    val targetCount =
      if (rawStartPts.size == rawEndPts.size) rawStartPts.size
      else max(max(rawStartPts.size, rawEndPts.size), 24).coerceAtMost(64)

    val normStart = if (rawStartPts.size == targetCount) rawStartPts else resamplePoints(rawStartPts, targetCount, closed)
    val normEnd = if (rawEndPts.size == targetCount) rawEndPts else resamplePoints(rawEndPts, targetCount, closed)

    val morphedPts =
      normStart.indices.map { idx ->
        val a = normStart[idx]
        val b = normEnd[idx]
        PathPoint(
          x = lerp(a.x, b.x, t),
          y = lerp(a.y, b.y, t),
          pressure = lerp(a.pressure, b.pressure, t),
          controlInX = lerpNullable(a.controlInX, b.controlInX, a.x, b.x, t),
          controlInY = lerpNullable(a.controlInY, b.controlInY, a.y, b.y, t),
          controlOutX = lerpNullable(a.controlOutX, b.controlOutX, a.x, b.x, t),
          controlOutY = lerpNullable(a.controlOutY, b.controlOutY, a.y, b.y, t),
          isCorner = a.isCorner && b.isCorner,
        )
      }

    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (p in morphedPts) {
      if (p.x < minX) minX = p.x
      if (p.y < minY) minY = p.y
      if (p.x > maxX) maxX = p.x
      if (p.y > maxY) maxY = p.y
    }

    val outType =
      if (start.objectType == ObjectType.LINE && end.objectType == ObjectType.LINE) ObjectType.LINE
      else ObjectType.PEN_PATH

    return start.copy(
      objectType = outType,
      x = minX,
      y = minY,
      width = (maxX - minX).coerceAtLeast(1f),
      height = (maxY - minY).coerceAtLeast(1f),
      points = morphedPts,
      isClosedPath = closed,
      rotationDegrees = rot,
      scaleX = sx,
      scaleY = sy,
      opacity = op,
      fillColorArgb = fillColor,
      strokeColorArgb = strokeColor,
      strokeWidth = stroke.width,
      fillStyle = fill,
      strokeStyle = stroke,
    )
  }

  fun toCanonicalPathPoints(obj: AnimationObject, sampleCount: Int = 24): Pair<List<PathPoint>, Boolean> =
    when (obj.objectType) {
      ObjectType.RECTANGLE -> {
        val x = obj.x
        val y = obj.y
        val w = obj.width.coerceAtLeast(1f)
        val h = obj.height.coerceAtLeast(1f)
        val pts =
          listOf(
            PathPoint(x, y, isCorner = true),
            PathPoint(x + w, y, isCorner = true),
            PathPoint(x + w, y + h, isCorner = true),
            PathPoint(x, y + h, isCorner = true),
          )
        pts to true
      }
      ObjectType.OVAL -> {
        val cx = obj.x + obj.width / 2f
        val cy = obj.y + obj.height / 2f
        val rx = max(1f, obj.width / 2f)
        val ry = max(1f, obj.height / 2f)
        val pts =
          (0 until sampleCount).map { idx ->
            val theta = -PI / 2.0 + (2.0 * PI * idx / sampleCount)
            PathPoint(
              x = cx + (rx * cos(theta)).toFloat(),
              y = cy + (ry * sin(theta)).toFloat(),
            )
          }
        pts to true
      }
      ObjectType.POLYGON -> {
        val cx = obj.x + obj.width / 2f
        val cy = obj.y + obj.height / 2f
        val rx = max(1f, obj.width / 2f)
        val ry = max(1f, obj.height / 2f)
        val sides = obj.polygonSides.coerceIn(3, 24)
        val totalVerts = if (obj.isStarShape) sides * 2 else sides
        val pts =
          (0 until totalVerts).map { i ->
            val angle = -PI / 2.0 + (2.0 * PI * i / totalVerts)
            val ratio = if (obj.isStarShape && i % 2 == 1) obj.starInnerRatio.coerceIn(0.15f, 0.9f) else 1f
            PathPoint(
              x = cx + (rx * ratio * cos(angle)).toFloat(),
              y = cy + (ry * ratio * sin(angle)).toFloat(),
              isCorner = true,
            )
          }
        pts to true
      }
      ObjectType.LINE -> {
        val pts =
          if (obj.points.size >= 2) obj.points
          else listOf(PathPoint(obj.x, obj.y), PathPoint(obj.x + obj.width, obj.y + obj.height))
        pts to false
      }
      else -> obj.points to obj.isClosedPath
    }

  private fun resamplePoints(points: List<PathPoint>, targetCount: Int, closed: Boolean): List<PathPoint> {
    if (points.isEmpty() || targetCount <= 1) return points
    val segPts = if (closed) points + points.first() else points
    val cumDist = FloatArray(segPts.size)
    var totalLen = 0f
    for (i in 1 until segPts.size) {
      totalLen += hypot((segPts[i].x - segPts[i - 1].x).toDouble(), (segPts[i].y - segPts[i - 1].y).toDouble()).toFloat()
      cumDist[i] = totalLen
    }
    if (totalLen < 1e-3f) {
      return List(targetCount) { points.first() }
    }
    val stepDenom = if (closed) targetCount.toFloat() else (targetCount - 1).coerceAtLeast(1).toFloat()
    val resampled = ArrayList<PathPoint>(targetCount)
    var segIdx = 0
    for (k in 0 until targetCount) {
      val targetDist = (k / stepDenom) * totalLen
      while (segIdx < cumDist.lastIndex - 1 && cumDist[segIdx + 1] < targetDist) {
        segIdx++
      }
      val d0 = cumDist[segIdx]
      val d1 = cumDist[segIdx + 1]
      val segLen = (d1 - d0).coerceAtLeast(1e-4f)
      val localT = ((targetDist - d0) / segLen).coerceIn(0f, 1f)
      val a = segPts[segIdx]
      val b = segPts[segIdx + 1]
      resampled.add(
        PathPoint(
          x = lerp(a.x, b.x, localT),
          y = lerp(a.y, b.y, localT),
          pressure = lerp(a.pressure, b.pressure, localT),
        ),
      )
    }
    return resampled
  }

  private fun isEffectivelyClosed(obj: AnimationObject): Boolean =
    when (obj.objectType) {
      ObjectType.RECTANGLE, ObjectType.OVAL, ObjectType.POLYGON -> true
      ObjectType.LINE -> false
      else -> obj.isClosedPath
    }

  fun interpolateColorArgb(startArgb: Long, endArgb: Long, t: Float): Long {
    val u = t.coerceIn(0f, 1f)
    val sa = (startArgb ushr 24) and 0xFF
    val sr = (startArgb ushr 16) and 0xFF
    val sg = (startArgb ushr 8) and 0xFF
    val sb = startArgb and 0xFF

    val ea = (endArgb ushr 24) and 0xFF
    val er = (endArgb ushr 16) and 0xFF
    val eg = (endArgb ushr 8) and 0xFF
    val eb = endArgb and 0xFF

    val a = (sa + (ea - sa) * u).roundToInt().coerceIn(0, 255).toLong()
    val r = (sr + (er - sr) * u).roundToInt().coerceIn(0, 255).toLong()
    val g = (sg + (eg - sg) * u).roundToInt().coerceIn(0, 255).toLong()
    val b = (sb + (eb - sb) * u).roundToInt().coerceIn(0, 255).toLong()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
  }

  private fun interpolateFillStyle(start: FillStyle, end: FillStyle, t: Float): FillStyle {
    if (start.type == FillType.NONE && end.type == FillType.NONE) return start
    val activeColorStart = if (start.type == FillType.NONE) end.colorArgb else start.colorArgb
    val activeColorEnd = if (end.type == FillType.NONE) start.colorArgb else end.colorArgb
    val activeOpacityStart = if (start.type == FillType.NONE) 0f else start.opacity
    val activeOpacityEnd = if (end.type == FillType.NONE) 0f else end.opacity
    val type =
      if (start.type == FillType.NONE) end.type
      else start.type
    return start.copy(
      type = type,
      colorArgb = interpolateColorArgb(activeColorStart, activeColorEnd, t),
      secondaryColorArgb = interpolateColorArgb(start.secondaryColorArgb, end.secondaryColorArgb, t),
      gradientAngleDegrees = lerp(start.gradientAngleDegrees, end.gradientAngleDegrees, t),
      opacity = lerp(activeOpacityStart, activeOpacityEnd, t).coerceIn(0f, 1f),
    )
  }

  private fun interpolateStrokeStyle(start: StrokeStyle, end: StrokeStyle, t: Float): StrokeStyle {
    if (start.type == StrokeType.NONE && end.type == StrokeType.NONE) return start
    val activeColorStart = if (start.type == StrokeType.NONE) end.colorArgb else start.colorArgb
    val activeColorEnd = if (end.type == StrokeType.NONE) start.colorArgb else end.colorArgb
    val activeWStart = if (start.type == StrokeType.NONE) 0f else start.width
    val activeWEnd = if (end.type == StrokeType.NONE) 0f else end.width
    val activeOpStart = if (start.type == StrokeType.NONE) 0f else start.opacity
    val activeOpEnd = if (end.type == StrokeType.NONE) 0f else end.opacity
    return start.copy(
      type = if (start.type == StrokeType.NONE) end.type else start.type,
      colorArgb = interpolateColorArgb(activeColorStart, activeColorEnd, t),
      width = lerp(activeWStart, activeWEnd, t).coerceAtLeast(0.5f),
      opacity = lerp(activeOpStart, activeOpEnd, t).coerceIn(0f, 1f),
    )
  }

  private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

  private fun lerpNullable(
    a: Float?,
    b: Float?,
    fallbackA: Float,
    fallbackB: Float,
    t: Float,
  ): Float? {
    if (a == null && b == null) return null
    val va = a ?: fallbackA
    val vb = b ?: fallbackB
    return lerp(va, vb, t)
  }
}
