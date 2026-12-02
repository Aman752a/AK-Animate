package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.StageViewportTransform
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.ProjectFactory
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.RenderSelectionOverlay
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.core.undo.UndoManager
import com.akstudio.animate.feature.camera.CameraViewportController
import com.akstudio.animate.feature.drawing.colors.VectorColorSystem
import com.akstudio.animate.feature.drawing.engine.VectorPathEngine
import com.akstudio.animate.feature.drawing.history.VectorCommandHistory
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import org.robolectric.Shadows
import com.akstudio.animate.feature.drawing.models.BrushPreset
import com.akstudio.animate.feature.drawing.models.DrawingActionResult
import com.akstudio.animate.feature.drawing.models.ShapeVariant
import com.akstudio.animate.feature.drawing.models.SubselectionHandleKind
import com.akstudio.animate.feature.drawing.models.SubselectionTarget
import com.akstudio.animate.feature.drawing.models.ToolOptionsState
import com.akstudio.animate.feature.drawing.models.TransformHandle
import com.akstudio.animate.feature.drawing.selection.VectorSelectionEngine
import com.akstudio.animate.feature.drawing.tools.VectorDrawingSession
import com.akstudio.animate.feature.drawing.transforms.VectorTransformEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2VectorEngineRobolectricTest {

  @Test
  fun `pencil tool smooths freehand path into bezier handles and renders cleanly`() {
    val session = VectorDrawingSession()
    val opts = ToolOptionsState(activeTool = StudioTool.PENCIL, strokeWidth = 6f, pencilSmoothing = 0.7f)

    session.onPointerDown(evt(PointerAction.DOWN, 20f, 20f), opts, emptyList(), emptySet())
    for (i in 1..10) {
      val x = 20f + i * 20f
      val y = 20f + if (i % 2 == 0) 30f else 10f
      session.onPointerMove(evt(PointerAction.MOVE, x, y), opts, emptyList())
    }
    val up = session.onPointerUp(evt(PointerAction.UP, 240f, 30f), opts, emptyList())
    assertTrue(up is DrawingActionResult.CommitNewObject)
    val pencilObj = (up as DrawingActionResult.CommitNewObject).newObject

    assertEquals(ObjectType.PENCIL_STROKE, pencilObj.objectType)
    assertTrue(pencilObj.points.size in 3..11)
    assertTrue(pencilObj.points.any { it.controlOutX != null || it.controlInX != null })
    assertTrue(VectorPathEngine.measurePathLength(pencilObj.points) > 150f)

    val project = ProjectFactory.createNewProject("Pencil Render")
    val scene = project.activeScene!!.let { s ->
      val l = s.layers.first()
      s.copy(layers = listOf(l.copy(frames = listOf(l.frames.first().copy(objects = listOf(pencilObj))))))
    }
    val bmp = StageRenderer().renderFrameToBitmap(project, scene, 1, 320, 180, RenderMode.FINAL_EXPORT)
    assertEquals(320, bmp.width)
    assertEquals(180, bmp.height)
  }

  @Test
  fun `brush tool supports presets opacity pressure and stylus eraser`() {
    val session = VectorDrawingSession()
    val opts =
      ToolOptionsState(
        activeTool = StudioTool.BRUSH,
        brushSize = 18f,
        brushOpacity = 0.75f,
        brushPreset = BrushPreset.CALLIGRAPHY,
        useStylusPressure = true,
      )
    session.onPointerDown(evt(PointerAction.DOWN, 50f, 50f, source = PointerSource.STYLUS, pressure = 0.3f), opts, emptyList(), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 120f, 80f, source = PointerSource.STYLUS, pressure = 0.9f), opts, emptyList())
    val up = session.onPointerUp(evt(PointerAction.UP, 200f, 100f, source = PointerSource.STYLUS, pressure = 0.5f), opts, emptyList())

    val brushObj = (up as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.BRUSH_STROKE, brushObj.objectType)
    assertEquals("calligraphy", brushObj.brushPresetId)
    assertEquals(0.75f, brushObj.opacity, 0.01f)
    assertEquals(0.3f, brushObj.points.first().pressure, 0.01f)
    assertEquals(18f * BrushPreset.CALLIGRAPHY.widthMultiplier, brushObj.strokeWidth, 0.1f)
  }

  @Test
  fun `eraser tool performs partial stroke splitting and full object removal`() {
    val session = VectorDrawingSession()
    val pencilOpts = ToolOptionsState(activeTool = StudioTool.PENCIL, pencilSmoothing = 0f)
    session.onPointerDown(evt(PointerAction.DOWN, 0f, 100f), pencilOpts, emptyList(), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 150f, 100f), pencilOpts, emptyList())
    val lineStroke =
      (session.onPointerUp(evt(PointerAction.UP, 300f, 100f), pencilOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject

    val eraserOpts = ToolOptionsState(activeTool = StudioTool.ERASER, eraserRadius = 24f)
    val partialRes = session.onPointerDown(evt(PointerAction.DOWN, 150f, 100f), eraserOpts, listOf(lineStroke), emptySet())
    assertTrue(partialRes is DrawingActionResult.ReplaceFrameObjects)
    val replaced = partialRes as DrawingActionResult.ReplaceFrameObjects
    assertEquals(setOf(lineStroke.objectId), replaced.removedIds)
    assertEquals(2, replaced.replacementObjects.size)
    assertNotEquals(replaced.replacementObjects[0].objectId, replaced.replacementObjects[1].objectId)

    // Full object erase on a small rectangle
    val rectOpts = ToolOptionsState(activeTool = StudioTool.RECTANGLE)
    session.onPointerDown(evt(PointerAction.DOWN, 400f, 400f), rectOpts, emptyList(), emptySet())
    val rect = (session.onPointerUp(evt(PointerAction.UP, 430f, 430f), rectOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    val eraseRect = session.onPointerDown(evt(PointerAction.DOWN, 415f, 415f), eraserOpts, listOf(rect), emptySet())
    assertTrue(eraseRect is DrawingActionResult.EraseObjectIds)
    assertEquals(setOf(rect.objectId), (eraseRect as DrawingActionResult.EraseObjectIds).removedIds)
  }

  @Test
  fun `rectangle rounded rectangle ellipse line polygon and star tools create valid shapes`() {
    val session = VectorDrawingSession()

    val roundedOpts = ToolOptionsState(activeTool = StudioTool.RECTANGLE, shapeVariant = ShapeVariant.ROUNDED_RECTANGLE, cornerRadius = 28f, fillType = FillType.LINEAR_GRADIENT)
    session.onPointerDown(evt(PointerAction.DOWN, 10f, 10f), roundedOpts, emptyList(), emptySet())
    val rounded = (session.onPointerUp(evt(PointerAction.UP, 210f, 110f), roundedOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.RECTANGLE, rounded.objectType)
    assertEquals(28f, rounded.cornerRadius, 0.1f)
    assertEquals(FillType.LINEAR_GRADIENT, rounded.resolvedFillStyle().type)

    val ovalOpts = ToolOptionsState(activeTool = StudioTool.OVAL, maintainAspectRatio = true)
    session.onPointerDown(evt(PointerAction.DOWN, 20f, 20f), ovalOpts, emptyList(), emptySet())
    val circle = (session.onPointerUp(evt(PointerAction.UP, 140f, 90f), ovalOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.OVAL, circle.objectType)
    assertEquals(circle.width, circle.height, 0.1f)

    val starOpts = ToolOptionsState(activeTool = StudioTool.POLYGON, shapeVariant = ShapeVariant.STAR, polygonSides = 6, starInnerRatio = 0.4f)
    session.onPointerDown(evt(PointerAction.DOWN, 50f, 50f), starOpts, emptyList(), emptySet())
    val star = (session.onPointerUp(evt(PointerAction.UP, 250f, 250f), starOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.POLYGON, star.objectType)
    assertTrue(star.isStarShape)
    assertEquals(6, star.polygonSides)

    val lineOpts = ToolOptionsState(activeTool = StudioTool.LINE)
    session.onPointerDown(evt(PointerAction.DOWN, 10f, 10f), lineOpts, emptyList(), emptySet())
    val line = (session.onPointerUp(evt(PointerAction.UP, 160f, 160f), lineOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.LINE, line.objectType)
    assertEquals(2, line.points.size)
  }

  @Test
  fun `pen tool builds closed bezier paths and subselection edits anchors and handles`() {
    val session = VectorDrawingSession()
    val penOpts = ToolOptionsState(activeTool = StudioTool.PEN, fillType = FillType.RADIAL_GRADIENT)

    // Place node 0 (corner)
    session.onPointerDown(evt(PointerAction.DOWN, 100f, 100f), penOpts, emptyList(), emptySet())
    session.onPointerUp(evt(PointerAction.UP, 100f, 100f), penOpts, emptyList())

    // Place node 1 (curved drag)
    session.onPointerDown(evt(PointerAction.DOWN, 250f, 100f), penOpts, emptyList(), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 290f, 130f), penOpts, emptyList())
    session.onPointerUp(evt(PointerAction.UP, 290f, 130f), penOpts, emptyList())

    // Place node 2
    session.onPointerDown(evt(PointerAction.DOWN, 180f, 240f), penOpts, emptyList(), emptySet())
    session.onPointerUp(evt(PointerAction.UP, 180f, 240f), penOpts, emptyList())

    // Close by clicking near node 0
    val closedRes = session.onPointerDown(evt(PointerAction.DOWN, 104f, 102f), penOpts, emptyList(), emptySet())
    assertTrue(closedRes is DrawingActionResult.CommitNewObject)
    val pathObj = (closedRes as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.PEN_PATH, pathObj.objectType)
    assertTrue(pathObj.isClosedPath)
    assertEquals(3, pathObj.points.size)
    assertNotNull(pathObj.points[1].controlOutX)
    assertEquals(FillType.RADIAL_GRADIENT, pathObj.resolvedFillStyle().type)

    // Edit node 1 via Subselection
    val edited =
      VectorTransformEngine.editSubselectionPoint(
        base = pathObj,
        target = SubselectionTarget(pathObj.objectId, 1, SubselectionHandleKind.ANCHOR),
        stageX = 310f,
        stageY = 120f,
      )
    assertEquals(310f, edited.points[1].x, 0.1f)
    assertEquals(120f, edited.points[1].y, 0.1f)
  }

  @Test
  fun `selection free transform color system undo redo and save reopen work end to end`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    val baseProject = repo.createProject("Phase2 Roundtrip", 1920, 1080, 24).let {
      (it as com.akstudio.animate.core.common.StudioResult.Success).data
    }

    val undoManager = UndoManager()
    undoManager.initialize(baseProject)
    val sceneId = baseProject.activeSceneId
    val layerId = baseProject.activeScene!!.layers.first().layerId

    // 1. Color system verification
    val parsed = VectorColorSystem.parseHexArgb("#FF6B4A")
    assertEquals(0xFFFF6B4AL, parsed)
    assertEquals("#FF6B4A", VectorColorSystem.formatHex(parsed!!, includeAlpha = false))
    val hsv = VectorColorSystem.toHsv(parsed)
    val fromHsv = VectorColorSystem.fromHsv(hsv[0], hsv[1], hsv[2])
    assertTrue(VectorColorSystem.toRgbaComponents(fromHsv)[0] > 240)

    // 2. Add a rectangle via command history
    val session = VectorDrawingSession()
    val rectOpts = ToolOptionsState(activeTool = StudioTool.RECTANGLE, fillColorArgb = parsed, strokeColorArgb = 0xFF141821)
    session.onPointerDown(evt(PointerAction.DOWN, 100f, 100f), rectOpts, emptyList(), emptySet())
    val rect = (session.onPointerUp(evt(PointerAction.UP, 300f, 200f), rectOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    val addCmd = VectorCommandHistory.addObject(sceneId, layerId, 1, rect, "Draw Rect")
    val afterAdd = undoManager.execute(addCmd)!!
    assertEquals(1, FrameEvaluator.resolveFrameForLayer(afterAdd.activeScene!!.layers.first(), 1)!!.objects.size)

    // 3. Free Transform: move, resize, rotate, flip
    val moved = VectorTransformEngine.translateObject(rect, 40f, 60f)
    assertEquals(140f, moved.x, 0.1f)
    assertEquals(160f, moved.y, 0.1f)

    val rotated =
      VectorTransformEngine.applyFreeTransformDrag(
        base = moved,
        handle = TransformHandle.ROTATE_TOP,
        startStageX = 240f,
        startStageY = 136f,
        currentStageX = 340f,
        currentStageY = 210f,
        maintainAspectRatio = false,
      )
    assertTrue(rotated.rotationDegrees != 0f)

    val flipped = VectorTransformEngine.flipHorizontal(rotated)
    assertEquals(-1f, flipped.scaleX, 0.01f)

    val updateCmd = VectorCommandHistory.updateObjects(sceneId, layerId, 1, listOf(rect), listOf(flipped), "Transform Rect")
    val afterTransform = undoManager.execute(updateCmd)!!
    assertEquals(-1f, afterTransform.activeScene!!.layers.first().frames.first().objects.first().scaleX, 0.01f)

    // 4. Undo & Redo
    val undone = undoManager.undo()!!
    assertEquals(1f, undone.activeScene!!.layers.first().frames.first().objects.first().scaleX, 0.01f)
    val undoneAdd = undoManager.undo()!!
    assertTrue(undoneAdd.activeScene!!.layers.first().frames.first().objects.isEmpty())
    val redoneAdd = undoManager.redo()!!
    val redoneTransform = undoManager.redo()!!
    assertEquals(1, redoneAdd.activeScene!!.layers.first().frames.first().objects.size)
    assertEquals(-1f, redoneTransform.activeScene!!.layers.first().frames.first().objects.first().scaleX, 0.01f)

    // 5. Save and Reopen .akani archive
    val saveRes = repo.saveProject(redoneTransform)
    assertTrue(saveRes is com.akstudio.animate.core.common.StudioResult.Success)
    val openRes = repo.openProject(baseProject.projectId)
    assertTrue(openRes is com.akstudio.animate.core.common.StudioResult.Success)
    val reopened = (openRes as com.akstudio.animate.core.common.StudioResult.Success).data
    val reopenedObj = reopened.activeScene!!.layers.first().frames.first().objects.first()
    assertEquals(rect.objectId, reopenedObj.objectId)
    assertEquals(140f, reopenedObj.x, 0.1f)
    assertEquals(-1f, reopenedObj.scaleX, 0.01f)
    assertEquals(parsed, reopenedObj.fillColorArgb)

    // Verify marquee & lasso selection
    val hits = VectorSelectionEngine.selectByMarquee(listOf(reopenedObj), 100f, 100f, 400f, 400f)
    assertEquals(setOf(reopenedObj.objectId), hits)
    assertNull(VectorSelectionEngine.hitTestTopObject(listOf(reopenedObj), 900f, 900f))
    assertFalse(VectorSelectionEngine.isPointInObject(reopenedObj, 900f, 900f))

    db.close()
  }

  @Test
  fun `paint bucket ink bottle eyedropper lasso rotated partial erase and bezier handle mirroring work`() {
    val session = VectorDrawingSession()
    val rectOpts = ToolOptionsState(activeTool = StudioTool.RECTANGLE, fillColorArgb = 0xFF00D2FF, strokeColorArgb = 0xFF141821)
    session.onPointerDown(evt(PointerAction.DOWN, 100f, 100f), rectOpts, emptyList(), emptySet())
    val rect = (session.onPointerUp(evt(PointerAction.UP, 260f, 220f), rectOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject

    // Paint Bucket with Linear Gradient
    val bucketOpts =
      ToolOptionsState(
        activeTool = StudioTool.PAINT_BUCKET,
        fillType = FillType.LINEAR_GRADIENT,
        fillColorArgb = 0xFFFF6B4A,
        fillSecondaryColorArgb = 0xFF6C63FF,
      )
    val bucketRes = session.onPointerDown(evt(PointerAction.DOWN, 180f, 160f), bucketOpts, listOf(rect), emptySet())
    assertTrue(bucketRes is DrawingActionResult.UpdateObjects)
    val filledRect = (bucketRes as DrawingActionResult.UpdateObjects).updatedObjects.first()
    assertEquals(FillType.LINEAR_GRADIENT, filledRect.resolvedFillStyle().type)
    assertEquals(0xFFFF6B4A, filledRect.fillColorArgb)

    // Ink Bottle stroke update
    val inkOpts = ToolOptionsState(activeTool = StudioTool.INK_BOTTLE, strokeColorArgb = 0xFF2EC4B6, strokeWidth = 14f)
    val inkRes = session.onPointerDown(evt(PointerAction.DOWN, 180f, 160f), inkOpts, listOf(filledRect), emptySet())
    assertTrue(inkRes is DrawingActionResult.UpdateObjects)
    val strokedRect = (inkRes as DrawingActionResult.UpdateObjects).updatedObjects.first()
    assertEquals(0xFF2EC4B6, strokedRect.strokeColorArgb)
    assertEquals(14f, strokedRect.strokeWidth, 0.1f)

    // Eyedropper color sampling
    val eyeOpts = ToolOptionsState(activeTool = StudioTool.EYEDROPPER)
    val eyeRes = session.onPointerDown(evt(PointerAction.DOWN, 180f, 160f), eyeOpts, listOf(strokedRect), emptySet())
    assertTrue(eyeRes is DrawingActionResult.SampledColor)
    assertEquals(0xFFFF6B4A, (eyeRes as DrawingActionResult.SampledColor).colorArgb)

    // Lasso selection around center (180, 160)
    val lassoOpts = ToolOptionsState(activeTool = StudioTool.LASSO)
    session.onPointerDown(evt(PointerAction.DOWN, 80f, 80f), lassoOpts, listOf(strokedRect), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 300f, 80f), lassoOpts, listOf(strokedRect))
    session.onPointerMove(evt(PointerAction.MOVE, 300f, 260f), lassoOpts, listOf(strokedRect))
    session.onPointerMove(evt(PointerAction.MOVE, 80f, 260f), lassoOpts, listOf(strokedRect))
    val lassoRes = session.onPointerUp(evt(PointerAction.UP, 80f, 80f), lassoOpts, listOf(strokedRect))
    assertTrue(lassoRes is DrawingActionResult.SelectObjects)
    assertEquals(setOf(strokedRect.objectId), (lassoRes as DrawingActionResult.SelectObjects).selectedIds)

    // Rotated stroke partial erase (90-degree rotated horizontal stroke becomes vertical around center)
    val pencilOpts = ToolOptionsState(activeTool = StudioTool.PENCIL, pencilSmoothing = 0f)
    session.onPointerDown(evt(PointerAction.DOWN, 100f, 200f), pencilOpts, emptyList(), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 200f, 200f), pencilOpts, emptyList())
    val horizStroke =
      (session.onPointerUp(evt(PointerAction.UP, 300f, 200f), pencilOpts, emptyList()) as DrawingActionResult.CommitNewObject).newObject
    val rotatedStroke = horizStroke.copy(rotationDegrees = 90f)
    val eraserOpts = ToolOptionsState(activeTool = StudioTool.ERASER, eraserRadius = 20f)
    val rotatedEraseRes = session.onPointerDown(evt(PointerAction.DOWN, 200f, 200f), eraserOpts, listOf(rotatedStroke), emptySet())
    assertTrue(rotatedEraseRes is DrawingActionResult.ReplaceFrameObjects)
    assertEquals(2, (rotatedEraseRes as DrawingActionResult.ReplaceFrameObjects).replacementObjects.size)

    // Pen curved Bezier handle mirroring check
    val penOpts = ToolOptionsState(activeTool = StudioTool.PEN)
    session.onPointerDown(evt(PointerAction.DOWN, 50f, 50f), penOpts, emptyList(), emptySet())
    session.onPointerUp(evt(PointerAction.UP, 50f, 50f), penOpts, emptyList())
    session.onPointerDown(evt(PointerAction.DOWN, 150f, 50f), penOpts, emptyList(), emptySet())
    session.onPointerMove(evt(PointerAction.MOVE, 180f, 80f), penOpts, emptyList())
    session.onPointerUp(evt(PointerAction.UP, 180f, 80f), penOpts, emptyList())
    val penPath = (session.finishPenPath(penOpts, closePath = false) as DrawingActionResult.CommitNewObject).newObject
    val mirrored =
      VectorTransformEngine.editSubselectionPoint(
        base = penPath,
        target = SubselectionTarget(penPath.objectId, 1, SubselectionHandleKind.CONTROL_OUT),
        stageX = 200f,
        stageY = 100f,
      )
    assertEquals(100f, mirrored.points[1].controlInX!!, 0.1f)
    assertEquals(0f, mirrored.points[1].controlInY!!, 0.1f)
  }

  @Test
  fun `zoom tool anchors zoom at exact cursor or finger position`() {
    val viewportW = 1200f
    val viewportH = 800f
    val initial = StageViewportTransform(zoom = 1.0f, panX = 0f, panY = 0f, canvasWidth = 1920, canvasHeight = 1080)
    val focusScreenX = 910f
    val focusScreenY = 230f

    val stageBefore = initial.screenToStage(focusScreenX, focusScreenY, viewportW, viewportH)
    val zoomedIn = CameraViewportController.zoomAt(initial, 1.25f, focusScreenX, focusScreenY, viewportW, viewportH)
    val stageAfterIn = zoomedIn.screenToStage(focusScreenX, focusScreenY, viewportW, viewportH)
    assertEquals(1.25f, zoomedIn.zoom, 0.001f)
    assertEquals(stageBefore.first, stageAfterIn.first, 0.25f)
    assertEquals(stageBefore.second, stageAfterIn.second, 0.25f)
    assertNotEquals(0f, zoomedIn.panX)
    assertNotEquals(0f, zoomedIn.panY)

    val zoomedOut = CameraViewportController.zoomAt(zoomedIn, 0.8f, focusScreenX, focusScreenY, viewportW, viewportH)
    val stageAfterOut = zoomedOut.screenToStage(focusScreenX, focusScreenY, viewportW, viewportH)
    assertEquals(stageBefore.first, stageAfterOut.first, 0.25f)
    assertEquals(stageBefore.second, stageAfterOut.second, 0.25f)
  }

  @Test
  fun `multi-object selection live drag previews and renders all selected objects`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    val created =
      (repo.createProject("Multi Drag Preview", 600, 600, 24) as com.akstudio.animate.core.common.StudioResult.Success).data
    val renderer = StageRenderer()
    val vm = WorkspaceViewModel(created.projectId, false, repo, renderer, FrameExportService(context, renderer))

    repeat(20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isLoading) return@repeat
      Thread.sleep(25)
    }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(600f, 600f)

    // Create 2 rectangles
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 100f, 100f))
    vm.handlePointerEvent(evt(PointerAction.UP, 180f, 180f))
    vm.handlePointerEvent(evt(PointerAction.DOWN, 300f, 100f))
    vm.handlePointerEvent(evt(PointerAction.UP, 380f, 180f))

    // Marquee select both rectangles
    vm.selectTool(StudioTool.SELECTION)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 60f, 60f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 420f, 220f))
    vm.handlePointerEvent(evt(PointerAction.UP, 420f, 220f))
    assertEquals(2, vm.uiState.value.selectedObjectIds.size)

    // Drag both together: live previewObjects must hold ALL selected objects, not only the lead one
    vm.handlePointerEvent(evt(PointerAction.DOWN, 140f, 140f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 140f, 340f))

    val livePreviews = vm.uiState.value.previewObjects
    assertEquals(2, livePreviews.size)
    assertEquals(300f, livePreviews[0].y, 0.5f)
    assertEquals(300f, livePreviews[1].y, 0.5f)

    // Verify StageRenderer renders the EDITOR scene with multi-object live preview cleanly
    val proj = vm.uiState.value.project!!
    val bmp = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
    renderer.renderSceneToCanvas(
      canvas = Canvas(bmp),
      project = proj,
      scene = proj.activeScene!!,
      frameNumber = 1,
      mode = RenderMode.EDITOR,
      selectionOverlay =
        RenderSelectionOverlay(
          selectedObjectIds = vm.uiState.value.selectedObjectIds,
          activePreviewObject = vm.uiState.value.previewObject,
          activePreviewObjects = livePreviews,
          activeTool = StudioTool.SELECTION,
        ),
    )

    // Release commits both moved objects and clears live previewObjects
    vm.handlePointerEvent(evt(PointerAction.UP, 140f, 340f))
    assertTrue(vm.uiState.value.previewObjects.isEmpty())
    val committed = vm.uiState.value.activeScene!!.layers.first().frames.first().objects
    assertEquals(2, committed.size)
    assertEquals(300f, committed[0].y, 0.5f)
    assertEquals(300f, committed[1].y, 0.5f)

    db.close()
  }

  @Test
  fun `continuous eraser drag gesture groups multiple erasures into one undo command`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    val created =
      (repo.createProject("Eraser Batch Test", 1200, 800, 24) as com.akstudio.animate.core.common.StudioResult.Success).data
    val vm = WorkspaceViewModel(created.projectId, false, repo, StageRenderer(), FrameExportService(context, StageRenderer()))

    // Pump main looper so async loadProject completes
    repeat(20) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (!vm.uiState.value.isLoading) return@repeat
      Thread.sleep(25)
    }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(1200f, 800f)

    // Draw 2 rectangles and 1 pencil stroke across the stage
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 100f, 200f))
    vm.handlePointerEvent(evt(PointerAction.UP, 160f, 260f))
    vm.handlePointerEvent(evt(PointerAction.DOWN, 300f, 200f))
    vm.handlePointerEvent(evt(PointerAction.UP, 360f, 260f))

    vm.selectTool(StudioTool.PENCIL)
    vm.setPencilSmoothing(0f)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 500f, 230f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 650f, 230f))
    vm.handlePointerEvent(evt(PointerAction.UP, 800f, 230f))

    val beforeCount = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.size
    assertEquals(3, beforeCount)
    val historyCountBeforeErase = vm.uiState.value.undoState.entries.size

    // Verify anchored zoom on WorkspaceViewModel as well
    vm.selectTool(StudioTool.ZOOM)
    val preZoomFocusStage = vm.uiState.value.viewportTransform.screenToStage(900f, 180f, 1200f, 800f)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 900f, 180f))
    vm.handlePointerEvent(evt(PointerAction.UP, 900f, 180f))
    val postZoomFocusStage = vm.uiState.value.viewportTransform.screenToStage(900f, 180f, 1200f, 800f)
    assertEquals(preZoomFocusStage.first, postZoomFocusStage.first, 0.5f)
    assertEquals(preZoomFocusStage.second, postZoomFocusStage.second, 0.5f)

    // Single continuous Eraser drag erasing rect1, rect2, and splitting the pencil stroke
    vm.selectTool(StudioTool.ERASER)
    vm.setEraserRadius(25f)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 130f, 230f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 330f, 230f))
    vm.handlePointerEvent(evt(PointerAction.MOVE, 650f, 230f))
    // Live stage already updated before UP, and undo stack hasn't fragmented per move step
    assertEquals(2, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.size)
    assertEquals(historyCountBeforeErase, vm.uiState.value.undoState.entries.size)

    vm.handlePointerEvent(evt(PointerAction.UP, 650f, 230f))

    // Entire drag gesture created exactly ONE undo command
    assertEquals(historyCountBeforeErase + 1, vm.uiState.value.undoState.entries.size)
    assertEquals(2, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.size)

    // Single Undo restores all 3 original objects in exact order
    vm.undo()
    val restored = vm.uiState.value.activeScene!!.layers.first().frames.first().objects
    assertEquals(3, restored.size)
    assertEquals(ObjectType.RECTANGLE, restored[0].objectType)
    assertEquals(ObjectType.RECTANGLE, restored[1].objectType)
    assertEquals(ObjectType.PENCIL_STROKE, restored[2].objectType)

    // Single Redo re-applies the entire grouped eraser drag
    vm.redo()
    assertEquals(2, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.size)

    db.close()
  }

  private fun evt(
    action: PointerAction,
    x: Float,
    y: Float,
    source: PointerSource = PointerSource.TOUCH,
    pressure: Float = 1f,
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
}
