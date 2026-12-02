package com.akstudio.animate.feature.workspace

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.input.InputDeviceTelemetry
import com.akstudio.animate.core.input.InputNormalizer
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.StageViewportTransform
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.MotionPathData
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.RenderSelectionOverlay
import com.akstudio.animate.core.rendering.RenderViewportOptions
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.WeightOverlayPoint
import java.io.File
import kotlin.math.roundToInt

@Composable
fun StageViewport(
  project: AnimationProject,
  scene: Scene,
  currentFrame: Int,
  isPlaying: Boolean,
  showRulers: Boolean,
  viewportOptions: RenderViewportOptions,
  viewportTransform: StageViewportTransform,
  activeTool: StudioTool,
  selectedObjectIds: Set<String>,
  selectedNodeIndex: Int?,
  previewObject: AnimationObject?,
  marqueeRect: FloatArray?,
  lassoPoints: List<PathPoint>,
  penRubberBandTo: PathPoint?,
  eraserCursor: PathPoint?,
  eraserRadius: Float,
  telemetry: InputDeviceTelemetry,
  assetsDirectory: File?,
  stageRenderer: StageRenderer,
  onViewportMeasured: (width: Float, height: Float) -> Unit,
  onPointerEvent: (UnifiedPointerEvent) -> Unit,
  onPinchZoomAndPan: (zoomFactor: Float, panDeltaX: Float, panDeltaY: Float) -> Unit,
  onCut: () -> Unit,
  onCopy: () -> Unit,
  onPaste: () -> Unit,
  onDuplicate: () -> Unit,
  onBringToFront: () -> Unit,
  onSendToBack: () -> Unit,
  onConvertToSymbol: () -> Unit,
  onDeleteSelection: () -> Unit,
  onFitToScreen: (width: Float, height: Float) -> Unit,
  modifier: Modifier = Modifier,
  previewObjects: List<AnimationObject> = emptyList(),
  activeMotionPath: MotionPathData? = null,
  motionPathFrameCount: Int = 0,
  isTweenEditingMode: Boolean = false,
  movieClipTick: Int = currentFrame,
  registrationMarkerX: Float? = null,
  registrationMarkerY: Float? = null,
  selectedIsSymbolInstance: Boolean = false,
  onEditSelectedSymbol: (() -> Unit)? = null,
  onBreakApartSelectedSymbol: (() -> Unit)? = null,
  onCanvasBoundsInRootChanged: ((Offset, IntSize) -> Unit)? = null,
  evaluatedRigs: List<EvaluatedRig> = emptyList(),
  showRigOverlay: Boolean = false,
  selectedBoneId: String? = null,
  selectedIkTargetId: String? = null,
  weightOverlayPoints: List<WeightOverlayPoint> = emptyList(),
  weightPaintBrushCenter: PathPoint? = null,
  weightPaintBrushRadius: Float = 60f,
) {
  var viewportWidth by remember { mutableStateOf(1f) }
  var viewportHeight by remember { mutableStateOf(1f) }
  var showContextMenu by remember { mutableStateOf(false) }

  val pasteboardColor = MaterialTheme.colorScheme.surfaceContainerLowest
  val rulerBgColor = MaterialTheme.colorScheme.surfaceContainerHigh
  val rulerTextColor = MaterialTheme.colorScheme.onSurfaceVariant
  val stageShadowColor = Color.Black.copy(alpha = 0.45f)
  val stageOutlineColor = MaterialTheme.colorScheme.outline

  Column(modifier = modifier.fillMaxSize().background(pasteboardColor)) {
    if (showRulers) {
      Row(modifier = Modifier.fillMaxWidth().height(20.dp)) {
        Box(
          modifier =
            Modifier
              .width(20.dp)
              .fillMaxHeight()
              .background(rulerBgColor),
          contentAlignment = Alignment.Center,
        ) {
          Text("px", style = MaterialTheme.typography.labelSmall, color = rulerTextColor)
        }
        HorizontalRuler(
          transform = viewportTransform,
          viewportWidth = viewportWidth,
          bgColor = rulerBgColor,
          tickColor = rulerTextColor,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
    }

    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (showRulers) {
        VerticalRuler(
          transform = viewportTransform,
          viewportHeight = viewportHeight,
          bgColor = rulerBgColor,
          tickColor = rulerTextColor,
          modifier = Modifier.width(20.dp).fillMaxHeight(),
        )
      }

      Box(
        modifier =
          Modifier
            .weight(1f)
            .fillMaxHeight()
            .onSizeChanged { size ->
              viewportWidth = size.width.toFloat().coerceAtLeast(1f)
              viewportHeight = size.height.toFloat().coerceAtLeast(1f)
              onViewportMeasured(viewportWidth, viewportHeight)
            },
      ) {
        Canvas(
          modifier =
            Modifier
              .fillMaxSize()
              .testTag("stage_drawing_canvas")
              .onGloballyPositioned { coords ->
                onCanvasBoundsInRootChanged?.invoke(coords.positionInRoot(), coords.size)
              }
              .pointerInput(viewportTransform, viewportWidth, viewportHeight) {
                awaitPointerEventScope {
                  while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Scroll) {
                      val first = event.changes.firstOrNull() ?: continue
                      val unified =
                        InputNormalizer.fromComposePointer(
                          change = first,
                          pointerEvent = event,
                          action = PointerAction.SCROLL,
                          transform = viewportTransform,
                          viewportWidth = viewportWidth,
                          viewportHeight = viewportHeight,
                        )
                      onPointerEvent(unified)
                      first.consume()
                    } else if (event.type == PointerEventType.Move && event.changes.all { !it.pressed }) {
                      val first = event.changes.firstOrNull() ?: continue
                      val unified =
                        InputNormalizer.fromComposePointer(
                          change = first,
                          pointerEvent = event,
                          action = PointerAction.HOVER,
                          transform = viewportTransform,
                          viewportWidth = viewportWidth,
                          viewportHeight = viewportHeight,
                        )
                      onPointerEvent(unified)
                    }
                  }
                }
              }
              .pointerInput(viewportTransform, viewportWidth, viewportHeight) {
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  val firstEvent = currentEvent
                  if (firstEvent.buttons.isSecondaryPressed) {
                    showContextMenu = true
                    down.consume()
                    return@awaitEachGesture
                  }

                  var isMultiTouch = false
                  onPointerEvent(
                    InputNormalizer.fromComposePointer(
                      change = down,
                      pointerEvent = firstEvent,
                      action = PointerAction.DOWN,
                      transform = viewportTransform,
                      viewportWidth = viewportWidth,
                      viewportHeight = viewportHeight,
                    ),
                  )

                  while (true) {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount >= 2) {
                      if (!isMultiTouch) {
                        isMultiTouch = true
                        onPointerEvent(
                          InputNormalizer.fromComposePointer(
                            change = event.changes.first(),
                            pointerEvent = event,
                            action = PointerAction.CANCEL,
                            transform = viewportTransform,
                            viewportWidth = viewportWidth,
                            viewportHeight = viewportHeight,
                          ),
                        )
                      }
                      val zoom = event.calculateZoom()
                      val pan = event.calculatePan()
                      if (zoom != 1f || pan != Offset.Zero) {
                        onPinchZoomAndPan(zoom, pan.x, pan.y)
                      }
                      event.changes.forEach { it.consume() }
                    } else if (pressedCount == 1 && !isMultiTouch) {
                      val ch = event.changes.first()
                      onPointerEvent(
                        InputNormalizer.fromComposePointer(
                          change = ch,
                          pointerEvent = event,
                          action = PointerAction.MOVE,
                          transform = viewportTransform,
                          viewportWidth = viewportWidth,
                          viewportHeight = viewportHeight,
                        ),
                      )
                      ch.consume()
                    } else if (pressedCount == 0) {
                      val ch = event.changes.firstOrNull()
                      if (!isMultiTouch && ch != null) {
                        onPointerEvent(
                          InputNormalizer.fromComposePointer(
                            change = ch,
                            pointerEvent = event,
                            action = PointerAction.UP,
                            transform = viewportTransform,
                            viewportWidth = viewportWidth,
                            viewportHeight = viewportHeight,
                          ),
                        )
                      }
                      break
                    }
                  }
                }
              },
        ) {
          val originX = (size.width - project.canvasWidth * viewportTransform.zoom) / 2f + viewportTransform.panX
          val originY = (size.height - project.canvasHeight * viewportTransform.zoom) / 2f + viewportTransform.panY
          val scaledW = project.canvasWidth * viewportTransform.zoom
          val scaledH = project.canvasHeight * viewportTransform.zoom

          // Pasteboard stage drop-shadow
          drawRect(
            color = stageShadowColor,
            topLeft = Offset(originX + 6f, originY + 8f),
            size = androidx.compose.ui.geometry.Size(scaledW, scaledH),
          )

          // Delegate actual scene rendering to decoupled StageRenderer
          val nativeCanvas = drawContext.canvas.nativeCanvas
          nativeCanvas.save()
          nativeCanvas.translate(originX, originY)
          nativeCanvas.scale(viewportTransform.zoom, viewportTransform.zoom)
          stageRenderer.renderSceneToCanvas(
            canvas = nativeCanvas,
            project = project,
            scene = scene,
            frameNumber = currentFrame,
            mode = if (isPlaying) RenderMode.STAGE_PREVIEW else RenderMode.EDITOR,
            viewportOptions = viewportOptions,
            selectionOverlay =
              RenderSelectionOverlay(
                selectedObjectIds = selectedObjectIds,
                marqueeRect = marqueeRect,
                activePreviewObject = previewObject,
                activeTool = activeTool,
                selectedNodeIndex = selectedNodeIndex,
                lassoPoints = lassoPoints,
                penRubberBandTo = penRubberBandTo,
                eraserCursor = eraserCursor,
                eraserRadius = eraserRadius,
                activePreviewObjects = previewObjects,
                activeMotionPath = activeMotionPath,
                motionPathFrameCount = motionPathFrameCount,
                isTweenEditingMode = isTweenEditingMode,
                movieClipTick = movieClipTick,
                registrationMarkerX = registrationMarkerX,
                registrationMarkerY = registrationMarkerY,
                evaluatedRigs = evaluatedRigs,
                showRigOverlay = showRigOverlay,
                selectedBoneId = selectedBoneId,
                selectedIkTargetId = selectedIkTargetId,
                weightOverlayPoints = weightOverlayPoints,
                weightPaintBrushCenter = weightPaintBrushCenter,
                weightPaintBrushRadius = weightPaintBrushRadius,
              ),
            assetsDirectory = assetsDirectory,
            scaleFactorForStrokes = viewportTransform.zoom,
          )
          nativeCanvas.restore()

          // Stage boundary frame
          drawRect(
            color = stageOutlineColor,
            topLeft = Offset(originX, originY),
            size = androidx.compose.ui.geometry.Size(scaledW, scaledH),
            style = Stroke(width = 1.5f),
          )
        }

        // Right-Click / Context Menu
        DropdownMenu(expanded = showContextMenu, onDismissRequest = { showContextMenu = false }) {
          val hasSel = selectedObjectIds.isNotEmpty()
          DropdownMenuItem(text = { Text("Cut") }, enabled = hasSel, onClick = { showContextMenu = false; onCut() })
          DropdownMenuItem(text = { Text("Copy") }, enabled = hasSel, onClick = { showContextMenu = false; onCopy() })
          DropdownMenuItem(text = { Text("Paste") }, onClick = { showContextMenu = false; onPaste() })
          DropdownMenuItem(text = { Text("Duplicate") }, enabled = hasSel, onClick = { showContextMenu = false; onDuplicate() })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Bring to Front") }, enabled = hasSel, onClick = { showContextMenu = false; onBringToFront() })
          DropdownMenuItem(text = { Text("Send to Back") }, enabled = hasSel, onClick = { showContextMenu = false; onSendToBack() })
          DropdownMenuItem(text = { Text("Convert to Symbol") }, enabled = hasSel, onClick = { showContextMenu = false; onConvertToSymbol() })
          if (selectedIsSymbolInstance) {
            if (onEditSelectedSymbol != null) {
              DropdownMenuItem(text = { Text("Edit Symbol") }, onClick = { showContextMenu = false; onEditSelectedSymbol() })
            }
            if (onBreakApartSelectedSymbol != null) {
              DropdownMenuItem(text = { Text("Break Apart Instance") }, onClick = { showContextMenu = false; onBreakApartSelectedSymbol() })
            }
          }
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Delete") }, enabled = hasSel, onClick = { showContextMenu = false; onDeleteSelection() })
        }

        // Bottom Telemetry & Quick Zoom HUD
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${(viewportTransform.zoom * 100f).roundToInt()}%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "${telemetry.lastSource.name} • P:${String.format("%.2f", telemetry.lastPressure)} • (${telemetry.stageX.roundToInt()}, ${telemetry.stageY.roundToInt()})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Surface(
          onClick = { onFitToScreen(viewportWidth, viewportHeight) },
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).testTag("stage_fit_button"),
        ) {
          Text(
            text = "Fit Stage",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun HorizontalRuler(
  transform: StageViewportTransform,
  viewportWidth: Float,
  bgColor: Color,
  tickColor: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.background(bgColor)) {
    val originX = (viewportWidth - transform.canvasWidth * transform.zoom) / 2f + transform.panX
    val stepStage = 200
    val paint =
      android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(
          (tickColor.alpha * 255).toInt(),
          (tickColor.red * 255).toInt(),
          (tickColor.green * 255).toInt(),
          (tickColor.blue * 255).toInt(),
        )
        textSize = 20f
      }
    var sx = 0
    while (sx <= transform.canvasWidth + 400) {
      val screenX = originX + sx * transform.zoom
      if (screenX in 0f..size.width) {
        drawLine(tickColor, Offset(screenX, size.height * 0.45f), Offset(screenX, size.height), strokeWidth = 1f)
        drawContext.canvas.nativeCanvas.drawText("$sx", screenX + 3f, size.height - 4f, paint)
      }
      sx += stepStage
    }
  }
}

@Composable
private fun VerticalRuler(
  transform: StageViewportTransform,
  viewportHeight: Float,
  bgColor: Color,
  tickColor: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.background(bgColor)) {
    val originY = (viewportHeight - transform.canvasHeight * transform.zoom) / 2f + transform.panY
    val stepStage = 200
    var sy = 0
    while (sy <= transform.canvasHeight + 400) {
      val screenY = originY + sy * transform.zoom
      if (screenY in 0f..size.height) {
        drawLine(tickColor, Offset(size.width * 0.4f, screenY), Offset(size.width, screenY), strokeWidth = 1f)
      }
      sy += stepStage
    }
  }
}
