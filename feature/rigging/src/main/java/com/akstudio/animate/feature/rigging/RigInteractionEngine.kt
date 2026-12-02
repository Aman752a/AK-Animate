package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.RigControlRole
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigTool
import kotlin.math.hypot

sealed interface RigHitResult {
  data class ControlHandleHit(val handle: RigControlHandle, val rigId: String) : RigHitResult
  data class IkTargetHit(val targetId: String, val rigId: String) : RigHitResult
  data class PoleVectorHit(val targetId: String, val rigId: String) : RigHitResult
  data class BoneTailHit(val boneId: String, val rigId: String) : RigHitResult
  data class BoneHeadHit(val boneId: String, val rigId: String) : RigHitResult
  data class BoneBodyHit(val boneId: String, val rigId: String) : RigHitResult
}

object RigInteractionEngine {

  fun hitTestRig(
    rig: CharacterRig,
    eval: EvaluatedRig,
    stageX: Float,
    stageY: Float,
    zoom: Float,
    rigMode: RigMode,
    rigTool: RigTool,
  ): RigHitResult? {
    if (!rig.isVisible) return null
    val tol = 24f / zoom.coerceAtLeast(0.25f)

    // 1. Character Control handles (prioritized in Control tool or Animation mode)
    if (rig.showControlHandles && (rigTool == RigTool.CONTROL_HANDLE || rigMode == RigMode.ANIMATION)) {
      for (ctrl in eval.controlHandles) {
        if (hypot((stageX - ctrl.x).toDouble(), (stageY - ctrl.y).toDouble()) <= tol * 1.15f) {
          return RigHitResult.ControlHandleHit(ctrl, rig.rigId)
        }
      }
    }

    // 2. IK targets & pole vectors
    for (target in rig.ikTargets) {
      if (!target.enabled) continue
      if (hypot((stageX - target.x).toDouble(), (stageY - target.y).toDouble()) <= tol) {
        return RigHitResult.IkTargetHit(target.targetId, rig.rigId)
      }
      if (target.hasPoleTarget &&
        hypot((stageX - target.poleX).toDouble(), (stageY - target.poleY).toDouble()) <= tol
      ) {
        return RigHitResult.PoleVectorHit(target.targetId, rig.rigId)
      }
    }

    // 3. Bone tails (rotate / resize handle) and heads (move)
    for (bone in rig.bones.asReversed()) {
      if (!bone.isVisible) continue
      val wt = eval.worldTransforms[bone.boneId] ?: continue
      if (hypot((stageX - wt.tailX).toDouble(), (stageY - wt.tailY).toDouble()) <= tol) {
        return RigHitResult.BoneTailHit(bone.boneId, rig.rigId)
      }
      if (hypot((stageX - wt.headX).toDouble(), (stageY - wt.headY).toDouble()) <= tol) {
        return RigHitResult.BoneHeadHit(bone.boneId, rig.rigId)
      }
    }

    // 4. Bone segment bodies
    for (bone in rig.bones.asReversed()) {
      if (!bone.isVisible) continue
      val wt = eval.worldTransforms[bone.boneId] ?: continue
      val dist = SkinningEngine.pointToSegmentDistance(stageX, stageY, wt.headX, wt.headY, wt.tailX, wt.tailY)
      if (dist <= tol * 0.85f) {
        return RigHitResult.BoneBodyHit(bone.boneId, rig.rigId)
      }
    }

    return null
  }

  fun moveIkTarget(
    rig: CharacterRig,
    targetId: String,
    stageX: Float,
    stageY: Float,
    applyMirror: Boolean = rig.mirrorControls,
  ): CharacterRig {
    val target = rig.ikTargets.firstOrNull { it.targetId == targetId } ?: return rig
    val partnerRole = if (applyMirror) PoseController.mirrorRole(target.controlRole) else null
    val mirroredX = rig.rootX - (stageX - rig.rootX)

    val updatedTargets =
      rig.ikTargets.map { t ->
        when {
          t.targetId == targetId -> t.copy(x = stageX, y = stageY)
          partnerRole != null && t.controlRole == partnerRole -> t.copy(x = mirroredX, y = stageY)
          else -> t
        }
      }
    return KinematicsEngine.evaluateRig(rig.copy(ikTargets = updatedTargets), applyIk = true).rig
  }

  fun movePoleVector(
    rig: CharacterRig,
    targetId: String,
    poleX: Float,
    poleY: Float,
  ): CharacterRig {
    val updatedTargets =
      rig.ikTargets.map { t ->
        if (t.targetId == targetId) t.copy(poleX = poleX, poleY = poleY, hasPoleTarget = true) else t
      }
    return KinematicsEngine.evaluateRig(rig.copy(ikTargets = updatedTargets), applyIk = true).rig
  }

  fun dragControlHandle(
    rig: CharacterRig,
    handle: RigControlHandle,
    stageX: Float,
    stageY: Float,
    lastStageX: Float,
    lastStageY: Float,
  ): CharacterRig {
    if (handle.ikTargetId != null) {
      val target = rig.ikTargets.firstOrNull { it.targetId == handle.ikTargetId }
      if (target != null && target.enabled) {
        return moveIkTarget(rig, target.targetId, stageX, stageY, applyMirror = rig.mirrorControls)
      }
    }
    return when (handle.role) {
      RigControlRole.BODY, RigControlRole.HIP -> {
        val dx = stageX - lastStageX
        val dy = stageY - lastStageY
        val shiftedTargets =
          rig.ikTargets.map { t -> t.copy(x = t.x + dx, y = t.y + dy, poleX = t.poleX + dx, poleY = t.poleY + dy) }
        val next = rig.copy(rootX = rig.rootX + dx, rootY = rig.rootY + dy, ikTargets = shiftedTargets)
        KinematicsEngine.evaluateRig(next, applyIk = true).rig
      }
      RigControlRole.HEAD, RigControlRole.SHOULDER_L, RigControlRole.SHOULDER_R,
      RigControlRole.HAND_L, RigControlRole.HAND_R, RigControlRole.FOOT_L, RigControlRole.FOOT_R -> {
        var next = KinematicsEngine.rotateBoneFkToPoint(rig, handle.boneId, stageX, stageY)
        if (rig.mirrorControls) {
          val pairMap = PoseController.mirrorBonePairsMap(next)
          val partnerId = pairMap[handle.boneId]
          val movedBone = next.bones.firstOrNull { it.boneId == handle.boneId }
          if (partnerId != null && movedBone != null) {
            next = KinematicsEngine.rotateBoneFk(next, partnerId, -movedBone.localRotationDeg)
          }
        }
        next
      }
      RigControlRole.NONE -> rig
    }
  }
}
