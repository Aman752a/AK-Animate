package com.akstudio.animate.feature.drawing.transforms

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.feature.drawing.engine.VectorPathEngine
import com.akstudio.animate.feature.drawing.models.SubselectionHandleKind
import com.akstudio.animate.feature.drawing.models.SubselectionTarget
import com.akstudio.animate.feature.drawing.models.TransformHandle
import com.akstudio.animate.feature.drawing.selection.VectorSelectionEngine
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object VectorTransformEngine {

  fun detectFreeTransformHandle(
    obj: AnimationObject,
    stageX: Float,
    stageY: Float,
    tolerance: Float = 26f,
  ): TransformHandle? {
    val (lx, ly) = VectorSelectionEngine.toObjectLocal(obj, stageX, stageY)
    val left = obj.x
    val top = obj.y
    val right = obj.x + obj.width
    val bottom = obj.y + obj.height
    val midX = (left + right) / 2f
    val midY = (top + bottom) / 2f
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    val pivotY = obj.y + obj.height * obj.pivotOffsetY

    val rotY = top - 24f
    if (hypot(lx - midX, ly - rotY) <= tolerance) return TransformHandle.ROTATE_TOP
    if (hypot(lx - pivotX, ly - pivotY) <= tolerance * 0.7f) return TransformHandle.PIVOT_CENTER

    val handles =
      listOf(
        TransformHandle.TOP_LEFT to (left to top),
        TransformHandle.TOP_CENTER to (midX to top),
        TransformHandle.TOP_RIGHT to (right to top),
        TransformHandle.MIDDLE_RIGHT to (right to midY),
        TransformHandle.BOTTOM_RIGHT to (right to bottom),
        TransformHandle.BOTTOM_CENTER to (midX to bottom),
        TransformHandle.BOTTOM_LEFT to (left to bottom),
        TransformHandle.MIDDLE_LEFT to (left to midY),
      )
    for ((handle, pos) in handles) {
      if (hypot(lx - pos.first, ly - pos.second) <= tolerance) return handle
    }

    if (lx in (left - 12f)..(right + 12f) && ly in (top - 12f)..(bottom + 12f)) {
      return TransformHandle.BODY_MOVE
    }
    return null
  }

  fun translateObject(obj: AnimationObject, dx: Float, dy: Float): AnimationObject {
    val shiftedPoints =
      obj.points.map { pt ->
        pt.copy(
          x = pt.x + dx,
          y = pt.y + dy,
          controlInX = pt.controlInX?.plus(dx),
          controlInY = pt.controlInY?.plus(dy),
          controlOutX = pt.controlOutX?.plus(dx),
          controlOutY = pt.controlOutY?.plus(dy),
        )
      }
    return obj.copy(x = obj.x + dx, y = obj.y + dy, points = shiftedPoints)
  }

  fun applyFreeTransformDrag(
    base: AnimationObject,
    handle: TransformHandle,
    startStageX: Float,
    startStageY: Float,
    currentStageX: Float,
    currentStageY: Float,
    maintainAspectRatio: Boolean,
  ): AnimationObject {
    return when (handle) {
      TransformHandle.BODY_MOVE -> {
        translateObject(base, currentStageX - startStageX, currentStageY - startStageY)
      }
      TransformHandle.PIVOT_CENTER -> {
        val (lx, ly) = VectorSelectionEngine.toObjectLocal(base, currentStageX, currentStageY)
        val px = ((lx - base.x) / max(1f, base.width)).coerceIn(-0.5f, 1.5f)
        val py = ((ly - base.y) / max(1f, base.height)).coerceIn(-0.5f, 1.5f)
        base.copy(pivotOffsetX = px, pivotOffsetY = py)
      }
      TransformHandle.ROTATE_TOP -> {
        val pivotX = base.x + base.width * base.pivotOffsetX
        val pivotY = base.y + base.height * base.pivotOffsetY
        val startAngle = atan2((startStageY - pivotY).toDouble(), (startStageX - pivotX).toDouble())
        val currAngle = atan2((currentStageY - pivotY).toDouble(), (currentStageX - pivotX).toDouble())
        val deltaDeg = Math.toDegrees(currAngle - startAngle).toFloat()
        base.copy(rotationDegrees = normalizeDegrees(base.rotationDegrees + deltaDeg))
      }
      else -> {
        resizeByHandle(
          base = base,
          handle = handle,
          currentStageX = currentStageX,
          currentStageY = currentStageY,
          maintainAspectRatio = maintainAspectRatio,
        )
      }
    }
  }

  fun resizeByHandle(
    base: AnimationObject,
    handle: TransformHandle,
    currentStageX: Float,
    currentStageY: Float,
    maintainAspectRatio: Boolean,
  ): AnimationObject {
    val (lx, ly) = VectorSelectionEngine.toObjectLocal(base, currentStageX, currentStageY)
    val oldLeft = base.x
    val oldTop = base.y
    val oldRight = base.x + base.width
    val oldBottom = base.y + base.height

    var newLeft = oldLeft
    var newTop = oldTop
    var newRight = oldRight
    var newBottom = oldBottom
    val minSize = 12f

    when (handle) {
      TransformHandle.TOP_LEFT -> {
        newLeft = min(lx, oldRight - minSize)
        newTop = min(ly, oldBottom - minSize)
      }
      TransformHandle.TOP_CENTER -> {
        newTop = min(ly, oldBottom - minSize)
      }
      TransformHandle.TOP_RIGHT -> {
        newRight = max(lx, oldLeft + minSize)
        newTop = min(ly, oldBottom - minSize)
      }
      TransformHandle.MIDDLE_RIGHT -> {
        newRight = max(lx, oldLeft + minSize)
      }
      TransformHandle.BOTTOM_RIGHT -> {
        newRight = max(lx, oldLeft + minSize)
        newBottom = max(ly, oldTop + minSize)
      }
      TransformHandle.BOTTOM_CENTER -> {
        newBottom = max(ly, oldTop + minSize)
      }
      TransformHandle.BOTTOM_LEFT -> {
        newLeft = min(lx, oldRight - minSize)
        newBottom = max(ly, oldTop + minSize)
      }
      TransformHandle.MIDDLE_LEFT -> {
        newLeft = min(lx, oldRight - minSize)
      }
      else -> Unit
    }

    var newW = max(minSize, newRight - newLeft)
    var newH = max(minSize, newBottom - newTop)

    if (maintainAspectRatio && base.width > 0f && base.height > 0f) {
      val aspect = base.width / base.height
      if (handle == TransformHandle.TOP_CENTER || handle == TransformHandle.BOTTOM_CENTER) {
        newW = max(minSize, newH * aspect)
      } else {
        val targetH = max(minSize, newW / aspect)
        if (handle == TransformHandle.TOP_LEFT || handle == TransformHandle.TOP_RIGHT) {
          newTop = oldBottom - targetH
        }
        newH = targetH
      }
    }

    return remapBounds(base, newLeft, newTop, newW, newH)
  }

  fun remapBounds(
    obj: AnimationObject,
    newX: Float,
    newY: Float,
    newW: Float,
    newH: Float,
  ): AnimationObject {
    if (obj.points.isEmpty()) {
      return obj.copy(x = newX, y = newY, width = newW, height = newH)
    }
    val sx = newW / obj.width.coerceAtLeast(1f)
    val sy = newH / obj.height.coerceAtLeast(1f)
    val mapped =
      obj.points.map { pt ->
        PathPoint(
          x = newX + (pt.x - obj.x) * sx,
          y = newY + (pt.y - obj.y) * sy,
          pressure = pt.pressure,
          controlInX = pt.controlInX?.let { newX + (it - obj.x) * sx },
          controlInY = pt.controlInY?.let { newY + (it - obj.y) * sy },
          controlOutX = pt.controlOutX?.let { newX + (it - obj.x) * sx },
          controlOutY = pt.controlOutY?.let { newY + (it - obj.y) * sy },
          isCorner = pt.isCorner,
        )
      }
    return obj.copy(x = newX, y = newY, width = newW, height = newH, points = mapped)
  }

  fun flipHorizontal(obj: AnimationObject): AnimationObject {
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    if (obj.points.isEmpty()) {
      return obj.copy(scaleX = -obj.scaleX)
    }
    val flipped =
      obj.points.map { pt ->
        pt.copy(
          x = 2f * pivotX - pt.x,
          controlInX = pt.controlInX?.let { 2f * pivotX - it },
          controlOutX = pt.controlOutX?.let { 2f * pivotX - it },
        )
      }
    val bounds = VectorPathEngine.computeBounds(flipped)
    return obj.copy(x = bounds[0], y = bounds[1], width = bounds[2], height = bounds[3], points = flipped)
  }

  fun flipVertical(obj: AnimationObject): AnimationObject {
    val pivotY = obj.y + obj.height * obj.pivotOffsetY
    if (obj.points.isEmpty()) {
      return obj.copy(scaleY = -obj.scaleY)
    }
    val flipped =
      obj.points.map { pt ->
        pt.copy(
          y = 2f * pivotY - pt.y,
          controlInY = pt.controlInY?.let { 2f * pivotY - it },
          controlOutY = pt.controlOutY?.let { 2f * pivotY - it },
        )
      }
    val bounds = VectorPathEngine.computeBounds(flipped)
    return obj.copy(x = bounds[0], y = bounds[1], width = bounds[2], height = bounds[3], points = flipped)
  }

  fun editSubselectionPoint(
    base: AnimationObject,
    target: SubselectionTarget,
    stageX: Float,
    stageY: Float,
  ): AnimationObject {
    val editable = VectorPathEngine.ensureEditableVectorPoints(base)
    if (target.pointIndex !in editable.points.indices) return editable
    val (lx, ly) = VectorSelectionEngine.toObjectLocal(editable, stageX, stageY)

    val updatedPoints =
      editable.points.mapIndexed { idx, pt ->
        if (idx != target.pointIndex) return@mapIndexed pt
        when (target.handleKind) {
          SubselectionHandleKind.ANCHOR -> {
            val dx = lx - pt.x
            val dy = ly - pt.y
            pt.copy(
              x = lx,
              y = ly,
              controlInX = pt.controlInX?.plus(dx),
              controlInY = pt.controlInY?.plus(dy),
              controlOutX = pt.controlOutX?.plus(dx),
              controlOutY = pt.controlOutY?.plus(dy),
            )
          }
          SubselectionHandleKind.CONTROL_IN -> {
            if (!pt.isCorner && pt.controlOutX != null && pt.controlOutY != null) {
              val mirrorOutX = pt.x - (lx - pt.x)
              val mirrorOutY = pt.y - (ly - pt.y)
              pt.copy(controlInX = lx, controlInY = ly, controlOutX = mirrorOutX, controlOutY = mirrorOutY)
            } else {
              pt.copy(controlInX = lx, controlInY = ly)
            }
          }
          SubselectionHandleKind.CONTROL_OUT -> {
            if (!pt.isCorner && pt.controlInX != null && pt.controlInY != null) {
              val mirrorInX = pt.x - (lx - pt.x)
              val mirrorInY = pt.y - (ly - pt.y)
              pt.copy(controlOutX = lx, controlOutY = ly, controlInX = mirrorInX, controlInY = mirrorInY)
            } else {
              pt.copy(controlOutX = lx, controlOutY = ly)
            }
          }
        }
      }

    val bounds = VectorPathEngine.computeBounds(updatedPoints)
    return editable.copy(
      x = bounds[0],
      y = bounds[1],
      width = bounds[2],
      height = bounds[3],
      points = updatedPoints,
    )
  }

  private fun normalizeDegrees(deg: Float): Float {
    var d = deg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
  }
}
