package com.akstudio.animate.feature.motion

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.MotionPathData
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.MotionTrackProperty
import com.akstudio.animate.core.model.ObjectTweenSnapshot
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenPropertyKeyframe
import com.akstudio.animate.core.model.TweenPropertyTrack
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.MotionPathEvaluator
import com.akstudio.animate.core.rendering.ShapeMorphCompatibility
import com.akstudio.animate.core.rendering.ShapeMorphEvaluator
import kotlin.math.hypot

data class ActiveTweenMatch(
  val layerId: String,
  val startFrame: AnimationFrame,
  val endFrame: AnimationFrame?,
  val tweenData: TweenData,
)

enum class MotionPathHandleKind {
  ANCHOR,
  CONTROL_IN,
  CONTROL_OUT,
}

data class MotionPathHandleHit(
  val pointIndex: Int,
  val kind: MotionPathHandleKind,
)

data class TweenCreationResult(
  val scene: Scene,
  val startFrame: Int,
  val endFrame: Int,
  val compatibility: ShapeMorphCompatibility? = null,
)

object TweenController {

  fun findActiveTween(layer: AnimationLayer, frameNumber: Int): ActiveTweenMatch? {
    val ordered = layer.frames.sortedBy { it.frameNumber }
    // Exact or containing span
    for (frame in ordered) {
      val tw = frame.tweenData ?: continue
      if (frameNumber in tw.startFrame..tw.endFrame) {
        val endKf = ordered.firstOrNull { it.frameNumber == tw.endFrame }
        return ActiveTweenMatch(layer.layerId, frame, endKf, tw)
      }
    }
    return null
  }

  fun createMotionTween(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    requestedEndFrame: Int? = null,
    selectedObjectIds: Set<String> = emptySet(),
    easingType: EasingType = EasingType.EASE_IN_OUT,
    defaultOffsetX: Float = 240f,
    defaultOffsetY: Float = 0f,
  ): TweenCreationResult {
    val targetLayer = scene.layers.firstOrNull { it.layerId == layerId }
      ?: return TweenCreationResult(scene, startFrame, requestedEndFrame ?: (startFrame + 15))
    val safeStart = startFrame.coerceAtLeast(1)
    val baseStartFrame = ensureKeyframeAt(targetLayer, safeStart)
    val startObjects = baseStartFrame.objects

    val nextExistingKf =
      targetLayer.frames
        .sortedBy { it.frameNumber }
        .firstOrNull { it.frameNumber > safeStart && it.objects.isNotEmpty() }
    val safeEnd =
      when {
        requestedEndFrame != null && requestedEndFrame > safeStart -> requestedEndFrame
        nextExistingKf != null -> nextExistingKf.frameNumber
        else -> (safeStart + 15).coerceAtMost(scene.totalFrames.coerceAtLeast(safeStart + 15))
      }

    val existingEndKf = targetLayer.frames.firstOrNull { it.frameNumber == safeEnd }
    val endObjects =
      if (existingEndKf != null && existingEndKf.objects.isNotEmpty()) {
        existingEndKf.objects
      } else {
        startObjects.map { obj ->
          shiftObject(obj.copy(objectId = IdGenerator.newId("obj")), defaultOffsetX, defaultOffsetY)
        }
      }

    val targetIds =
      if (selectedObjectIds.isNotEmpty()) selectedObjectIds.toList()
      else startObjects.map { it.objectId }

    val pairs = pairObjects(startObjects, endObjects)
    val startSnaps = pairs.map { (s, _) -> snapshotOf(s) }
    val endSnaps =
      pairs.map { (s, e) ->
        snapshotOf(e, idOverride = s.objectId)
      }

    val leadStart = pairs.firstOrNull()?.first
    val leadEnd = pairs.firstOrNull()?.second
    val startCenterX = leadStart?.let { it.x + it.width * 0.5f } ?: 0f
    val startCenterY = leadStart?.let { it.y + it.height * 0.5f } ?: 0f
    val endCenterX = leadEnd?.let { it.x + it.width * 0.5f } ?: (startCenterX + defaultOffsetX)
    val endCenterY = leadEnd?.let { it.y + it.height * 0.5f } ?: (startCenterY + defaultOffsetY)

    val motionPath =
      MotionPathEvaluator.createDefaultPath(
        mode = MotionPathMode.STRAIGHT,
        startX = startCenterX,
        startY = startCenterY,
        endX = endCenterX,
        endY = endCenterY,
        orientToPath = false,
      )

    val tween =
      TweenData(
        startFrame = safeStart,
        endFrame = safeEnd,
        startX = leadStart?.x ?: 0f,
        startY = leadStart?.y ?: 0f,
        startScaleX = leadStart?.scaleX ?: 1f,
        startScaleY = leadStart?.scaleY ?: 1f,
        startRotation = leadStart?.rotationDegrees ?: 0f,
        startOpacity = leadStart?.opacity ?: 1f,
        endX = leadEnd?.x ?: ((leadStart?.x ?: 0f) + defaultOffsetX),
        endY = leadEnd?.y ?: ((leadStart?.y ?: 0f) + defaultOffsetY),
        endScaleX = leadEnd?.scaleX ?: 1f,
        endScaleY = leadEnd?.scaleY ?: 1f,
        endRotation = leadEnd?.rotationDegrees ?: 0f,
        endOpacity = leadEnd?.opacity ?: 1f,
        easingType = easingType,
        tweenType = TweenType.MOTION,
        targetObjectIds = targetIds,
        startObjectsSnapshot = startSnaps,
        endObjectsSnapshot = endSnaps,
        motionPath = motionPath,
        propertyTracks = defaultPropertyTracks(),
      )

    val updatedStartFrame = baseStartFrame.copy(frameType = FrameType.KEYFRAME, tweenData = tween)
    val updatedEndFrame =
      AnimationFrame(
        frameNumber = safeEnd,
        frameType = if (endObjects.isEmpty() && existingEndKf?.rigKeyframes.isNullOrEmpty() && baseStartFrame.rigKeyframes.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
        objects = endObjects,
        label = existingEndKf?.label.orEmpty(),
        tweenData = existingEndKf?.tweenData,
        rigKeyframes = existingEndKf?.rigKeyframes?.ifEmpty { baseStartFrame.rigKeyframes } ?: baseStartFrame.rigKeyframes,
      )
    val updatedScene = replaceFramesOnLayer(scene, layerId, listOf(updatedStartFrame, updatedEndFrame), safeEnd)
    return TweenCreationResult(updatedScene, safeStart, safeEnd)
  }

  fun createClassicTween(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    requestedEndFrame: Int? = null,
    easingType: EasingType = EasingType.EASE_IN_OUT,
    defaultOffsetX: Float = 200f,
  ): TweenCreationResult {
    val targetLayer = scene.layers.firstOrNull { it.layerId == layerId }
      ?: return TweenCreationResult(scene, startFrame, requestedEndFrame ?: (startFrame + 15))
    val safeStart = startFrame.coerceAtLeast(1)
    val baseStartFrame = ensureKeyframeAt(targetLayer, safeStart)
    val startObjects = baseStartFrame.objects

    val nextExistingKf =
      targetLayer.frames
        .sortedBy { it.frameNumber }
        .firstOrNull { it.frameNumber > safeStart && it.objects.isNotEmpty() }
    val safeEnd =
      when {
        requestedEndFrame != null && requestedEndFrame > safeStart -> requestedEndFrame
        nextExistingKf != null -> nextExistingKf.frameNumber
        else -> (safeStart + 15).coerceAtMost(scene.totalFrames.coerceAtLeast(safeStart + 15))
      }

    val existingEndKf = targetLayer.frames.firstOrNull { it.frameNumber == safeEnd }
    val endObjects =
      if (existingEndKf != null && existingEndKf.objects.isNotEmpty()) {
        existingEndKf.objects
      } else {
        startObjects.map { obj ->
          shiftObject(obj.copy(objectId = IdGenerator.newId("obj")), defaultOffsetX, 0f)
        }
      }

    val pairs = pairObjects(startObjects, endObjects)
    val startSnaps = pairs.map { (s, _) -> snapshotOf(s) }
    val endSnaps = pairs.map { (s, e) -> snapshotOf(e, idOverride = s.objectId) }
    val leadStart = pairs.firstOrNull()?.first
    val leadEnd = pairs.firstOrNull()?.second

    val tween =
      TweenData(
        startFrame = safeStart,
        endFrame = safeEnd,
        startX = leadStart?.x ?: 0f,
        startY = leadStart?.y ?: 0f,
        startScaleX = leadStart?.scaleX ?: 1f,
        startScaleY = leadStart?.scaleY ?: 1f,
        startRotation = leadStart?.rotationDegrees ?: 0f,
        startOpacity = leadStart?.opacity ?: 1f,
        endX = leadEnd?.x ?: ((leadStart?.x ?: 0f) + defaultOffsetX),
        endY = leadEnd?.y ?: (leadStart?.y ?: 0f),
        endScaleX = leadEnd?.scaleX ?: 1f,
        endScaleY = leadEnd?.scaleY ?: 1f,
        endRotation = leadEnd?.rotationDegrees ?: 0f,
        endOpacity = leadEnd?.opacity ?: 1f,
        easingType = easingType,
        tweenType = TweenType.CLASSIC,
        startObjectsSnapshot = startSnaps,
        endObjectsSnapshot = endSnaps,
        propertyTracks = defaultPropertyTracks(),
      )

    val updatedStartFrame = baseStartFrame.copy(frameType = FrameType.KEYFRAME, tweenData = tween)
    val updatedEndFrame =
      AnimationFrame(
        frameNumber = safeEnd,
        frameType = if (endObjects.isEmpty() && existingEndKf?.rigKeyframes.isNullOrEmpty() && baseStartFrame.rigKeyframes.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
        objects = endObjects,
        label = existingEndKf?.label.orEmpty(),
        tweenData = existingEndKf?.tweenData,
        rigKeyframes = existingEndKf?.rigKeyframes?.ifEmpty { baseStartFrame.rigKeyframes } ?: baseStartFrame.rigKeyframes,
      )
    val updatedScene = replaceFramesOnLayer(scene, layerId, listOf(updatedStartFrame, updatedEndFrame), safeEnd)
    return TweenCreationResult(updatedScene, safeStart, safeEnd)
  }

  fun createShapeTween(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    requestedEndFrame: Int? = null,
    easingType: EasingType = EasingType.LINEAR,
  ): TweenCreationResult {
    val targetLayer = scene.layers.firstOrNull { it.layerId == layerId }
      ?: return TweenCreationResult(scene, startFrame, requestedEndFrame ?: (startFrame + 15))
    val safeStart = startFrame.coerceAtLeast(1)
    val baseStartFrame = ensureKeyframeAt(targetLayer, safeStart)
    val startObjects = baseStartFrame.objects

    val nextExistingKf =
      targetLayer.frames
        .sortedBy { it.frameNumber }
        .firstOrNull { it.frameNumber > safeStart && it.objects.isNotEmpty() }
    val safeEnd =
      when {
        requestedEndFrame != null && requestedEndFrame > safeStart -> requestedEndFrame
        nextExistingKf != null -> nextExistingKf.frameNumber
        else -> (safeStart + 15).coerceAtMost(scene.totalFrames.coerceAtLeast(safeStart + 15))
      }

    val existingEndKf = targetLayer.frames.firstOrNull { it.frameNumber == safeEnd }
    val endObjects =
      if (existingEndKf != null && existingEndKf.objects.isNotEmpty()) {
        existingEndKf.objects
      } else {
        // Default morphed target: slightly enlarged & shifted shape so immediate preview shows shape morph
        startObjects.map { obj ->
          shiftObject(
            obj.copy(
              objectId = IdGenerator.newId("obj"),
              width = (obj.width * 1.35f).coerceAtLeast(24f),
              height = (obj.height * 0.78f).coerceAtLeast(24f),
              cornerRadius = if (obj.cornerRadius < 2f) 28f else 0f,
            ),
            160f,
            0f,
          )
        }
      }

    val compatibility = ShapeMorphEvaluator.analyzeCompatibility(startObjects, endObjects)
    val leadStart = startObjects.firstOrNull()
    val leadEnd = endObjects.firstOrNull()
    val tween =
      TweenData(
        startFrame = safeStart,
        endFrame = safeEnd,
        startX = leadStart?.x ?: 0f,
        startY = leadStart?.y ?: 0f,
        startScaleX = leadStart?.scaleX ?: 1f,
        startScaleY = leadStart?.scaleY ?: 1f,
        startRotation = leadStart?.rotationDegrees ?: 0f,
        startOpacity = leadStart?.opacity ?: 1f,
        endX = leadEnd?.x ?: 0f,
        endY = leadEnd?.y ?: 0f,
        endScaleX = leadEnd?.scaleX ?: 1f,
        endScaleY = leadEnd?.scaleY ?: 1f,
        endRotation = leadEnd?.rotationDegrees ?: 0f,
        endOpacity = leadEnd?.opacity ?: 1f,
        easingType = easingType,
        tweenType = TweenType.SHAPE,
      )

    val updatedStartFrame = baseStartFrame.copy(frameType = FrameType.KEYFRAME, tweenData = tween)
    val updatedEndFrame =
      AnimationFrame(
        frameNumber = safeEnd,
        frameType = if (endObjects.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
        objects = endObjects,
        label = existingEndKf?.label.orEmpty(),
        tweenData = existingEndKf?.tweenData,
      )
    val updatedScene = replaceFramesOnLayer(scene, layerId, listOf(updatedStartFrame, updatedEndFrame), safeEnd)
    return TweenCreationResult(updatedScene, safeStart, safeEnd, compatibility)
  }

  fun updateTween(
    scene: Scene,
    layerId: String,
    tweenStartFrame: Int,
    transform: (TweenData) -> TweenData,
  ): Scene {
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val startKf = layer.frames.firstOrNull { it.frameNumber == tweenStartFrame } ?: return@map layer
        val oldTween = startKf.tweenData ?: return@map layer
        val nextRaw = transform(oldTween)
        val safeEnd = nextRaw.endFrame.coerceAtLeast(oldTween.startFrame + 1)
        var nextTween = nextRaw.copy(startFrame = oldTween.startFrame, endFrame = safeEnd)

        // Sync motionPath endpoints & snapshots if start/end properties changed via Inspector or Motion Editor
        val startLead = startKf.objects.firstOrNull()
        val endDx = nextTween.endX - oldTween.endX
        val endDy = nextTween.endY - oldTween.endY
        val startDx = nextTween.startX - oldTween.startX
        val startDy = nextTween.startY - oldTween.startY

        val updatedStartObjs =
          if (startDx != 0f || startDy != 0f ||
            nextTween.startScaleX != oldTween.startScaleX ||
            nextTween.startScaleY != oldTween.startScaleY ||
            nextTween.startRotation != oldTween.startRotation ||
            nextTween.startOpacity != oldTween.startOpacity
          ) {
            startKf.objects.mapIndexed { idx, obj ->
              if (idx == 0) {
                shiftObject(obj, startDx, startDy).copy(
                  scaleX = nextTween.startScaleX,
                  scaleY = nextTween.startScaleY,
                  rotationDegrees = nextTween.startRotation,
                  opacity = nextTween.startOpacity.coerceIn(0f, 1f),
                )
              } else {
                obj
              }
            }
          } else {
            startKf.objects
          }

        val oldEndKf = layer.frames.firstOrNull { it.frameNumber == oldTween.endFrame }
        val updatedEndObjs =
          oldEndKf?.objects?.mapIndexed { idx, obj ->
            if (idx == 0) {
              shiftObject(obj, endDx, endDy).copy(
                scaleX = nextTween.endScaleX,
                scaleY = nextTween.endScaleY,
                rotationDegrees = nextTween.endRotation,
                opacity = nextTween.endOpacity.coerceIn(0f, 1f),
              )
            } else {
              obj
            }
          }

        if (nextTween.tweenType == TweenType.MOTION &&
          (startDx != 0f || startDy != 0f || endDx != 0f || endDy != 0f)
        ) {
          val halfW = (startLead?.width ?: 0f) * 0.5f
          val halfH = (startLead?.height ?: 0f) * 0.5f
          nextTween =
            nextTween.copy(
              motionPath =
                MotionPathEvaluator.updateEndpoints(
                  existing = nextTween.motionPath,
                  startX = nextTween.startX + halfW,
                  startY = nextTween.startY + halfH,
                  endX = nextTween.endX + halfW,
                  endY = nextTween.endY + halfH,
                ),
            )
        }

        if (nextTween.startObjectsSnapshot.isNotEmpty() && updatedStartObjs.isNotEmpty()) {
          val leadId = nextTween.startObjectsSnapshot.first().objectId
          nextTween =
            nextTween.copy(
              startObjectsSnapshot =
                nextTween.startObjectsSnapshot.map { snap ->
                  if (snap.objectId == leadId) {
                    snap.copy(
                      x = nextTween.startX,
                      y = nextTween.startY,
                      scaleX = nextTween.startScaleX,
                      scaleY = nextTween.startScaleY,
                      rotationDegrees = nextTween.startRotation,
                      opacity = nextTween.startOpacity.coerceIn(0f, 1f),
                    )
                  } else {
                    snap
                  }
                },
            )
        }

        if (nextTween.endObjectsSnapshot.isNotEmpty()) {
          val leadId = nextTween.endObjectsSnapshot.first().objectId
          nextTween =
            nextTween.copy(
              endObjectsSnapshot =
                nextTween.endObjectsSnapshot.map { snap ->
                  if (snap.objectId == leadId) {
                    snap.copy(
                      x = nextTween.endX,
                      y = nextTween.endY,
                      scaleX = nextTween.endScaleX,
                      scaleY = nextTween.endScaleY,
                      rotationDegrees = nextTween.endRotation,
                      opacity = nextTween.endOpacity.coerceIn(0f, 1f),
                    )
                  } else {
                    snap
                  }
                },
            )
        }

        var nextFrames = layer.frames.filterNot { it.frameNumber == tweenStartFrame }
        nextFrames = nextFrames + startKf.copy(objects = updatedStartObjs, tweenData = nextTween)

        if (oldEndKf != null && updatedEndObjs != null) {
          if (safeEnd != oldTween.endFrame) {
            // Relocate end keyframe when duration changes
            nextFrames = nextFrames.filterNot { it.frameNumber == oldTween.endFrame || it.frameNumber == safeEnd }
          } else {
            nextFrames = nextFrames.filterNot { it.frameNumber == safeEnd }
          }
          nextFrames = nextFrames + oldEndKf.copy(frameNumber = safeEnd, objects = updatedEndObjs)
        }

        layer.copy(frames = nextFrames.sortedBy { it.frameNumber })
      }
    val maxEnd = updatedLayers.flatMap { it.frames }.maxOfOrNull { maxOf(it.frameNumber, it.tweenData?.endFrame ?: 0) } ?: 1
    return scene.copy(layers = updatedLayers, totalFrames = maxOf(scene.totalFrames, maxEnd + 10))
  }

  /**
   * Keeps incoming & outgoing tweens synchronized whenever an object is modified directly
   * on the start or end keyframe (via Stage drag, Free Transform, or Object Properties).
   */
  fun syncKeyframeEditIntoTweens(
    scene: Scene,
    layerId: String,
    editedFrameNumber: Int,
  ): Scene {
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val editedKf = layer.frames.firstOrNull { it.frameNumber == editedFrameNumber } ?: return@map layer
        val editedLead = editedKf.objects.firstOrNull()

        val updatedFrames =
          layer.frames.map { frame ->
            val tw = frame.tweenData ?: return@map frame
            when {
              frame.frameNumber == editedFrameNumber && tw.tweenType != TweenType.SHAPE -> {
                val nextStartSnaps =
                  if (editedKf.objects.isNotEmpty()) editedKf.objects.map { snapshotOf(it) }
                  else tw.startObjectsSnapshot
                val nextEndSnaps =
                  if (tw.endObjectsSnapshot.size == nextStartSnaps.size) tw.endObjectsSnapshot
                  else nextStartSnaps
                val halfW = (editedLead?.width ?: 0f) * 0.5f
                val halfH = (editedLead?.height ?: 0f) * 0.5f
                val nextPath =
                  if (tw.tweenType == TweenType.MOTION) {
                    MotionPathEvaluator.updateEndpoints(
                      existing = tw.motionPath,
                      startX = (editedLead?.x ?: tw.startX) + halfW,
                      startY = (editedLead?.y ?: tw.startY) + halfH,
                      endX = tw.endX + halfW,
                      endY = tw.endY + halfH,
                    )
                  } else {
                    tw.motionPath
                  }
                frame.copy(
                  tweenData =
                    tw.copy(
                      startX = editedLead?.x ?: tw.startX,
                      startY = editedLead?.y ?: tw.startY,
                      startScaleX = editedLead?.scaleX ?: tw.startScaleX,
                      startScaleY = editedLead?.scaleY ?: tw.startScaleY,
                      startRotation = editedLead?.rotationDegrees ?: tw.startRotation,
                      startOpacity = editedLead?.opacity ?: tw.startOpacity,
                      startObjectsSnapshot = nextStartSnaps,
                      endObjectsSnapshot = nextEndSnaps,
                      motionPath = nextPath,
                    ),
                )
              }
              tw.endFrame == editedFrameNumber && tw.tweenType != TweenType.SHAPE -> {
                val startKf = layer.frames.firstOrNull { it.frameNumber == tw.startFrame }
                val pairs = pairObjects(startKf?.objects.orEmpty(), editedKf.objects)
                val nextEndSnaps =
                  if (pairs.isNotEmpty()) {
                    pairs.map { (s, e) -> snapshotOf(e, idOverride = s.objectId) }
                  } else {
                    tw.endObjectsSnapshot
                  }
                val halfW = (editedLead?.width ?: startKf?.objects?.firstOrNull()?.width ?: 0f) * 0.5f
                val halfH = (editedLead?.height ?: startKf?.objects?.firstOrNull()?.height ?: 0f) * 0.5f
                val nextPath =
                  if (tw.tweenType == TweenType.MOTION) {
                    MotionPathEvaluator.updateEndpoints(
                      existing = tw.motionPath,
                      startX = tw.startX + halfW,
                      startY = tw.startY + halfH,
                      endX = (editedLead?.x ?: tw.endX) + halfW,
                      endY = (editedLead?.y ?: tw.endY) + halfH,
                    )
                  } else {
                    tw.motionPath
                  }
                frame.copy(
                  tweenData =
                    tw.copy(
                      endX = editedLead?.x ?: tw.endX,
                      endY = editedLead?.y ?: tw.endY,
                      endScaleX = editedLead?.scaleX ?: tw.endScaleX,
                      endScaleY = editedLead?.scaleY ?: tw.endScaleY,
                      endRotation = editedLead?.rotationDegrees ?: tw.endRotation,
                      endOpacity = editedLead?.opacity ?: tw.endOpacity,
                      endObjectsSnapshot = nextEndSnaps,
                      motionPath = nextPath,
                    ),
                )
              }
              else -> frame
            }
          }
        layer.copy(frames = updatedFrames)
      }
    return scene.copy(layers = updatedLayers)
  }

  fun removeTween(scene: Scene, layerId: String, frameNumber: Int): Scene {
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val match = findActiveTween(layer, frameNumber)
        val targetStart = match?.startFrame?.frameNumber ?: frameNumber
        layer.copy(
          frames = layer.frames.map { if (it.frameNumber == targetStart) it.copy(tweenData = null) else it },
        )
      }
    return scene.copy(layers = updatedLayers)
  }

  fun setMotionPathMode(tween: TweenData, mode: MotionPathMode, leadObject: AnimationObject?): TweenData {
    val halfW = (leadObject?.width ?: 0f) * 0.5f
    val halfH = (leadObject?.height ?: 0f) * 0.5f
    val converted =
      MotionPathEvaluator.convertMode(
        existing = tween.motionPath,
        newMode = mode,
        fallbackStartX = tween.startX + halfW,
        fallbackStartY = tween.startY + halfH,
        fallbackEndX = tween.endX + halfW,
        fallbackEndY = tween.endY + halfH,
      )
    return tween.copy(motionPath = converted)
  }

  fun hitTestMotionPathHandle(
    motionPath: MotionPathData,
    stageX: Float,
    stageY: Float,
    zoom: Float,
  ): MotionPathHandleHit? {
    if (motionPath.points.isEmpty()) return null
    val tol = 18f / zoom.coerceAtLeast(0.25f)
    motionPath.points.forEachIndexed { idx, pt ->
      val cOutX = pt.controlOutX
      val cOutY = pt.controlOutY
      if (cOutX != null && cOutY != null && hypot((stageX - cOutX).toDouble(), (stageY - cOutY).toDouble()) <= tol) {
        return MotionPathHandleHit(idx, MotionPathHandleKind.CONTROL_OUT)
      }
      val cInX = pt.controlInX
      val cInY = pt.controlInY
      if (cInX != null && cInY != null && hypot((stageX - cInX).toDouble(), (stageY - cInY).toDouble()) <= tol) {
        return MotionPathHandleHit(idx, MotionPathHandleKind.CONTROL_IN)
      }
      // Allow dragging interior curved control anchor or end anchor directly
      val isControlAnchor =
        (motionPath.mode == MotionPathMode.CURVED && idx in 1 until motionPath.points.lastIndex) ||
          idx == motionPath.points.lastIndex
      if (isControlAnchor && hypot((stageX - pt.x).toDouble(), (stageY - pt.y).toDouble()) <= tol) {
        return MotionPathHandleHit(idx, MotionPathHandleKind.ANCHOR)
      }
    }
    return null
  }

  fun moveMotionPathHandle(
    tween: TweenData,
    hit: MotionPathHandleHit,
    newStageX: Float,
    newStageY: Float,
    leadObject: AnimationObject?,
  ): TweenData {
    val pts = tween.motionPath.points
    if (hit.pointIndex !in pts.indices) return tween
    val updatedPts =
      pts.mapIndexed { idx, pt ->
        if (idx != hit.pointIndex) pt
        else {
          when (hit.kind) {
            MotionPathHandleKind.ANCHOR -> pt.copy(x = newStageX, y = newStageY)
            MotionPathHandleKind.CONTROL_IN -> pt.copy(controlInX = newStageX, controlInY = newStageY)
            MotionPathHandleKind.CONTROL_OUT -> pt.copy(controlOutX = newStageX, controlOutY = newStageY)
          }
        }
      }
    val nextPath = tween.motionPath.copy(points = updatedPts)
    // If end anchor moved, sync endX / endY as well
    return if (hit.kind == MotionPathHandleKind.ANCHOR && hit.pointIndex == pts.lastIndex) {
      val halfW = (leadObject?.width ?: 0f) * 0.5f
      val halfH = (leadObject?.height ?: 0f) * 0.5f
      tween.copy(
        endX = newStageX - halfW,
        endY = newStageY - halfH,
        motionPath = nextPath,
      )
    } else {
      tween.copy(motionPath = nextPath)
    }
  }

  fun upsertPropertyTrack(
    tween: TweenData,
    property: MotionTrackProperty,
    transform: (TweenPropertyTrack) -> TweenPropertyTrack,
  ): TweenData {
    val existing = tween.propertyTracks.firstOrNull { it.property == property } ?: TweenPropertyTrack(property = property)
    val updated = transform(existing)
    val others = tween.propertyTracks.filterNot { it.property == property }
    return tween.copy(propertyTracks = others + updated)
  }

  fun addOrUpdateTrackKeyframe(
    track: TweenPropertyTrack,
    normalizedTime: Float,
    value: Float,
  ): TweenPropertyTrack {
    val clampedT = normalizedTime.coerceIn(0.05f, 0.95f)
    val clampedV = value.coerceIn(-0.5f, 1.5f)
    val filtered = track.keyframes.filterNot { kotlin.math.abs(it.normalizedTime - clampedT) < 0.04f }
    val nextKfs = (filtered + TweenPropertyKeyframe(clampedT, clampedV)).sortedBy { it.normalizedTime }
    return track.copy(keyframes = nextKfs)
  }

  fun defaultPropertyTracks(): List<TweenPropertyTrack> =
    MotionTrackProperty.entries.map { TweenPropertyTrack(property = it) }

  private fun ensureKeyframeAt(layer: AnimationLayer, frameNumber: Int): AnimationFrame {
    val exact = layer.frames.firstOrNull { it.frameNumber == frameNumber }
    if (exact != null) return exact
    val resolved = FrameEvaluator.resolveFrameForLayer(layer, frameNumber)
    val cloned = resolved?.objects?.map { it.copy(objectId = IdGenerator.newId("obj")) }.orEmpty()
    val rigs = resolved?.rigKeyframes.orEmpty()
    return AnimationFrame(
      frameNumber = frameNumber,
      frameType = if (cloned.isEmpty() && rigs.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
      objects = cloned,
      rigKeyframes = rigs,
    )
  }

  private fun replaceFramesOnLayer(
    scene: Scene,
    layerId: String,
    replacements: List<AnimationFrame>,
    ensureTotalFrame: Int,
  ): Scene {
    val replaceSet = replacements.mapTo(HashSet()) { it.frameNumber }
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val merged = (layer.frames.filterNot { it.frameNumber in replaceSet } + replacements).sortedBy { it.frameNumber }
        layer.copy(frames = merged)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, ensureTotalFrame + 10),
    )
  }

  private fun pairObjects(
    startObjects: List<AnimationObject>,
    endObjects: List<AnimationObject>,
  ): List<Pair<AnimationObject, AnimationObject>> {
    if (startObjects.isEmpty() || endObjects.isEmpty()) return emptyList()
    val byId = endObjects.associateBy { it.objectId }
    return startObjects.mapIndexed { idx, s ->
      val matched = byId[s.objectId] ?: endObjects.getOrNull(idx) ?: endObjects.last()
      s to matched
    }
  }

  private fun snapshotOf(obj: AnimationObject, idOverride: String = obj.objectId): ObjectTweenSnapshot =
    ObjectTweenSnapshot(
      objectId = idOverride,
      x = obj.x,
      y = obj.y,
      scaleX = obj.scaleX,
      scaleY = obj.scaleY,
      rotationDegrees = obj.rotationDegrees,
      opacity = obj.opacity,
    )

  private fun shiftObject(obj: AnimationObject, dx: Float, dy: Float): AnimationObject {
    if (dx == 0f && dy == 0f) return obj
    val shiftedPts =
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
    return obj.copy(x = obj.x + dx, y = obj.y + dy, points = shiftedPts)
  }
}
