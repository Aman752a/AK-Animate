package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.BoneSkinWeight
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.ObjectSkinBinding
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.VertexSkinWeights
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object SkinningEngine {

  private const val MAX_INFLUENCES = 4

  fun bindObjectAutomatic(
    rig: CharacterRig,
    obj: AnimationObject,
  ): CharacterRig {
    if (rig.bones.isEmpty()) return rig
    val bindWorld = KinematicsEngine.computeWorldTransforms(rig, useBindPose = true)
    val visibleBones = rig.bones.filter { it.isVisible }
    val bonesToConsider = visibleBones.ifEmpty { rig.bones }

    val cx = obj.x + obj.width * obj.pivotOffsetX
    val cy = obj.y + obj.height * obj.pivotOffsetY
    val objWeights = computePointWeights(cx, cy, bonesToConsider, bindWorld)

    val vertWeights =
      if (obj.points.isNotEmpty()) {
        obj.points.mapIndexed { idx, pt ->
          VertexSkinWeights(
            pointIndex = idx,
            weights = computePointWeights(pt.x, pt.y, bonesToConsider, bindWorld),
          )
        }
      } else {
        emptyList()
      }

    val binding =
      ObjectSkinBinding(
        objectId = obj.objectId,
        objectWeights = objWeights,
        vertexWeights = vertWeights,
        bindObjectSnapshot = obj,
      )
    val others = rig.skinBindings.filterNot { it.objectId == obj.objectId }
    return rig.copy(skinBindings = others + binding)
  }

  fun bindObjectToBone(
    rig: CharacterRig,
    obj: AnimationObject,
    boneId: String,
  ): CharacterRig {
    if (rig.bones.none { it.boneId == boneId }) return rig
    val singleWeight = listOf(BoneSkinWeight(boneId, 1f))
    val vertWeights =
      obj.points.mapIndexed { idx, _ ->
        VertexSkinWeights(pointIndex = idx, weights = singleWeight)
      }
    val binding =
      ObjectSkinBinding(
        objectId = obj.objectId,
        objectWeights = singleWeight,
        vertexWeights = vertWeights,
        bindObjectSnapshot = obj,
      )
    val others = rig.skinBindings.filterNot { it.objectId == obj.objectId }
    return rig.copy(skinBindings = others + binding)
  }

  fun unbindObject(rig: CharacterRig, objectId: String): CharacterRig =
    rig.copy(skinBindings = rig.skinBindings.filterNot { it.objectId == objectId })

  fun refreshBindingSnapshot(rig: CharacterRig, obj: AnimationObject): CharacterRig {
    val existing = rig.skinBindings.firstOrNull { it.objectId == obj.objectId } ?: return rig
    val updated = existing.copy(bindObjectSnapshot = obj)
    return rig.copy(skinBindings = rig.skinBindings.map { if (it.objectId == obj.objectId) updated else it })
  }

  fun computePointWeights(
    px: Float,
    py: Float,
    bones: List<com.akstudio.animate.core.model.RigBone>,
    bindWorld: Map<String, WorldBoneTransform>,
  ): List<BoneSkinWeight> {
    if (bones.isEmpty()) return emptyList()
    val scored =
      bones.mapNotNull { bone ->
        val wt = bindWorld[bone.boneId] ?: return@mapNotNull null
        val dist = pointToSegmentDistance(px, py, wt.headX, wt.headY, wt.tailX, wt.tailY)
        val influence = 1f / (dist + 18f).pow(2f)
        BoneSkinWeight(bone.boneId, influence)
      }.sortedByDescending { it.weight }.take(MAX_INFLUENCES)

    return normalizeWeights(scored)
  }

  fun normalizeWeights(weights: List<BoneSkinWeight>): List<BoneSkinWeight> {
    val clean = weights.filter { it.weight.isFinite() && it.weight > 0.0001f }
    if (clean.isEmpty()) return emptyList()
    val sum = clean.sumOf { it.weight.toDouble() }.toFloat()
    if (sum <= 1e-6f) return emptyList()
    return clean.map { it.copy(weight = (it.weight / sum).coerceIn(0f, 1f)) }
  }

  /**
   * Deforms all objects in [objects] bound to any rig in [evaluatedRigs] using Linear Blend Skinning (LBS).
   * Unbound objects are returned completely unmodified.
   */
  fun applySkinningToObjects(
    objects: List<AnimationObject>,
    evaluatedRigs: List<EvaluatedRig>,
  ): List<AnimationObject> {
    if (objects.isEmpty() || evaluatedRigs.isEmpty()) return objects
    val bindingMap = HashMap<String, Pair<ObjectSkinBinding, EvaluatedRig>>()
    for (eval in evaluatedRigs) {
      for (binding in eval.rig.skinBindings) {
        bindingMap[binding.objectId] = binding to eval
      }
    }
    if (bindingMap.isEmpty()) return objects

    return objects.map { obj ->
      val pair = bindingMap[obj.objectId] ?: return@map obj
      deformObject(obj, pair.first, pair.second)
    }
  }

  fun deformObject(
    currentObj: AnimationObject,
    binding: ObjectSkinBinding,
    eval: EvaluatedRig,
  ): AnimationObject {
    val bindObj = binding.bindObjectSnapshot ?: currentObj
    val hasPointGeometry =
      bindObj.points.isNotEmpty() &&
        bindObj.objectType in setOf(
          ObjectType.BRUSH_STROKE,
          ObjectType.PENCIL_STROKE,
          ObjectType.PEN_PATH,
          ObjectType.LINE,
        )

    if (hasPointGeometry) {
      val deformedPoints =
        bindObj.points.mapIndexed { idx, pt ->
          val weights =
            binding.vertexWeights.firstOrNull { it.pointIndex == idx }?.weights?.takeIf { it.isNotEmpty() }
              ?: binding.objectWeights
          if (weights.isEmpty()) {
            pt
          } else {
            val (nx, ny) = deformPointLbs(pt.x, pt.y, weights, eval)
            val cIn =
              if (pt.controlInX != null && pt.controlInY != null) {
                deformPointLbs(pt.controlInX!!, pt.controlInY!!, weights, eval)
              } else {
                null
              }
            val cOut =
              if (pt.controlOutX != null && pt.controlOutY != null) {
                deformPointLbs(pt.controlOutX!!, pt.controlOutY!!, weights, eval)
              } else {
                null
              }
            pt.copy(
              x = nx,
              y = ny,
              controlInX = cIn?.first,
              controlInY = cIn?.second,
              controlOutX = cOut?.first,
              controlOutY = cOut?.second,
            )
          }
        }

      var minX = Float.POSITIVE_INFINITY
      var minY = Float.POSITIVE_INFINITY
      var maxX = Float.NEGATIVE_INFINITY
      var maxY = Float.NEGATIVE_INFINITY
      for (pt in deformedPoints) {
        minX = min(minX, pt.x)
        minY = min(minY, pt.y)
        maxX = max(maxX, pt.x)
        maxY = max(maxY, pt.y)
      }
      return if (minX.isFinite()) {
        currentObj.copy(
          x = minX,
          y = minY,
          width = max(4f, maxX - minX),
          height = max(4f, maxY - minY),
          points = deformedPoints,
        )
      } else {
        currentObj.copy(points = deformedPoints)
      }
    }

    // Rigid / Multi-Bone LBS blend for RECTANGLE, OVAL, POLYGON, TEXT, RASTER_IMAGE, SYMBOL_INSTANCE
    val weights = normalizeWeights(binding.objectWeights)
    if (weights.isEmpty()) return currentObj

    val bindPivotX = bindObj.x + bindObj.width * bindObj.pivotOffsetX
    val bindPivotY = bindObj.y + bindObj.height * bindObj.pivotOffsetY
    val (newPivotX, newPivotY) = deformPointLbs(bindPivotX, bindPivotY, weights, eval)

    var sinSum = 0.0
    var cosSum = 0.0
    var usedWeight = 0f
    for (bw in weights) {
      val bindWt = eval.bindWorldTransforms[bw.boneId] ?: continue
      val currWt = eval.worldTransforms[bw.boneId] ?: continue
      val deltaDeg = KinematicsEngine.shortestAngleDiffDeg(bindWt.globalRotationDeg, currWt.globalRotationDeg)
      val rad = deltaDeg * PI / 180.0
      sinSum += bw.weight * sin(rad)
      cosSum += bw.weight * cos(rad)
      usedWeight += bw.weight
    }
    val blendedDeltaDeg =
      if (usedWeight > 1e-4f) Math.toDegrees(atan2(sinSum, cosSum)).toFloat() else 0f

    return currentObj.copy(
      x = newPivotX - bindObj.width * bindObj.pivotOffsetX,
      y = newPivotY - bindObj.height * bindObj.pivotOffsetY,
      rotationDegrees = KinematicsEngine.normalizeAngleDeg(bindObj.rotationDegrees + blendedDeltaDeg),
    )
  }

  fun deformPointLbs(
    px: Float,
    py: Float,
    rawWeights: List<BoneSkinWeight>,
    eval: EvaluatedRig,
  ): Pair<Float, Float> {
    val weights = normalizeWeights(rawWeights)
    if (weights.isEmpty()) return px to py

    var outX = 0f
    var outY = 0f
    var totalAppliedWeight = 0f

    for (bw in weights) {
      val bindWt = eval.bindWorldTransforms[bw.boneId] ?: continue
      val currWt = eval.worldTransforms[bw.boneId] ?: continue
      val deltaRad = Math.toRadians(
        KinematicsEngine.shortestAngleDiffDeg(bindWt.globalRotationDeg, currWt.globalRotationDeg).toDouble(),
      )
      val c = cos(deltaRad).toFloat()
      val s = sin(deltaRad).toFloat()
      val rx = px - bindWt.headX
      val ry = py - bindWt.headY
      val tx = currWt.headX + (rx * c - ry * s)
      val ty = currWt.headY + (rx * s + ry * c)
      outX += tx * bw.weight
      outY += ty * bw.weight
      totalAppliedWeight += bw.weight
    }

    if (totalAppliedWeight <= 1e-5f) return px to py
    if (totalAppliedWeight < 0.999f) {
      outX /= totalAppliedWeight
      outY /= totalAppliedWeight
    }
    return outX to outY
  }

  fun pointToSegmentDistance(
    px: Float,
    py: Float,
    ax: Float,
    ay: Float,
    bx: Float,
    by: Float,
  ): Float {
    val vx = bx - ax
    val vy = by - ay
    val lenSq = vx * vx + vy * vy
    if (lenSq <= 1e-5f) return hypot((px - ax).toDouble(), (py - ay).toDouble()).toFloat()
    val t = (((px - ax) * vx + (py - ay) * vy) / lenSq).coerceIn(0f, 1f)
    val projX = ax + t * vx
    val projY = ay + t * vy
    return hypot((px - projX).toDouble(), (py - projY).toDouble()).toFloat()
  }
}
