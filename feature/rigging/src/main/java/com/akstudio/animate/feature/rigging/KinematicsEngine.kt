package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.IkSolverMode
import com.akstudio.animate.core.model.IkTarget
import com.akstudio.animate.core.model.JointConstraintType
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigControlRole
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object KinematicsEngine {

  fun normalizeAngleDeg(deg: Float): Float {
    var a = deg % 360f
    if (a > 180f) a -= 360f
    if (a <= -180f) a += 360f
    return a
  }

  fun shortestAngleDiffDeg(fromDeg: Float, toDeg: Float): Float =
    normalizeAngleDeg(toDeg - fromDeg)

  fun clampBoneLocalRotation(
    bone: RigBone,
    candidateLocalDeg: Float,
    respectLocks: Boolean = true,
  ): Float {
    if (respectLocks && (bone.isLocked || bone.constraint.isLocked)) {
      return bone.localRotationDeg
    }
    val norm = normalizeAngleDeg(candidateLocalDeg)
    val c = bone.constraint
    return when (c.type) {
      JointConstraintType.FREE -> norm
      JointConstraintType.FIXED -> bone.bindRotationDeg
      JointConstraintType.HINGE, JointConstraintType.LIMITED -> {
        val lo = min(c.minRotationDeg, c.maxRotationDeg).coerceIn(-180f, 180f)
        val hi = max(c.minRotationDeg, c.maxRotationDeg).coerceIn(-180f, 180f)
        norm.coerceIn(lo, hi)
      }
    }
  }

  fun computeWorldTransforms(
    rig: CharacterRig,
    useBindPose: Boolean = false,
  ): Map<String, WorldBoneTransform> {
    if (rig.bones.isEmpty()) return emptyMap()
    val ordered = RigHierarchyEngine.topologicalOrder(rig.bones)
    val result = LinkedHashMap<String, WorldBoneTransform>(ordered.size)

    for (bone in ordered) {
      val parentWt = bone.parentBoneId?.let { result[it] }
      val lx = if (useBindPose) bone.bindLocalX else bone.localX
      val ly = if (useBindPose) bone.bindLocalY else bone.localY
      val lRot = if (useBindPose) bone.bindRotationDeg else bone.localRotationDeg
      val len = if (useBindPose) bone.bindLength else bone.length

      val parentGlobalRot = parentWt?.globalRotationDeg ?: 0f
      val anchorX = parentWt?.tailX ?: rig.rootX
      val anchorY = parentWt?.tailY ?: rig.rootY

      val headX: Float
      val headY: Float
      if (lx == 0f && ly == 0f) {
        headX = anchorX
        headY = anchorY
      } else {
        val pRad = Math.toRadians(parentGlobalRot.toDouble())
        val cosP = cos(pRad).toFloat()
        val sinP = sin(pRad).toFloat()
        headX = anchorX + lx * cosP - ly * sinP
        headY = anchorY + lx * sinP + ly * cosP
      }

      val globalRot = normalizeAngleDeg(parentGlobalRot + lRot)
      val gRad = Math.toRadians(globalRot.toDouble())
      val tailX = headX + (len * cos(gRad)).toFloat()
      val tailY = headY + (len * sin(gRad)).toFloat()

      result[bone.boneId] =
        WorldBoneTransform(
          boneId = bone.boneId,
          headX = headX,
          headY = headY,
          tailX = tailX,
          tailY = tailY,
          globalRotationDeg = globalRot,
          parentGlobalRotationDeg = parentGlobalRot,
          length = len,
        )
    }
    return result
  }

  fun rotateBoneFk(
    rig: CharacterRig,
    boneId: String,
    targetLocalRotationDeg: Float,
    respectLocks: Boolean = true,
  ): CharacterRig {
    val bone = rig.bones.firstOrNull { it.boneId == boneId } ?: return rig
    val clamped = clampBoneLocalRotation(bone, targetLocalRotationDeg, respectLocks = respectLocks)
    val rotated = RigHierarchyEngine.updateBone(rig, boneId) { it.copy(localRotationDeg = clamped) }
    if (rotated.ikTargets.isEmpty()) return rotated
    val subtreeIds = RigHierarchyEngine.collectSubtreeIds(rotated.bones, boneId)
    val wt = computeWorldTransforms(rotated)
    val syncedTargets =
      rotated.ikTargets.map { t ->
        val affectsChain = t.endBoneId in subtreeIds || boneId in resolveChainBoneIds(rotated, t.endBoneId, t.chainLength)
        val endWt = if (affectsChain) wt[t.endBoneId] else null
        if (endWt != null) t.copy(x = endWt.tailX, y = endWt.tailY) else t
      }
    return rotated.copy(ikTargets = syncedTargets)
  }

  fun rotateBoneFkToPoint(
    rig: CharacterRig,
    boneId: String,
    targetWorldX: Float,
    targetWorldY: Float,
  ): CharacterRig {
    val bone = rig.bones.firstOrNull { it.boneId == boneId } ?: return rig
    if (bone.isLocked || bone.constraint.isLocked) return rig
    val world = computeWorldTransforms(rig)
    val wt = world[boneId] ?: return rig
    val dx = targetWorldX - wt.headX
    val dy = targetWorldY - wt.headY
    if (hypot(dx.toDouble(), dy.toDouble()) < 1e-3) return rig
    val desiredGlobalDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    val candidateLocal = desiredGlobalDeg - wt.parentGlobalRotationDeg
    return rotateBoneFk(rig, boneId, candidateLocal, respectLocks = true)
  }

  fun moveBoneHead(
    rig: CharacterRig,
    boneId: String,
    deltaWorldX: Float,
    deltaWorldY: Float,
    updateBindPose: Boolean = false,
  ): CharacterRig {
    val bone = rig.bones.firstOrNull { it.boneId == boneId } ?: return rig
    if (bone.isLocked || bone.constraint.isLocked) return rig
    if (bone.parentBoneId == null) {
      return rig.copy(rootX = rig.rootX + deltaWorldX, rootY = rig.rootY + deltaWorldY)
    }
    val world = computeWorldTransforms(rig)
    val parentGlobalRot = world[bone.parentBoneId]?.globalRotationDeg ?: 0f
    val rad = Math.toRadians((-parentGlobalRot).toDouble())
    val dlx = (deltaWorldX * cos(rad) - deltaWorldY * sin(rad)).toFloat()
    val dly = (deltaWorldX * sin(rad) + deltaWorldY * cos(rad)).toFloat()
    return RigHierarchyEngine.updateBone(rig, boneId) {
      val nx = it.localX + dlx
      val ny = it.localY + dly
      if (updateBindPose) it.copy(localX = nx, localY = ny, bindLocalX = nx, bindLocalY = ny)
      else it.copy(localX = nx, localY = ny)
    }
  }

  fun resizeBoneFromTail(
    rig: CharacterRig,
    boneId: String,
    tailWorldX: Float,
    tailWorldY: Float,
    updateBindPose: Boolean = true,
  ): CharacterRig {
    val bone = rig.bones.firstOrNull { it.boneId == boneId } ?: return rig
    if (bone.isLocked) return rig
    val world = computeWorldTransforms(rig)
    val wt = world[boneId] ?: return rig
    val dx = tailWorldX - wt.headX
    val dy = tailWorldY - wt.headY
    val newLen = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceIn(12f, 1500f)
    val globalDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    val localRot = clampBoneLocalRotation(bone, globalDeg - wt.parentGlobalRotationDeg, respectLocks = true)
    return RigHierarchyEngine.updateBone(rig, boneId) {
      if (updateBindPose) {
        it.copy(length = newLen, bindLength = newLen, localRotationDeg = localRot, bindRotationDeg = localRot)
      } else {
        it.copy(length = newLen, localRotationDeg = localRot)
      }
    }
  }

  /**
   * Resolves a bone chain ending at [endBoneId] of up to [chainLength] bones,
   * ordered from root-most bone of the chain to [endBoneId].
   */
  fun resolveChainBoneIds(
    rig: CharacterRig,
    endBoneId: String,
    chainLength: Int,
  ): List<String> {
    val byId = rig.bones.associateBy { it.boneId }
    val chainReversed = ArrayList<String>(chainLength.coerceAtLeast(1))
    var cursor: String? = endBoneId
    val seen = HashSet<String>()
    while (cursor != null && chainReversed.size < chainLength.coerceAtLeast(1)) {
      val b = byId[cursor] ?: break
      if (!seen.add(b.boneId)) break
      chainReversed.add(b.boneId)
      cursor = b.parentBoneId
    }
    chainReversed.reverse()
    return chainReversed
  }

  fun solveIkTarget(rig: CharacterRig, target: IkTarget): CharacterRig {
    if (!target.enabled) return rig
    val chainIds = resolveChainBoneIds(rig, target.endBoneId, target.chainLength)
    if (chainIds.isEmpty()) return rig
    return if (target.solverMode == IkSolverMode.TWO_BONE && chainIds.size == 2) {
      solveTwoBoneIk(rig, chainIds[0], chainIds[1], target)
    } else {
      solveFabrikIk(rig, chainIds, target)
    }
  }

  /**
   * Analytic Law-of-Cosines Two-Bone IK solver with pole-vector/flip awareness,
   * safe unreachable target clamping, anti-NaN guards, and joint constraint enforcement.
   */
  fun solveTwoBoneIk(
    rig: CharacterRig,
    upperBoneId: String,
    lowerBoneId: String,
    target: IkTarget,
  ): CharacterRig {
    val bonesById = rig.bones.associateBy { it.boneId }
    val upper = bonesById[upperBoneId] ?: return rig
    val lower = bonesById[lowerBoneId] ?: return rig

    val world = computeWorldTransforms(rig)
    val upperWt = world[upperBoneId] ?: return rig
    val lowerWt = world[lowerBoneId] ?: return rig

    val rootX = upperWt.headX
    val rootY = upperWt.headY
    val l1 = max(1f, upperWt.length)
    val l2 = max(1f, lowerWt.length)

    // Note: if lower bone has a local offset from upper tail, measure effective distance
    val dxTarget = target.x - rootX
    val dyTarget = target.y - rootY
    val rawDist = hypot(dxTarget.toDouble(), dyTarget.toDouble()).toFloat()

    val minReach = abs(l1 - l2) + 0.05f
    val maxReach = (l1 + l2) - 0.001f
    val clampedDist = rawDist.coerceIn(minReach, max(minReach, maxReach))

    val baseAngleRad =
      if (rawDist > 1e-4f) atan2(dyTarget.toDouble(), dxTarget.toDouble())
      else Math.toRadians(upperWt.globalRotationDeg.toDouble())

    // Determine bend direction using pole target if active, otherwise target.flipBend
    val bendSign: Double =
      if (target.hasPoleTarget && rawDist > 1e-4f) {
        val dirX = dxTarget / rawDist
        val dirY = dyTarget / rawDist
        val poleDx = target.poleX - rootX
        val poleDy = target.poleY - rootY
        // 2D cross product (dir x pole): positive means pole is on +90deg side of dir
        val cross = dirX * poleDy - dirY * poleDx
        if (abs(cross) > 1e-3f) {
          if (cross >= 0f) 1.0 else -1.0
        } else {
          if (target.flipBend) -1.0 else 1.0
        }
      } else {
        if (target.flipBend) -1.0 else 1.0
      }

    // Law of cosines for upper & lower interior angles
    val cosAlpha = ((l1 * l1 + clampedDist * clampedDist - l2 * l2) / (2.0 * l1 * clampedDist)).coerceIn(-1.0, 1.0)
    val alpha = acos(cosAlpha)

    val cosBeta = ((l1 * l1 + l2 * l2 - clampedDist * clampedDist) / (2.0 * l1 * l2)).coerceIn(-1.0, 1.0)
    val interiorKnee = acos(cosBeta)

    val upperGlobalRad = baseAngleRad + bendSign * alpha
    val upperGlobalDeg = Math.toDegrees(upperGlobalRad).toFloat()
    val lowerLocalDegFromLaw = Math.toDegrees(-bendSign * (PI - interiorKnee)).toFloat()

    val nextUpperLocal =
      if (upper.isLocked || upper.constraint.isLocked) {
        upper.localRotationDeg
      } else {
        clampBoneLocalRotation(upper, upperGlobalDeg - upperWt.parentGlobalRotationDeg, respectLocks = true)
      }

    // Recompute actual upper global angle after constraint clamping so lower bone compensates cleanly!
    val actualUpperGlobalDeg = normalizeAngleDeg(upperWt.parentGlobalRotationDeg + nextUpperLocal)
    val actualUpperRad = Math.toRadians(actualUpperGlobalDeg.toDouble())
    val kneeX = rootX + (l1 * cos(actualUpperRad)).toFloat()
    val kneeY = rootY + (l1 * sin(actualUpperRad)).toFloat()

    val desiredLowerGlobalDeg =
      if (upper.isLocked || upper.constraint.isLocked || nextUpperLocal != normalizeAngleDeg(upperGlobalDeg - upperWt.parentGlobalRotationDeg)) {
        val kdx = target.x - kneeX
        val kdy = target.y - kneeY
        if (hypot(kdx.toDouble(), kdy.toDouble()) > 1e-3f) {
          Math.toDegrees(atan2(kdy.toDouble(), kdx.toDouble())).toFloat()
        } else {
          actualUpperGlobalDeg + lowerLocalDegFromLaw
        }
      } else {
        actualUpperGlobalDeg + lowerLocalDegFromLaw
      }

    val nextLowerLocal =
      if (lower.isLocked || lower.constraint.isLocked) {
        lower.localRotationDeg
      } else {
        clampBoneLocalRotation(lower, desiredLowerGlobalDeg - actualUpperGlobalDeg, respectLocks = true)
      }

    return rig.copy(
      bones =
        rig.bones.map { b ->
          when (b.boneId) {
            upperBoneId -> b.copy(localRotationDeg = nextUpperLocal)
            lowerBoneId -> b.copy(localRotationDeg = nextLowerLocal)
            else -> b
          }
        },
    )
  }

  /**
   * Iterative FABRIK solver for arbitrary N-bone chains (N >= 2).
   * Respects bone lengths, unreachable target clamping, pole bias, and per-joint constraints.
   */
  fun solveFabrikIk(
    rig: CharacterRig,
    chainBoneIds: List<String>,
    target: IkTarget,
    iterations: Int = 14,
  ): CharacterRig {
    if (chainBoneIds.isEmpty()) return rig
    val bonesById = rig.bones.associateBy { it.boneId }
    val chainBones = chainBoneIds.mapNotNull { bonesById[it] }
    if (chainBones.isEmpty()) return rig

    val world = computeWorldTransforms(rig)
    val firstWt = world[chainBones.first().boneId] ?: return rig

    val n = chainBones.size
    val lengths = FloatArray(n) { idx -> max(1f, world[chainBones[idx].boneId]?.length ?: chainBones[idx].length) }
    val totalLength = lengths.sum()

    // Joint positions J[0..n], where J[i] is head of bone i and J[n] is tail of last bone
    val jx = FloatArray(n + 1)
    val jy = FloatArray(n + 1)
    for (i in 0 until n) {
      val wt = world[chainBones[i].boneId] ?: return rig
      jx[i] = wt.headX
      jy[i] = wt.headY
    }
    val lastWt = world[chainBones.last().boneId] ?: return rig
    jx[n] = lastWt.tailX
    jy[n] = lastWt.tailY

    val rootX = firstWt.headX
    val rootY = firstWt.headY
    val rootParentGlobal = firstWt.parentGlobalRotationDeg

    val distToTarget = hypot((target.x - rootX).toDouble(), (target.y - rootY).toDouble()).toFloat()

    // Optional slight pole nudge before solving so straight chains bend predictably
    if (target.hasPoleTarget && n >= 2 && distToTarget < totalLength * 0.999f) {
      for (i in 1 until n) {
        jx[i] = jx[i] + (target.poleX - jx[i]) * 0.08f
        jy[i] = jy[i] + (target.poleY - jy[i]) * 0.08f
      }
    }

    if (distToTarget >= totalLength - 0.001f) {
      // Unreachable: stretch chain toward target safely, then clamp constraints
      val dirX = if (distToTarget > 1e-4f) (target.x - rootX) / distToTarget else 1f
      val dirY = if (distToTarget > 1e-4f) (target.y - rootY) / distToTarget else 0f
      jx[0] = rootX
      jy[0] = rootY
      for (i in 0 until n) {
        jx[i + 1] = jx[i] + dirX * lengths[i]
        jy[i + 1] = jy[i] + dirY * lengths[i]
      }
    } else {
      for (iter in 0 until iterations) {
        // Backward pass: pin end effector to target
        jx[n] = target.x
        jy[n] = target.y
        for (i in n - 1 downTo 0) {
          val dx = jx[i] - jx[i + 1]
          val dy = jy[i] - jy[i + 1]
          val d = hypot(dx.toDouble(), dy.toDouble()).toFloat()
          if (d > 1e-5f) {
            val lambda = lengths[i] / d
            jx[i] = jx[i + 1] + dx * lambda
            jy[i] = jy[i + 1] + dy * lambda
          } else {
            jx[i] = jx[i + 1] - lengths[i]
            jy[i] = jy[i + 1]
          }
        }

        // Forward pass: pin root and enforce per-joint rotation constraints
        jx[0] = rootX
        jy[0] = rootY
        var runningParentRot = rootParentGlobal
        for (i in 0 until n) {
          val bone = chainBones[i]
          val dx = jx[i + 1] - jx[i]
          val dy = jy[i + 1] - jy[i]
          val desiredGlobal =
            if (hypot(dx.toDouble(), dy.toDouble()) > 1e-5f) {
              Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            } else {
              runningParentRot + bone.localRotationDeg
            }
          val clampedLocal = clampBoneLocalRotation(bone, desiredGlobal - runningParentRot, respectLocks = true)
          val clampedGlobal = normalizeAngleDeg(runningParentRot + clampedLocal)
          val rad = Math.toRadians(clampedGlobal.toDouble())
          jx[i + 1] = jx[i] + (lengths[i] * cos(rad)).toFloat()
          jy[i + 1] = jy[i] + (lengths[i] * sin(rad)).toFloat()
          runningParentRot = clampedGlobal
        }

        val err = hypot((jx[n] - target.x).toDouble(), (jy[n] - target.y).toDouble()).toFloat()
        if (err < 0.25f) break
      }
    }

    // Extract final clamped local rotations from solved positions
    val newLocalRotations = HashMap<String, Float>(n)
    var parentGlobal = rootParentGlobal
    for (i in 0 until n) {
      val bone = chainBones[i]
      val dx = jx[i + 1] - jx[i]
      val dy = jy[i + 1] - jy[i]
      val globalDeg =
        if (hypot(dx.toDouble(), dy.toDouble()) > 1e-5f) {
          Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        } else {
          parentGlobal + bone.localRotationDeg
        }
      val clampedLocal = clampBoneLocalRotation(bone, globalDeg - parentGlobal, respectLocks = true)
      newLocalRotations[bone.boneId] = clampedLocal
      parentGlobal = normalizeAngleDeg(parentGlobal + clampedLocal)
    }

    return rig.copy(
      bones =
        rig.bones.map { b ->
          val nextRot = newLocalRotations[b.boneId]
          if (nextRot != null) b.copy(localRotationDeg = nextRot) else b
        },
    )
  }

  /**
   * Evaluates all enabled IK targets on [rig] (when [applyIk] is true) and computes
   * both current and bind-pose world bone transforms plus Character Control handles.
   */
  fun evaluateRig(
    rig: CharacterRig,
    applyIk: Boolean = true,
  ): EvaluatedRig {
    var solvedRig = rig
    if (applyIk) {
      for (target in rig.ikTargets) {
        if (target.enabled) {
          solvedRig = solveIkTarget(solvedRig, target)
        }
      }
    }
    val world = computeWorldTransforms(solvedRig, useBindPose = false)
    val bindWorld = computeWorldTransforms(solvedRig, useBindPose = true)
    val controls = buildControlHandles(solvedRig, world)
    return EvaluatedRig(
      rig = solvedRig,
      worldTransforms = world,
      bindWorldTransforms = bindWorld,
      controlHandles = controls,
    )
  }

  fun buildControlHandles(
    rig: CharacterRig,
    worldTransforms: Map<String, WorldBoneTransform>,
  ): List<RigControlHandle> {
    if (!rig.showControlHandles) return emptyList()
    val handles = mutableListOf<RigControlHandle>()
    val ikByRole = rig.ikTargets.filter { it.controlRole != RigControlRole.NONE }.associateBy { it.controlRole }
    val ikByEndBone = rig.ikTargets.associateBy { it.endBoneId }

    for (bone in rig.bones) {
      if (bone.controlRole == RigControlRole.NONE) continue
      val wt = worldTransforms[bone.boneId] ?: continue
      val matchingIk = ikByRole[bone.controlRole] ?: ikByEndBone[bone.boneId]
      val useTail =
        bone.controlRole in setOf(
          RigControlRole.HAND_L,
          RigControlRole.HAND_R,
          RigControlRole.FOOT_L,
          RigControlRole.FOOT_R,
          RigControlRole.HEAD,
        )
      val hx = if (matchingIk != null && matchingIk.enabled) matchingIk.x else if (useTail) wt.tailX else wt.headX
      val hy = if (matchingIk != null && matchingIk.enabled) matchingIk.y else if (useTail) wt.tailY else wt.headY
      val label =
        when (bone.controlRole) {
          RigControlRole.BODY -> "Body"
          RigControlRole.HIP -> "Hip"
          RigControlRole.HEAD -> "Head"
          RigControlRole.SHOULDER_L -> "L Shoulder"
          RigControlRole.SHOULDER_R -> "R Shoulder"
          RigControlRole.HAND_L -> "L Hand"
          RigControlRole.HAND_R -> "R Hand"
          RigControlRole.FOOT_L -> "L Foot"
          RigControlRole.FOOT_R -> "R Foot"
          RigControlRole.NONE -> ""
        }
      handles.add(
        RigControlHandle(
          handleId = "ctrl_${bone.boneId}",
          role = bone.controlRole,
          label = label,
          boneId = bone.boneId,
          ikTargetId = matchingIk?.targetId,
          x = hx,
          y = hy,
        ),
      )
    }
    return handles
  }
}
