package com.akstudio.animate.feature.drawing.tools

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.feature.drawing.engine.VectorPathEngine
import com.akstudio.animate.feature.drawing.models.DrawingActionResult
import com.akstudio.animate.feature.drawing.models.ShapeVariant
import com.akstudio.animate.feature.drawing.models.SubselectionTarget
import com.akstudio.animate.feature.drawing.models.ToolOptionsState
import com.akstudio.animate.feature.drawing.models.TransformHandle
import com.akstudio.animate.feature.drawing.selection.VectorSelectionEngine
import com.akstudio.animate.feature.drawing.transforms.VectorTransformEngine
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class VectorDrawingSession {
  private var startStageX = 0f
  private var startStageY = 0f
  private var lastScreenX = 0f
  private var lastScreenY = 0f
  private val activePoints = mutableListOf<PathPoint>()
  private val penPoints = mutableListOf<PathPoint>()
  private var activeTransformHandle: TransformHandle? = null
  private var activeSubselectionTarget: SubselectionTarget? = null
  private var draggingObjectSnapshots: List<AnimationObject> = emptyList()
  private var previewObject: AnimationObject? = null
  private var hasDraggedBeyondThreshold = false

  val hasPendingPenPath: Boolean get() = penPoints.isNotEmpty()
  val pendingPenPointCount: Int get() = penPoints.size

  fun finishPenPath(options: ToolOptionsState, closePath: Boolean = false): DrawingActionResult {
    if (penPoints.size < 2) {
      penPoints.clear()
      previewObject = null
      return DrawingActionResult.PreviewUpdated(null, null)
    }
    val committed = buildPenObject(options, penPoints.toList(), closed = closePath)
    penPoints.clear()
    previewObject = null
    return DrawingActionResult.CommitNewObject(committed, "Draw Bezier Path", selectCommitted = true)
  }

  fun cancelPenPath(): DrawingActionResult {
    penPoints.clear()
    previewObject = null
    return DrawingActionResult.PreviewUpdated(null, null)
  }

  fun onPointerDown(
    event: UnifiedPointerEvent,
    options: ToolOptionsState,
    frameObjects: List<AnimationObject>,
    selectedIds: Set<String>,
    zoomScale: Float = 1f,
  ): DrawingActionResult {
    val effectiveTool =
      if (event.source == PointerSource.ERASER_STYLUS) StudioTool.ERASER else options.activeTool
    val invZoom = (1f / zoomScale.coerceAtLeast(0.2f)).coerceIn(0.5f, 4f)

    startStageX = event.stageX
    startStageY = event.stageY
    lastScreenX = event.screenX
    lastScreenY = event.screenY
    hasDraggedBeyondThreshold = false

    if (effectiveTool != StudioTool.PEN && penPoints.isNotEmpty()) {
      penPoints.clear()
    }

    activePoints.clear()
    activeTransformHandle = null
    activeSubselectionTarget = null
    draggingObjectSnapshots = emptyList()
    if (effectiveTool != StudioTool.PEN) {
      previewObject = null
    }

    return when (effectiveTool) {
      StudioTool.BRUSH, StudioTool.PENCIL -> {
        val pressure = if (options.useStylusPressure) event.pressure else 1f
        activePoints.add(PathPoint(event.stageX, event.stageY, pressure))
        previewObject = buildFreehandStrokeObject(effectiveTool, options, activePoints, smooth = false)
        DrawingActionResult.PreviewUpdated(previewObject, null)
      }
      StudioTool.PEN -> handlePenDown(event, options)
      StudioTool.LASSO -> {
        activePoints.add(PathPoint(event.stageX, event.stageY))
        DrawingActionResult.PreviewUpdated(null, null, lassoPoints = activePoints.toList())
      }
      StudioTool.LINE, StudioTool.RECTANGLE, StudioTool.OVAL, StudioTool.POLYGON -> {
        previewObject = buildShapeObject(effectiveTool, options, startStageX, startStageY, startStageX, startStageY)
        DrawingActionResult.PreviewUpdated(previewObject, null)
      }
      StudioTool.ERASER -> performEraseAt(event.stageX, event.stageY, options.eraserRadius, frameObjects)
      StudioTool.PAINT_BUCKET -> {
        val hit = VectorSelectionEngine.hitTestTopObject(frameObjects, event.stageX, event.stageY)
        if (hit != null) {
          val fillStyle = options.buildFillStyle()
          val updated =
            hit.copy(
              fillColorArgb = if (fillStyle.type == FillType.NONE) null else fillStyle.colorArgb,
              fillStyle = fillStyle,
            )
          DrawingActionResult.UpdateObjects(listOf(updated), "Paint Bucket Fill")
        } else {
          DrawingActionResult.None
        }
      }
      StudioTool.INK_BOTTLE -> {
        val hit = VectorSelectionEngine.hitTestTopObject(frameObjects, event.stageX, event.stageY)
        if (hit != null) {
          val strokeStyle = options.buildStrokeStyle()
          val updated =
            hit.copy(
              strokeColorArgb = if (options.strokeColorArgb == null) null else strokeStyle.colorArgb,
              strokeWidth = strokeStyle.width,
              strokeStyle = strokeStyle,
            )
          DrawingActionResult.UpdateObjects(listOf(updated), "Ink Bottle Stroke")
        } else {
          DrawingActionResult.None
        }
      }
      StudioTool.EYEDROPPER -> {
        val hit = VectorSelectionEngine.hitTestTopObject(frameObjects, event.stageX, event.stageY)
        val sampled = hit?.fillColorArgb ?: hit?.strokeColorArgb
        if (sampled != null) DrawingActionResult.SampledColor(sampled) else DrawingActionResult.None
      }
      StudioTool.TEXT -> DrawingActionResult.RequestTextPlacement(event.stageX, event.stageY)
      StudioTool.SUBSELECTION -> handleSubselectionDown(event, frameObjects, selectedIds, invZoom)
      StudioTool.FREE_TRANSFORM -> {
        val selectedObj = frameObjects.lastOrNull { it.objectId in selectedIds }
        if (selectedObj != null && selectedIds.size == 1) {
          val handle = VectorTransformEngine.detectFreeTransformHandle(selectedObj, event.stageX, event.stageY, tolerance = 26f * invZoom)
          if (handle != null) {
            activeTransformHandle = handle
            draggingObjectSnapshots = listOf(selectedObj)
            return DrawingActionResult.None
          }
        }
        handleSelectionDown(event, frameObjects, selectedIds, invZoom, allowResizeHandles = false)
      }
      StudioTool.SELECTION -> handleSelectionDown(event, frameObjects, selectedIds, invZoom, allowResizeHandles = true)
      StudioTool.HAND -> DrawingActionResult.None
      StudioTool.ZOOM -> {
        val factor = if (event.isSecondaryButton || event.isShiftPressed) 0.8f else 1.25f
        DrawingActionResult.ZoomStageAt(factor, event.screenX, event.screenY)
      }
    }
  }

  fun onPointerMove(
    event: UnifiedPointerEvent,
    options: ToolOptionsState,
    frameObjects: List<AnimationObject>,
  ): DrawingActionResult {
    val effectiveTool =
      if (event.source == PointerSource.ERASER_STYLUS) StudioTool.ERASER else options.activeTool
    val dxScreen = event.screenX - lastScreenX
    val dyScreen = event.screenY - lastScreenY
    lastScreenX = event.screenX
    lastScreenY = event.screenY

    if (hypot(event.stageX - startStageX, event.stageY - startStageY) > 3f) {
      hasDraggedBeyondThreshold = true
    }

    if (event.action == PointerAction.HOVER && effectiveTool == StudioTool.PEN && penPoints.isNotEmpty()) {
      return DrawingActionResult.PreviewUpdated(
        previewObject = buildPenObject(options, penPoints, closed = false),
        marquee = null,
        penRubberBandTo = PathPoint(event.stageX, event.stageY),
      )
    }

    return when (effectiveTool) {
      StudioTool.HAND -> DrawingActionResult.PanStage(dxScreen, dyScreen)
      StudioTool.BRUSH, StudioTool.PENCIL -> {
        val last = activePoints.lastOrNull()
        if (last == null || hypot(event.stageX - last.x, event.stageY - last.y) >= 2f) {
          val pressure = if (options.useStylusPressure) event.pressure else 1f
          activePoints.add(PathPoint(event.stageX, event.stageY, pressure))
          previewObject = buildFreehandStrokeObject(effectiveTool, options, activePoints, smooth = false)
        }
        DrawingActionResult.PreviewUpdated(previewObject, null)
      }
      StudioTool.PEN -> handlePenMove(event, options)
      StudioTool.LASSO -> {
        val last = activePoints.lastOrNull()
        if (last == null || hypot(event.stageX - last.x, event.stageY - last.y) >= 4f) {
          activePoints.add(PathPoint(event.stageX, event.stageY))
        }
        DrawingActionResult.PreviewUpdated(null, null, lassoPoints = activePoints.toList())
      }
      StudioTool.LINE, StudioTool.RECTANGLE, StudioTool.OVAL, StudioTool.POLYGON -> {
        var endX = event.stageX
        var endY = event.stageY
        if (options.maintainAspectRatio || event.isShiftPressed) {
          val side = max(abs(endX - startStageX), abs(endY - startStageY))
          endX = startStageX + if (endX >= startStageX) side else -side
          endY = startStageY + if (endY >= startStageY) side else -side
        }
        previewObject = buildShapeObject(effectiveTool, options, startStageX, startStageY, endX, endY)
        DrawingActionResult.PreviewUpdated(previewObject, null)
      }
      StudioTool.ERASER -> performEraseAt(event.stageX, event.stageY, options.eraserRadius, frameObjects)
      StudioTool.SUBSELECTION -> {
        val target = activeSubselectionTarget
        val base = draggingObjectSnapshots.firstOrNull()
        if (target != null && base != null) {
          val updated = VectorTransformEngine.editSubselectionPoint(base, target, event.stageX, event.stageY)
          DrawingActionResult.PreviewUpdated(updated, null, selectedNodeIndex = target.pointIndex)
        } else {
          DrawingActionResult.None
        }
      }
      StudioTool.SELECTION, StudioTool.FREE_TRANSFORM -> {
        val handle = activeTransformHandle
        if (draggingObjectSnapshots.isNotEmpty() && handle != null) {
          val lockAspect = options.maintainAspectRatio || event.isShiftPressed
          val previewList =
            if (draggingObjectSnapshots.size == 1) {
              listOf(
                VectorTransformEngine.applyFreeTransformDrag(
                  base = draggingObjectSnapshots.first(),
                  handle = handle,
                  startStageX = startStageX,
                  startStageY = startStageY,
                  currentStageX = event.stageX,
                  currentStageY = event.stageY,
                  maintainAspectRatio = lockAspect,
                ),
              )
            } else {
              val dx = event.stageX - startStageX
              val dy = event.stageY - startStageY
              draggingObjectSnapshots.map { VectorTransformEngine.translateObject(it, dx, dy) }
            }
          DrawingActionResult.PreviewUpdated(
            previewObject = previewList.firstOrNull(),
            marquee = null,
            previewObjects = previewList,
          )
        } else {
          DrawingActionResult.PreviewUpdated(
            previewObject = null,
            marquee = floatArrayOf(startStageX, startStageY, event.stageX, event.stageY),
          )
        }
      }
      else -> DrawingActionResult.None
    }
  }

  fun onPointerUp(
    event: UnifiedPointerEvent,
    options: ToolOptionsState,
    frameObjects: List<AnimationObject>,
  ): DrawingActionResult {
    val effectiveTool =
      if (event.source == PointerSource.ERASER_STYLUS) StudioTool.ERASER else options.activeTool

    return when (effectiveTool) {
      StudioTool.BRUSH, StudioTool.PENCIL -> {
        val last = activePoints.lastOrNull()
        if (last == null || hypot(event.stageX - last.x, event.stageY - last.y) >= 1f) {
          val pressure = if (options.useStylusPressure) event.pressure else 1f
          activePoints.add(PathPoint(event.stageX, event.stageY, pressure))
        }
        val obj = buildFreehandStrokeObject(effectiveTool, options, activePoints, smooth = true)
        activePoints.clear()
        previewObject = null
        if (obj != null) {
          DrawingActionResult.CommitNewObject(obj, "Draw ${effectiveTool.label}")
        } else {
          DrawingActionResult.PreviewUpdated(null, null)
        }
      }
      StudioTool.PEN -> handlePenUp(options)
      StudioTool.LASSO -> {
        val polygon = activePoints.toList()
        activePoints.clear()
        val hits = VectorSelectionEngine.selectByLasso(frameObjects, polygon)
        DrawingActionResult.SelectObjects(hits)
      }
      StudioTool.LINE, StudioTool.RECTANGLE, StudioTool.OVAL, StudioTool.POLYGON -> {
        var endX = event.stageX
        var endY = event.stageY
        if (options.maintainAspectRatio || event.isShiftPressed) {
          val side = max(abs(endX - startStageX), abs(endY - startStageY))
          endX = startStageX + if (endX >= startStageX) side else -side
          endY = startStageY + if (endY >= startStageY) side else -side
        }
        val obj = buildShapeObject(effectiveTool, options, startStageX, startStageY, endX, endY)
        previewObject = null
        val isValidSize =
          if (obj.objectType == ObjectType.LINE) hypot(endX - startStageX, endY - startStageY) >= 4f
          else obj.width >= 4f || obj.height >= 4f
        if (isValidSize) {
          DrawingActionResult.CommitNewObject(obj, "Draw ${obj.name}", selectCommitted = false)
        } else {
          DrawingActionResult.PreviewUpdated(null, null)
        }
      }
      StudioTool.ERASER -> DrawingActionResult.PreviewUpdated(null, null, eraserCursor = null)
      StudioTool.SUBSELECTION -> {
        val target = activeSubselectionTarget
        val base = draggingObjectSnapshots.firstOrNull()
        activeSubselectionTarget = null
        draggingObjectSnapshots = emptyList()
        if (target != null && base != null && hasDraggedBeyondThreshold) {
          val committed = VectorTransformEngine.editSubselectionPoint(base, target, event.stageX, event.stageY)
          DrawingActionResult.UpdateObjects(listOf(committed), "Edit Anchor Point", selectedNodeIndex = target.pointIndex)
        } else {
          DrawingActionResult.PreviewUpdated(null, null, selectedNodeIndex = target?.pointIndex)
        }
      }
      StudioTool.SELECTION, StudioTool.FREE_TRANSFORM -> {
        val snapshots = draggingObjectSnapshots
        val handle = activeTransformHandle
        draggingObjectSnapshots = emptyList()
        activeTransformHandle = null
        if (snapshots.isNotEmpty() && handle != null) {
          if (!hasDraggedBeyondThreshold) {
            return DrawingActionResult.PreviewUpdated(null, null)
          }
          val lockAspect = options.maintainAspectRatio || event.isShiftPressed
          val committedList =
            if (snapshots.size == 1) {
              listOf(
                VectorTransformEngine.applyFreeTransformDrag(
                  base = snapshots.first(),
                  handle = handle,
                  startStageX = startStageX,
                  startStageY = startStageY,
                  currentStageX = event.stageX,
                  currentStageY = event.stageY,
                  maintainAspectRatio = lockAspect,
                ),
              )
            } else {
              val dx = event.stageX - startStageX
              val dy = event.stageY - startStageY
              snapshots.map { VectorTransformEngine.translateObject(it, dx, dy) }
            }
          val verb =
            when (handle) {
              TransformHandle.BODY_MOVE -> "Move"
              TransformHandle.ROTATE_TOP -> "Rotate"
              TransformHandle.PIVOT_CENTER -> "Move Pivot"
              else -> "Resize"
            }
          DrawingActionResult.UpdateObjects(committedList, "$verb ${committedList.first().name}")
        } else {
          val minX = min(startStageX, event.stageX)
          val maxX = max(startStageX, event.stageX)
          val minY = min(startStageY, event.stageY)
          val maxY = max(startStageY, event.stageY)
          if (maxX - minX > 6f || maxY - minY > 6f) {
            val hits = VectorSelectionEngine.selectByMarquee(frameObjects, minX, minY, maxX, maxY)
            DrawingActionResult.SelectObjects(hits)
          } else {
            DrawingActionResult.PreviewUpdated(null, null)
          }
        }
      }
      else -> DrawingActionResult.PreviewUpdated(null, null)
    }
  }

  private fun handleSelectionDown(
    event: UnifiedPointerEvent,
    frameObjects: List<AnimationObject>,
    selectedIds: Set<String>,
    invZoom: Float,
    allowResizeHandles: Boolean,
  ): DrawingActionResult {
    if (allowResizeHandles && selectedIds.size == 1 && !event.isShiftPressed) {
      val selectedObj = frameObjects.lastOrNull { it.objectId in selectedIds }
      if (selectedObj != null) {
        val handle = VectorTransformEngine.detectFreeTransformHandle(selectedObj, event.stageX, event.stageY, tolerance = 22f * invZoom)
        if (handle != null && handle != TransformHandle.ROTATE_TOP && handle != TransformHandle.PIVOT_CENTER) {
          activeTransformHandle = handle
          draggingObjectSnapshots = listOf(selectedObj)
          return DrawingActionResult.None
        }
      }
    }
    val hit = VectorSelectionEngine.hitTestTopObject(frameObjects, event.stageX, event.stageY, tolerance = 18f * invZoom)
    return if (hit != null) {
      val nextIds =
        if (event.isShiftPressed) {
          if (hit.objectId in selectedIds) selectedIds - hit.objectId else selectedIds + hit.objectId
        } else {
          if (hit.objectId in selectedIds) selectedIds else setOf(hit.objectId)
        }
      activeTransformHandle = TransformHandle.BODY_MOVE
      draggingObjectSnapshots = frameObjects.filter { it.objectId in nextIds }
      DrawingActionResult.SelectObjects(nextIds)
    } else {
      if (event.isShiftPressed) DrawingActionResult.None else DrawingActionResult.SelectObjects(emptySet())
    }
  }

  private fun handleSubselectionDown(
    event: UnifiedPointerEvent,
    frameObjects: List<AnimationObject>,
    selectedIds: Set<String>,
    invZoom: Float,
  ): DrawingActionResult {
    val selectedObj = frameObjects.lastOrNull { it.objectId in selectedIds }
    if (selectedObj != null) {
      val editable = VectorPathEngine.ensureEditableVectorPoints(selectedObj)
      val handleHit = VectorSelectionEngine.hitTestSubselectionHandle(editable, event.stageX, event.stageY, tolerance = 24f * invZoom)
      if (handleHit != null) {
        activeSubselectionTarget = handleHit
        draggingObjectSnapshots = listOf(editable)
        return DrawingActionResult.SelectObjects(setOf(editable.objectId), selectedNodeIndex = handleHit.pointIndex)
      }
    }
    val hit = VectorSelectionEngine.hitTestTopObject(frameObjects, event.stageX, event.stageY, tolerance = 18f * invZoom)
    return if (hit != null) {
      val editable = VectorPathEngine.ensureEditableVectorPoints(hit)
      if (editable != hit) {
        // Persist editable points so nodes appear immediately
        DrawingActionResult.UpdateObjects(listOf(editable), "Convert Shape to Path", selectedNodeIndex = 0)
      } else {
        DrawingActionResult.SelectObjects(setOf(editable.objectId), selectedNodeIndex = 0)
      }
    } else {
      DrawingActionResult.SelectObjects(emptySet(), selectedNodeIndex = null)
    }
  }

  private fun handlePenDown(event: UnifiedPointerEvent, options: ToolOptionsState): DrawingActionResult {
    // Closing check: click near first point when >= 3 points exist
    val first = penPoints.firstOrNull()
    if (first != null && penPoints.size >= 3 && hypot(event.stageX - first.x, event.stageY - first.y) <= 24f) {
      return finishPenPath(options, closePath = true)
    }
    penPoints.add(PathPoint(event.stageX, event.stageY, isCorner = true))
    previewObject = buildPenObject(options, penPoints, closed = false)
    return DrawingActionResult.PreviewUpdated(previewObject, null, selectedNodeIndex = penPoints.lastIndex)
  }

  private fun handlePenMove(event: UnifiedPointerEvent, options: ToolOptionsState): DrawingActionResult {
    if (penPoints.isEmpty()) return DrawingActionResult.None
    val idx = penPoints.lastIndex
    val anchor = penPoints[idx]
    val dx = event.stageX - anchor.x
    val dy = event.stageY - anchor.y
    if (hypot(dx, dy) >= 5f) {
      penPoints[idx] =
        anchor.copy(
          controlOutX = anchor.x + dx,
          controlOutY = anchor.y + dy,
          controlInX = anchor.x - dx,
          controlInY = anchor.y - dy,
          isCorner = false,
        )
      previewObject = buildPenObject(options, penPoints, closed = false)
    }
    return DrawingActionResult.PreviewUpdated(previewObject, null, selectedNodeIndex = idx)
  }

  private fun handlePenUp(options: ToolOptionsState): DrawingActionResult {
    if (penPoints.isEmpty()) return DrawingActionResult.None
    previewObject = buildPenObject(options, penPoints, closed = false)
    return DrawingActionResult.PreviewUpdated(previewObject, null, selectedNodeIndex = penPoints.lastIndex)
  }

  private fun performEraseAt(
    stageX: Float,
    stageY: Float,
    radius: Float,
    frameObjects: List<AnimationObject>,
  ): DrawingActionResult {
    val splitReplacements = mutableListOf<AnimationObject>()
    val removedIds = mutableSetOf<String>()

    for (obj in frameObjects) {
      if (!obj.isVisible) continue
      val partial = VectorPathEngine.partialEraseStroke(obj, stageX, stageY, radius)
      if (partial != null) {
        removedIds.add(obj.objectId)
        splitReplacements.addAll(partial)
      } else if (VectorSelectionEngine.isPointInObject(obj, stageX, stageY, tolerance = radius * 0.6f)) {
        removedIds.add(obj.objectId)
      }
    }

    val cursor = PathPoint(stageX, stageY)
    if (removedIds.isEmpty()) {
      return DrawingActionResult.PreviewUpdated(null, null, eraserCursor = cursor)
    }
    if (splitReplacements.isEmpty()) {
      return DrawingActionResult.EraseObjectIds(removedIds, "Erase Vector Object", eraserCursor = cursor)
    }
    return DrawingActionResult.ReplaceFrameObjects(removedIds, splitReplacements, "Partial Erase Stroke", eraserCursor = cursor)
  }

  private fun buildFreehandStrokeObject(
    tool: StudioTool,
    options: ToolOptionsState,
    rawPoints: List<PathPoint>,
    smooth: Boolean,
  ): AnimationObject? {
    if (rawPoints.isEmpty()) return null
    val finalPoints =
      if (smooth && tool == StudioTool.PENCIL) {
        VectorPathEngine.smoothFreehandPath(rawPoints, options.pencilSmoothing, generateCubicHandles = true)
      } else if (smooth && tool == StudioTool.BRUSH) {
        VectorPathEngine.smoothFreehandPath(rawPoints, 0.35f, generateCubicHandles = false)
      } else {
        rawPoints.toList()
      }

    val bounds = VectorPathEngine.computeBounds(finalPoints)
    val isBrush = tool == StudioTool.BRUSH
    val strokeStyle = options.buildStrokeStyle(if (isBrush) options.brushSize * options.brushPreset.widthMultiplier else options.strokeWidth)
    return AnimationObject(
      objectId = IdGenerator.newId("obj"),
      name = if (isBrush) options.brushPreset.label else tool.label,
      objectType = if (isBrush) ObjectType.BRUSH_STROKE else ObjectType.PENCIL_STROKE,
      x = bounds[0],
      y = bounds[1],
      width = bounds[2],
      height = bounds[3],
      opacity = if (isBrush) options.brushOpacity.coerceIn(0.05f, 1f) else 1f,
      fillColorArgb = if (isBrush) options.fillColorArgb else null,
      strokeColorArgb = options.strokeColorArgb ?: options.fillColorArgb,
      strokeWidth = strokeStyle.width,
      points = finalPoints,
      isClosedPath = false,
      brushPresetId = options.brushPreset.id,
      smoothingLevel = options.pencilSmoothing,
      strokeStyle = strokeStyle,
    )
  }

  private fun buildPenObject(
    options: ToolOptionsState,
    points: List<PathPoint>,
    closed: Boolean,
  ): AnimationObject {
    val bounds = VectorPathEngine.computeBounds(points)
    val fillStyle = options.buildFillStyle()
    val strokeStyle = options.buildStrokeStyle()
    return AnimationObject(
      objectId = IdGenerator.newId("pen"),
      name = if (closed) "Closed Path" else "Bezier Path",
      objectType = ObjectType.PEN_PATH,
      x = bounds[0],
      y = bounds[1],
      width = bounds[2],
      height = bounds[3],
      fillColorArgb = if (closed && fillStyle.type != FillType.NONE) fillStyle.colorArgb else null,
      strokeColorArgb = if (options.strokeColorArgb == null) null else strokeStyle.colorArgb,
      strokeWidth = strokeStyle.width,
      points = points,
      isClosedPath = closed,
      fillStyle = if (closed) fillStyle else null,
      strokeStyle = strokeStyle,
    )
  }

  private fun buildShapeObject(
    tool: StudioTool,
    options: ToolOptionsState,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
  ): AnimationObject {
    val left = min(x1, x2)
    val top = min(y1, y2)
    val w = abs(x2 - x1)
    val h = abs(y2 - y1)

    val type =
      when (tool) {
        StudioTool.LINE -> ObjectType.LINE
        StudioTool.RECTANGLE -> ObjectType.RECTANGLE
        StudioTool.OVAL -> ObjectType.OVAL
        StudioTool.POLYGON -> ObjectType.POLYGON
        else -> ObjectType.RECTANGLE
      }

    val isRounded = type == ObjectType.RECTANGLE && options.shapeVariant == ShapeVariant.ROUNDED_RECTANGLE
    val isStar = type == ObjectType.POLYGON && options.shapeVariant == ShapeVariant.STAR
    val displayName =
      when {
        isRounded -> "Rounded Rect"
        isStar -> "Star"
        else -> tool.label
      }

    val fillStyle = options.buildFillStyle()
    val strokeStyle = options.buildStrokeStyle()
    return AnimationObject(
      objectId = IdGenerator.newId("obj"),
      name = displayName,
      objectType = type,
      x = left,
      y = top,
      width = max(1f, w),
      height = max(1f, h),
      fillColorArgb = if (type == ObjectType.LINE || fillStyle.type == FillType.NONE) null else fillStyle.colorArgb,
      strokeColorArgb = if (options.strokeColorArgb == null) null else strokeStyle.colorArgb,
      strokeWidth = strokeStyle.width,
      points = if (type == ObjectType.LINE) listOf(PathPoint(x1, y1), PathPoint(x2, y2)) else emptyList(),
      polygonSides = options.polygonSides,
      cornerRadius = if (isRounded) options.cornerRadius else 0f,
      isStarShape = isStar,
      starInnerRatio = options.starInnerRatio,
      fillStyle = if (type == ObjectType.LINE) null else fillStyle,
      strokeStyle = strokeStyle,
    )
  }
}
