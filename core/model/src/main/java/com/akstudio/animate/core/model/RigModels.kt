package com.akstudio.animate.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class JointConstraintType {
  FREE,
  HINGE,
  LIMITED,
  FIXED,
}

@Serializable
data class JointConstraint(
  val type: JointConstraintType = JointConstraintType.FREE,
  val minRotationDeg: Float = -180f,
  val maxRotationDeg: Float = 180f,
  val isLocked: Boolean = false,
)

@Serializable
enum class BonePartRole {
  CUSTOM,
  ROOT,
  HIP,
  SPINE,
  NECK,
  HEAD,
  SHOULDER_L,
  SHOULDER_R,
  UPPER_ARM_L,
  UPPER_ARM_R,
  FOREARM_L,
  FOREARM_R,
  HAND_L,
  HAND_R,
  THIGH_L,
  THIGH_R,
  LOWER_LEG_L,
  LOWER_LEG_R,
  FOOT_L,
  FOOT_R,
}

@Serializable
enum class RigControlRole {
  NONE,
  BODY,
  HIP,
  HEAD,
  SHOULDER_L,
  SHOULDER_R,
  HAND_L,
  HAND_R,
  FOOT_L,
  FOOT_R,
}

@Serializable
data class Point2F(
  val x: Float = 0f,
  val y: Float = 0f,
)

@Serializable
data class RigBone(
  val boneId: String,
  val name: String,
  val parentBoneId: String? = null,
  val localX: Float = 0f,
  val localY: Float = 0f,
  val localRotationDeg: Float = 0f,
  val length: Float = 80f,
  val bindLocalX: Float = localX,
  val bindLocalY: Float = localY,
  val bindRotationDeg: Float = localRotationDeg,
  val bindLength: Float = length,
  val colorArgb: Long = 0xFF00D2FF,
  val isVisible: Boolean = true,
  val isLocked: Boolean = false,
  val constraint: JointConstraint = JointConstraint(),
  val ikEnabled: Boolean = false,
  val partRole: BonePartRole = BonePartRole.CUSTOM,
  val controlRole: RigControlRole = RigControlRole.NONE,
)

@Serializable
enum class IkSolverMode {
  TWO_BONE,
  FABRIK,
}

@Serializable
data class IkTarget(
  val targetId: String,
  val name: String,
  val endBoneId: String,
  val chainLength: Int = 2,
  val x: Float,
  val y: Float,
  val poleX: Float = 0f,
  val poleY: Float = 0f,
  val hasPoleTarget: Boolean = false,
  val flipBend: Boolean = false,
  val enabled: Boolean = true,
  val solverMode: IkSolverMode = IkSolverMode.TWO_BONE,
  val controlRole: RigControlRole = RigControlRole.NONE,
)

@Serializable
data class IkTargetPoseState(
  val x: Float,
  val y: Float,
  val poleX: Float = 0f,
  val poleY: Float = 0f,
  val enabled: Boolean = true,
  val flipBend: Boolean = false,
)

@Serializable
data class BoneSkinWeight(
  val boneId: String,
  val weight: Float,
)

@Serializable
data class VertexSkinWeights(
  val pointIndex: Int,
  val weights: List<BoneSkinWeight> = emptyList(),
)

@Serializable
data class ObjectSkinBinding(
  val objectId: String,
  val objectWeights: List<BoneSkinWeight> = emptyList(),
  val vertexWeights: List<VertexSkinWeights> = emptyList(),
  val bindObjectSnapshot: AnimationObject? = null,
)

@Serializable
data class RigPose(
  val poseId: String,
  val name: String,
  val rootX: Float = 0f,
  val rootY: Float = 0f,
  val boneRotations: Map<String, Float> = emptyMap(),
  val boneLocalOffsets: Map<String, Point2F> = emptyMap(),
  val ikTargets: Map<String, IkTargetPoseState> = emptyMap(),
)

@Serializable
data class RigKeyframeState(
  val rigId: String,
  val rootX: Float = 0f,
  val rootY: Float = 0f,
  val boneRotations: Map<String, Float> = emptyMap(),
  val boneLocalOffsets: Map<String, Point2F> = emptyMap(),
  val ikTargets: Map<String, IkTargetPoseState> = emptyMap(),
  val activePoseId: String? = null,
)

@Serializable
data class CharacterRig(
  val rigId: String,
  val name: String,
  val layerId: String? = null,
  val rootX: Float = 960f,
  val rootY: Float = 540f,
  val bones: List<RigBone> = emptyList(),
  val ikTargets: List<IkTarget> = emptyList(),
  val skinBindings: List<ObjectSkinBinding> = emptyList(),
  val poses: List<RigPose> = emptyList(),
  val mirrorControls: Boolean = false,
  val showControlHandles: Boolean = true,
  val isVisible: Boolean = true,
)

enum class RigMode(val label: String) {
  RIGGING("Rigging"),
  ANIMATION("Animation"),
}

enum class RigTool(val id: String, val label: String) {
  SELECT("rig_select", "Select Bone"),
  CREATE_BONE("rig_create_bone", "Add Bone"),
  FK_ROTATE("rig_fk_rotate", "FK Rotate"),
  IK_DRAG("rig_ik_drag", "IK Drag"),
  WEIGHT_PAINT("rig_weight_paint", "Weight Paint"),
  CONTROL_HANDLE("rig_control_handle", "Char Control"),
}

enum class WeightPaintMode(val label: String) {
  ADD("Add"),
  SUBTRACT("Subtract"),
  SMOOTH("Smooth"),
  REPLACE("Set"),
}

enum class RigPresetType(val label: String) {
  HUMAN_STANDARD("Human Rig"),
  CARTOON_HERO("Cartoon Rig"),
  SIMPLE_LIMB("Limb / Chain"),
}
