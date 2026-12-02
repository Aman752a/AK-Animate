package com.akstudio.animate.feature.timeline

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenType

object TimelineController {

  /**
   * Inserts [count] normal frame(s) at [frameNumber] (like Adobe Animate F5),
   * extending the active span by shifting downstream keyframes right.
   */
  fun insertFrame(
    scene: Scene,
    layerId: String,
    frameNumber: Int,
    count: Int = 1,
  ): Scene {
    val safeFrame = frameNumber.coerceAtLeast(1)
    val safeCount = count.coerceAtLeast(1)
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val sorted = layer.frames.sortedBy { it.frameNumber }
        val shifted =
          sorted.map { f ->
            if (f.frameNumber > safeFrame) {
              val shiftedTween =
                f.tweenData?.let { tw ->
                  tw.copy(startFrame = tw.startFrame + safeCount, endFrame = tw.endFrame + safeCount)
                }
              f.copy(frameNumber = f.frameNumber + safeCount, tweenData = shiftedTween)
            } else {
              f
            }
          }
        val hasAtOrBefore = shifted.any { it.frameNumber <= safeFrame }
        val finalFrames =
          if (!hasAtOrBefore) {
            (shifted + AnimationFrame(frameNumber = 1, frameType = FrameType.BLANK_KEYFRAME)).sortedBy { it.frameNumber }
          } else {
            shifted
          }
        layer.copy(frames = finalFrames)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames + safeCount, safeFrame + safeCount + 10),
    )
  }

  /**
   * Inserts a content keyframe at [frameNumber] (like Adobe Animate F6),
   * duplicating the active drawing objects cleanly from the resolved frame at [frameNumber].
   */
  fun insertKeyframe(scene: Scene, layerId: String, frameNumber: Int): Scene {
    val safeFrame = frameNumber.coerceAtLeast(1)
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val existing = layer.frames.firstOrNull { it.frameNumber == safeFrame }
        if (existing != null && existing.frameType == FrameType.KEYFRAME &&
          (existing.objects.isNotEmpty() || existing.rigKeyframes.isNotEmpty())
        ) {
          return@map layer
        }
        val previous = resolveStoredFrameAt(layer, safeFrame)
        val copiedObjects = cloneObjectsWithFreshIds(previous?.objects.orEmpty())
        val copiedRigStates = previous?.rigKeyframes.orEmpty()
        val newKeyframe =
          AnimationFrame(
            frameNumber = safeFrame,
            frameType = FrameType.KEYFRAME,
            objects = copiedObjects,
            label = existing?.label.orEmpty(),
            notes = existing?.notes.orEmpty(),
            rigKeyframes = copiedRigStates,
          )
        val merged = (layer.frames.filterNot { it.frameNumber == safeFrame } + newKeyframe).sortedBy { it.frameNumber }
        layer.copy(frames = merged)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, safeFrame + 10),
    )
  }

  /**
   * Inserts a genuinely empty blank keyframe at [frameNumber] (like Adobe Animate F7).
   */
  fun insertBlankKeyframe(scene: Scene, layerId: String, frameNumber: Int): Scene {
    val safeFrame = frameNumber.coerceAtLeast(1)
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val existing = layer.frames.firstOrNull { it.frameNumber == safeFrame }
        val blank =
          AnimationFrame(
            frameNumber = safeFrame,
            frameType = FrameType.BLANK_KEYFRAME,
            objects = emptyList(),
            label = existing?.label.orEmpty(),
            notes = existing?.notes.orEmpty(),
          )
        val merged = (layer.frames.filterNot { it.frameNumber == safeFrame } + blank).sortedBy { it.frameNumber }
        layer.copy(frames = merged)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, safeFrame + 10),
    )
  }

  /**
   * Duplicates [sourceFrame] content into [targetFrame] as an independent keyframe
   * with freshly generated object IDs.
   */
  fun duplicateFrame(
    scene: Scene,
    layerId: String,
    sourceFrame: Int,
    targetFrame: Int = sourceFrame + 1,
  ): Scene {
    val safeSrc = sourceFrame.coerceAtLeast(1)
    val safeTarget = targetFrame.coerceAtLeast(1)
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val sourceResolved = resolveStoredFrameAt(layer, safeSrc)
        val clonedObjects = cloneObjectsWithFreshIds(sourceResolved?.objects.orEmpty())
        val clonedRigStates = sourceResolved?.rigKeyframes.orEmpty()
        val isEmpty = clonedObjects.isEmpty() && clonedRigStates.isEmpty()
        val duplicated =
          AnimationFrame(
            frameNumber = safeTarget,
            frameType = if (isEmpty) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
            objects = clonedObjects,
            label = sourceResolved?.label.orEmpty(),
            notes = sourceResolved?.notes.orEmpty(),
            rigKeyframes = clonedRigStates,
          )
        val merged = (layer.frames.filterNot { it.frameNumber == safeTarget } + duplicated).sortedBy { it.frameNumber }
        layer.copy(frames = merged)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, safeTarget + 10),
    )
  }

  /**
   * Deletes frame(s) in [startFrame]..[endFrame] and shifts downstream keyframes left.
   * Ensures frame 1 always remains valid on the layer.
   */
  fun deleteFrame(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    endFrame: Int = startFrame,
  ): Scene {
    val range = TimelineFrameRange(startFrame, endFrame).normalized()
    val deleteCount = range.frameCount
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val kept =
          layer.frames.mapNotNull { frame ->
            when {
              frame.frameNumber < range.startFrame -> frame
              frame.frameNumber in range.startFrame..range.endFrame -> null
              else -> {
                val shiftedNumber = (frame.frameNumber - deleteCount).coerceAtLeast(1)
                val shiftedTween =
                  frame.tweenData?.let { tw ->
                    tw.copy(
                      startFrame = (tw.startFrame - deleteCount).coerceAtLeast(1),
                      endFrame = (tw.endFrame - deleteCount).coerceAtLeast(1),
                    )
                  }
                frame.copy(frameNumber = shiftedNumber, tweenData = shiftedTween)
              }
            }
          }.sortedBy { it.frameNumber }

        val deduplicated =
          kept.fold(mutableListOf<AnimationFrame>()) { acc, frame ->
            acc.removeAll { it.frameNumber == frame.frameNumber }
            acc.add(frame)
            acc
          }
        val ensured =
          if (deduplicated.none { it.frameNumber == 1 }) {
            (listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.BLANK_KEYFRAME)) + deduplicated)
              .sortedBy { it.frameNumber }
          } else {
            deduplicated
          }
        layer.copy(frames = ensured)
      }
    return scene.copy(layers = updatedLayers)
  }

  /**
   * Clears frame(s) in [startFrame]..[endFrame] without shifting downstream keyframes:
   * resets [startFrame] to a genuinely empty BLANK_KEYFRAME and removes intermediate keyframes.
   */
  fun clearFrame(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    endFrame: Int = startFrame,
  ): Scene {
    val range = TimelineFrameRange(startFrame, endFrame).normalized()
    val layersById = scene.layers.associateBy { it.layerId }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId || isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val withoutRange = layer.frames.filterNot { it.frameNumber in range.startFrame..range.endFrame }
        val blankStart =
          AnimationFrame(
            frameNumber = range.startFrame,
            frameType = FrameType.BLANK_KEYFRAME,
            objects = emptyList(),
          )
        val merged = (withoutRange + blankStart).sortedBy { it.frameNumber }
        layer.copy(frames = merged)
      }
    return scene.copy(layers = updatedLayers)
  }

  fun extendFrameSpan(scene: Scene, frameNumber: Int): Scene =
    scene.copy(totalFrames = maxOf(scene.totalFrames, frameNumber + 12))

  /**
   * Extends the active keyframe before [targetFrame] so its duration reaches [targetFrame],
   * pushing blocking keyframes after [startFrame] out of the span if necessary.
   */
  fun extendFrameSpan(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    targetFrame: Int,
  ): Scene {
    val safeStart = startFrame.coerceAtLeast(1)
    val safeTarget = targetFrame.coerceAtLeast(safeStart)
    val delta = (safeTarget - safeStart).coerceAtLeast(1)
    return insertFrame(scene, layerId, safeStart, delta)
  }

  fun copyFrames(
    scene: Scene,
    layerIds: Set<String>,
    frameRange: TimelineFrameRange,
  ): FrameClipboardData {
    val range = frameRange.normalized()
    val targetLayers =
      if (layerIds.isEmpty()) scene.layers.take(1)
      else scene.layers.filter { it.layerId in layerIds }

    val entries = mutableListOf<FrameClipboardEntry>()
    for (layer in targetLayers) {
      for (f in range.startFrame..range.endFrame) {
        val resolved = resolveStoredFrameAt(layer, f)
        val exact = layer.frames.firstOrNull { it.frameNumber == f }
        val snapshotFrame =
          when {
            exact != null -> exact.copy(objects = cloneObjectsWithFreshIds(exact.objects))
            resolved != null ->
              AnimationFrame(
                frameNumber = f,
                frameType = if (resolved.objects.isEmpty() && resolved.rigKeyframes.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
                objects = cloneObjectsWithFreshIds(resolved.objects),
                rigKeyframes = resolved.rigKeyframes,
              )
            else -> AnimationFrame(frameNumber = f, frameType = FrameType.BLANK_KEYFRAME)
          }
        entries.add(
          FrameClipboardEntry(
            sourceLayerId = layer.layerId,
            frameOffset = f - range.startFrame,
            frame = snapshotFrame,
          ),
        )
      }
    }
    return FrameClipboardData(entries = entries, sourceRange = range)
  }

  fun pasteFrames(
    scene: Scene,
    targetLayerId: String,
    targetStartFrame: Int,
    clipboard: FrameClipboardData,
  ): Scene {
    if (clipboard.isEmpty) return scene
    val safeStart = targetStartFrame.coerceAtLeast(1)
    val singleSourceLayer = clipboard.entries.map { it.sourceLayerId }.distinct().size == 1
    val layersById = scene.layers.associateBy { it.layerId }
    var maxTargetFrame = safeStart

    val updatedLayers =
      scene.layers.map { layer ->
        if (isLayerEffectivelyLocked(layer, layersById)) return@map layer
        val matchingEntries =
          if (singleSourceLayer) {
            if (layer.layerId == targetLayerId) clipboard.entries else emptyList()
          } else {
            clipboard.entries.filter { it.sourceLayerId == layer.layerId }
          }
        if (matchingEntries.isEmpty()) return@map layer

        var frames = layer.frames
        for (entry in matchingEntries) {
          val destFrame = (safeStart + entry.frameOffset).coerceAtLeast(1)
          val frameDelta = destFrame - entry.frame.frameNumber
          maxTargetFrame = maxOf(maxTargetFrame, destFrame)
          val clonedObjs = cloneObjectsWithFreshIds(entry.frame.objects)
          val shiftedTween =
            entry.frame.tweenData?.let { tw ->
              tw.copy(
                startFrame = (tw.startFrame + frameDelta).coerceAtLeast(1),
                endFrame = (tw.endFrame + frameDelta).coerceAtLeast(destFrame + 1),
              )
            }
          val pastedFrame =
            entry.frame.copy(
              frameNumber = destFrame,
              frameType = if (clonedObjs.isEmpty() && entry.frame.rigKeyframes.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
              objects = clonedObjs,
              tweenData = shiftedTween,
            )
          frames = frames.filterNot { it.frameNumber == destFrame } + pastedFrame
        }
        layer.copy(frames = frames.sortedBy { it.frameNumber })
      }

    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, maxTargetFrame + 10),
    )
  }

  fun selectFrameRange(
    anchorFrame: Int,
    targetFrame: Int,
    totalFrames: Int,
  ): TimelineFrameRange {
    val maxF = totalFrames.coerceAtLeast(1)
    val a = anchorFrame.coerceIn(1, maxF)
    val b = targetFrame.coerceIn(1, maxF)
    return TimelineFrameRange(minOf(a, b), maxOf(a, b))
  }

  fun setFrameLabel(scene: Scene, layerId: String, frameNumber: Int, label: String): Scene {
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val existing = layer.frames.firstOrNull { it.frameNumber == frameNumber }
        val updatedFrames =
          if (existing != null) {
            layer.frames.map { if (it.frameNumber == frameNumber) it.copy(label = label) else it }
          } else {
            (layer.frames + AnimationFrame(frameNumber = frameNumber, frameType = FrameType.KEYFRAME, label = label))
              .sortedBy { it.frameNumber }
          }
        layer.copy(frames = updatedFrames)
      }
    return scene.copy(layers = updatedLayers)
  }

  fun resolveKeyframeStateAt(layer: AnimationLayer, frameNumber: Int): FrameCellKind {
    var exact: AnimationFrame? = null
    var previous: AnimationFrame? = null
    for (f in layer.frames) {
      if (f.frameNumber == frameNumber) {
        exact = f
      } else if (f.frameNumber < frameNumber) {
        if (previous == null || f.frameNumber > previous.frameNumber) {
          previous = f
        }
      }
    }
    if (exact != null) {
      return when {
        exact.tweenData != null -> FrameCellKind.TWEEN_KEYFRAME
        exact.frameType == FrameType.BLANK_KEYFRAME && exact.objects.isEmpty() && exact.rigKeyframes.isEmpty() -> FrameCellKind.BLANK_KEYFRAME
        exact.objects.isEmpty() && exact.rigKeyframes.isEmpty() -> FrameCellKind.BLANK_KEYFRAME
        else -> FrameCellKind.CONTENT_KEYFRAME
      }
    }
    return when {
      previous == null -> FrameCellKind.EMPTY
      previous.tweenData != null && frameNumber <= previous.tweenData!!.endFrame -> FrameCellKind.TWEEN_SPAN
      previous.objects.isNotEmpty() || previous.rigKeyframes.isNotEmpty() -> FrameCellKind.EXTENDED_CONTENT
      else -> FrameCellKind.EXTENDED_BLANK
    }
  }

  fun resolveTweenAt(layer: AnimationLayer, frameNumber: Int): TweenData? {
    for (f in layer.frames) {
      val tw = f.tweenData ?: continue
      if (frameNumber in tw.startFrame..tw.endFrame) return tw
    }
    return null
  }

  fun isTweenEndFrame(layer: AnimationLayer, frameNumber: Int): Boolean {
    for (f in layer.frames) {
      val tw = f.tweenData ?: continue
      if (tw.endFrame == frameNumber) return true
    }
    return false
  }

  fun resolveStoredFrameAt(layer: AnimationLayer, frameNumber: Int): AnimationFrame? {
    var best: AnimationFrame? = null
    for (f in layer.frames) {
      if (f.frameNumber <= frameNumber && (best == null || f.frameNumber > best.frameNumber)) {
        best = f
      }
    }
    return best
  }

  private fun cloneObjectsWithFreshIds(objects: List<AnimationObject>): List<AnimationObject> =
    objects.map { it.copy(objectId = IdGenerator.newId("obj")) }

  private fun isLayerEffectivelyLocked(
    layer: AnimationLayer,
    layersById: Map<String, AnimationLayer>,
  ): Boolean {
    if (layer.isLocked) return true
    var currentParent = layer.parentFolderId
    var guard = 0
    while (currentParent != null && guard < 16) {
      val parent = layersById[currentParent] ?: break
      if (parent.isLocked) return true
      currentParent = parent.parentFolderId
      guard++
    }
    return false
  }
}

enum class FrameCellKind {
  EMPTY,
  CONTENT_KEYFRAME,
  BLANK_KEYFRAME,
  TWEEN_KEYFRAME,
  EXTENDED_CONTENT,
  EXTENDED_BLANK,
  TWEEN_SPAN,
}
