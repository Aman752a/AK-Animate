package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.IkTargetPoseState
import com.akstudio.animate.core.model.Point2F
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigControlRole
import com.akstudio.animate.core.model.RigKeyframeState
import com.akstudio.animate.core.model.RigPose

object PoseController {

  fun captureCurrentAsPose(
    rig: CharacterRig,
    poseName: String,
    poseId: String = IdGenerator.newId("pose"),
  ): RigPose =
    RigPose(
      poseId = poseId,
      name = poseName.trim().ifBlank { "Pose ${rig.poses.size + 1}" },
      rootX = rig.rootX,
      rootY = rig.rootY,
      boneRotations = rig.bones.associate { it.boneId to it.localRotationDeg },
      boneLocalOffsets = rig.bones.associate { it.boneId to Point2F(it.localX, it.localY) },
      ikTargets =
        rig.ikTargets.associate { t ->
          t.targetId to IkTargetPoseState(t.x, t.y, t.poleX, t.poleY, t.enabled, t.flipBend)
        },
    )

  fun saveNewPose(rig: CharacterRig, name: String): Pair<CharacterRig, RigPose> {
    val pose = captureCurrentAsPose(rig, name)
    return rig.copy(poses = rig.poses + pose) to pose
  }

  fun duplicatePose(rig: CharacterRig, poseId: String): CharacterRig {
    val src = rig.poses.firstOrNull { it.poseId == poseId } ?: return rig
    val copy = src.copy(poseId = IdGenerator.newId("pose"), name = "${src.name} Copy")
    return rig.copy(poses = rig.poses + copy)
  }

  fun deletePose(rig: CharacterRig, poseId: String): CharacterRig =
    rig.copy(poses = rig.poses.filterNot { it.poseId == poseId })

  fun applyPose(rig: CharacterRig, pose: RigPose): CharacterRig {
    val updatedBones =
      rig.bones.map { b ->
        val rot = pose.boneRotations[b.boneId] ?: b.localRotationDeg
        val off = pose.boneLocalOffsets[b.boneId]
        val clamped = KinematicsEngine.clampBoneLocalRotation(b, rot, respectLocks = true)
        b.copy(
          localRotationDeg = clamped,
          localX = off?.x ?: b.localX,
          localY = off?.y ?: b.localY,
        )
      }
    val updatedTargets =
      rig.ikTargets.map { t ->
        val st = pose.ikTargets[t.targetId] ?: return@map t
        t.copy(
          x = st.x,
          y = st.y,
          poleX = st.poleX,
          poleY = st.poleY,
          enabled = st.enabled,
          flipBend = st.flipBend,
        )
      }
    val posedRig =
      rig.copy(
        rootX = pose.rootX,
        rootY = pose.rootY,
        bones = updatedBones,
        ikTargets = updatedTargets,
      )
    return KinematicsEngine.evaluateRig(posedRig, applyIk = false).rig
  }

  fun captureKeyframeState(rig: CharacterRig, activePoseId: String? = null): RigKeyframeState =
    RigKeyframeState(
      rigId = rig.rigId,
      rootX = rig.rootX,
      rootY = rig.rootY,
      boneRotations = rig.bones.associate { it.boneId to it.localRotationDeg },
      boneLocalOffsets = rig.bones.associate { it.boneId to Point2F(it.localX, it.localY) },
      ikTargets =
        rig.ikTargets.associate { t ->
          t.targetId to IkTargetPoseState(t.x, t.y, t.poleX, t.poleY, t.enabled, t.flipBend)
        },
      activePoseId = activePoseId,
    )

  fun applyKeyframeState(rig: CharacterRig, state: RigKeyframeState): CharacterRig {
    val updatedBones =
      rig.bones.map { b ->
        val rot = state.boneRotations[b.boneId] ?: b.localRotationDeg
        val off = state.boneLocalOffsets[b.boneId]
        b.copy(
          localRotationDeg = KinematicsEngine.clampBoneLocalRotation(b, rot, respectLocks = false),
          localX = off?.x ?: b.localX,
          localY = off?.y ?: b.localY,
        )
      }
    val updatedTargets =
      rig.ikTargets.map { t ->
        val st = state.ikTargets[t.targetId] ?: return@map t
        t.copy(
          x = st.x,
          y = st.y,
          poleX = st.poleX,
          poleY = st.poleY,
          enabled = st.enabled,
          flipBend = st.flipBend,
        )
      }
    val next =
      rig.copy(
        rootX = if (state.rootX != 0f || state.rootY != 0f) state.rootX else rig.rootX,
        rootY = if (state.rootX != 0f || state.rootY != 0f) state.rootY else rig.rootY,
        bones = updatedBones,
        ikTargets = updatedTargets,
      )
    return KinematicsEngine.evaluateRig(next, applyIk = false).rig
  }

  fun interpolateKeyframeStates(
    start: RigKeyframeState,
    end: RigKeyframeState,
    t: Float,
  ): RigKeyframeState {
    val clampedT = t.coerceIn(0f, 1f)
    val allBoneIds = (start.boneRotations.keys + end.boneRotations.keys)
    val interpRots =
      allBoneIds.associateWith { id ->
        val a = start.boneRotations[id] ?: end.boneRotations[id] ?: 0f
        val b = end.boneRotations[id] ?: a
        val diff = KinematicsEngine.shortestAngleDiffDeg(a, b)
        KinematicsEngine.normalizeAngleDeg(a + diff * clampedT)
      }
    val allOffsetIds = (start.boneLocalOffsets.keys + end.boneLocalOffsets.keys)
    val interpOffsets =
      allOffsetIds.associateWith { id ->
        val a = start.boneLocalOffsets[id] ?: end.boneLocalOffsets[id] ?: Point2F()
        val b = end.boneLocalOffsets[id] ?: a
        Point2F(
          x = a.x + (b.x - a.x) * clampedT,
          y = a.y + (b.y - a.y) * clampedT,
        )
      }
    val allTargetIds = (start.ikTargets.keys + end.ikTargets.keys)
    val interpTargets =
      allTargetIds.associateWith { id ->
        val a = start.ikTargets[id] ?: end.ikTargets[id]!!
        val b = end.ikTargets[id] ?: a
        IkTargetPoseState(
          x = a.x + (b.x - a.x) * clampedT,
          y = a.y + (b.y - a.y) * clampedT,
          poleX = a.poleX + (b.poleX - a.poleX) * clampedT,
          poleY = a.poleY + (b.poleY - a.poleY) * clampedT,
          enabled = if (clampedT < 0.5f) a.enabled else b.enabled,
          flipBend = if (clampedT < 0.5f) a.flipBend else b.flipBend,
        )
      }
    return RigKeyframeState(
      rigId = start.rigId,
      rootX = start.rootX + (end.rootX - start.rootX) * clampedT,
      rootY = start.rootY + (end.rootY - start.rootY) * clampedT,
      boneRotations = interpRots,
      boneLocalOffsets = interpOffsets,
      ikTargets = interpTargets,
      activePoseId = if (clampedT < 0.5f) start.activePoseId else end.activePoseId,
    )
  }

  /**
   * Mirrors Left <-> Right limb rotations and IK target X coordinates symmetrically around [rig.rootX].
   */
  fun mirrorPose(rig: CharacterRig): CharacterRig {
    val pairMap = buildMirrorBonePairs(rig.bones)
    val oldRots = rig.bones.associate { it.boneId to it.localRotationDeg }
    val updatedBones =
      rig.bones.map { bone ->
        val partnerId = pairMap[bone.boneId]
        val nextRot =
          if (partnerId != null) {
            -(oldRots[partnerId] ?: bone.localRotationDeg)
          } else {
            // Center bones (spine/neck/head) mirror by negating local rotation around bind pose if desired
            if (bone.parentBoneId != null) -bone.localRotationDeg else bone.localRotationDeg
          }
        bone.copy(localRotationDeg = KinematicsEngine.clampBoneLocalRotation(bone, nextRot, respectLocks = true))
      }

    val targetByRole = rig.ikTargets.filter { it.controlRole != RigControlRole.NONE }.associateBy { it.controlRole }
    val updatedTargets =
      rig.ikTargets.map { target ->
        val partnerRole = mirrorRole(target.controlRole)
        val partner = partnerRole?.let { targetByRole[it] }
        if (partner != null) {
          val mirroredX = rig.rootX - (partner.x - rig.rootX)
          target.copy(x = mirroredX, y = partner.y)
        } else {
          target
        }
      }
    return KinematicsEngine.evaluateRig(rig.copy(bones = updatedBones, ikTargets = updatedTargets), applyIk = false).rig
  }

  fun mirrorBonePairsMap(rig: CharacterRig): Map<String, String> = buildMirrorBonePairs(rig.bones)

  fun mirrorRole(role: RigControlRole): RigControlRole? =
    when (role) {
      RigControlRole.HAND_L -> RigControlRole.HAND_R
      RigControlRole.HAND_R -> RigControlRole.HAND_L
      RigControlRole.FOOT_L -> RigControlRole.FOOT_R
      RigControlRole.FOOT_R -> RigControlRole.FOOT_L
      RigControlRole.SHOULDER_L -> RigControlRole.SHOULDER_R
      RigControlRole.SHOULDER_R -> RigControlRole.SHOULDER_L
      else -> null
    }

  private fun buildMirrorBonePairs(bones: List<RigBone>): Map<String, String> {
    val map = HashMap<String, String>()
    val byRole = bones.filter { it.partRole != BonePartRole.CUSTOM }.associateBy { it.partRole }
    val rolePairs =
      listOf(
        BonePartRole.SHOULDER_L to BonePartRole.SHOULDER_R,
        BonePartRole.UPPER_ARM_L to BonePartRole.UPPER_ARM_R,
        BonePartRole.FOREARM_L to BonePartRole.FOREARM_R,
        BonePartRole.HAND_L to BonePartRole.HAND_R,
        BonePartRole.THIGH_L to BonePartRole.THIGH_R,
        BonePartRole.LOWER_LEG_L to BonePartRole.LOWER_LEG_R,
        BonePartRole.FOOT_L to BonePartRole.FOOT_R,
      )
    for ((l, r) in rolePairs) {
      val bl = byRole[l]
      val br = byRole[r]
      if (bl != null && br != null) {
        map[bl.boneId] = br.boneId
        map[br.boneId] = bl.boneId
      }
    }
    // Fallback name-based L/R pairing for custom bones
    for (b in bones) {
      if (b.boneId in map) continue
      val partnerName =
        when {
          b.name.endsWith(" L") -> b.name.dropLast(2) + " R"
          b.name.endsWith(" R") -> b.name.dropLast(2) + " L"
          b.name.contains("Left", ignoreCase = true) -> b.name.replace("Left", "Right", ignoreCase = true)
          b.name.contains("Right", ignoreCase = true) -> b.name.replace("Right", "Left", ignoreCase = true)
          else -> null
        } ?: continue
      val partner = bones.firstOrNull { it.name.equals(partnerName, ignoreCase = true) } ?: continue
      map[b.boneId] = partner.boneId
      map[partner.boneId] = b.boneId
    }
    return map
  }
}
