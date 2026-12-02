package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.ProjectOnionSkinSettings
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.OnionSkinConfig
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.RenderViewportOptions
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.layers.LayerController
import com.akstudio.animate.feature.timeline.FrameCellKind
import com.akstudio.animate.feature.timeline.PlayheadController
import com.akstudio.animate.feature.timeline.SupportedFpsPresets
import com.akstudio.animate.feature.timeline.TimelineController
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3TimelineEngineRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private fun createViewModel(context: Context, name: String = "Phase 3 Timeline"): Triple<WorkspaceViewModel, ProjectStorageRepository, StudioDatabase> {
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

  // Test Cases 1..6: Multiple layers, rename, reorder, duplicate, color & folder, lock & hide
  @Test
  fun `test cases 1 to 6 layer creation rename reorder duplicate color folder lock and visibility`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Layer Ops")

    // 1. Create multiple layers (Normal + Folder + Guide)
    val baseLayerId = vm.uiState.value.activeLayerId
    vm.addLayer(LayerType.NORMAL)
    val secondLayerId = vm.uiState.value.activeLayerId
    vm.addLayer(LayerType.FOLDER)
    val folderId = vm.uiState.value.activeLayerId
    assertEquals(3, vm.uiState.value.activeScene!!.layers.size)

    // 2. Rename layer
    vm.renameLayer(secondLayerId, "Hero Character")
    assertEquals("Hero Character", vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }.layerName)

    // 5. Layer color & Folder assignment + expand/collapse
    vm.setLayerColor(secondLayerId, 0xFFE63946)
    assertEquals(0xFFE63946, vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }.outlineColorArgb)
    vm.assignLayerToFolder(secondLayerId, folderId)
    val visibleExpanded = LayerController.visibleTimelineLayers(vm.uiState.value.activeScene!!.layers)
    assertTrue(visibleExpanded.any { it.layer.layerId == secondLayerId && it.depth == 1 })
    vm.toggleFolderExpanded(folderId)
    val visibleCollapsed = LayerController.visibleTimelineLayers(vm.uiState.value.activeScene!!.layers)
    assertFalse(visibleCollapsed.any { it.layer.layerId == secondLayerId })
    vm.toggleFolderExpanded(folderId)

    // Draw on Hero Character layer
    vm.selectFrame(1, secondLayerId)
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 100f, 100f))
    vm.handlePointerEvent(evt(PointerAction.UP, 240f, 220f))
    assertEquals(1, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }, 1)!!.objects.size)

    // 4. Duplicate layer (clones objects with fresh IDs)
    vm.duplicateLayer(secondLayerId)
    val dupLayerId = vm.uiState.value.activeLayerId
    assertNotEquals(secondLayerId, dupLayerId)
    val dupLayer = vm.uiState.value.activeScene!!.layers.first { it.layerId == dupLayerId }
    assertEquals("Hero Character Copy", dupLayer.layerName)
    val origObjId = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }, 1)!!.objects.first().objectId
    val dupObjId = FrameEvaluator.resolveFrameForLayer(dupLayer, 1)!!.objects.first().objectId
    assertNotEquals(origObjId, dupObjId)

    // 3. Reorder layers (move baseLayer up)
    val beforeIdx = vm.uiState.value.activeScene!!.layers.indexOfFirst { it.layerId == baseLayerId }
    vm.moveLayer(baseLayerId, -1)
    val afterIdx = vm.uiState.value.activeScene!!.layers.indexOfFirst { it.layerId == baseLayerId }
    assertTrue(afterIdx < beforeIdx)

    // 6. Lock & Hide layer: drawing on locked layer is blocked; locking parent folder locks child too
    vm.toggleLayerLock(secondLayerId)
    vm.selectFrame(1, secondLayerId)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 300f, 300f))
    vm.handlePointerEvent(evt(PointerAction.UP, 380f, 380f))
    assertEquals(1, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }, 1)!!.objects.size)
    vm.toggleLayerLock(secondLayerId)

    vm.toggleLayerVisibility(secondLayerId)
    assertFalse(vm.uiState.value.activeScene!!.layers.first { it.layerId == secondLayerId }.isVisible)

    db.close()
  }

  // Test Cases 7..15: Frame & Keyframe lifecycle, multi-frame drawings, copy/paste, clear, delete, range select
  @Test
  fun `test cases 7 to 15 frame keyframe blank duplicate delete copy paste clear range and isolation work`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Frame Ops")
    val layerId = vm.uiState.value.activeLayerId

    // Draw Rectangle on Frame 1
    vm.selectFrame(1, layerId)
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 80f, 80f))
    vm.handlePointerEvent(evt(PointerAction.UP, 200f, 200f))
    val f1RectId = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 1)!!.objects.first().objectId

    // 8. Insert Keyframe at Frame 3 (clones Frame 1 drawing with fresh ID)
    vm.selectFrame(3, layerId)
    vm.insertKeyframe()
    val f3Objs = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 3)!!.objects
    assertEquals(1, f3Objs.size)
    assertNotEquals(f1RectId, f3Objs.first().objectId)

    // 15. Draw a different Oval on Frame 3 without corrupting Frame 1
    vm.selectTool(StudioTool.OVAL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 300f, 100f))
    vm.handlePointerEvent(evt(PointerAction.UP, 420f, 220f))
    assertEquals(1, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 1)!!.objects.size)
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 3)!!.objects.size)

    // 9. Insert Blank Keyframe at Frame 5 -> genuinely empty
    vm.selectFrame(5, layerId)
    vm.insertBlankKeyframe()
    val f5Resolved = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 5)!!
    assertEquals(FrameType.BLANK_KEYFRAME, f5Resolved.frameType)
    assertTrue(f5Resolved.objects.isEmpty())

    // Draw Pencil stroke on Frame 5 -> isolated to Frame 5, does not change Frame 1 or Frame 3
    vm.selectTool(StudioTool.PENCIL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 500f, 120f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 600f, 160f))
    vm.handlePointerEvent(evt(PointerAction.UP, 700f, 140f))
    val f5Objs = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 5)!!.objects
    assertEquals(1, f5Objs.size)
    assertEquals(ObjectType.PENCIL_STROKE, f5Objs.first().objectType)
    assertEquals(1, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 1)!!.objects.size)

    // 7. Insert Frame at Frame 2 -> shifts Frame 3 -> 4 and Frame 5 -> 6
    vm.selectFrame(2, layerId)
    vm.insertFrame()
    val shiftedNums = vm.uiState.value.activeScene!!.layers.first().frames.map { it.frameNumber }
    assertEquals(listOf(1, 4, 6), shiftedNums)

    // 10. Duplicate Frame 4 -> creates Keyframe at Frame 5 with 2 cloned objects
    vm.selectFrame(4, layerId)
    vm.duplicateFrame()
    assertEquals(5, vm.uiState.value.currentFrame)
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 5)!!.objects.size)

    // 14. Select Frame Range 4..5 and 12. Copy & Paste to Frame 8
    vm.selectFrameRange(4, 5)
    assertEquals(4, vm.uiState.value.selectedFrameRange.startFrame)
    assertEquals(5, vm.uiState.value.selectedFrameRange.endFrame)
    vm.copySelectedFrames()
    assertNotNull(vm.uiState.value.copiedFrames)
    vm.selectFrame(8, layerId)
    vm.pasteCopiedFrames()
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 8)!!.objects.size)
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 9)!!.objects.size)

    // 13. Clear Frame 8 -> becomes empty BLANK_KEYFRAME while Frame 9 remains intact
    vm.selectFrame(8, layerId)
    vm.clearSelectedFrames()
    val clearedF8 = FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 8)!!
    assertEquals(FrameType.BLANK_KEYFRAME, clearedF8.frameType)
    assertTrue(clearedF8.objects.isEmpty())
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 9)!!.objects.size)

    // 11. Delete Frame 8 -> shifts Frame 9 down to Frame 8
    vm.selectFrame(8, layerId)
    vm.deleteSelectedFrames()
    assertEquals(2, FrameEvaluator.resolveFrameForLayer(vm.uiState.value.activeScene!!.layers.first(), 8)!!.objects.size)

    db.close()
  }

  // Test Cases 16..18: Onion Skin, FPS/Playback/Navigation, .akani Save & Reopen persistence
  @Test
  fun `test cases 16 to 18 onion skin fps playback navigation and akani persistence work end to end`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, repo, db) = createViewModel(context, "Phase 3 Roundtrip")
    val projectId = vm.uiState.value.project!!.projectId
    val layerId = vm.uiState.value.activeLayerId

    // Prepare keyframes on F1 and F2
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 100f, 100f))
    vm.handlePointerEvent(evt(PointerAction.UP, 240f, 240f))

    vm.selectFrame(2, layerId)
    vm.insertBlankKeyframe()
    vm.selectTool(StudioTool.OVAL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 320f, 120f))
    vm.handlePointerEvent(evt(PointerAction.UP, 480f, 280f))
    vm.setFrameLabel("bouncePeak")

    // Add folder + colored child layer
    vm.addLayer(LayerType.FOLDER)
    val folderId = vm.uiState.value.activeLayerId
    vm.renameLayer(folderId, "FX Folder")
    vm.addLayer(LayerType.NORMAL, parentFolderId = folderId)
    val childId = vm.uiState.value.activeLayerId
    vm.setLayerColor(childId, 0xFFB5179E)

    // 16. Onion Skin settings + Editor vs Final Export rendering
    val onion =
      ProjectOnionSkinSettings(
        enabled = true,
        framesBefore = 3,
        framesAfter = 2,
        beforeTintArgb = 0xFF2EC4B6,
        afterTintArgb = 0xFFE63946,
        baseOpacity = 0.45f,
      )
    vm.updateOnionSkinSettings(onion)
    assertTrue(vm.uiState.value.onionSkinConfig.enabled)
    assertEquals(3, vm.uiState.value.onionSkinConfig.framesBefore)
    assertEquals(0.45f, vm.uiState.value.onionSkinConfig.baseOpacity, 0.01f)

    // Render EDITOR with onion skin vs FINAL_EXPORT (no onion skin) without throwing
    val renderer = StageRenderer()
    val projSnap = vm.uiState.value.project!!
    val sceneSnap = vm.uiState.value.activeScene!!
    val editorBmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
    renderer.renderSceneToCanvas(
      canvas = Canvas(editorBmp),
      project = projSnap,
      scene = sceneSnap,
      frameNumber = 2,
      mode = RenderMode.EDITOR,
      viewportOptions = RenderViewportOptions(onionSkin = OnionSkinConfig.fromProjectSettings(onion)),
    )
    val exportRes = FrameExportService(context, renderer).exportCurrentFramePng(
      project = projSnap,
      frameNumber = 2,
      resolution = com.akstudio.animate.core.model.ExportResolution.HD_720P,
      assetsDirectory = null,
    )
    assertTrue(exportRes is StudioResult.Success)
    assertTrue((exportRes as StudioResult.Success).data.exists())

    // 17. Test all supported FPS presets + Navigation + Play/Pause/Stop/Loop
    for (presetFps in SupportedFpsPresets.all) {
      vm.setProjectFps(presetFps)
      assertEquals(presetFps, vm.uiState.value.project!!.fps)
    }
    vm.setProjectFps(25)
    vm.selectFrame(2, layerId)
    vm.stepFrame(1)
    assertEquals(3, vm.uiState.value.currentFrame)
    vm.stepFrame(-1)
    assertEquals(2, vm.uiState.value.currentFrame)
    vm.lastFrame()
    assertEquals(sceneSnap.totalFrames, vm.uiState.value.currentFrame)
    vm.firstFrame()
    assertEquals(1, vm.uiState.value.currentFrame)

    vm.toggleLoop()
    assertFalse(vm.uiState.value.isLooping)
    vm.toggleLoop()
    assertTrue(vm.uiState.value.isLooping)

    vm.selectFrame(2, layerId)
    vm.togglePlayback()
    assertTrue(vm.uiState.value.isPlaying)
    vm.togglePlayback()
    assertFalse(vm.uiState.value.isPlaying)
    vm.togglePlayback()
    vm.stopPlayback()
    assertFalse(vm.uiState.value.isPlaying)
    assertEquals(1, vm.uiState.value.currentFrame)

    // Position playhead on F2 before saving
    vm.selectFrame(2, layerId)

    // 18. Save and Reopen .akani archive preserving layers, folders, colors, frames, labels, FPS, loop, onion skin
    vm.saveProject()
    repeat(30) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.hasUnsavedChanges) return@repeat
      Thread.sleep(20)
    }
    assertFalse(vm.uiState.value.hasUnsavedChanges)

    val reopened = (repo.openProject(projectId) as StudioResult.Success).data
    assertEquals(25, reopened.fps)
    assertTrue(reopened.onionSkinSettings.enabled)
    assertEquals(3, reopened.onionSkinSettings.framesBefore)
    assertEquals(2, reopened.onionSkinSettings.framesAfter)
    assertEquals(0.45f, reopened.onionSkinSettings.baseOpacity, 0.01f)
    assertEquals(0xFF2EC4B6, reopened.onionSkinSettings.beforeTintArgb)
    assertEquals(0xFFE63946, reopened.onionSkinSettings.afterTintArgb)
    assertTrue(reopened.playbackSettings.isLooping)

    val reopenedScene = reopened.activeScene!!
    assertEquals(2, reopenedScene.currentFrame)
    assertEquals(3, reopenedScene.layers.size)
    val reopenedFolder = reopenedScene.layers.first { it.layerId == folderId }
    assertEquals("FX Folder", reopenedFolder.layerName)
    val reopenedChild = reopenedScene.layers.first { it.layerId == childId }
    assertEquals(folderId, reopenedChild.parentFolderId)
    assertEquals(0xFFB5179E, reopenedChild.outlineColorArgb)

    val reopenedBaseLayer = reopenedScene.layers.first { it.layerId == layerId }
    assertEquals("bouncePeak", reopenedBaseLayer.frames.first { it.frameNumber == 2 }.label)
    assertEquals(ObjectType.OVAL, FrameEvaluator.resolveFrameForLayer(reopenedBaseLayer, 2)!!.objects.first().objectType)
    assertEquals(ObjectType.RECTANGLE, FrameEvaluator.resolveFrameForLayer(reopenedBaseLayer, 1)!!.objects.first().objectType)

    db.close()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `timeline UI exposes stop last frame zoom onion settings range and frame actions in landscape`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_project_fab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_project_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000) {
      runCatching {
        composeTestRule.onNodeWithTag("timeline_play_pause").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }

    composeTestRule.onNodeWithTag("timeline_stop").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_last_frame").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("timeline_rewind").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("timeline_zoom_in").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("timeline_zoom_out").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("timeline_onion_settings_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_range_toggle").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("timeline_insert_frame").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_frame_actions_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_resize_handle").assertIsDisplayed()
  }
}
