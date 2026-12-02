package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.BoneSkinWeight
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.ObjectSkinBinding
import com.akstudio.animate.core.model.VertexSkinWeights
import com.akstudio.animate.core.model.WeightPaintMode
import kotlin.math.hypot
import kotlin.math.max

data class WeightOverlayPoint(
  val x: Float,
  val y: Float,
  val weight: Float,
)

object WeightPaintEngine {

  fun paintAt(
    rig: CharacterRig,
    selectedBoneId: String,
    stageX: Float,
    stageY: Float,
    brushRadius: Float,
    brushStrength: Float,
    pressure: Float = 1f,
    mode: WeightPaintMode = WeightPaintMode.ADD,
    frameObjects: List<AnimationObject> = emptyList(),
  ): CharacterRig {
    if (rig.bones.none { it.boneId == selectedBoneId }) return rig
    val effectiveRadius = brushRadius.coerceIn(8f, 300f)
    val effectiveStrength = (brushStrength.coerceIn(0.02f, 1f) * pressure.coerceIn(0.15f, 1.5f)).coerceIn(0.01f, 1f)
    val objMap = frameObjects.associateBy { it.objectId }

    val updatedBindings =
      rig.skinBindings.map { binding ->
        val obj = binding.bindObjectSnapshot ?: objMap[binding.objectId]
        var nextObjWeights = binding.objectWeights
        var nextVertWeights = binding.vertexWeights

        if (obj != null && obj.points.isNotEmpty()) {
          val byIndex = binding.vertexWeights.associateBy { it.pointIndex }
          val paintedVerts = ArrayList<VertexSkinWeights>(obj.points.size)
          val prevWeightsByIdx =
            obj.points.indices.map { idx ->
              (byIndex[idx]?.weights ?: binding.objectWeights).associate { it.boneId to it.weight }
            }

          obj.points.forEachIndexed { idx, pt ->
            val dist = hypot((pt.x - stageX).toDouble(), (pt.y - stageY).toDouble()).toFloat()
            val existingList = byIndex[idx]?.weights ?: binding.objectWeights
            if (dist <= effectiveRadius) {
              val falloff = (1f - dist / effectiveRadius).coerceIn(0f, 1f)
              val updatedList =
                when (mode) {
                  WeightPaintMode.ADD -> applyWeightDelta(existingList, selectedBoneId, effectiveStrength * falloff)
                  WeightPaintMode.SUBTRACT -> applyWeightDelta(existingList, selectedBoneId, -effectiveStrength * falloff)
                  WeightPaintMode.REPLACE -> setBoneWeight(existingList, selectedBoneId, (effectiveStrength * falloff).coerceIn(0f, 1f))
                  WeightPaintMode.SMOOTH -> {
                    val leftW = if (idx > 0) prevWeightsByIdx[idx - 1][selectedBoneId] ?: 0f else null
                    val rightW = if (idx < obj.points.lastIndex) prevWeightsByIdx[idx + 1][selectedBoneId] ?: 0f else null
                    val curW = prevWeightsByIdx[idx][selectedBoneId] ?: 0f
                    val samples = listOfNotNull(leftW, curW, rightW)
                    val avg = samples.sum() / samples.size.toFloat()
                    val blended = curW + (avg - curW) * effectiveStrength * falloff
                    setBoneWeight(existingList, selectedBoneId, blended)
                  }
                }
              paintedVerts.add(VertexSkinWeights(idx, updatedList))
            } else {
              paintedVerts.add(VertexSkinWeights(idx, SkinningEngine.normalizeWeights(existingList)))
            }
          }
          nextVertWeights = paintedVerts
          // Sync summary objectWeights as average across vertices
          nextObjWeights = averageVertexWeights(paintedVerts)
        } else if (obj != null) {
          // Primitive / Symbol instance hit within object bounds + brushRadius
          val left = obj.x - effectiveRadius
          val top = obj.y - effectiveRadius
          val right = obj.x + obj.width + effectiveRadius
          val bottom = obj.y + obj.height + effectiveRadius
          if (stageX in left..right && stageY in top..bottom) {
            val cx = obj.x + obj.width * 0.5f
            val cy = obj.y + obj.height * 0.5f
            val dist = hypot((cx - stageX).toDouble(), (cy - stageY).toDouble()).toFloat()
            val reach = max(effectiveRadius, max(obj.width, obj.height) * 0.75f)
            val falloff = (1f - dist / reach).coerceIn(0.25f, 1f)
            nextObjWeights =
              when (mode) {
                WeightPaintMode.ADD -> applyWeightDelta(binding.objectWeights, selectedBoneId, effectiveStrength * falloff)
                WeightPaintMode.SUBTRACT -> applyWeightDelta(binding.objectWeights, selectedBoneId, -effectiveStrength * falloff)
                WeightPaintMode.REPLACE -> setBoneWeight(binding.objectWeights, selectedBoneId, (effectiveStrength * falloff).coerceIn(0f, 1f))
                WeightPaintMode.SMOOTH -> SkinningEngine.normalizeWeights(binding.objectWeights)
              }
          }
        }

        binding.copy(objectWeights = nextObjWeights, vertexWeights = nextVertWeights)
      }

    return rig.copy(skinBindings = updatedBindings)
  }

  fun adjustObjectBoneWeight(
    rig: CharacterRig,
    objectId: String,
    boneId: String,
    targetWeight: Float,
  ): CharacterRig {
    val clamped = targetWeight.coerceIn(0f, 1f)
    return rig.copy(
      skinBindings =
        rig.skinBindings.map { binding ->
          if (binding.objectId != objectId) return@map binding
          val nextObj = setBoneWeight(binding.objectWeights, boneId, clamped)
          val nextVerts =
            binding.vertexWeights.map { vw ->
              vw.copy(weights = setBoneWeight(vw.weights, boneId, clamped))
            }
          binding.copy(objectWeights = nextObj, vertexWeights = nextVerts)
        },
    )
  }

  fun smoothAllWeights(rig: CharacterRig): CharacterRig =
    rig.copy(
      skinBindings =
        rig.skinBindings.map { binding ->
          if (binding.vertexWeights.size < 2) {
            binding.copy(objectWeights = SkinningEngine.normalizeWeights(binding.objectWeights))
          } else {
            val ordered = binding.vertexWeights.sortedBy { it.pointIndex }
            val smoothed =
              ordered.mapIndexed { idx, vw ->
                val neighbors =
                  listOfNotNull(
                    ordered.getOrNull(idx - 1),
                    vw,
                    ordered.getOrNull(idx + 1),
                  )
                val merged = HashMap<String, Float>()
                for (n in neighbors) {
                  for (bw in n.weights) {
                    merged[bw.boneId] = (merged[bw.boneId] ?: 0f) + bw.weight
                  }
                }
                val avgList = merged.entries.map { (id, sum) -> BoneSkinWeight(id, sum / neighbors.size.toFloat()) }
                vw.copy(weights = SkinningEngine.normalizeWeights(avgList))
              }
            binding.copy(objectWeights = averageVertexWeights(smoothed), vertexWeights = smoothed)
          }
        },
    )

  fun normalizeAllWeights(rig: CharacterRig): CharacterRig =
    rig.copy(
      skinBindings =
        rig.skinBindings.map { binding ->
          binding.copy(
            objectWeights = SkinningEngine.normalizeWeights(binding.objectWeights),
            vertexWeights = binding.vertexWeights.map { vw -> vw.copy(weights = SkinningEngine.normalizeWeights(vw.weights)) },
          )
        },
    )

  fun collectWeightOverlayPoints(
    rig: CharacterRig,
    selectedBoneId: String?,
    evaluatedRig: EvaluatedRig,
    currentObjects: List<AnimationObject>,
  ): List<WeightOverlayPoint> {
    if (selectedBoneId == null) return emptyList()
    val objMap = currentObjects.associateBy { it.objectId }
    val out = mutableListOf<WeightOverlayPoint>()
    for (binding in rig.skinBindings) {
      val obj = objMap[binding.objectId] ?: binding.bindObjectSnapshot ?: continue
      val deformed = SkinningEngine.deformObject(obj, binding, evaluatedRig)
      if (deformed.points.isNotEmpty()) {
        val vMap = binding.vertexWeights.associateBy { it.pointIndex }
        deformed.points.forEachIndexed { idx, pt ->
          val weights = vMap[idx]?.weights ?: binding.objectWeights
          val w = weights.firstOrNull { it.boneId == selectedBoneId }?.weight ?: 0f
          out.add(WeightOverlayPoint(pt.x, pt.y, w.coerceIn(0f, 1f)))
        }
      } else {
        val w = binding.objectWeights.firstOrNull { it.boneId == selectedBoneId }?.weight ?: 0f
        out.add(WeightOverlayPoint(deformed.x + deformed.width * 0.5f, deformed.y + deformed.height * 0.5f, w.coerceIn(0f, 1f)))
      }
    }
    return out
  }

  private fun applyWeightDelta(
    existing: List<BoneSkinWeight>,
    boneId: String,
    delta: Float,
  ): List<BoneSkinWeight> {
    val map = LinkedHashMap<String, Float>()
    existing.forEach { map[it.boneId] = it.weight }
    val current = map[boneId] ?: 0f
    val target = (current + delta).coerceIn(0f, 1f)
    return setBoneWeight(existing, boneId, target)
  }

  private fun setBoneWeight(
    existing: List<BoneSkinWeight>,
    boneId: String,
    newWeight: Float,
  ): List<BoneSkinWeight> {
    val clampedTarget = newWeight.coerceIn(0f, 1f)
    val others = existing.filter { it.boneId != boneId && it.weight > 0.0001f }
    if (others.isEmpty()) {
      return if (clampedTarget > 0.0001f) listOf(BoneSkinWeight(boneId, 1f)) else emptyList()
    }
    val remainingBudget = (1f - clampedTarget).coerceIn(0f, 1f)
    val othersSum = others.sumOf { it.weight.toDouble() }.toFloat()
    val rescaledOthers =
      if (othersSum > 1e-5f) {
        others.map { it.copy(weight = (it.weight / othersSum) * remainingBudget) }
      } else {
        val equal = remainingBudget / others.size.toFloat()
        others.map { it.copy(weight = equal) }
      }
    val combined =
      if (clampedTarget > 0.0001f) rescaledOthers + BoneSkinWeight(boneId, clampedTarget)
      else rescaledOthers
    return SkinningEngine.normalizeWeights(combined)
  }

  private fun averageVertexWeights(verts: List<VertexSkinWeights>): List<BoneSkinWeight> {
    if (verts.isEmpty()) return emptyList()
    val totals = LinkedHashMap<String, Float>()
    for (vw in verts) {
      for (bw in vw.weights) {
        totals[bw.boneId] = (totals[bw.boneId] ?: 0f) + bw.weight
      }
    }
    val inv = 1f / verts.size.toFloat()
    return SkinningEngine.normalizeWeights(totals.entries.map { (id, s) -> BoneSkinWeight(id, s * inv) })
  }
}
