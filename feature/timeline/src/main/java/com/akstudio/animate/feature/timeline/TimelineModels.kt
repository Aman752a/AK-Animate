package com.akstudio.animate.feature.timeline

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.FrameType

object SupportedFpsPresets {
  val all: List<Int> = listOf(12, 15, 24, 25, 30, 60)

  fun normalizeFps(fps: Int): Int = fps.coerceIn(1, 120)
}

data class TimelineFrameRange(
  val startFrame: Int,
  val endFrame: Int,
) {
  fun normalized(): TimelineFrameRange {
    val a = minOf(startFrame, endFrame).coerceAtLeast(1)
    val b = maxOf(startFrame, endFrame).coerceAtLeast(a)
    return TimelineFrameRange(a, b)
  }

  fun contains(frameNumber: Int): Boolean {
    val norm = normalized()
    return frameNumber in norm.startFrame..norm.endFrame
  }

  val frameCount: Int
    get() {
      val norm = normalized()
      return (norm.endFrame - norm.startFrame + 1).coerceAtLeast(1)
    }

  val isSingleFrame: Boolean
    get() = startFrame == endFrame
}

data class TimelineSelection(
  val layerIds: Set<String> = emptySet(),
  val frameRange: TimelineFrameRange = TimelineFrameRange(1, 1),
  val anchorFrame: Int = 1,
)

data class FrameClipboardEntry(
  val sourceLayerId: String,
  val frameOffset: Int,
  val frame: AnimationFrame,
)

data class FrameClipboardData(
  val entries: List<FrameClipboardEntry>,
  val sourceRange: TimelineFrameRange,
) {
  val isEmpty: Boolean get() = entries.isEmpty()
}

data class PlaybackState(
  val isPlaying: Boolean = false,
  val isLooping: Boolean = true,
  val currentFrame: Int = 1,
  val startFrame: Int = 1,
  val totalFrames: Int = 120,
  val fps: Int = 24,
)

data class TimelineZoomConfig(
  val zoomLevel: Float = 1f,
  val baseCellWidthDp: Float = 22f,
  val minZoom: Float = 0.55f,
  val maxZoom: Float = 2.2f,
) {
  val clampedZoom: Float get() = zoomLevel.coerceIn(minZoom, maxZoom)
  val cellWidthDp: Float get() = (baseCellWidthDp * clampedZoom).coerceIn(12f, 50f)
}

data class TimelineRulerTick(
  val frameNumber: Int,
  val isMajor: Boolean,
  val isPlayhead: Boolean,
)

data class TimelineCellDescriptor(
  val frameNumber: Int,
  val layerId: String,
  val kind: FrameCellKind,
  val hasLabel: Boolean,
  val label: String,
  val isCurrentFrame: Boolean,
  val isSelected: Boolean,
  val isInSelectedRange: Boolean,
)

data class TimelineTrackRenderModel(
  val layerId: String,
  val layerName: String,
  val depth: Int,
  val cells: List<TimelineCellDescriptor>,
)

fun AnimationFrame.isContentEmpty(): Boolean =
  frameType == FrameType.BLANK_KEYFRAME || objects.isEmpty()
