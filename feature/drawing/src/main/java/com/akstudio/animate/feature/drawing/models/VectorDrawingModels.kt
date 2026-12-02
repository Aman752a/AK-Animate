package com.akstudio.animate.feature.drawing.models

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FillStyle
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StrokeCapStyle
import com.akstudio.animate.core.model.StrokeJoinStyle
import com.akstudio.animate.core.model.StrokeStyle
import com.akstudio.animate.core.model.StrokeType
import com.akstudio.animate.core.model.StudioTool

enum class BrushPreset(
  val id: String,
  val label: String,
  val widthMultiplier: Float,
  val defaultOpacity: Float,
) {
  ROUND("round", "Round Brush", 1f, 1f),
  INK("ink", "Ink Nib", 0.85f, 1f),
  MARKER("marker", "Chisel Marker", 1.15f, 0.72f),
  CALLIGRAPHY("calligraphy", "Calligraphy", 1.2f, 0.95f),
}

enum class ShapeVariant(val label: String) {
  RECTANGLE("Rect"),
  ROUNDED_RECTANGLE("Rounded"),
  ELLIPSE("Ellipse"),
  LINE("Line"),
  POLYGON("Polygon"),
  STAR("Star"),
}

enum class ColorSlotTarget {
  FILL,
  STROKE,
}

enum class TransformHandle {
  BODY_MOVE,
  TOP_LEFT,
  TOP_CENTER,
  TOP_RIGHT,
  MIDDLE_RIGHT,
  BOTTOM_RIGHT,
  BOTTOM_CENTER,
  BOTTOM_LEFT,
  MIDDLE_LEFT,
  ROTATE_TOP,
  PIVOT_CENTER,
}

enum class SubselectionHandleKind {
  ANCHOR,
  CONTROL_IN,
  CONTROL_OUT,
}

data class SubselectionTarget(
  val objectId: String,
  val pointIndex: Int,
  val handleKind: SubselectionHandleKind,
)

data class ToolOptionsState(
  val activeTool: StudioTool = StudioTool.BRUSH,
  val fillColorArgb: Long? = 0xFF00D2FF,
  val strokeColorArgb: Long? = 0xFF141821,
  val fillType: FillType = FillType.SOLID,
  val fillSecondaryColorArgb: Long = 0xFF6C63FF,
  val gradientAngleDegrees: Float = 0f,
  val fillOpacity: Float = 1f,
  val strokeWidth: Float = 8f,
  val strokeOpacity: Float = 1f,
  val strokeCap: StrokeCapStyle = StrokeCapStyle.ROUND,
  val strokeJoin: StrokeJoinStyle = StrokeJoinStyle.ROUND,
  val brushSize: Float = 14f,
  val brushOpacity: Float = 1f,
  val brushPreset: BrushPreset = BrushPreset.ROUND,
  val pencilSmoothing: Float = 0.55f,
  val eraserRadius: Float = 22f,
  val polygonSides: Int = 5,
  val cornerRadius: Float = 24f,
  val starInnerRatio: Float = 0.45f,
  val shapeVariant: ShapeVariant = ShapeVariant.RECTANGLE,
  val maintainAspectRatio: Boolean = false,
  val useStylusPressure: Boolean = true,
  val foregroundColorArgb: Long = 0xFF00D2FF,
  val backgroundColorArgb: Long = 0xFF141821,
  val activeColorTarget: ColorSlotTarget = ColorSlotTarget.FILL,
  val recentColors: List<Long> = listOf(0xFF00D2FF, 0xFF141821, 0xFFFF6B4A, 0xFF6C63FF, 0xFFFFC857, 0xFF2EC4B6),
) {
  fun buildFillStyle(): FillStyle =
    when {
      fillColorArgb == null || fillType == FillType.NONE -> FillStyle(type = FillType.NONE)
      else ->
        FillStyle(
          type = fillType,
          colorArgb = fillColorArgb,
          secondaryColorArgb = fillSecondaryColorArgb,
          gradientAngleDegrees = gradientAngleDegrees,
          opacity = fillOpacity.coerceIn(0f, 1f),
        )
    }

  fun buildStrokeStyle(widthOverride: Float? = null): StrokeStyle =
    if (strokeColorArgb == null) {
      StrokeStyle(type = StrokeType.NONE, width = 0f)
    } else {
      StrokeStyle(
        type = StrokeType.SOLID,
        colorArgb = strokeColorArgb,
        width = (widthOverride ?: strokeWidth).coerceAtLeast(0.5f),
        opacity = strokeOpacity.coerceIn(0f, 1f),
        cap = strokeCap,
        join = strokeJoin,
      )
    }
}

sealed interface DrawingActionResult {
  data class PreviewUpdated(
    val previewObject: AnimationObject?,
    val marquee: FloatArray?,
    val selectedNodeIndex: Int? = null,
    val lassoPoints: List<PathPoint> = emptyList(),
    val penRubberBandTo: PathPoint? = null,
    val eraserCursor: PathPoint? = null,
    val previewObjects: List<AnimationObject> = listOfNotNull(previewObject),
  ) : DrawingActionResult

  data class CommitNewObject(
    val newObject: AnimationObject,
    val historyLabel: String,
    val selectCommitted: Boolean = false,
  ) : DrawingActionResult

  data class SelectObjects(
    val selectedIds: Set<String>,
    val selectedNodeIndex: Int? = null,
  ) : DrawingActionResult

  data class UpdateObjects(
    val updatedObjects: List<AnimationObject>,
    val historyLabel: String,
    val selectedNodeIndex: Int? = null,
  ) : DrawingActionResult

  data class ReplaceFrameObjects(
    val removedIds: Set<String>,
    val replacementObjects: List<AnimationObject>,
    val historyLabel: String,
    val eraserCursor: PathPoint? = null,
  ) : DrawingActionResult

  data class EraseObjectIds(
    val removedIds: Set<String>,
    val historyLabel: String,
    val eraserCursor: PathPoint? = null,
  ) : DrawingActionResult

  data class SampledColor(val colorArgb: Long) : DrawingActionResult
  data class RequestTextPlacement(val stageX: Float, val stageY: Float) : DrawingActionResult
  data class PanStage(val deltaScreenX: Float, val deltaScreenY: Float) : DrawingActionResult
  data class ZoomStageAt(val factor: Float, val focusScreenX: Float, val focusScreenY: Float) : DrawingActionResult
  data object None : DrawingActionResult
}
