package com.akstudio.animate.feature.camera

import com.akstudio.animate.core.input.StageViewportTransform
import kotlin.math.min

object CameraViewportController {
  const val MIN_ZOOM = 0.1f
  const val MAX_ZOOM = 8.0f

  fun zoomBy(
    current: StageViewportTransform,
    factor: Float,
  ): StageViewportTransform =
    current.copy(zoom = (current.zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM))

  fun zoomAt(
    current: StageViewportTransform,
    factor: Float,
    focusScreenX: Float,
    focusScreenY: Float,
    viewportWidth: Float,
    viewportHeight: Float,
  ): StageViewportTransform {
    if (viewportWidth <= 0f || viewportHeight <= 0f) {
      return zoomBy(current, factor)
    }
    val newZoom = (current.zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
    val (stageX, stageY) = current.screenToStage(focusScreenX, focusScreenY, viewportWidth, viewportHeight)
    val baseOriginX = (viewportWidth - current.canvasWidth * newZoom) / 2f
    val baseOriginY = (viewportHeight - current.canvasHeight * newZoom) / 2f
    val newPanX = focusScreenX - baseOriginX - stageX * newZoom
    val newPanY = focusScreenY - baseOriginY - stageY * newZoom
    return current.copy(zoom = newZoom, panX = newPanX, panY = newPanY)
  }

  fun panBy(
    current: StageViewportTransform,
    deltaScreenX: Float,
    deltaScreenY: Float,
  ): StageViewportTransform =
    current.copy(
      panX = current.panX + deltaScreenX,
      panY = current.panY + deltaScreenY,
    )

  fun fitToViewport(
    canvasWidth: Int,
    canvasHeight: Int,
    viewportWidth: Float,
    viewportHeight: Float,
    paddingPx: Float = 64f,
  ): StageViewportTransform {
    if (viewportWidth <= 0f || viewportHeight <= 0f || canvasWidth <= 0 || canvasHeight <= 0) {
      return StageViewportTransform(zoom = 0.5f, canvasWidth = canvasWidth, canvasHeight = canvasHeight)
    }
    val availW = (viewportWidth - paddingPx * 2f).coerceAtLeast(64f)
    val availH = (viewportHeight - paddingPx * 2f).coerceAtLeast(64f)
    val fitZoom = min(availW / canvasWidth.toFloat(), availH / canvasHeight.toFloat()).coerceIn(MIN_ZOOM, 2.0f)
    return StageViewportTransform(
      zoom = fitZoom,
      panX = 0f,
      panY = 0f,
      canvasWidth = canvasWidth,
      canvasHeight = canvasHeight,
    )
  }
}
