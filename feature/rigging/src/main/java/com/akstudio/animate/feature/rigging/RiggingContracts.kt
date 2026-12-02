package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.RigControlRole

data class BoneNode(
  val boneId: String,
  val name: String,
  val parentBoneId: String? = null,
  val headX: Float,
  val headY: Float,
  val tailX: Float,
  val tailY: Float,
  val rotationDegrees: Float = 0f,
  val boundObjectId: String? = null,
)

data class ArmatureHierarchy(
  val armatureId: String,
  val name: String,
  val bones: List<BoneNode> = emptyList(),
)

data class WorldBoneTransform(
  val boneId: String,
  val headX: Float,
  val headY: Float,
  val tailX: Float,
  val tailY: Float,
  val globalRotationDeg: Float,
  val parentGlobalRotationDeg: Float,
  val length: Float,
)

data class RigControlHandle(
  val handleId: String,
  val role: RigControlRole,
  val label: String,
  val boneId: String,
  val ikTargetId: String? = null,
  val x: Float,
  val y: Float,
)

data class EvaluatedRig(
  val rig: CharacterRig,
  val worldTransforms: Map<String, WorldBoneTransform>,
  val bindWorldTransforms: Map<String, WorldBoneTransform>,
  val controlHandles: List<RigControlHandle>,
)

fun CharacterRig.toArmatureHierarchy(worldTransforms: Map<String, WorldBoneTransform>): ArmatureHierarchy =
  ArmatureHierarchy(
    armatureId = rigId,
    name = name,
    bones =
      bones.map { b ->
        val wt = worldTransforms[b.boneId]
        BoneNode(
          boneId = b.boneId,
          name = b.name,
          parentBoneId = b.parentBoneId,
          headX = wt?.headX ?: rootX,
          headY = wt?.headY ?: rootY,
          tailX = wt?.tailX ?: (rootX + b.length),
          tailY = wt?.tailY ?: rootY,
          rotationDegrees = wt?.globalRotationDeg ?: b.localRotationDeg,
          boundObjectId = skinBindings.firstOrNull { binding ->
            binding.objectWeights.any { it.boneId == b.boneId && it.weight > 0.01f } ||
              binding.vertexWeights.any { vw -> vw.weights.any { it.boneId == b.boneId && it.weight > 0.01f } }
          }?.objectId,
        )
      },
  )
