package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.IkSolverMode
import com.akstudio.animate.core.model.IkTarget
import com.akstudio.animate.core.model.JointConstraint
import com.akstudio.animate.core.model.JointConstraintType
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigControlRole
import com.akstudio.animate.core.model.RigPresetType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

object RigHierarchyEngine {

  private val bonePalette =
    longArrayOf(
      0xFF00D2FF,
      0xFF2EC4B6,
      0xFFFF9F1C,
      0xFFE71D36,
      0xFF8338EC,
      0xFF3A86FF,
      0xFF06D6A0,
      0xFFFFBE0B,
    )

  fun createEmptyRig(
    name: String = "Character Rig",
    layerId: String? = null,
    rootX: Float = 960f,
    rootY: Float = 540f,
  ): CharacterRig {
    val rootBone =
      RigBone(
        boneId = IdGenerator.newId("bone"),
        name = "Root",
        parentBoneId = null,
        localX = 0f,
        localY = 0f,
        localRotationDeg = -90f,
        length = 90f,
        colorArgb = 0xFF00D2FF,
        partRole = BonePartRole.ROOT,
        controlRole = RigControlRole.BODY,
      )
    return CharacterRig(
      rigId = IdGenerator.newId("rig"),
      name = name.trim().ifBlank { "Character Rig" },
      layerId = layerId,
      rootX = rootX,
      rootY = rootY,
      bones = listOf(rootBone),
    )
  }

  fun createPresetRig(
    preset: RigPresetType,
    layerId: String? = null,
    centerX: Float = 960f,
    centerY: Float = 540f,
  ): CharacterRig =
    when (preset) {
      RigPresetType.HUMAN_STANDARD -> createHumanCharacterRig("Human Character", layerId, centerX, centerY)
      RigPresetType.CARTOON_HERO -> createCartoonCharacterRig("Cartoon Character", layerId, centerX, centerY)
      RigPresetType.SIMPLE_LIMB -> createSimpleLimbRig("Limb Chain", layerId, centerX, centerY)
    }

  fun createHumanCharacterRig(
    name: String = "Human Character",
    layerId: String? = null,
    centerX: Float = 960f,
    centerY: Float = 540f,
  ): CharacterRig {
    fun id(tag: String) = IdGenerator.newId("bone_$tag")
    val rootId = id("root")
    val hipId = id("hip")
    val spineId = id("spine")
    val chestId = id("chest")
    val neckId = id("neck")
    val headId = id("head")

    val shoulderL = id("shL")
    val upperArmL = id("uArmL")
    val forearmL = id("fArmL")
    val handL = id("handL")

    val shoulderR = id("shR")
    val upperArmR = id("uArmR")
    val forearmR = id("fArmR")
    val handR = id("handR")

    val thighL = id("thighL")
    val shinL = id("shinL")
    val footL = id("footL")

    val thighR = id("thighR")
    val shinR = id("shinR")
    val footR = id("footR")

    val bones =
      listOf(
        RigBone(rootId, "Root", null, 0f, 0f, -90f, 40f, colorArgb = 0xFFFFBE0B, partRole = BonePartRole.ROOT, controlRole = RigControlRole.BODY),
        RigBone(hipId, "Hip", rootId, 0f, 0f, 0f, 45f, colorArgb = 0xFFFF9F1C, partRole = BonePartRole.HIP, controlRole = RigControlRole.HIP),
        RigBone(spineId, "Spine", hipId, 0f, 0f, 0f, 75f, colorArgb = 0xFF00D2FF, constraint = JointConstraint(JointConstraintType.LIMITED, -45f, 45f), partRole = BonePartRole.SPINE),
        RigBone(chestId, "Chest", spineId, 0f, 0f, 0f, 75f, colorArgb = 0xFF00D2FF, constraint = JointConstraint(JointConstraintType.LIMITED, -40f, 40f), partRole = BonePartRole.SPINE),
        RigBone(neckId, "Neck", chestId, 0f, 0f, 0f, 35f, colorArgb = 0xFF2EC4B6, constraint = JointConstraint(JointConstraintType.LIMITED, -45f, 45f), partRole = BonePartRole.NECK),
        RigBone(headId, "Head", neckId, 0f, 0f, 0f, 65f, colorArgb = 0xFF06D6A0, constraint = JointConstraint(JointConstraintType.LIMITED, -60f, 60f), partRole = BonePartRole.HEAD, controlRole = RigControlRole.HEAD),
        // Left arm (screen left, -Y in -90deg torso local frame)
        RigBone(shoulderL, "Shoulder L", chestId, 0f, -12f, -90f, 42f, colorArgb = 0xFF3A86FF, constraint = JointConstraint(JointConstraintType.LIMITED, -140f, 20f), partRole = BonePartRole.SHOULDER_L, controlRole = RigControlRole.SHOULDER_L),
        RigBone(upperArmL, "Upper Arm L", shoulderL, 0f, 0f, -60f, 82f, colorArgb = 0xFF3A86FF, ikEnabled = true, constraint = JointConstraint(JointConstraintType.LIMITED, -165f, 165f), partRole = BonePartRole.UPPER_ARM_L),
        RigBone(forearmL, "Forearm L", upperArmL, 0f, 0f, -15f, 74f, colorArgb = 0xFF8338EC, ikEnabled = true, constraint = JointConstraint(JointConstraintType.HINGE, -145f, 5f), partRole = BonePartRole.FOREARM_L),
        RigBone(handL, "Hand L", forearmL, 0f, 0f, 0f, 38f, colorArgb = 0xFFFF006E, constraint = JointConstraint(JointConstraintType.LIMITED, -75f, 75f), partRole = BonePartRole.HAND_L, controlRole = RigControlRole.HAND_L),
        // Right arm (screen right, +Y in -90deg torso local frame)
        RigBone(shoulderR, "Shoulder R", chestId, 0f, 12f, 90f, 42f, colorArgb = 0xFF3A86FF, constraint = JointConstraint(JointConstraintType.LIMITED, -20f, 140f), partRole = BonePartRole.SHOULDER_R, controlRole = RigControlRole.SHOULDER_R),
        RigBone(upperArmR, "Upper Arm R", shoulderR, 0f, 0f, 60f, 82f, colorArgb = 0xFF3A86FF, ikEnabled = true, constraint = JointConstraint(JointConstraintType.LIMITED, -165f, 165f), partRole = BonePartRole.UPPER_ARM_R),
        RigBone(forearmR, "Forearm R", upperArmR, 0f, 0f, 15f, 74f, colorArgb = 0xFF8338EC, ikEnabled = true, constraint = JointConstraint(JointConstraintType.HINGE, -5f, 145f), partRole = BonePartRole.FOREARM_R),
        RigBone(handR, "Hand R", forearmR, 0f, 0f, 0f, 38f, colorArgb = 0xFFFF006E, constraint = JointConstraint(JointConstraintType.LIMITED, -75f, 75f), partRole = BonePartRole.HAND_R, controlRole = RigControlRole.HAND_R),
        // Left leg
        RigBone(thighL, "Thigh L", rootId, -20f, -26f, -172f, 98f, colorArgb = 0xFFE71D36, ikEnabled = true, constraint = JointConstraint(JointConstraintType.LIMITED, -180f, 165f), partRole = BonePartRole.THIGH_L),
        RigBone(shinL, "Lower Leg L", thighL, 0f, 0f, 8f, 94f, colorArgb = 0xFFFF9F1C, ikEnabled = true, constraint = JointConstraint(JointConstraintType.HINGE, -10f, 145f), partRole = BonePartRole.LOWER_LEG_L),
        RigBone(footL, "Foot L", shinL, 0f, 0f, -85f, 46f, colorArgb = 0xFFFFBE0B, constraint = JointConstraint(JointConstraintType.LIMITED, -120f, 45f), partRole = BonePartRole.FOOT_L, controlRole = RigControlRole.FOOT_L),
        // Right leg
        RigBone(thighR, "Thigh R", rootId, -20f, 26f, 172f, 98f, colorArgb = 0xFFE71D36, ikEnabled = true, constraint = JointConstraint(JointConstraintType.LIMITED, -165f, 180f), partRole = BonePartRole.THIGH_R),
        RigBone(shinR, "Lower Leg R", thighR, 0f, 0f, -8f, 94f, colorArgb = 0xFFFF9F1C, ikEnabled = true, constraint = JointConstraint(JointConstraintType.HINGE, -145f, 10f), partRole = BonePartRole.LOWER_LEG_R),
        RigBone(footR, "Foot R", shinR, 0f, 0f, 85f, 46f, colorArgb = 0xFFFFBE0B, constraint = JointConstraint(JointConstraintType.LIMITED, -45f, 120f), partRole = BonePartRole.FOOT_R, controlRole = RigControlRole.FOOT_R),
      )

    val baseRig =
      CharacterRig(
        rigId = IdGenerator.newId("rig"),
        name = name,
        layerId = layerId,
        rootX = centerX,
        rootY = centerY,
        bones = bones,
      )
    val wt = KinematicsEngine.computeWorldTransforms(baseRig)
    val targets =
      listOfNotNull(
        wt[forearmL]?.let { t ->
          IkTarget(IdGenerator.newId("ik"), "Left Hand IK", forearmL, 2, t.tailX, t.tailY, flipBend = true, solverMode = IkSolverMode.TWO_BONE, controlRole = RigControlRole.HAND_L)
        },
        wt[forearmR]?.let { t ->
          IkTarget(IdGenerator.newId("ik"), "Right Hand IK", forearmR, 2, t.tailX, t.tailY, flipBend = false, solverMode = IkSolverMode.TWO_BONE, controlRole = RigControlRole.HAND_R)
        },
        wt[shinL]?.let { t ->
          IkTarget(IdGenerator.newId("ik"), "Left Foot IK", shinL, 2, t.tailX, t.tailY, flipBend = false, solverMode = IkSolverMode.TWO_BONE, controlRole = RigControlRole.FOOT_L)
        },
        wt[shinR]?.let { t ->
          IkTarget(IdGenerator.newId("ik"), "Right Foot IK", shinR, 2, t.tailX, t.tailY, flipBend = true, solverMode = IkSolverMode.TWO_BONE, controlRole = RigControlRole.FOOT_R)
        },
      )
    return baseRig.copy(ikTargets = targets)
  }

  fun createCartoonCharacterRig(
    name: String = "Cartoon Character",
    layerId: String? = null,
    centerX: Float = 960f,
    centerY: Float = 540f,
  ): CharacterRig {
    val rootId = IdGenerator.newId("bone_root")
    val spineId = IdGenerator.newId("bone_spine")
    val headId = IdGenerator.newId("bone_head")
    val armL1 = IdGenerator.newId("bone_armL1")
    val armL2 = IdGenerator.newId("bone_armL2")
    val armR1 = IdGenerator.newId("bone_armR1")
    val armR2 = IdGenerator.newId("bone_armR2")
    val legL1 = IdGenerator.newId("bone_legL1")
    val legL2 = IdGenerator.newId("bone_legL2")
    val legR1 = IdGenerator.newId("bone_legR1")
    val legR2 = IdGenerator.newId("bone_legR2")

    val bones =
      listOf(
        RigBone(rootId, "Body Root", null, 0f, 0f, -90f, 55f, colorArgb = 0xFFFFBE0B, partRole = BonePartRole.ROOT, controlRole = RigControlRole.BODY),
        RigBone(spineId, "Torso", rootId, 0f, 0f, 0f, 65f, colorArgb = 0xFF00D2FF, partRole = BonePartRole.SPINE),
        RigBone(headId, "Big Head", spineId, 0f, 0f, 0f, 95f, colorArgb = 0xFF06D6A0, partRole = BonePartRole.HEAD, controlRole = RigControlRole.HEAD),
        RigBone(armL1, "Arm L Upper", spineId, -10f, -18f, -135f, 72f, colorArgb = 0xFF3A86FF, ikEnabled = true, partRole = BonePartRole.UPPER_ARM_L),
        RigBone(armL2, "Arm L Lower", armL1, 0f, 0f, -25f, 68f, colorArgb = 0xFF8338EC, ikEnabled = true, partRole = BonePartRole.FOREARM_L, controlRole = RigControlRole.HAND_L),
        RigBone(armR1, "Arm R Upper", spineId, -10f, 18f, 135f, 72f, colorArgb = 0xFF3A86FF, ikEnabled = true, partRole = BonePartRole.UPPER_ARM_R),
        RigBone(armR2, "Arm R Lower", armR1, 0f, 0f, 25f, 68f, colorArgb = 0xFF8338EC, ikEnabled = true, partRole = BonePartRole.FOREARM_R, controlRole = RigControlRole.HAND_R),
        RigBone(legL1, "Leg L Upper", rootId, -20f, -22f, -170f, 70f, colorArgb = 0xFFE71D36, ikEnabled = true, partRole = BonePartRole.THIGH_L),
        RigBone(legL2, "Leg L Lower", legL1, 0f, 0f, 10f, 68f, colorArgb = 0xFFFF9F1C, ikEnabled = true, partRole = BonePartRole.LOWER_LEG_L, controlRole = RigControlRole.FOOT_L),
        RigBone(legR1, "Leg R Upper", rootId, -20f, 22f, 170f, 70f, colorArgb = 0xFFE71D36, ikEnabled = true, partRole = BonePartRole.THIGH_R),
        RigBone(legR2, "Leg R Lower", legR1, 0f, 0f, -10f, 68f, colorArgb = 0xFFFF9F1C, ikEnabled = true, partRole = BonePartRole.LOWER_LEG_R, controlRole = RigControlRole.FOOT_R),
      )

    val baseRig =
      CharacterRig(
        rigId = IdGenerator.newId("rig"),
        name = name,
        layerId = layerId,
        rootX = centerX,
        rootY = centerY,
        bones = bones,
      )
    val wt = KinematicsEngine.computeWorldTransforms(baseRig)
    val targets =
      listOfNotNull(
        wt[armL2]?.let { IkTarget(IdGenerator.newId("ik"), "Cartoon Hand L", armL2, 2, it.tailX, it.tailY, flipBend = true, controlRole = RigControlRole.HAND_L) },
        wt[armR2]?.let { IkTarget(IdGenerator.newId("ik"), "Cartoon Hand R", armR2, 2, it.tailX, it.tailY, flipBend = false, controlRole = RigControlRole.HAND_R) },
        wt[legL2]?.let { IkTarget(IdGenerator.newId("ik"), "Cartoon Foot L", legL2, 2, it.tailX, it.tailY, flipBend = false, controlRole = RigControlRole.FOOT_L) },
        wt[legR2]?.let { IkTarget(IdGenerator.newId("ik"), "Cartoon Foot R", legR2, 2, it.tailX, it.tailY, flipBend = true, controlRole = RigControlRole.FOOT_R) },
      )
    return baseRig.copy(ikTargets = targets)
  }

  fun createSimpleLimbRig(
    name: String = "3-Bone IK Chain",
    layerId: String? = null,
    startX: Float = 780f,
    startY: Float = 540f,
  ): CharacterRig {
    val b1 = IdGenerator.newId("bone")
    val b2 = IdGenerator.newId("bone")
    val b3 = IdGenerator.newId("bone")
    val bones =
      listOf(
        RigBone(b1, "Segment 1", null, 0f, 0f, 0f, 110f, colorArgb = 0xFF00D2FF, ikEnabled = true),
        RigBone(b2, "Segment 2", b1, 0f, 0f, 20f, 100f, colorArgb = 0xFF2EC4B6, ikEnabled = true),
        RigBone(b3, "End Effector", b2, 0f, 0f, 15f, 80f, colorArgb = 0xFFFF9F1C, ikEnabled = true),
      )
    val rig = CharacterRig(IdGenerator.newId("rig"), name, layerId, startX, startY, bones = bones)
    val wt = KinematicsEngine.computeWorldTransforms(rig)
    val endWt = wt[b3]
    val targets =
      if (endWt != null) {
        listOf(
          IkTarget(
            targetId = IdGenerator.newId("ik"),
            name = "Chain FABRIK IK",
            endBoneId = b3,
            chainLength = 3,
            x = endWt.tailX,
            y = endWt.tailY,
            solverMode = IkSolverMode.FABRIK,
          ),
        )
      } else {
        emptyList()
      }
    return rig.copy(ikTargets = targets)
  }

  fun topologicalOrder(bones: List<RigBone>): List<RigBone> {
    if (bones.size <= 1) return bones
    val byId = bones.associateBy { it.boneId }
    val childrenByParent = bones.groupBy { it.parentBoneId }
    val ordered = ArrayList<RigBone>(bones.size)
    val visited = HashSet<String>(bones.size)

    fun dfs(bone: RigBone) {
      if (!visited.add(bone.boneId)) return
      ordered.add(bone)
      childrenByParent[bone.boneId].orEmpty().forEach { dfs(it) }
    }

    // Roots first (null parent or missing parent)
    bones.filter { it.parentBoneId == null || it.parentBoneId !in byId }.forEach { dfs(it) }
    // Any cyclic stragglers broken safely
    bones.filter { it.boneId !in visited }.forEach { dfs(it) }
    return ordered
  }

  fun wouldCreateCycle(
    bones: List<RigBone>,
    boneId: String,
    candidateParentId: String?,
  ): Boolean {
    if (candidateParentId == null) return false
    if (candidateParentId == boneId) return true
    val byId = bones.associateBy { it.boneId }
    var cursor: String? = candidateParentId
    val seen = HashSet<String>()
    while (cursor != null) {
      if (cursor == boneId) return true
      if (!seen.add(cursor)) return true
      cursor = byId[cursor]?.parentBoneId
    }
    return false
  }

  /**
   * Repairs broken parent IDs and breaks any cycles cleanly (for corrupted project import safety).
   */
  fun sanitizeRig(rig: CharacterRig): CharacterRig {
    val deduped = rig.bones.distinctBy { it.boneId }
    val validIds = deduped.mapTo(HashSet()) { it.boneId }
    val cleanBones =
      deduped.map { bone ->
        val safeParent =
          if (bone.parentBoneId != null && bone.parentBoneId in validIds && !wouldCreateCycle(deduped, bone.boneId, bone.parentBoneId)) {
            bone.parentBoneId
          } else {
            null
          }
        bone.copy(
          parentBoneId = safeParent,
          length = bone.length.coerceIn(8f, 2000f),
          bindLength = bone.bindLength.coerceIn(8f, 2000f),
        )
      }
    val cleanBoneIds = cleanBones.mapTo(HashSet()) { it.boneId }
    val cleanTargets =
      rig.ikTargets.filter { it.endBoneId in cleanBoneIds }.map { t ->
        t.copy(chainLength = t.chainLength.coerceIn(2, 16))
      }
    val cleanBindings =
      rig.skinBindings.map { binding ->
        binding.copy(
          objectWeights = binding.objectWeights.filter { it.boneId in cleanBoneIds },
          vertexWeights =
            binding.vertexWeights.map { vw ->
              vw.copy(weights = vw.weights.filter { it.boneId in cleanBoneIds })
            },
        )
      }
    return rig.copy(bones = cleanBones, ikTargets = cleanTargets, skinBindings = cleanBindings)
  }

  fun addBone(
    rig: CharacterRig,
    name: String,
    parentBoneId: String? = null,
    headWorldX: Float? = null,
    headWorldY: Float? = null,
    tailWorldX: Float? = null,
    tailWorldY: Float? = null,
    defaultLength: Float = 85f,
    defaultRotationDeg: Float = 0f,
  ): Pair<CharacterRig, RigBone> {
    val world = KinematicsEngine.computeWorldTransforms(rig)
    val parent = parentBoneId?.let { pid -> rig.bones.firstOrNull { it.boneId == pid } }
    val parentWt = parent?.let { world[it.boneId] }
    val parentGlobalRot = parentWt?.globalRotationDeg ?: 0f

    val hx = headWorldX ?: parentWt?.tailX ?: rig.rootX
    val hy = headWorldY ?: parentWt?.tailY ?: rig.rootY

    val (localX, localY) =
      if (parentWt != null) {
        val dx = hx - parentWt.tailX
        val dy = hy - parentWt.tailY
        val rad = Math.toRadians((-parentGlobalRot).toDouble())
        val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
        lx to ly
      } else {
        (hx - rig.rootX) to (hy - rig.rootY)
      }

    val length: Float
    val localRot: Float
    if (tailWorldX != null && tailWorldY != null) {
      val dist = hypot((tailWorldX - hx).toDouble(), (tailWorldY - hy).toDouble()).toFloat()
      length = max(24f, dist)
      val globalAngle = Math.toDegrees(atan2((tailWorldY - hy).toDouble(), (tailWorldX - hx).toDouble())).toFloat()
      localRot = KinematicsEngine.normalizeAngleDeg(globalAngle - parentGlobalRot)
    } else {
      length = defaultLength.coerceIn(16f, 1000f)
      localRot = KinematicsEngine.normalizeAngleDeg(defaultRotationDeg)
    }

    val color = bonePalette[rig.bones.size % bonePalette.size]
    val newBone =
      RigBone(
        boneId = IdGenerator.newId("bone"),
        name = name.trim().ifBlank { "Bone ${rig.bones.size + 1}" },
        parentBoneId = parent?.boneId,
        localX = localX,
        localY = localY,
        localRotationDeg = localRot,
        length = length,
        bindLocalX = localX,
        bindLocalY = localY,
        bindRotationDeg = localRot,
        bindLength = length,
        colorArgb = color,
      )
    return rig.copy(bones = rig.bones + newBone) to newBone
  }

  fun deleteBone(
    rig: CharacterRig,
    boneId: String,
    deleteSubtree: Boolean = false,
  ): CharacterRig {
    val target = rig.bones.firstOrNull { it.boneId == boneId } ?: return rig
    val removeIds =
      if (deleteSubtree) {
        collectSubtreeIds(rig.bones, boneId)
      } else {
        setOf(boneId)
      }
    val remaining =
      rig.bones.filterNot { it.boneId in removeIds }.map { b ->
        if (!deleteSubtree && b.parentBoneId == boneId) {
          b.copy(parentBoneId = target.parentBoneId)
        } else {
          b
        }
      }
    val remainingIds = remaining.mapTo(HashSet()) { it.boneId }
    val updatedTargets = rig.ikTargets.filter { it.endBoneId in remainingIds }
    val updatedBindings =
      rig.skinBindings.map { binding ->
        binding.copy(
          objectWeights = binding.objectWeights.filter { it.boneId in remainingIds },
          vertexWeights = binding.vertexWeights.map { vw -> vw.copy(weights = vw.weights.filter { it.boneId in remainingIds }) },
        )
      }
    return sanitizeRig(rig.copy(bones = remaining, ikTargets = updatedTargets, skinBindings = updatedBindings))
  }

  fun duplicateBoneSubtree(
    rig: CharacterRig,
    rootBoneId: String,
    offsetX: Float = 40f,
    offsetY: Float = 40f,
  ): Pair<CharacterRig, String?> {
    val subtreeIds = collectSubtreeIds(rig.bones, rootBoneId)
    if (subtreeIds.isEmpty()) return rig to null
    val sourceSubtree = topologicalOrder(rig.bones.filter { it.boneId in subtreeIds })
    val idMap = sourceSubtree.associate { it.boneId to IdGenerator.newId("bone") }
    val cloned =
      sourceSubtree.map { b ->
        val newParent =
          if (b.boneId == rootBoneId) b.parentBoneId
          else idMap[b.parentBoneId] ?: b.parentBoneId
        val extraX = if (b.boneId == rootBoneId) offsetX else 0f
        val extraY = if (b.boneId == rootBoneId) offsetY else 0f
        b.copy(
          boneId = idMap.getValue(b.boneId),
          name = "${b.name} Copy",
          parentBoneId = newParent,
          localX = b.localX + extraX,
          localY = b.localY + extraY,
          bindLocalX = b.bindLocalX + extraX,
          bindLocalY = b.bindLocalY + extraY,
        )
      }
    return rig.copy(bones = rig.bones + cloned) to idMap[rootBoneId]
  }

  fun reparentBone(
    rig: CharacterRig,
    boneId: String,
    newParentBoneId: String?,
  ): CharacterRig? {
    if (rig.bones.none { it.boneId == boneId }) return null
    if (newParentBoneId != null && rig.bones.none { it.boneId == newParentBoneId }) return null
    if (wouldCreateCycle(rig.bones, boneId, newParentBoneId)) return null
    return rig.copy(
      bones =
        rig.bones.map { b ->
          if (b.boneId == boneId) b.copy(parentBoneId = newParentBoneId) else b
        },
    )
  }

  fun updateBone(
    rig: CharacterRig,
    boneId: String,
    transform: (RigBone) -> RigBone,
  ): CharacterRig =
    rig.copy(
      bones =
        rig.bones.map { b ->
          if (b.boneId == boneId) transform(b) else b
        },
    )

  fun captureBindPose(rig: CharacterRig): CharacterRig =
    rig.copy(
      bones =
        rig.bones.map { b ->
          b.copy(
            bindLocalX = b.localX,
            bindLocalY = b.localY,
            bindRotationDeg = b.localRotationDeg,
            bindLength = b.length,
          )
        },
    )

  fun resetToBindPose(rig: CharacterRig): CharacterRig {
    val resetBones =
      rig.bones.map { b ->
        b.copy(
          localX = b.bindLocalX,
          localY = b.bindLocalY,
          localRotationDeg = b.bindRotationDeg,
          length = b.bindLength,
        )
      }
    val resetRig = rig.copy(bones = resetBones)
    val wt = KinematicsEngine.computeWorldTransforms(resetRig, useBindPose = true)
    val resetTargets =
      rig.ikTargets.map { target ->
        val endWt = wt[target.endBoneId]
        if (endWt != null) target.copy(x = endWt.tailX, y = endWt.tailY) else target
      }
    return resetRig.copy(ikTargets = resetTargets)
  }

  fun collectSubtreeIds(bones: List<RigBone>, rootBoneId: String): Set<String> {
    if (bones.none { it.boneId == rootBoneId }) return emptySet()
    val childrenByParent = bones.groupBy { it.parentBoneId }
    val result = LinkedHashSet<String>()
    val stack = ArrayDeque<String>()
    stack.addLast(rootBoneId)
    while (stack.isNotEmpty()) {
      val id = stack.removeLast()
      if (!result.add(id)) continue
      childrenByParent[id].orEmpty().forEach { stack.addLast(it.boneId) }
    }
    return result
  }
}
