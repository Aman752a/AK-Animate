package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.JointConstraint
import com.akstudio.animate.core.model.JointConstraintType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigControlRole
import com.akstudio.animate.core.model.RigKeyframeState
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigPresetType
import com.akstudio.animate.core.model.RigTool
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.WeightPaintMode
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.rigging.KinematicsEngine
import com.akstudio.animate.feature.rigging.RigHierarchyEngine
import com.akstudio.animate.feature.rigging.SkinningEngine
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase6CharacterRiggingRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private fun createViewModel(
    context: Context,
    name: String = "Phase 6 Rigging",
  ): Triple<WorkspaceViewModel, ProjectStorageRepository, StudioDatabase> {
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    var createdId = ""
    kotlinx.coroutines.runBlocking {
      val res = repo.createProject(name, 1280, 720, 24) as StudioResult.Success
      createdId = res.data.projectId
    }
    val renderer = StageRenderer()
    val vm = WorkspaceViewModel(createdId, false, repo, renderer, FrameExportService(context, renderer))
    drainUntilIdle { !vm.uiState.value.isLoading }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(1280f, 720f)
    return Triple(vm, repo, db)
  }

  private fun drainUntilIdle(condition: () -> Boolean) {
    repeat(40) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(20)
    }
  }

  private fun evt(
    action: PointerAction,
    x: Float,
    y: Float,
    pressure: Float = 1f,
    source: PointerSource = PointerSource.STYLUS,
  ) = UnifiedPointerEvent(
    pointerId = 1L,
    source = source,
    action = action,
    screenX = x,
    screenY = y,
    stageX = x,
    stageY = y,
    pressure = pressure,
  )

  // Test 1: Rig Presets, Hierarchy CRUD, Cycle Rejection, Duplicate Subtree, and Stage Bone Creation + Grouped Undo
  @Test
  fun `bone hierarchy presets crud cycle rejection and stage creation with grouped undo`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Hierarchy CRUD")

    vm.createPresetRig(RigPresetType.HUMAN_STANDARD)
    val human = vm.uiState.value.activeScene!!.rigs.first()
    assertTrue(human.bones.size >= 18)
    assertEquals(4, human.ikTargets.size)

    val rootBone = human.bones.first { it.parentBoneId == null }
    val headBone = human.bones.first { it.partRole == BonePartRole.HEAD }
    // Cycle rejection: reparenting root under head must be blocked
    vm.reparentBone(rootBone.boneId, headBone.boneId)
    assertTrue(vm.uiState.value.statusBanner!!.contains("blocked", ignoreCase = true))

    // Add child bone & duplicate subtree
    val beforeCount = vm.uiState.value.activeScene!!.rigs.first().bones.size
    vm.addChildBone(headBone.boneId)
    val afterAdd = vm.uiState.value.activeScene!!.rigs.first()
    assertEquals(beforeCount + 1, afterAdd.bones.size)
    val addedBoneId = vm.uiState.value.selectedBoneId!!
    vm.renameBone(addedBoneId, "Hair Tip")
    assertEquals("Hair Tip", vm.uiState.value.activeScene!!.rigs.first().bones.first { it.boneId == addedBoneId }.name)

    vm.duplicateBoneSubtree(addedBoneId)
    assertEquals(beforeCount + 2, vm.uiState.value.activeScene!!.rigs.first().bones.size)

    // Stage CREATE_BONE gesture should commit as 1 grouped undo command
    vm.setRigTool(RigTool.CREATE_BONE)
    val countBeforeDrag = vm.uiState.value.activeScene!!.rigs.first().bones.size
    vm.handlePointerEvent(evt(PointerAction.DOWN, 400f, 300f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 460f, 330f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 520f, 360f))
    vm.handlePointerEvent(evt(PointerAction.UP, 520f, 360f))
    assertEquals(countBeforeDrag + 1, vm.uiState.value.activeScene!!.rigs.first().bones.size)

    vm.undo()
    assertEquals(countBeforeDrag, vm.uiState.value.activeScene!!.rigs.first().bones.size)
    vm.redo()
    assertEquals(countBeforeDrag + 1, vm.uiState.value.activeScene!!.rigs.first().bones.size)
    db.close()
  }

  // Test 2: FK, Two-Bone IK, FABRIK, Joint Constraints & Stage IK Dragging
  @Test
  fun `fk ik fabrik constraints and stage ik drag work accurately`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Kinematics IK")

    vm.createPresetRig(RigPresetType.SIMPLE_LIMB)
    val limbRig = vm.uiState.value.activeScene!!.rigs.first()
    val seg2 = limbRig.bones[1]
    val endEffector = limbRig.bones[2]
    val ikTarget = limbRig.ikTargets.first()

    // Apply HINGE constraint to seg2 (0..90 deg)
    vm.updateBoneConstraint(seg2.boneId, JointConstraint(JointConstraintType.HINGE, 0f, 90f, isLocked = false))
    // Attempt FK violation (-45 deg) -> clamped to 0 deg
    vm.updateBoneGeometry(seg2.boneId, seg2.length, -45f)
    val afterClamp = vm.uiState.value.activeScene!!.rigs.first().bones.first { it.boneId == seg2.boneId }
    assertTrue(afterClamp.localRotationDeg >= -0.01f)

    // Drag IK Target via Stage pointer events in Animation Mode
    vm.setRigMode(RigMode.ANIMATION)
    vm.setRigTool(RigTool.IK_DRAG)
    val targetBefore = vm.uiState.value.activeScene!!.rigs.first().ikTargets.first()
    val newTx = targetBefore.x - 90f
    val newTy = targetBefore.y + 80f

    vm.handlePointerEvent(evt(PointerAction.DOWN, targetBefore.x, targetBefore.y))
    vm.handlePointerEvent(evt(PointerAction.MOVE, targetBefore.x - 45f, targetBefore.y + 40f))
    vm.handlePointerEvent(evt(PointerAction.UP, newTx, newTy))

    val solvedRig = vm.uiState.value.activeScene!!.rigs.first()
    val eval = KinematicsEngine.evaluateRig(solvedRig, applyIk = false)
    val endWt = eval.worldTransforms[endEffector.boneId]!!
    val err = hypot((endWt.tailX - newTx).toDouble(), (endWt.tailY - newTy).toDouble())
    assertTrue("FABRIK IK end should reach dragged target, err=$err", err < 8.0)

    // Constraint must still hold after IK solve
    val seg2AfterIk = solvedRig.bones.first { it.boneId == seg2.boneId }
    assertTrue(seg2AfterIk.localRotationDeg in -0.1f..90.1f)
    db.close()
  }

  // Test 3: Skin Binding (Auto & Single), LBS Deformation, Unbound Isolation & Weight Painting
  @Test
  fun `skin binding lbs deformation unbound isolation and weight painting`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Skinning Weights")

    vm.createPresetRig(RigPresetType.SIMPLE_LIMB)
    val rig = vm.uiState.value.activeScene!!.rigs.first()
    val wt = KinematicsEngine.computeWorldTransforms(rig)
    val b1Wt = wt[rig.bones[0].boneId]!!
    val b2Wt = wt[rig.bones[1].boneId]!!

    val layerId = vm.uiState.value.activeLayerId
    // Draw a stroke near bone 1 & bone 2 via stage pointer events
    vm.setRigWorkspaceActive(false)
    vm.selectTool(StudioTool.PENCIL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, b1Wt.headX, b1Wt.headY))
    vm.handlePointerEvent(evt(PointerAction.MOVE, b1Wt.tailX, b1Wt.tailY))
    vm.handlePointerEvent(evt(PointerAction.UP, b2Wt.tailX, b2Wt.tailY))

    val drawnObj = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.last()
    // Draw second unbound object far away
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 40f, 40f))
    vm.handlePointerEvent(evt(PointerAction.UP, 120f, 120f))
    val unboundObj = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.last()

    // Select only drawnObj via marquee drag and auto-bind to rig
    vm.selectTool(StudioTool.SELECTION)
    vm.handlePointerEvent(evt(PointerAction.DOWN, b1Wt.headX - 25f, b1Wt.headY - 25f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, b2Wt.tailX + 25f, b2Wt.tailY + 25f))
    vm.handlePointerEvent(evt(PointerAction.UP, b2Wt.tailX + 25f, b2Wt.tailY + 25f))
    assertTrue(drawnObj.objectId in vm.uiState.value.selectedObjectIds)

    vm.setRigWorkspaceActive(true)
    vm.bindSelectedObjectsAuto()
    val boundRig = vm.uiState.value.activeScene!!.rigs.first()
    assertEquals(1, boundRig.skinBindings.size)
    assertEquals(drawnObj.objectId, boundRig.skinBindings.first().objectId)

    // Paint weights onto bone 1 with ADD mode via stage gesture (grouped into 1 undo command)
    vm.selectBone(rig.bones[0].boneId)
    vm.setWeightPaintMode(WeightPaintMode.ADD)
    vm.setWeightBrushRadius(95f)
    vm.setWeightBrushStrength(0.8f)
    vm.setRigTool(RigTool.WEIGHT_PAINT)
    vm.handlePointerEvent(evt(PointerAction.DOWN, b1Wt.tailX, b1Wt.tailY, pressure = 1f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, b2Wt.tailX, b2Wt.tailY, pressure = 0.9f))
    vm.handlePointerEvent(evt(PointerAction.UP, b2Wt.tailX, b2Wt.tailY, pressure = 0.9f))
    vm.normalizeAllRigWeights()

    val paintedBinding = vm.uiState.value.activeScene!!.rigs.first().skinBindings.first()
    val wSum = paintedBinding.objectWeights.sumOf { it.weight.toDouble() }
    assertEquals(1.0, wSum, 0.02)

    // Rotate bone 1 by 70 degrees and verify FrameEvaluator deforms bound stroke while leaving unbound rect untouched
    vm.setRigMode(RigMode.ANIMATION)
    vm.updateBoneGeometry(rig.bones[0].boneId, rig.bones[0].length, 70f)

    val resolvedObjs = FrameEvaluator.resolveSceneObjects(vm.uiState.value.activeScene!!, 1)[layerId]!!.objects
    val deformedStroke = resolvedObjs.first { it.objectId == drawnObj.objectId }
    val untouchedRect = resolvedObjs.first { it.objectId == unboundObj.objectId }
    assertNotEquals(drawnObj.points.last().y, deformedStroke.points.last().y, 1f)
    assertEquals(unboundObj.x, untouchedRect.x, 0.01f)
    assertEquals(unboundObj.y, untouchedRect.y, 0.01f)
    db.close()
  }

  // Test 4: Pose Library, Mirror Pose, Copy/Paste, Character Control Handles & Rig Keyframe Tween Playback
  @Test
  fun `pose library mirror controls rig keyframe tween playback and multi rig layers`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Pose & Rig Timeline")

    vm.createPresetRig(RigPresetType.HUMAN_STANDARD)
    val rig = vm.uiState.value.activeScene!!.rigs.first()
    val uArmL = rig.bones.first { it.partRole == BonePartRole.UPPER_ARM_L }
    val uArmR = rig.bones.first { it.partRole == BonePartRole.UPPER_ARM_R }

    // Rotate left arm and save Pose 1 at Frame 1
    vm.setRigMode(RigMode.ANIMATION)
    vm.updateBoneGeometry(uArmL.boneId, uArmL.length, -120f)
    vm.saveRigPose("Wave Left")
    vm.insertRigKeyframe()

    // Mirror pose L <-> R and save Copy/Paste
    vm.mirrorRigPose()
    val mirroredRig = FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 1).first().rig
    assertEquals(120f, mirroredRig.bones.first { it.boneId == uArmR.boneId }.localRotationDeg, 1f)
    vm.copyRigPose()
    vm.resetRigToBindPose()
    vm.pasteRigPose()
    assertEquals(120f, FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 1).first().rig.bones.first { it.boneId == uArmR.boneId }.localRotationDeg, 1f)

    // Move to Frame 11, reset to Wave Left pose -> Create Rig Tween F1..F11 -> check Frame 6 interpolation
    vm.selectFrame(11, null)
    val wavePose = vm.uiState.value.activeScene!!.rigs.first().poses.first { it.name == "Wave Left" }
    vm.applyRigPose(wavePose)
    vm.insertRigKeyframe()
    vm.selectFrame(1, null)
    vm.createRigClassicTween()

    val evalF6 = FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 6).first().rig
    val armRF6 = evalF6.bones.first { it.boneId == uArmR.boneId }.localRotationDeg
    // Between F1 (120) and F11 (60) -> should be strictly intermediate (~90)
    assertTrue("Expected interpolated rotation at F6 between 60 and 120, got $armRF6", armRF6 in 65f..115f)

    // Drag a Character Control handle (L Hand) with Mirror L<->R enabled
    vm.toggleRigMirrorControls()
    vm.setRigTool(RigTool.CONTROL_HANDLE)
    val handLCtrl =
      FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 6).first()
        .controlHandles.first { it.role == RigControlRole.HAND_L }
    vm.selectFrame(1, null)
    val ctrlF1 =
      FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 1).first()
        .controlHandles.first { it.role == RigControlRole.HAND_L }
    vm.handlePointerEvent(evt(PointerAction.DOWN, ctrlF1.x, ctrlF1.y))
    vm.handlePointerEvent(evt(PointerAction.MOVE, ctrlF1.x - 25f, ctrlF1.y - 35f))
    vm.handlePointerEvent(evt(PointerAction.UP, ctrlF1.x - 25f, ctrlF1.y - 35f))
    val afterCtrlDrag = FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 1).first().rig
    assertNotEquals(ctrlF1.y, afterCtrlDrag.ikTargets.first { it.controlRole == RigControlRole.HAND_L }.y, 1f)
    assertNotEquals(ctrlF1.y, afterCtrlDrag.ikTargets.first { it.controlRole == RigControlRole.HAND_R }.y, 1f)
    assertNotNull(handLCtrl)

    // Second independent rig on a separate layer
    vm.addLayer()
    vm.createPresetRig(RigPresetType.CARTOON_HERO)
    assertEquals(2, vm.uiState.value.activeScene!!.rigs.size)
    val rigsF6 = FrameEvaluator.evaluateSceneRigsAtFrame(vm.uiState.value.activeScene!!, 6)
    assertEquals(2, rigsF6.size)
    db.close()
  }

  // Test 5: Rigged Graphic & Movie Clip Symbols, Overrides, .akani Save/Reopen & Corrupted Rig Safety
  @Test
  fun `rigged symbols akani persistence round trip and corrupted rig recovery`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm1, repo, db) = createViewModel(context, "Rigged Symbols & Save")
    val projectId = vm1.uiState.value.project!!.projectId

    // Create a Movie Clip Symbol, enter symbol edit mode, add Cartoon Rig + bone stroke + bind + animate
    vm1.createSymbol("HeroRigClip", SymbolType.MOVIE_CLIP)
    val sym = vm1.uiState.value.project!!.symbols.first()
    vm1.enterSymbolEditMode(sym.symbolId)
    vm1.createPresetRig(RigPresetType.CARTOON_HERO)
    vm1.setRigMode(RigMode.ANIMATION)
    val symRig = vm1.uiState.value.activeScene!!.rigs.first()
    val headBone = symRig.bones.first { it.partRole == BonePartRole.HEAD }
    vm1.updateBoneGeometry(headBone.boneId, headBone.length, 35f)
    vm1.insertRigKeyframe()
    vm1.exitSymbolEditMode()

    // Place rigged symbol instance onto main stage
    val updatedSym = vm1.uiState.value.project!!.symbols.first()
    assertEquals(1, updatedSym.rigs.size)
    vm1.placeSymbolOnStage(updatedSym, 400f, 360f)

    // Also create a main scene Human Rig and verify StageRenderer renders without error
    vm1.createPresetRig(RigPresetType.HUMAN_STANDARD)
    val bmp = vm1.stageRenderer.renderFrameToBitmap(vm1.uiState.value.project!!, vm1.uiState.value.activeScene!!, 1, 640, 360)
    assertEquals(640, bmp.width)

    // Save & Reopen .akani
    vm1.saveProject()
    drainUntilIdle { !vm1.uiState.value.hasUnsavedChanges }

    val renderer2 = StageRenderer()
    val vm2 = WorkspaceViewModel(projectId, false, repo, renderer2, FrameExportService(context, renderer2))
    drainUntilIdle { !vm2.uiState.value.isLoading }

    val reopened = vm2.uiState.value.project!!
    assertEquals(1, reopened.activeScene!!.rigs.size)
    assertEquals(1, reopened.symbols.first().rigs.size)
    assertEquals(35f, reopened.symbols.first().rigs.first().bones.first { it.partRole == BonePartRole.HEAD }.localRotationDeg, 0.1f)

    // Corrupted cyclic rig safety check
    val cyclicRig =
      CharacterRig(
        rigId = "corrupt",
        name = "Corrupt",
        bones =
          listOf(
            RigBone("b1", "A", parentBoneId = "b2", length = -10f),
            RigBone("b2", "B", parentBoneId = "b1", length = 50f),
          ),
      )
    val sanitized = RigHierarchyEngine.sanitizeRig(cyclicRig)
    assertFalse(RigHierarchyEngine.wouldCreateCycle(sanitized.bones, "b1", sanitized.bones.first { it.boneId == "b1" }.parentBoneId))
    assertTrue(sanitized.bones.all { it.length >= 8f })
    db.close()
  }

  // Test 6: Compose UI Integration for Rigging Workspace Panel, Mode/Tool Switching, Presets, Pose & Keyframes
  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `ui verification rigging panel mode tools presets hierarchy pose and keyframe controls`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_project_fab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_project_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000) {
      runCatching {
        composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }

    // Activate Rigging Workspace via top chip
    composeTestRule.onNodeWithTag("toggle_rig_workspace_chip").performClick()
    composeTestRule.waitForIdle()

    // Verify Rigging panel mode & preset buttons
    composeTestRule.onNodeWithTag("rig_mode_rigging").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rig_mode_animation").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rig_preset_human_standard").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Switch to Animation mode + IK Drag tool
    composeTestRule.onNodeWithTag("rig_mode_animation").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("rig_tool_ik_drag").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Add a child bone, insert rig keyframe, and save/mirror a pose
    composeTestRule.onNodeWithTag("rig_add_child_bone_btn").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("rig_insert_keyframe_btn").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("rig_pose_name_input").performScrollTo().performTextReplacement("IdleHero")
    composeTestRule.onNodeWithTag("rig_save_pose_btn").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("rig_mirror_pose_btn").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
  }
}
