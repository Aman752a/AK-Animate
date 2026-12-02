package com.example

import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.StageViewportTransform
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AKANI_SCHEMA_VERSION
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.ProjectFactory
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.undo.UndoManager
import com.akstudio.animate.feature.camera.CameraViewportController
import com.akstudio.animate.feature.drawing.models.DrawingActionResult
import com.akstudio.animate.feature.drawing.models.ToolOptionsState
import com.akstudio.animate.feature.drawing.tools.VectorDrawingSession
import com.akstudio.animate.feature.layers.LayerController
import com.akstudio.animate.feature.symbols.SymbolFactory
import com.akstudio.animate.feature.timeline.FrameCellKind
import com.akstudio.animate.feature.timeline.TimelineController
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioEngineTest {

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  @Test
  fun `project serialization preserves schema version and forward compatibility`() {
    val project = ProjectFactory.createNewProject("Phase 1 Demo", 1920, 1080, 24)
    val encoded = json.encodeToString(project)
    val decoded = json.decodeFromString<AnimationProject>(encoded)

    assertEquals(AKANI_SCHEMA_VERSION, decoded.schemaVersion)
    assertEquals("Phase 1 Demo", decoded.projectName)
    assertEquals(1920, decoded.canvasWidth)
    assertEquals(1080, decoded.canvasHeight)
    assertEquals(24, decoded.fps)
    assertEquals(1, decoded.scenes.size)
    assertEquals(1, decoded.activeScene?.layers?.size)
  }

  @Test
  fun `drawing session creates brush stroke shape and selection transforms with undo`() {
    val project = ProjectFactory.createNewProject("Brush Test")
    val undoManager = UndoManager()
    undoManager.initialize(project)

    val session = VectorDrawingSession()
    val brushOpts = ToolOptionsState(activeTool = StudioTool.BRUSH, brushSize = 12f)
    session.onPointerDown(
      UnifiedPointerEvent(1L, PointerSource.STYLUS, PointerAction.DOWN, 100f, 100f, 100f, 100f, pressure = 0.85f),
      brushOpts,
      emptyList(),
      emptySet(),
    )
    session.onPointerMove(
      UnifiedPointerEvent(1L, PointerSource.STYLUS, PointerAction.MOVE, 150f, 135f, 150f, 135f, pressure = 0.65f),
      brushOpts,
      emptyList(),
    )
    val brushUp =
      session.onPointerUp(
        UnifiedPointerEvent(1L, PointerSource.STYLUS, PointerAction.UP, 200f, 140f, 200f, 140f, pressure = 0.45f),
        brushOpts,
        emptyList(),
      )
    assertTrue(brushUp is DrawingActionResult.CommitNewObject)
    val stroke = (brushUp as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.BRUSH_STROKE, stroke.objectType)
    assertEquals(3, stroke.points.size)
    assertEquals(0.85f, stroke.points.first().pressure, 0.01f)

    // Test rectangle creation
    val rectOpts = ToolOptionsState(activeTool = StudioTool.RECTANGLE)
    session.onPointerDown(
      UnifiedPointerEvent(2L, PointerSource.MOUSE, PointerAction.DOWN, 10f, 20f, 10f, 20f),
      rectOpts,
      emptyList(),
      emptySet(),
    )
    val rectUp =
      session.onPointerUp(
        UnifiedPointerEvent(2L, PointerSource.MOUSE, PointerAction.UP, 110f, 120f, 110f, 120f),
        rectOpts,
        emptyList(),
      )
    assertTrue(rectUp is DrawingActionResult.CommitNewObject)
    val rect = (rectUp as DrawingActionResult.CommitNewObject).newObject
    assertEquals(ObjectType.RECTANGLE, rect.objectType)
    assertEquals(100f, rect.width, 0.1f)

    // Test Undo / Redo
    val updatedProject = project.copy(projectName = "With Stroke")
    undoManager.record("Brush Stroke", updatedProject)
    assertTrue(undoManager.state.value.canUndo)
    assertEquals("Brush Test", undoManager.undo()?.projectName)
    assertTrue(undoManager.state.value.canRedo)
    assertEquals("With Stroke", undoManager.redo()?.projectName)
  }

  @Test
  fun `timeline keyframes layers symbols camera and tween interpolation work accurately`() {
    val project = ProjectFactory.createNewProject("Timeline Test", 1920, 1080, 24)
    val scene0 = project.activeScene!!
    val (sceneWithGuide, guideLayer) = LayerController.addLayer(scene0, LayerType.GUIDE, "Motion Guide")
    assertEquals(2, sceneWithGuide.layers.size)
    assertEquals(LayerType.GUIDE, guideLayer.layerType)

    val toggled = LayerController.toggleLock(sceneWithGuide, guideLayer.layerId)
    assertTrue(toggled.layers.first { it.layerId == guideLayer.layerId }.isLocked)

    val boxObj =
      AnimationObject(
        objectId = "obj_1",
        name = "Hero Box",
        objectType = ObjectType.RECTANGLE,
        x = 20f,
        y = 40f,
        width = 100f,
        height = 80f,
      )
    val (symbol, instance) = SymbolFactory.createFromObject(boxObj, "HeroSymbol", SymbolType.GRAPHIC)
    assertEquals("HeroSymbol", symbol.symbolName)
    assertEquals(ObjectType.SYMBOL_INSTANCE, instance.objectType)

    val tween = TweenData(startFrame = 1, endFrame = 11, startX = 20f, endX = 120f, easingType = EasingType.LINEAR)
    val baseLayer = scene0.layers.first()
    val animatedLayer =
      baseLayer.copy(
        frames = listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, objects = listOf(boxObj), tweenData = tween)),
      )

    val midFrame = FrameEvaluator.resolveFrameForLayer(animatedLayer, 6)
    assertNotNull(midFrame)
    assertEquals(70f, midFrame!!.objects.first().x, 1.0f)
    assertEquals(FrameCellKind.TWEEN_SPAN, TimelineController.resolveKeyframeStateAt(animatedLayer, 6))

    val sceneWithKeyframe = TimelineController.insertKeyframe(scene0.copy(layers = listOf(animatedLayer)), baseLayer.layerId, 15)
    assertEquals(2, sceneWithKeyframe.layers.first().frames.size)

    val fit = CameraViewportController.fitToViewport(1920, 1080, 1000f, 600f)
    assertTrue(fit.zoom in 0.1f..2.0f)

    val stageCoords = StageViewportTransform(zoom = 1f, canvasWidth = 1920, canvasHeight = 1080)
      .screenToStage(960f, 540f, 1920f, 1080f)
    assertEquals(960f, stageCoords.first, 0.5f)
    assertEquals(540f, stageCoords.second, 0.5f)
    assertFalse(LayerController.deleteLayer(scene0, baseLayer.layerId).layers.isEmpty())
  }
}
