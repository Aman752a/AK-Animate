package com.akstudio.animate.core.input

import android.view.MotionEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import com.akstudio.animate.core.model.StudioTool

import androidx.compose.ui.input.pointer.isShiftPressed

object InputNormalizer {

  fun mapPointerType(type: PointerType): PointerSource =
    when (type) {
      PointerType.Touch -> PointerSource.TOUCH
      PointerType.Mouse -> PointerSource.MOUSE
      PointerType.Stylus -> PointerSource.STYLUS
      PointerType.Eraser -> PointerSource.ERASER_STYLUS
      else -> PointerSource.UNKNOWN
    }

  fun shouldRejectAsPalm(
    source: PointerSource,
    lastStylusTimestampMs: Long,
    nowMs: Long,
    motionEvent: MotionEvent? = null,
    palmWindowMs: Long = 450L,
  ): Boolean {
    if (motionEvent != null && (motionEvent.flags and MotionEvent.FLAG_CANCELED) != 0) {
      return true
    }
    if (source == PointerSource.TOUCH && lastStylusTimestampMs > 0L && (nowMs - lastStylusTimestampMs) in 0L..palmWindowMs) {
      return true
    }
    return false
  }

  fun fromComposePointer(
    change: PointerInputChange,
    pointerEvent: PointerEvent,
    action: PointerAction,
    transform: StageViewportTransform,
    viewportWidth: Float,
    viewportHeight: Float,
    motionEvent: MotionEvent? = null,
  ): UnifiedPointerEvent {
    val (stageX, stageY) =
      transform.screenToStage(
        screenX = change.position.x,
        screenY = change.position.y,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
      )
    val source = mapPointerType(change.type)
    val rawPressure =
      if (source == PointerSource.STYLUS || source == PointerSource.ERASER_STYLUS) {
        change.pressure.coerceIn(0.05f, 1f)
      } else {
        1f
      }
    val tilt = motionEvent?.getAxisValue(MotionEvent.AXIS_TILT) ?: 0f
    val orientation = motionEvent?.getAxisValue(MotionEvent.AXIS_ORIENTATION) ?: 0f
    val canceled = motionEvent != null && (motionEvent.flags and MotionEvent.FLAG_CANCELED) != 0

    return UnifiedPointerEvent(
      pointerId = change.id.value,
      source = source,
      action = action,
      screenX = change.position.x,
      screenY = change.position.y,
      stageX = stageX,
      stageY = stageY,
      pressure = rawPressure,
      tiltRadians = tilt,
      orientationRadians = orientation,
      isPrimaryButton = pointerEvent.buttons.isPrimaryPressed,
      isSecondaryButton = pointerEvent.buttons.isSecondaryPressed,
      isTertiaryButton = pointerEvent.buttons.isTertiaryPressed,
      scrollDeltaX = change.scrollDelta.x,
      scrollDeltaY = change.scrollDelta.y,
      timestampMillis = change.uptimeMillis,
      isShiftPressed = pointerEvent.keyboardModifiers.isShiftPressed,
      isCanceled = canceled,
    )
  }

  fun mapKeyShortcut(keyEvent: KeyEvent): StudioCommand? {
    if (keyEvent.type != KeyEventType.KeyDown) return null
    val ctrl = keyEvent.isCtrlPressed
    val shift = keyEvent.isShiftPressed

    if (ctrl) {
      return when (keyEvent.key) {
        Key.Z -> if (shift) StudioCommand.Redo else StudioCommand.Undo
        Key.Y -> StudioCommand.Redo
        Key.S -> StudioCommand.Save
        Key.A -> StudioCommand.SelectAll
        Key.C -> StudioCommand.Copy
        Key.X -> StudioCommand.Cut
        Key.V -> StudioCommand.Paste
        Key.D -> StudioCommand.Duplicate
        Key.Equals, Key.Plus -> StudioCommand.ZoomIn
        Key.Minus -> StudioCommand.ZoomOut
        Key.Zero -> StudioCommand.ZoomFit
        else -> null
      }
    }

    return when (keyEvent.key) {
      Key.V -> StudioCommand.SelectTool(StudioTool.SELECTION)
      Key.A -> StudioCommand.SelectTool(StudioTool.SUBSELECTION)
      Key.Q -> StudioCommand.SelectTool(StudioTool.FREE_TRANSFORM)
      Key.L -> StudioCommand.SelectTool(StudioTool.LASSO)
      Key.P -> StudioCommand.SelectTool(StudioTool.PEN)
      Key.Y -> StudioCommand.SelectTool(StudioTool.PENCIL)
      Key.B -> StudioCommand.SelectTool(StudioTool.BRUSH)
      Key.E -> StudioCommand.SelectTool(StudioTool.ERASER)
      Key.N -> StudioCommand.SelectTool(StudioTool.LINE)
      Key.R -> StudioCommand.SelectTool(StudioTool.RECTANGLE)
      Key.O -> StudioCommand.SelectTool(StudioTool.OVAL)
      Key.G -> StudioCommand.SelectTool(StudioTool.POLYGON)
      Key.K -> StudioCommand.SelectTool(StudioTool.PAINT_BUCKET)
      Key.S -> StudioCommand.SelectTool(StudioTool.INK_BOTTLE)
      Key.I -> StudioCommand.SelectTool(StudioTool.EYEDROPPER)
      Key.H -> StudioCommand.SelectTool(StudioTool.HAND)
      Key.Z -> StudioCommand.SelectTool(StudioTool.ZOOM)
      Key.T -> StudioCommand.SelectTool(StudioTool.TEXT)
      Key.Spacebar -> StudioCommand.TogglePlayback
      Key.Period -> StudioCommand.StepForward
      Key.Comma -> StudioCommand.StepBackward
      Key.F5 -> StudioCommand.InsertFrame
      Key.F6 -> StudioCommand.InsertKeyframe
      Key.F7 -> StudioCommand.InsertBlankKeyframe
      Key.Delete, Key.Backspace -> StudioCommand.DeleteSelection
      Key.Enter -> StudioCommand.CommitOrFinishTool
      Key.Escape -> StudioCommand.CancelOrDeselect
      else -> null
    }
  }
}
