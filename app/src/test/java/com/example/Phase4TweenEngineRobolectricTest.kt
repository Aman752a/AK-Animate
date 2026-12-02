package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.MotionTrackProperty
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.rendering.EasingEvaluator
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.RenderSelectionOverlay
import com.akstudio.animate.core.rendering.RenderViewportOptions
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.motion.TweenController
import com.akstudio.animate.feature.timeline.FrameCellKind
import com.akstudio.animate.feature.timeline.TimelineController
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4TweenEngineRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private fun createViewModel(
    context: Context,
    name: String = "Phase 4 Tween",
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
    repeat(30) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isLoading) return@repeat
      Thread.sleep(20)
    }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(1280f, 720f)
    return Triple(vm, repo, db)
  }

  private fun evt(action: PointerAction, x: Float, y: Float) =
    UnifiedPointerEvent(
      pointerId = 1L,
      source = PointerSource.TOUCH,
      action = action,
      screenX = x,
      screenY = y,
      stageX = x,
      stageY = y,
      pressure = 1f,
    )

  private fun drawRectangle(vm: WorkspaceViewModel, x1: Float, y1: Float, x2: Float, y2: Float) {
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, x1, y1))
    vm.handlePointerEvent(evt(PointerAction.MOVE, x2, y2))
    vm.handlePointerEvent(evt(PointerAction.UP, x2, y2))
  }

  // Test Cases 1..4: Motion Tween Movement, Rotation, Scale, and Opacity + Start/End Keyframe Sync
  @Test
  fun `test cases 1 to 4 motion tween position rotation scale opacity and duration adjustment`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Motion Transform")

    drawRectangle(vm, 100f, 120f, 220f, 220f)
    vm.createMotionTween()
    val layerId = vm.uiState.value.activeLayerId
    val startTween = TweenController.findActiveTween(vm.uiState.value.activeScene!!.layers.first(), 1)!!.tweenData
    assertEquals(TweenType.MOTION, startTween.tweenType)
    assertEquals(1, startTween.startFrame)
    assertEquals(16, startTween.endFrame)

    // Configure position, rotation, scale, opacity, and duration
    vm.updateActiveTween { tw ->
      tw.copy(
        endX = 500f,
        endY = 320f,
        endRotation = 180f,
        endScaleX = 2.0f,
        endScaleY = 2.0f,
        endOpacity = 0.2f,
        easingType = EasingType.LINEAR,
      )
    }
    vm.adjustActiveTweenDuration(4) // 1..20 (mid around F10..F11)

    val layer = vm.uiState.value.activeScene!!.layers.first { it.layerId == layerId }
    val tw = TweenController.findActiveTween(layer, 1)!!.tweenData
    assertEquals(20, tw.endFrame)

    val midResolved = FrameEvaluator.resolveFrameForLayer(layer, 10)!!
    val midObj = midResolved.objects.first()
    assertTrue("Mid X should move smoothly between 100 and 500", midObj.x in 250f..350f)
    assertTrue("Mid Y should move smoothly between 120 and 320", midObj.y in 180f..250f)
    assertTrue("Mid Rotation should interpolate around 85deg", midObj.rotationDegrees in 70f..110f)
    assertTrue("Mid ScaleX should interpolate around 1.47", midObj.scaleX in 1.35f..1.65f)
    assertTrue("Mid Opacity should fade cleanly", midObj.opacity in 0.45f..0.75f)

    // Modify end keyframe directly on stage/object properties and verify auto-sync
    vm.selectFrame(20, layerId)
    val endObj = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first { it.layerId == layerId }, 20)!!.objects.first()
    vm.updateSelectedObject(endObj.copy(x = 700f, rotationDegrees = 360f))
    val resyncedTw = TweenController.findActiveTween(vm.uiState.value.activeScene!!.layers.first { it.layerId == layerId }, 1)!!.tweenData
    assertEquals(700f, resyncedTw.endX, 1f)
    assertEquals(360f, resyncedTw.endRotation, 1f)
    db.close()
  }

  // Test Case 5: Classic Tween with start/end keyframes & easing
  @Test
  fun `test case 5 classic tween interpolates between start and end keyframes`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Classic Tween")

    drawRectangle(vm, 60f, 100f, 160f, 200f)
    vm.selectFrame(11, null)
    vm.insertKeyframe()
    val kf11Obj = vm.uiState.value.activeScene!!.layers.first().frames.first { it.frameNumber == 11 }.objects.first()
    vm.updateSelectedObject(kf11Obj.copy(x = 460f, opacity = 0.5f, scaleX = 1.8f, scaleY = 1.8f))

    vm.selectFrame(1, null)
    vm.createClassicTween(EasingType.EASE_IN)

    val layer = vm.uiState.value.activeScene!!.layers.first()
    val mid = FrameEvaluator.resolveFrameForLayer(layer, 6)!!.objects.first()
    // EASE_IN progresses slower in the first half -> mid.x should be < midpoint 260
    assertTrue("Ease-In at t=0.5 should be < 260, got ${mid.x}", mid.x < 250f && mid.x > 60f)
    assertEquals(FrameCellKind.TWEEN_SPAN, TimelineController.resolveKeyframeStateAt(layer, 6))
    assertEquals(TweenType.CLASSIC, TimelineController.resolveTweenAt(layer, 6)?.tweenType)
    db.close()
  }

  // Test Case 6: Shape Tween Morphing & Incompatible Warning Fallback
  @Test
  fun `test case 6 shape tween morphs vector shapes and warns safely on incompatible content`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Shape Tween")

    // Frame 1: Rectangle
    drawRectangle(vm, 80f, 100f, 200f, 220f)
    // Frame 11: Oval at different location & fill color
    vm.selectFrame(11, null)
    vm.insertBlankKeyframe()
    vm.setFillColor(0xFF2EC4B6)
    vm.selectTool(StudioTool.OVAL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 420f, 180f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 620f, 380f))
    vm.handlePointerEvent(evt(PointerAction.UP, 620f, 380f))

    vm.selectFrame(1, null)
    vm.createShapeTween()
    assertNull(vm.uiState.value.activeShapeTweenWarning)

    val layer = vm.uiState.value.activeScene!!.layers.first()
    val morphedMid = FrameEvaluator.resolveFrameForLayer(layer, 6)!!
    assertEquals(1, morphedMid.objects.size)
    assertEquals(ObjectType.PEN_PATH, morphedMid.objects.first().objectType)
    assertTrue(morphedMid.objects.first().x > 140f && morphedMid.objects.first().x < 420f)

    // Incompatible shape check: replace Frame 11 with a Text object -> must show warning and fallback safely
    vm.selectFrame(11, null)
    vm.insertBlankKeyframe()
    vm.confirmPlaceText("Not Morphable", 500f, 300f)
    vm.selectFrame(1, null)
    vm.createShapeTween()
    assertNotNull(vm.uiState.value.activeShapeTweenWarning)
    val safeFallback = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 6)!!
    assertTrue(safeFallback.objects.isNotEmpty())
    db.close()
  }

  // Test Cases 7 & 8: Straight, Curved & Bezier Motion Paths + Visual Handle Dragging + Orient to Path
  @Test
  fun `test cases 7 and 8 motion path curved bezier orient to path and visual handle dragging`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Motion Path")

    drawRectangle(vm, 100f, 200f, 180f, 280f) // center (140, 240)
    vm.createMotionTween()
    vm.updateActiveTween { it.copy(endX = 500f, endY = 200f, easingType = EasingType.LINEAR) }

    // Switch to Curved path and drag midpoint anchor down
    vm.setMotionPathMode(MotionPathMode.CURVED)
    vm.toggleOrientToPath(true)
    val layer = vm.uiState.value.activeScene!!.layers.first()
    val curvedPath = TweenController.findActiveTween(layer, 1)!!.tweenData.motionPath
    assertEquals(MotionPathMode.CURVED, curvedPath.mode)
    assertEquals(3, curvedPath.points.size)
    val midPt = curvedPath.points[1]

    // Visually drag curved midpoint handle on Stage
    vm.selectTool(StudioTool.SELECTION)
    vm.handlePointerEvent(evt(PointerAction.DOWN, midPt.x, midPt.y))
    vm.handlePointerEvent(evt(PointerAction.MOVE, midPt.x, 420f))
    vm.handlePointerEvent(evt(PointerAction.UP, midPt.x, 420f))

    val draggedLayer = vm.uiState.value.activeScene!!.layers.first()
    val resolvedMid = FrameEvaluator.resolveFrameForLayer(draggedLayer, 8)!!.objects.first()
    assertTrue("Curved Y should dip toward dragged handle (>250), got ${resolvedMid.y}", resolvedMid.y > 250f)
    assertTrue("Orient to path should adjust rotation angle", abs(resolvedMid.rotationDegrees) > 1f)

    // Switch to Bezier path and drag C1 control handle
    vm.setMotionPathMode(MotionPathMode.BEZIER)
    val bezierTw = TweenController.findActiveTween(vm.uiState.value.activeScene!!.layers.first(), 1)!!.tweenData
    assertEquals(MotionPathMode.BEZIER, bezierTw.motionPath.mode)
    val c1x = bezierTw.motionPath.points.first().controlOutX!!
    val c1y = bezierTw.motionPath.points.first().controlOutY!!
    vm.handlePointerEvent(evt(PointerAction.DOWN, c1x, c1y))
    vm.handlePointerEvent(evt(PointerAction.MOVE, c1x, 60f))
    vm.handlePointerEvent(evt(PointerAction.UP, c1x, 60f))

    val afterDragC1 = TweenController.findActiveTween(vm.uiState.value.activeScene!!.layers.first(), 1)!!.tweenData.motionPath.points.first().controlOutY!!
    assertEquals(60f, afterDragC1, 2f)

    // Ensure StageRenderer draws editor motion path without error
    val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
    vm.stageRenderer.renderSceneToCanvas(
      canvas = Canvas(bmp),
      project = vm.uiState.value.project!!,
      scene = vm.uiState.value.activeScene!!,
      frameNumber = 8,
      mode = RenderMode.EDITOR,
      viewportOptions = RenderViewportOptions(),
      selectionOverlay = RenderSelectionOverlay(activeMotionPath = bezierTw.motionPath, motionPathFrameCount = 15),
    )
    db.close()
  }

  // Test Cases 9 & 10: Easing Curves & Motion Editor Tracks (Timing windows + Per-track Easing)
  @Test
  fun `test cases 9 and 10 easing presets custom bezier curve and independent property tracks`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Easing & Tracks")

    drawRectangle(vm, 100f, 100f, 180f, 180f)
    vm.createMotionTween()
    vm.updateActiveTween { tw ->
      var updated =
        tw.copy(
          endX = 500f,
          endY = 300f,
          endOpacity = 0.0f,
          easingType = EasingType.CUBIC_BEZIER,
          customBezierP1X = 0.1f,
          customBezierP1Y = 0.9f,
          customBezierP2X = 0.2f,
          customBezierP2Y = 1.0f,
        )
      // Opacity only starts fading in the second half (0.5 .. 1.0)
      updated =
        TweenController.upsertPropertyTrack(updated, MotionTrackProperty.OPACITY) { tr ->
          tr.copy(startNormalizedTime = 0.5f, endNormalizedTime = 1.0f, easingType = EasingType.LINEAR)
        }
      updated
    }

    val layer = vm.uiState.value.activeScene!!.layers.first()
    val quarterFrame = FrameEvaluator.resolveFrameForLayer(layer, 5)!!.objects.first() // ~26% along span
    // Position should have jumped ahead via fast custom bezier, whereas opacity hasn't started fading yet!
    assertTrue(quarterFrame.x > 220f)
    assertEquals(1.0f, quarterFrame.opacity, 0.01f)

    val lateFrame = FrameEvaluator.resolveFrameForLayer(layer, 13)!!.objects.first() // ~80%
    assertTrue(lateFrame.opacity < 0.6f)
    db.close()
  }

  // Test Cases 11, 12, 13: Multiple Tween Layers, Smooth Timeline Playback, and Frame-by-Frame Compatibility
  @Test
  fun `test cases 11 to 13 multiple tween layers playback and frame by frame compatibility`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Multi Layer Tweens")

    // Layer 1: Motion Tween F1..F16
    val layer1Id = vm.uiState.value.activeLayerId
    drawRectangle(vm, 50f, 50f, 150f, 150f)
    vm.createMotionTween()

    // Layer 2: Frame-by-frame animation (no tween) F1 & F5
    vm.addLayer()
    val layer2Id = vm.uiState.value.activeLayerId
    vm.selectFrame(1, layer2Id)
    drawRectangle(vm, 300f, 300f, 380f, 380f)
    vm.selectFrame(5, layer2Id)
    vm.insertBlankKeyframe()
    drawRectangle(vm, 500f, 300f, 600f, 380f)

    // Layer 3: Classic Tween F1..F16
    vm.addLayer()
    val layer3Id = vm.uiState.value.activeLayerId
    vm.selectFrame(1, layer3Id)
    drawRectangle(vm, 200f, 400f, 280f, 480f)
    vm.createClassicTween(EasingType.BOUNCE)

    // Scrub through playback frames and verify all 3 layers render accurately
    vm.selectFrame(8, layer1Id)
    val scene = vm.uiState.value.activeScene!!
    val f8L1 = FrameEvaluator.resolveFrameForLayer(scene.layers.first { it.layerId == layer1Id }, 8)!!
    val f8L2 = FrameEvaluator.resolveFrameForLayer(scene.layers.first { it.layerId == layer2Id }, 8)!!
    val f8L3 = FrameEvaluator.resolveFrameForLayer(scene.layers.first { it.layerId == layer3Id }, 8)!!
    assertTrue(f8L1.objects.first().x > 50f)
    assertEquals(500f, f8L2.objects.first().x, 1f) // Frame-by-frame intact
    assertTrue(f8L3.objects.first().x > 200f)

    // Toggle Playback & Step Forward
    vm.togglePlayback()
    assertTrue(vm.uiState.value.isPlaying)
    vm.pausePlayback()
    assertFalse(vm.uiState.value.isPlaying)
    vm.stepFrame(1)
    assertTrue(vm.uiState.value.currentFrame >= 2)
    db.close()
  }

  // Test Case 14 & Timeline Ops: Tween Undo/Redo, Intermediate Tween Editing Mode, and Multi-Layer Copy/Paste
  @Test
  fun `test case 14 undo redo tween edits intermediate edit mode and multi layer copy paste`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Undo & CopyPaste")

    val layer1Id = vm.uiState.value.activeLayerId
    drawRectangle(vm, 100f, 100f, 180f, 180f)
    vm.createMotionTween()
    assertNotNull(TimelineController.resolveTweenAt(vm.uiState.value.activeScene!!.layers.first(), 1))

    // Undo removing tween
    vm.removeTween()
    assertNull(TimelineController.resolveTweenAt(vm.uiState.value.activeScene!!.layers.first(), 1))
    vm.undo()
    assertNotNull(TimelineController.resolveTweenAt(vm.uiState.value.activeScene!!.layers.first(), 1))
    vm.redo()
    assertNull(TimelineController.resolveTweenAt(vm.uiState.value.activeScene!!.layers.first(), 1))
    vm.undo() // Restore tween again

    // Enable Tween Editing Mode at intermediate frame 8 and drag object -> updates tween end target!
    vm.toggleTweenEditingMode()
    assertTrue(vm.uiState.value.isTweenEditingMode)
    vm.selectFrame(8, layer1Id)
    val midObj = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first { it.layerId == layer1Id }, 8)!!.objects.first()
    vm.updateSelectedObject(midObj.copy(x = midObj.x + 120f))
    val twAfterMidEdit = TimelineController.resolveTweenAt(vm.uiState.value.activeScene!!.layers.first { it.layerId == layer1Id }, 1)!!
    assertTrue(twAfterMidEdit.endX > 400f)

    // Multi-layer Copy & Paste across Layer 1 and Layer 2
    vm.addLayer()
    val layer2Id = vm.uiState.value.activeLayerId
    vm.selectFrame(1, layer2Id)
    drawRectangle(vm, 40f, 400f, 120f, 480f)

    vm.selectFrame(1, layer1Id)
    vm.toggleLayerMultiSelect(layer2Id)
    assertEquals(setOf(layer1Id, layer2Id), vm.uiState.value.selectedLayerIds)
    vm.copySelectedFrames()
    assertNotNull(vm.uiState.value.copiedFrames)
    assertTrue(vm.uiState.value.copiedFrames!!.entries.size >= 2)

    vm.selectFrame(25, layer1Id)
    vm.pasteCopiedFrames()
    val pastedScene = vm.uiState.value.activeScene!!
    val pastedTwL1 = TimelineController.resolveTweenAt(pastedScene.layers.first { it.layerId == layer1Id }, 25)
    assertNotNull(pastedTwL1)
    assertEquals(25, pastedTwL1!!.startFrame)
    assertTrue(pastedScene.layers.first { it.layerId == layer2Id }.frames.any { it.frameNumber == 25 && it.objects.isNotEmpty() })
    db.close()
  }

  // Test Case 15: Project Persistence (.akani Save & Reopen preserving tween types, paths & custom easing)
  @Test
  fun `test case 15 save and reopen preserves tween types motion paths easing curves and tracks`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm1, repo, db) = createViewModel(context, "Save Reopen Tweens")
    val projectId = vm1.uiState.value.project!!.projectId

    drawRectangle(vm1, 100f, 100f, 200f, 200f)
    vm1.createMotionTween()
    vm1.setMotionPathMode(MotionPathMode.BEZIER)
    vm1.toggleOrientToPath(true)
    vm1.updateActiveTween { tw ->
      tw.copy(
        easingType = EasingType.CUBIC_BEZIER,
        customBezierP1X = 0.2f,
        customBezierP1Y = 0.85f,
        customBezierP2X = 0.35f,
        customBezierP2Y = 0.98f,
        endRotation = 270f,
      )
    }

    vm1.saveProject()
    repeat(30) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm1.uiState.value.hasUnsavedChanges) return@repeat
      Thread.sleep(20)
    }

    val renderer = StageRenderer()
    val vm2 = WorkspaceViewModel(projectId, false, repo, renderer, FrameExportService(context, renderer))
    repeat(30) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm2.uiState.value.isLoading) return@repeat
      Thread.sleep(20)
    }

    val reopenedLayer = vm2.uiState.value.activeScene!!.layers.first()
    val reopenedTw = TweenController.findActiveTween(reopenedLayer, 1)!!.tweenData
    assertEquals(TweenType.MOTION, reopenedTw.tweenType)
    assertEquals(MotionPathMode.BEZIER, reopenedTw.motionPath.mode)
    assertTrue(reopenedTw.motionPath.orientToPath)
    assertEquals(EasingType.CUBIC_BEZIER, reopenedTw.easingType)
    assertEquals(0.2f, reopenedTw.customBezierP1X, 0.001f)
    assertEquals(0.85f, reopenedTw.customBezierP1Y, 0.001f)
    assertEquals(270f, reopenedTw.endRotation, 0.1f)
    db.close()
  }

  // UI Integration Check: Motion Editor, Easing Curve Editor, Properties Tween Inspector, and Timeline Tween Controls
  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `ui verification motion editor easing editor properties tween inspector and timeline tween controls`() {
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

    // Verify Timeline Ruler Scrub bar & Tween menu + Edit mode toggle exist
    composeTestRule.onNodeWithTag("timeline_ruler_scrub").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_tween_menu_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("timeline_create_motion_tween").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("timeline_tween_edit_toggle").assertIsDisplayed()

    // Properties Panel should automatically surface Tween Properties section
    composeTestRule.onNodeWithTag("prop_tween_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("prop_tween_duration_plus").assertIsDisplayed()

    // Open Motion Editor tab and verify Motion Path, Easing Curve Canvas, and Property Tracks
    composeTestRule.onNodeWithTag("dock_tab_motion").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("motion_path_curved").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("easing_editor_canvas").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("motion_track_position_x").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("motion_track_rotation").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("motion_track_opacity").performScrollTo().assertIsDisplayed()
  }
}
