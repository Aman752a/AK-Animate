package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.RigKeyframeState
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenType

object RigTimelineEvaluator {

  /**
   * Resolves all rigs associated with [layer] (or unattached rigs if [includeUnassignedRigs] is true)
   * at [frameNumber], applying keyframe states and Motion/Classic tween interpolation if present.
   */
  fun evaluateRigsForLayer(
    layer: AnimationLayer,
    sceneRigs: List<CharacterRig>,
    frameNumber: Int,
    easedTweenT: Float? = null,
    tweenEndFrame: AnimationFrame? = null,
    overrides: List<RigKeyframeState> = emptyList(),
    includeUnassignedRigs: Boolean = false,
  ): List<EvaluatedRig> {
    if (sceneRigs.isEmpty()) return emptyList()
    val layerRigs =
      sceneRigs.filter { rig ->
        rig.layerId == layer.layerId || (includeUnassignedRigs && rig.layerId == null)
      }
    if (layerRigs.isEmpty()) return emptyList()

    val orderedFrames = layer.frames.sortedBy { it.frameNumber }
    val activeFrame = orderedFrames.lastOrNull { it.frameNumber <= frameNumber }
    val overrideByRig = overrides.associateBy { it.rigId }

    return layerRigs.map { rig ->
      val overrideState = overrideByRig[rig.rigId]
      val resolvedRig =
        when {
          overrideState != null -> PoseController.applyKeyframeState(rig, overrideState)
          activeFrame != null -> {
            val startState = activeFrame.rigKeyframes.firstOrNull { it.rigId == rig.rigId }
            val endState = tweenEndFrame?.rigKeyframes?.firstOrNull { it.rigId == rig.rigId }
            if (startState != null && endState != null && easedTweenT != null) {
              val interp = PoseController.interpolateKeyframeStates(startState, endState, easedTweenT)
              PoseController.applyKeyframeState(rig, interp)
            } else if (startState != null) {
              PoseController.applyKeyframeState(rig, startState)
            } else {
              KinematicsEngine.evaluateRig(rig, applyIk = false).rig
            }
          }
          else -> KinematicsEngine.evaluateRig(rig, applyIk = false).rig
        }
      KinematicsEngine.evaluateRig(resolvedRig, applyIk = false)
    }
  }

  /**
   * Evaluates all rigs in [scene] at [frameNumber], mapping each rig to its owning layer's
   * timeline keyframes/tweens (or the first normal layer if [rig.layerId] is null).
   */
  fun evaluateAllSceneRigs(
    scene: Scene,
    frameNumber: Int,
    easeEvaluator: (AnimationFrame, Int) -> Float? = { _, _ -> null },
  ): List<EvaluatedRig> {
    if (scene.rigs.isEmpty()) return emptyList()
    val fallbackLayer = scene.layers.firstOrNull()
    val layersById = scene.layers.associateBy { it.layerId }

    return scene.rigs.map { rig ->
      val ownerLayer = rig.layerId?.let { layersById[it] } ?: fallbackLayer
      if (ownerLayer == null) {
        KinematicsEngine.evaluateRig(rig, applyIk = false)
      } else {
        val ordered = ownerLayer.frames.sortedBy { it.frameNumber }
        val activeFrame = ordered.lastOrNull { it.frameNumber <= frameNumber }
        val tw = activeFrame?.tweenData
        val t =
          if (activeFrame != null && tw != null && frameNumber in tw.startFrame..tw.endFrame && tw.endFrame > tw.startFrame) {
            easeEvaluator(activeFrame, frameNumber)
              ?: ((frameNumber - tw.startFrame).toFloat() / (tw.endFrame - tw.startFrame).toFloat()).coerceIn(0f, 1f)
          } else {
            null
          }
        val endKf = if (tw != null) ordered.firstOrNull { it.frameNumber == tw.endFrame } else null
        val startState = activeFrame?.rigKeyframes?.firstOrNull { it.rigId == rig.rigId }
        val endState = endKf?.rigKeyframes?.firstOrNull { it.rigId == rig.rigId }
        val posedRig =
          when {
            startState != null && endState != null && t != null ->
              PoseController.applyKeyframeState(rig, PoseController.interpolateKeyframeStates(startState, endState, t))
            startState != null -> PoseController.applyKeyframeState(rig, startState)
            else -> rig
          }
        KinematicsEngine.evaluateRig(posedRig, applyIk = false)
      }
    }
  }

  fun deformObjectsForLayer(
    objects: List<AnimationObject>,
    layer: AnimationLayer,
    scene: Scene,
    frameNumber: Int,
    easedTweenT: Float? = null,
    tweenEndFrame: AnimationFrame? = null,
    overrides: List<RigKeyframeState> = emptyList(),
  ): List<AnimationObject> {
    if (objects.isEmpty() || scene.rigs.isEmpty()) return objects
    val firstNormalLayerId = scene.layers.firstOrNull()?.layerId
    val evaluated =
      evaluateRigsForLayer(
        layer = layer,
        sceneRigs = scene.rigs,
        frameNumber = frameNumber,
        easedTweenT = easedTweenT,
        tweenEndFrame = tweenEndFrame,
        overrides = overrides,
        includeUnassignedRigs = (layer.layerId == firstNormalLayerId),
      )
    // Also check any rig in the scene whose skinBindings reference objects on this layer
    val extraEvaluated =
      if (evaluated.size < scene.rigs.size) {
        val objIds = objects.mapTo(HashSet()) { it.objectId }
        val neededRigs =
          scene.rigs.filter { r ->
            evaluated.none { it.rig.rigId == r.rigId } &&
              r.skinBindings.any { it.objectId in objIds }
          }
        if (neededRigs.isEmpty()) {
          emptyList()
        } else {
          val subScene = scene.copy(rigs = neededRigs)
          evaluateAllSceneRigs(subScene, frameNumber)
        }
      } else {
        emptyList()
      }
    return SkinningEngine.applySkinningToObjects(objects, evaluated + extraEvaluated)
  }

  /**
   * Records or updates [RigKeyframeState] on [layerId] at [frameNumber] without losing vector objects.
   */
  fun upsertRigKeyframe(
    scene: Scene,
    layerId: String,
    frameNumber: Int,
    rig: CharacterRig,
    activePoseId: String? = null,
  ): Scene {
    val safeFrame = frameNumber.coerceAtLeast(1)
    val state = PoseController.captureKeyframeState(rig, activePoseId)
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val ordered = layer.frames.sortedBy { it.frameNumber }
        val exact = ordered.firstOrNull { it.frameNumber == safeFrame }
        val prev = ordered.lastOrNull { it.frameNumber <= safeFrame }
        val baseFrame =
          exact
            ?: prev?.copy(
              frameNumber = safeFrame,
              frameType = FrameType.KEYFRAME,
              tweenData = null,
            )
            ?: AnimationFrame(frameNumber = safeFrame, frameType = FrameType.KEYFRAME)
        val mergedRigStates = baseFrame.rigKeyframes.filterNot { it.rigId == rig.rigId } + state
        val updatedFrame =
          baseFrame.copy(
            frameType = FrameType.KEYFRAME,
            rigKeyframes = mergedRigStates,
          )
        val mergedFrames = (layer.frames.filterNot { it.frameNumber == safeFrame } + updatedFrame).sortedBy { it.frameNumber }
        layer.copy(frames = mergedFrames)
      }
    return scene.copy(
      layers = updatedLayers,
      totalFrames = maxOf(scene.totalFrames, safeFrame + 10),
    )
  }

  /**
   * Creates or ensures a rig keyframe tween span between [startFrame] and [endFrame] on [layerId].
   */
  fun ensureRigTweenSpan(
    scene: Scene,
    layerId: String,
    startFrame: Int,
    endFrame: Int,
  ): Scene {
    val safeStart = startFrame.coerceAtLeast(1)
    val safeEnd = endFrame.coerceAtLeast(safeStart + 1)
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != layerId) return@map layer
        val startKf = layer.frames.firstOrNull { it.frameNumber == safeStart } ?: return@map layer
        val tw =
          startKf.tweenData?.copy(startFrame = safeStart, endFrame = safeEnd)
            ?: com.akstudio.animate.core.model.TweenData(
              startFrame = safeStart,
              endFrame = safeEnd,
              tweenType = TweenType.CLASSIC,
            )
        val merged = layer.frames.map { if (it.frameNumber == safeStart) it.copy(tweenData = tw) else it }
        layer.copy(frames = merged)
      }
    return scene.copy(layers = updatedLayers, totalFrames = maxOf(scene.totalFrames, safeEnd + 10))
  }
}
