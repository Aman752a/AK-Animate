package com.akstudio.animate.core.input

import com.akstudio.animate.core.model.StudioTool

enum class PointerSource {
  TOUCH,
  MOUSE,
  STYLUS,
  ERASER_STYLUS,
  UNKNOWN,
}

enum class PointerAction {
  DOWN,
  MOVE,
  UP,
  CANCEL,
  HOVER,
  SCROLL,
}

data class StageViewportTransform(
  val zoom: Float = 1f,
  val panX: Float = 0f,
  val panY: Float = 0f,
  val canvasWidth: Int = 1920,
  val canvasHeight: Int = 1080,
) {
  fun screenToStage(screenX: Float, screenY: Float, viewportWidth: Float, viewportHeight: Float): Pair<Float, Float> {
    val originX = (viewportWidth - canvasWidth * zoom) / 2f + panX
    val originY = (viewportHeight - canvasHeight * zoom) / 2f + panY
    val sx = (screenX - originX) / zoom.coerceAtLeast(0.05f)
    val sy = (screenY - originY) / zoom.coerceAtLeast(0.05f)
    return sx to sy
  }

  fun stageToScreen(stageX: Float, stageY: Float, viewportWidth: Float, viewportHeight: Float): Pair<Float, Float> {
    val originX = (viewportWidth - canvasWidth * zoom) / 2f + panX
    val originY = (viewportHeight - canvasHeight * zoom) / 2f + panY
    return (originX + stageX * zoom) to (originY + stageY * zoom)
  }
}

data class UnifiedPointerEvent(
  val pointerId: Long,
  val source: PointerSource,
  val action: PointerAction,
  val screenX: Float,
  val screenY: Float,
  val stageX: Float,
  val stageY: Float,
  val pressure: Float = 1f,
  val tiltRadians: Float = 0f,
  val orientationRadians: Float = 0f,
  val isPrimaryButton: Boolean = true,
  val isSecondaryButton: Boolean = false,
  val isTertiaryButton: Boolean = false,
  val scrollDeltaX: Float = 0f,
  val scrollDeltaY: Float = 0f,
  val timestampMillis: Long = System.currentTimeMillis(),
  val isShiftPressed: Boolean = false,
  val isCanceled: Boolean = false,
)

data class InputDeviceTelemetry(
  val lastSource: PointerSource = PointerSource.TOUCH,
  val lastPressure: Float = 1f,
  val lastTiltDegrees: Float = 0f,
  val stageX: Float = 0f,
  val stageY: Float = 0f,
)

sealed interface StudioCommand {
  data class SelectTool(val tool: StudioTool) : StudioCommand
  data object Undo : StudioCommand
  data object Redo : StudioCommand
  data object Save : StudioCommand
  data object TogglePlayback : StudioCommand
  data object StepForward : StudioCommand
  data object StepBackward : StudioCommand
  data object InsertKeyframe : StudioCommand
  data object InsertBlankKeyframe : StudioCommand
  data object InsertFrame : StudioCommand
  data object DeleteSelection : StudioCommand
  data object SelectAll : StudioCommand
  data object Copy : StudioCommand
  data object Cut : StudioCommand
  data object Paste : StudioCommand
  data object Duplicate : StudioCommand
  data object ZoomIn : StudioCommand
  data object ZoomOut : StudioCommand
  data object ZoomFit : StudioCommand
  data object CommitOrFinishTool : StudioCommand
  data object CancelOrDeselect : StudioCommand
}
