package com.akstudio.animate.feature.audio.facial

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.CharacterFacialTrack
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.FacialExpressionPreset
import com.akstudio.animate.core.model.FacialKeyframe
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.rigging.EvaluatedRig
import kotlin.math.cos
import kotlin.math.sin

data class EvaluatedFacialState(
  val jawOpen: Float = 0f,
  val headTiltDeg: Float = 0f,
  val headNodDeg: Float = 0f,
  val eyebrowLift: Float = 0f,
  val eyeBlinkLeft: Float = 0f,
  val eyeBlinkRight: Float = 0f,
  val expression: FacialExpressionPreset = FacialExpressionPreset.NEUTRAL,
)

object FacialAnimationEngine {

  fun upsertKeyframe(
    track: CharacterFacialTrack,
    frameNumber: Int,
    transform: (FacialKeyframe) -> FacialKeyframe,
  ): CharacterFacialTrack {
    val safeFrame = frameNumber.coerceAtLeast(1)
    val existing = track.keyframes.firstOrNull { it.frameNumber == safeFrame }
    val base =
      existing ?: FacialKeyframe(
        keyframeId = IdGenerator.newId("fkf"),
        frameNumber = safeFrame,
      )
    val nextKf = transform(base).copy(frameNumber = safeFrame)
    val merged = (track.keyframes.filterNot { it.frameNumber == safeFrame } + nextKf).sortedBy { it.frameNumber }
    return track.copy(keyframes = merged)
  }

  fun deleteKeyframe(track: CharacterFacialTrack, frameNumber: Int): CharacterFacialTrack =
    track.copy(keyframes = track.keyframes.filterNot { it.frameNumber == frameNumber })

  fun applyExpressionPreset(
    keyframe: FacialKeyframe,
    preset: FacialExpressionPreset,
  ): FacialKeyframe =
    when (preset) {
      FacialExpressionPreset.NEUTRAL ->
        keyframe.copy(expression = preset, eyebrowLift = 0f, eyeBlinkLeft = 0f, eyeBlinkRight = 0f, headTiltDeg = 0f, headNodDeg = 0f)
      FacialExpressionPreset.HAPPY ->
        keyframe.copy(expression = preset, eyebrowLift = 0.45f, eyeBlinkLeft = 0.1f, eyeBlinkRight = 0.1f, headTiltDeg = 4f)
      FacialExpressionPreset.SAD ->
        keyframe.copy(expression = preset, eyebrowLift = -0.35f, eyeBlinkLeft = 0.25f, eyeBlinkRight = 0.25f, headNodDeg = 8f)
      FacialExpressionPreset.SURPRISED ->
        keyframe.copy(expression = preset, eyebrowLift = 0.9f, eyeBlinkLeft = 0f, eyeBlinkRight = 0f, jawOpenOffset = 0.35f, headNodDeg = -5f)
      FacialExpressionPreset.ANGRY ->
        keyframe.copy(expression = preset, eyebrowLift = -0.75f, eyeBlinkLeft = 0.15f, eyeBlinkRight = 0.15f, headNodDeg = 4f)
      FacialExpressionPreset.WINK ->
        keyframe.copy(expression = preset, eyebrowLift = 0.35f, eyeBlinkLeft = 0f, eyeBlinkRight = 1f, headTiltDeg = -6f)
      FacialExpressionPreset.THINKING ->
        keyframe.copy(expression = preset, eyebrowLift = 0.25f, eyeBlinkLeft = 0.35f, eyeBlinkRight = 0.05f, headTiltDeg = 10f, headNodDeg = -3f)
    }

  fun evaluateAtFrame(
    facialTrack: CharacterFacialTrack?,
    lipSyncTrack: CharacterLipSyncTrack?,
    frameNumber: Int,
    fps: Int,
  ): EvaluatedFacialState {
    val timeMs = AudioTimelineController.frameToTimeMs(frameNumber, fps)
    val lipAperture =
      if (lipSyncTrack != null) LipSyncEngine.evaluateAtTimeMs(lipSyncTrack, timeMs).aperture else 0f

    if (facialTrack == null) {
      return EvaluatedFacialState(jawOpen = (lipAperture * 0.65f).coerceIn(0f, 1f))
    }

    val ordered = facialTrack.keyframes.sortedBy { it.frameNumber }
    val keyState =
      if (ordered.isEmpty()) {
        EvaluatedFacialState()
      } else {
        var prev = ordered.first()
        var next: FacialKeyframe? = null
        for (kf in ordered) {
          if (kf.frameNumber <= frameNumber) {
            prev = kf
          } else {
            next = kf
            break
          }
        }
        if (next == null || frameNumber <= prev.frameNumber) {
          EvaluatedFacialState(
            jawOpen = prev.jawOpenOffset,
            headTiltDeg = prev.headTiltDeg,
            headNodDeg = prev.headNodDeg,
            eyebrowLift = prev.eyebrowLift,
            eyeBlinkLeft = prev.eyeBlinkLeft,
            eyeBlinkRight = prev.eyeBlinkRight,
            expression = prev.expression,
          )
        } else {
          val span = (next.frameNumber - prev.frameNumber).coerceAtLeast(1)
          val t = ((frameNumber - prev.frameNumber).toFloat() / span.toFloat()).coerceIn(0f, 1f)
          EvaluatedFacialState(
            jawOpen = lerp(prev.jawOpenOffset, next.jawOpenOffset, t),
            headTiltDeg = lerp(prev.headTiltDeg, next.headTiltDeg, t),
            headNodDeg = lerp(prev.headNodDeg, next.headNodDeg, t),
            eyebrowLift = lerp(prev.eyebrowLift, next.eyebrowLift, t),
            eyeBlinkLeft = lerp(prev.eyeBlinkLeft, next.eyeBlinkLeft, t),
            eyeBlinkRight = lerp(prev.eyeBlinkRight, next.eyeBlinkRight, t),
            expression = if (t < 0.5f) prev.expression else next.expression,
          )
        }
      }

    val autoJaw = if (facialTrack.autoJawFromLipSync) lipAperture * facialTrack.jawSensitivity.coerceIn(0f, 1.5f) else 0f
    return keyState.copy(jawOpen = (keyState.jawOpen + autoJaw).coerceIn(0f, 1.25f))
  }

  /**
   * Layers subtle facial head tilt & nod onto an already-evaluated Phase 6 rig without altering
   * persisted RigKeyframeState keyframes.
   */
  fun applyNonDestructivelyToEvaluatedRig(
    evaluatedRig: EvaluatedRig,
    facialState: EvaluatedFacialState,
  ): EvaluatedRig {
    val deltaDeg = facialState.headTiltDeg + facialState.headNodDeg * 0.45f
    if (kotlin.math.abs(deltaDeg) < 0.05f) return evaluatedRig
    val headBone =
      evaluatedRig.rig.bones.firstOrNull {
        it.partRole == BonePartRole.HEAD || it.name.contains("head", ignoreCase = true)
      } ?: return evaluatedRig

    val oldWt = evaluatedRig.worldTransforms[headBone.boneId] ?: return evaluatedRig
    val newWorldDeg = oldWt.globalRotationDeg + deltaDeg
    val rad = Math.toRadians(newWorldDeg.toDouble())
    val updatedWt =
      oldWt.copy(
        globalRotationDeg = newWorldDeg,
        tailX = oldWt.headX + (cos(rad) * oldWt.length).toFloat(),
        tailY = oldWt.headY + (sin(rad) * oldWt.length).toFloat(),
      )
    return evaluatedRig.copy(
      worldTransforms = evaluatedRig.worldTransforms + (headBone.boneId to updatedWt),
    )
  }

  private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
