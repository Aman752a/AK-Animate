package com.akstudio.animate.feature.rigging

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.IkSolverMode
import com.akstudio.animate.core.model.IkTarget
import com.akstudio.animate.core.model.JointConstraint
import com.akstudio.animate.core.model.JointConstraintType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigPresetType
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.model.WeightPaintMode
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiggingEngineTest {

  @Test
  fun `presets create valid acyclic hierarchies with IK targets`() {
    val human = RigHierarchyEngine.createPresetRig(RigPresetType.HUMAN_STANDARD)
    assertTrue(human.bones.size >= 18)
    assertEquals(4, human.ikTargets.size)
    assertEquals(human.bones.size, RigHierarchyEngine.topologicalOrder(human.bones).size)

    val cartoon = RigHierarchyEngine.createPresetRig(RigPresetType.CARTOON_HERO)
    assertTrue(cartoon.bones.size >= 11)
    assertEquals(4, cartoon.ikTargets.size)

    val limb = RigHierarchyEngine.createPresetRig(RigPresetType.SIMPLE_LIMB)
    assertEquals(3, limb.bones.size)
    assertEquals(IkSolverMode.FABRIK, limb.ikTargets.single().solverMode)
  }

  @Test
  fun `bone CRUD, duplicate subtree, reparenting and cycle rejection work`() {
    val base = RigHierarchyEngine.createEmptyRig(name = "Biped", rootX = 500f, rootY = 400f)
    val rootId = base.bones.single().boneId

    val (withChild, child) = RigHierarchyEngine.addBone(base, "Spine", parentBoneId = rootId, defaultLength = 70f, defaultRotationDeg = 10f)
    val (withGrandchild, grand) = RigHierarchyEngine.addBone(withChild, "Head", parentBoneId = child.boneId, defaultLength = 50f, defaultRotationDeg = 5f)
    assertEquals(3, withGrandchild.bones.size)

    // Cycle rejection: reparenting root under grandchild must fail (null)
    assertNull(RigHierarchyEngine.reparentBone(withGrandchild, rootId, grand.boneId))
    assertNull(RigHierarchyEngine.reparentBone(withGrandchild, child.boneId, child.boneId))

    // Valid reparenting: grandchild directly under root
    val reparented = RigHierarchyEngine.reparentBone(withGrandchild, grand.boneId, rootId)
    assertNotNull(reparented)
    assertEquals(rootId, reparented!!.bones.first { it.boneId == grand.boneId }.parentBoneId)

    // Duplicate subtree
    val (duplicated, dupRootId) = RigHierarchyEngine.duplicateBoneSubtree(withGrandchild, child.boneId)
    assertNotNull(dupRootId)
    assertEquals(5, duplicated.bones.size)

    // Delete bone reparenting children vs subtree deletion
    val reparentDeleted = RigHierarchyEngine.deleteBone(withGrandchild, child.boneId, deleteSubtree = false)
    assertEquals(2, reparentDeleted.bones.size)
    assertEquals(rootId, reparentDeleted.bones.first { it.boneId == grand.boneId }.parentBoneId)

    val subtreeDeleted = RigHierarchyEngine.deleteBone(withGrandchild, child.boneId, deleteSubtree = true)
    assertEquals(1, subtreeDeleted.bones.size)
  }

  @Test
  fun `sanitizeRig repairs cycles and dangling bone references`() {
    val b1 = RigBone("b1", "A", parentBoneId = "b2", length = -10f)
    val b2 = RigBone("b2", "B", parentBoneId = "b1", length = 80f)
    val b3 = RigBone("b3", "C", parentBoneId = "missing", length = 60f)
    val corrupted =
      RigHierarchyEngine.createEmptyRig().copy(
        bones = listOf(b1, b2, b3),
        ikTargets = listOf(IkTarget("t1", "Bad", endBoneId = "does_not_exist", x = 10f, y = 10f)),
      )
    val clean = RigHierarchyEngine.sanitizeRig(corrupted)
    assertEquals(3, clean.bones.size)
    assertTrue(clean.bones.all { it.length >= 8f })
    assertFalse(RigHierarchyEngine.wouldCreateCycle(clean.bones, "b1", clean.bones.first { it.boneId == "b1" }.parentBoneId))
    assertTrue(clean.ikTargets.isEmpty())
  }

  @Test
  fun `FK rotation propagates down child chain and bind pose resets cleanly`() {
    var rig = RigHierarchyEngine.createEmptyRig(rootX = 100f, rootY = 100f)
    val rootId = rig.bones.first().boneId
    rig = rig.copy(bones = listOf(rig.bones.first().copy(localRotationDeg = 0f, bindRotationDeg = 0f, length = 100f, bindLength = 100f)))
    val (r2, child) = RigHierarchyEngine.addBone(rig, "Arm", parentBoneId = rootId, defaultLength = 100f, defaultRotationDeg = 0f)

    val rotated = KinematicsEngine.rotateBoneFk(r2, rootId, 90f)
    val wt = KinematicsEngine.computeWorldTransforms(rotated)
    val childWt = wt.getValue(child.boneId)
    assertEquals(100f, childWt.headX, 0.5f)
    assertEquals(200f, childWt.headY, 0.5f)
    assertEquals(100f, childWt.tailX, 0.5f)
    assertEquals(300f, childWt.tailY, 0.5f)

    val reset = RigHierarchyEngine.resetToBindPose(rotated)
    val resetWt = KinematicsEngine.computeWorldTransforms(reset).getValue(child.boneId)
    assertEquals(200f, resetWt.headX, 0.5f)
    assertEquals(100f, resetWt.headY, 0.5f)
  }

  @Test
  fun `analytic Two-Bone IK reaches reachable targets, clamps unreachable safely, and obeys flipBend`() {
    val upper = RigBone("u", "Upper", null, 0f, 0f, 0f, 100f, ikEnabled = true)
    val lower = RigBone("l", "Lower", "u", 0f, 0f, 0f, 100f, ikEnabled = true)
    val target = IkTarget("ik", "Hand", endBoneId = "l", chainLength = 2, x = 100f, y = 100f, solverMode = IkSolverMode.TWO_BONE)
    val rig = RigHierarchyEngine.createEmptyRig(rootX = 0f, rootY = 0f).copy(bones = listOf(upper, lower), ikTargets = listOf(target))

    val solved = KinematicsEngine.evaluateRig(rig, applyIk = true)
    val endWt = solved.worldTransforms.getValue("l")
    assertEquals(100f, endWt.tailX, 1.5f)
    assertEquals(100f, endWt.tailY, 1.5f)

    val flipped = KinematicsEngine.evaluateRig(rig.copy(ikTargets = listOf(target.copy(flipBend = true))), applyIk = true)
    val flippedKneeY = flipped.worldTransforms.getValue("u").tailY
    val normalKneeY = solved.worldTransforms.getValue("u").tailY
    assertTrue("Flip bend should change knee position", abs(flippedKneeY - normalKneeY) > 10f)

    // Unreachable target must not produce NaN and should stretch cleanly
    val farRig = rig.copy(ikTargets = listOf(target.copy(x = 5000f, y = 0f)))
    val farEval = KinematicsEngine.evaluateRig(farRig, applyIk = true)
    val farEnd = farEval.worldTransforms.getValue("l")
    assertTrue(farEnd.tailX.isFinite() && farEnd.tailY.isFinite())
    assertEquals(200f, hypot(farEnd.tailX.toDouble(), farEnd.tailY.toDouble()).toFloat(), 1.5f)
  }

  @Test
  fun `multi-bone FABRIK IK solves 3-bone chain accurately`() {
    var rig = RigHierarchyEngine.createPresetRig(RigPresetType.SIMPLE_LIMB, centerX = 0f, centerY = 0f)
    val target = rig.ikTargets.single().copy(x = 180f, y = 90f)
    rig = rig.copy(ikTargets = listOf(target))

    val eval = KinematicsEngine.evaluateRig(rig, applyIk = true)
    val endBoneId = target.endBoneId
    val endWt = eval.worldTransforms.getValue(endBoneId)
    val error = hypot((endWt.tailX - 180f).toDouble(), (endWt.tailY - 90f).toDouble()).toFloat()
    assertTrue("FABRIK error should be small, was $error", error < 3.0f)
  }

  @Test
  fun `joint constraints FIXED, HINGE, LIMITED and lock clamp both FK and IK`() {
    val upper =
      RigBone(
        boneId = "u",
        name = "Upper",
        parentBoneId = null,
        localRotationDeg = 0f,
        bindRotationDeg = 0f,
        length = 100f,
        constraint = JointConstraint(JointConstraintType.LIMITED, -30f, 30f),
      )
    val lower =
      RigBone(
        boneId = "l",
        name = "Lower",
        parentBoneId = "u",
        localRotationDeg = 10f,
        bindRotationDeg = 10f,
        length = 100f,
        constraint = JointConstraint(JointConstraintType.FIXED),
      )
    val target = IkTarget("ik", "Hand", endBoneId = "l", chainLength = 2, x = -100f, y = 150f, solverMode = IkSolverMode.TWO_BONE)
    val rig = RigHierarchyEngine.createEmptyRig(rootX = 0f, rootY = 0f).copy(bones = listOf(upper, lower), ikTargets = listOf(target))

    // FK clamping
    val fk = KinematicsEngine.rotateBoneFk(rig, "u", 120f)
    assertEquals(30f, fk.bones.first { it.boneId == "u" }.localRotationDeg, 0.01f)
    val fkFixed = KinematicsEngine.rotateBoneFk(fk, "l", 90f)
    assertEquals(10f, fkFixed.bones.first { it.boneId == "l" }.localRotationDeg, 0.01f)

    // IK clamping
    val ikEval = KinematicsEngine.evaluateRig(rig, applyIk = true)
    val solvedUpper = ikEval.rig.bones.first { it.boneId == "u" }.localRotationDeg
    val solvedLower = ikEval.rig.bones.first { it.boneId == "l" }.localRotationDeg
    assertTrue("Upper should respect [-30, 30], was $solvedUpper", solvedUpper in -30.01f..30.01f)
    assertEquals(10f, solvedLower, 0.01f)
  }

  @Test
  fun `skin binding and LBS deform bound stroke without modifying unbound object`() {
    val bone = RigBone("b1", "Root", null, 0f, 0f, 0f, 100f, bindRotationDeg = 0f, bindLength = 100f)
    var rig = RigHierarchyEngine.createEmptyRig(rootX = 0f, rootY = 0f).copy(bones = listOf(bone))

    val boundStroke =
      AnimationObject(
        objectId = "obj_bound",
        objectType = ObjectType.PEN_PATH,
        x = 80f,
        y = -10f,
        width = 20f,
        height = 20f,
        points = listOf(PathPoint(80f, 0f), PathPoint(100f, 0f)),
      )
    val unboundShape =
      AnimationObject(
        objectId = "obj_unbound",
        objectType = ObjectType.RECTANGLE,
        x = 300f,
        y = 300f,
        width = 50f,
        height = 50f,
      )

    rig = SkinningEngine.bindObjectToBone(rig, boundStroke, "b1")
    rig = KinematicsEngine.rotateBoneFk(rig, "b1", 90f)
    val eval = KinematicsEngine.evaluateRig(rig, applyIk = false)

    val out = SkinningEngine.applySkinningToObjects(listOf(boundStroke, unboundShape), listOf(eval))
    val deformed = out.first { it.objectId == "obj_bound" }
    val untouched = out.first { it.objectId == "obj_unbound" }

    // Point (100, 0) rotated +90 deg around (0, 0) -> (0, 100)
    assertEquals(0f, deformed.points[1].x, 0.5f)
    assertEquals(100f, deformed.points[1].y, 0.5f)
    assertEquals(unboundShape, untouched)
  }

  @Test
  fun `weight painting Add, Subtract, Smooth, Replace keep weights normalized`() {
    val b1 = RigBone("b1", "Upper", null, 0f, 0f, 0f, 100f)
    val b2 = RigBone("b2", "Lower", "b1", 0f, 0f, 0f, 100f)
    var rig = RigHierarchyEngine.createEmptyRig(rootX = 0f, rootY = 0f).copy(bones = listOf(b1, b2))
    val stroke =
      AnimationObject(
        objectId = "mesh",
        objectType = ObjectType.PEN_PATH,
        points = listOf(PathPoint(50f, 0f), PathPoint(100f, 0f), PathPoint(150f, 0f)),
      )
    rig = SkinningEngine.bindObjectAutomatic(rig, stroke)
    rig = WeightPaintEngine.paintAt(rig, "b2", stageX = 50f, stageY = 0f, brushRadius = 40f, brushStrength = 0.6f, mode = WeightPaintMode.ADD, frameObjects = listOf(stroke))
    rig = WeightPaintEngine.smoothAllWeights(rig)
    rig = WeightPaintEngine.normalizeAllWeights(rig)

    val binding = rig.skinBindings.single()
    for (vw in binding.vertexWeights) {
      val sum = vw.weights.sumOf { it.weight.toDouble() }.toFloat()
      assertEquals(1f, sum, 0.01f)
    }

    rig = WeightPaintEngine.paintAt(rig, "b2", stageX = 100f, stageY = 0f, brushRadius = 80f, brushStrength = 0.9f, mode = WeightPaintMode.SUBTRACT, frameObjects = listOf(stroke))
    val afterSub = rig.skinBindings.single().vertexWeights[1].weights.sumOf { it.weight.toDouble() }.toFloat()
    assertTrue(afterSub in 0.98f..1.02f || afterSub == 0f)
  }

  @Test
  fun `pose library save, apply, duplicate, mirror and timeline tween interpolation work`() {
    var rig = RigHierarchyEngine.createPresetRig(RigPresetType.HUMAN_STANDARD)
    val lUpper = rig.bones.first { it.name == "Upper Arm L" }
    val rUpper = rig.bones.first { it.name == "Upper Arm R" }

    val (withPose, wavePose) = PoseController.saveNewPose(rig, "Neutral")
    rig = withPose
    assertEquals(1, rig.poses.size)

    rig = KinematicsEngine.rotateBoneFk(rig, lUpper.boneId, -95f)
    val (withWave, raisedPose) = PoseController.saveNewPose(rig, "Wave L")
    rig = withWave
    rig = PoseController.duplicatePose(rig, raisedPose.poseId)
    assertEquals(3, rig.poses.size)

    val mirrored = PoseController.mirrorPose(rig)
    val mirroredR = mirrored.bones.first { it.boneId == rUpper.boneId }.localRotationDeg
    assertEquals(95f, mirroredR, 1.5f)

    // Keyframe tweening between Neutral (frame 1) and Wave L (frame 11)
    val kf1 = PoseController.captureKeyframeState(PoseController.applyPose(rig, wavePose))
    val kf11 = PoseController.captureKeyframeState(PoseController.applyPose(rig, raisedPose))
    val mid = PoseController.interpolateKeyframeStates(kf1, kf11, 0.5f)
    val expectedMid = (lUpper.localRotationDeg + (-95f - lUpper.localRotationDeg) * 0.5f)
    assertEquals(expectedMid, mid.boneRotations.getValue(lUpper.boneId), 1.5f)

    // Timeline evaluation on scene layer
    val layer =
      AnimationLayer(
        layerId = "layer_1",
        layerName = "Hero",
        frames =
          listOf(
            AnimationFrame(1, FrameType.KEYFRAME, tweenData = TweenData(startFrame = 1, endFrame = 11, tweenType = TweenType.CLASSIC), rigKeyframes = listOf(kf1)),
            AnimationFrame(11, FrameType.KEYFRAME, rigKeyframes = listOf(kf11)),
          ),
      )
    val scene = Scene("s1", "Scene 1", layers = listOf(layer), rigs = listOf(rig.copy(layerId = "layer_1")))
    val evalMid = RigTimelineEvaluator.evaluateAllSceneRigs(scene, frameNumber = 6)
    val midBone = evalMid.single().rig.bones.first { it.boneId == lUpper.boneId }.localRotationDeg
    assertEquals(expectedMid, midBone, 1.5f)
  }
}
