package com.akstudio.animate.feature.timeline

import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.Scene

data class TimelineLayerEntry(
  val layer: AnimationLayer,
  val depth: Int,
)

/**
 * Pure layout & virtualization helper for the timeline grid and ruler.
 * Computes only visible frame ranges and ruler tick marks so large animations stay responsive.
 */
object TimelineRenderer {

  fun resolveVisibleLayerEntries(layers: List<AnimationLayer>): List<TimelineLayerEntry> {
    val byId = layers.associateBy { it.layerId }
    val out = mutableListOf<TimelineLayerEntry>()
    for (layer in layers) {
      var depth = 0
      var collapsed = false
      var parentId = layer.parentFolderId
      var guard = 0
      while (parentId != null && guard < 16) {
        val parent = byId[parentId] ?: break
        depth++
        if (!parent.isExpanded) {
          collapsed = true
          break
        }
        parentId = parent.parentFolderId
        guard++
      }
      if (!collapsed) {
        out.add(TimelineLayerEntry(layer = layer, depth = depth))
      }
    }
    return out
  }

  fun computeRulerStep(zoomLevel: Float): Int =
    when {
      zoomLevel >= 1.6f -> 1
      zoomLevel >= 0.85f -> 5
      else -> 10
    }

  fun computeVisibleFrameRange(
    firstVisibleIndex: Int,
    visibleItemCount: Int,
    totalFrames: Int,
    overscan: Int = 6,
  ): IntRange {
    val safeTotal = totalFrames.coerceAtLeast(1)
    val start = (firstVisibleIndex + 1 - overscan).coerceIn(1, safeTotal)
    val end = (firstVisibleIndex + visibleItemCount + overscan).coerceIn(start, safeTotal)
    return start..end
  }

  fun buildRulerTicks(
    frameRange: IntRange,
    currentFrame: Int,
    zoomConfig: TimelineZoomConfig,
  ): List<TimelineRulerTick> {
    val step = computeRulerStep(zoomConfig.clampedZoom)
    return frameRange.map { frame ->
      TimelineRulerTick(
        frameNumber = frame,
        isMajor = frame == 1 || frame % step == 0,
        isPlayhead = frame == currentFrame,
      )
    }
  }

  fun buildCellDescriptor(
    layer: AnimationLayer,
    frameNumber: Int,
    currentFrame: Int,
    activeLayerId: String,
    selectedLayerIds: Set<String>,
    selectedFrameRange: TimelineFrameRange,
  ): TimelineCellDescriptor {
    val kind = TimelineController.resolveKeyframeStateAt(layer, frameNumber)
    val exact = layer.frames.firstOrNull { it.frameNumber == frameNumber }
    val inRange = selectedFrameRange.contains(frameNumber) && (layer.layerId in selectedLayerIds || layer.layerId == activeLayerId)
    return TimelineCellDescriptor(
      frameNumber = frameNumber,
      layerId = layer.layerId,
      kind = kind,
      hasLabel = exact?.label?.isNotBlank() == true,
      label = exact?.label.orEmpty(),
      isCurrentFrame = frameNumber == currentFrame,
      isSelected = frameNumber == currentFrame && layer.layerId == activeLayerId,
      isInSelectedRange = inRange,
    )
  }

  fun buildTrackModels(
    scene: Scene,
    layersWithDepth: List<Pair<AnimationLayer, Int>>,
    visibleRange: IntRange,
    currentFrame: Int,
    activeLayerId: String,
    selectedLayerIds: Set<String>,
    selectedFrameRange: TimelineFrameRange,
  ): List<TimelineTrackRenderModel> =
    layersWithDepth.map { (layer, depth) ->
      TimelineTrackRenderModel(
        layerId = layer.layerId,
        layerName = layer.layerName,
        depth = depth,
        cells =
          visibleRange.map { frameNum ->
            buildCellDescriptor(
              layer = layer,
              frameNumber = frameNum,
              currentFrame = currentFrame,
              activeLayerId = activeLayerId,
              selectedLayerIds = selectedLayerIds,
              selectedFrameRange = selectedFrameRange,
            )
          },
      )
    }
}
