package com.akstudio.animate.feature.drawing.selection

import android.graphics.Matrix
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.feature.drawing.engine.VectorPathEngine
import com.akstudio.animate.feature.drawing.models.SubselectionHandleKind
import com.akstudio.animate.feature.drawing.models.SubselectionTarget
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object VectorSelectionEngine {

  fun hitTestTopObject(
    objects: List<AnimationObject>,
    stageX: Float,
    stageY: Float,
    tolerance: Float = 18f,
  ): AnimationObject? {
    for (i in objects.lastIndex downTo 0) {
      val obj = objects[i]
      if (!obj.isVisible) continue
      if (isPointInObject(obj, stageX, stageY, tolerance)) {
        return obj
      }
    }
    return null
  }

  fun isPointInObject(
    obj: AnimationObject,
    stageX: Float,
    stageY: Float,
    tolerance: Float = 16f,
  ): Boolean {
    val local = toObjectLocal(obj, stageX, stageY)
    val lx = local.first
    val ly = local.second

    if (obj.objectType in setOf(ObjectType.BRUSH_STROKE, ObjectType.PENCIL_STROKE, ObjectType.LINE) ||
      (obj.objectType == ObjectType.PEN_PATH && !obj.isClosedPath)
    ) {
      val strokeTol = max(tolerance, obj.strokeWidth / 2f + 10f)
      return VectorPathEngine.hitDistanceToObject(obj, lx, ly) <= strokeTol
    }

    if (obj.objectType == ObjectType.OVAL) {
      val rx = max(1f, obj.width / 2f) + tolerance
      val ry = max(1f, obj.height / 2f) + tolerance
      val cx = obj.x + obj.width / 2f
      val cy = obj.y + obj.height / 2f
      val dx = (lx - cx) / rx
      val dy = (ly - cy) / ry
      return dx * dx + dy * dy <= 1f
    }

    return lx in (obj.x - tolerance)..(obj.x + obj.width + tolerance) &&
      ly in (obj.y - tolerance)..(obj.y + obj.height + tolerance)
  }

  fun selectByMarquee(
    objects: List<AnimationObject>,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
  ): Set<String> {
    val minX = min(x1, x2)
    val maxX = max(x1, x2)
    val minY = min(y1, y2)
    val maxY = max(y1, y2)
    return objects
      .filter { obj ->
        obj.isVisible &&
          obj.x + obj.width >= minX &&
          obj.x <= maxX &&
          obj.y + obj.height >= minY &&
          obj.y <= maxY
      }
      .map { it.objectId }
      .toSet()
  }

  fun selectByLasso(
    objects: List<AnimationObject>,
    lassoPolygon: List<PathPoint>,
  ): Set<String> {
    if (lassoPolygon.size < 3) return emptySet()
    return objects
      .filter { obj ->
        if (!obj.isVisible) return@filter false
        val cx = obj.x + obj.width / 2f
        val cy = obj.y + obj.height / 2f
        isPointInPolygon(cx, cy, lassoPolygon) ||
          obj.points.any { pt -> isPointInPolygon(pt.x, pt.y, lassoPolygon) }
      }
      .map { it.objectId }
      .toSet()
  }

  fun hitTestSubselectionHandle(
    obj: AnimationObject,
    stageX: Float,
    stageY: Float,
    tolerance: Float = 24f,
  ): SubselectionTarget? {
    val (lx, ly) = toObjectLocal(obj, stageX, stageY)
    // Check tangent handles first if points exist
    obj.points.forEachIndexed { index, pt ->
      val cOutX = pt.controlOutX
      val cOutY = pt.controlOutY
      if (cOutX != null && cOutY != null && hypot(lx - cOutX, ly - cOutY) <= tolerance) {
        return SubselectionTarget(obj.objectId, index, SubselectionHandleKind.CONTROL_OUT)
      }
      val cInX = pt.controlInX
      val cInY = pt.controlInY
      if (cInX != null && cInY != null && hypot(lx - cInX, ly - cInY) <= tolerance) {
        return SubselectionTarget(obj.objectId, index, SubselectionHandleKind.CONTROL_IN)
      }
    }
    obj.points.forEachIndexed { index, pt ->
      if (hypot(lx - pt.x, ly - pt.y) <= tolerance) {
        return SubselectionTarget(obj.objectId, index, SubselectionHandleKind.ANCHOR)
      }
    }
    return null
  }

  fun toObjectLocal(obj: AnimationObject, stageX: Float, stageY: Float): Pair<Float, Float> {
    if (obj.rotationDegrees == 0f && obj.scaleX == 1f && obj.scaleY == 1f) {
      return stageX to stageY
    }
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    val pivotY = obj.y + obj.height * obj.pivotOffsetY
    val matrix = Matrix()
    matrix.postTranslate(-pivotX, -pivotY)
    if (obj.scaleX != 1f || obj.scaleY != 1f) {
      matrix.postScale(obj.scaleX, obj.scaleY)
    }
    if (obj.rotationDegrees != 0f) {
      matrix.postRotate(obj.rotationDegrees)
    }
    matrix.postTranslate(pivotX, pivotY)

    val inverse = Matrix()
    if (!matrix.invert(inverse)) return stageX to stageY
    val pts = floatArrayOf(stageX, stageY)
    inverse.mapPoints(pts)
    return pts[0] to pts[1]
  }

  private fun isPointInPolygon(x: Float, y: Float, poly: List<PathPoint>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
      val xi = poly[i].x
      val yi = poly[i].y
      val xj = poly[j].x
      val yj = poly[j].y
      val intersect = ((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { it != 0f } ?: 0.0001f) + xi)
      if (intersect) inside = !inside
      j = i
    }
    return inside
  }
}
