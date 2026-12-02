package com.akstudio.animate.feature.timeline

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.ProjectFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineEngineTest {

  @Test
  fun `insertFrame shifts downstream keyframes and extends span`() {
    val proj = ProjectFactory.createNewProject("Insert Frame")
    var scene = proj.activeScene!!
    val layerId = scene.layers.first().layerId
    val rect = AnimationObject(objectId = "obj_1", objectType = ObjectType.RECTANGLE, x = 10f, y = 10f, width = 80f, height = 80f)
    scene =
      scene.copy(
        layers =
          listOf(
            scene.layers.first().copy(
              frames =
                listOf(
                  AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, objects = listOf(rect)),
                  AnimationFrame(frameNumber = 5, frameType = FrameType.BLANK_KEYFRAME),
                ),
            ),
          ),
      )

    scene = TimelineController.insertFrame(scene, layerId, frameNumber = 2, count = 3)
    val layer = scene.layers.first()
    assertEquals(listOf(1, 8), layer.frames.map { it.frameNumber })
    assertEquals(FrameCellKind.EXTENDED_CONTENT, TimelineController.resolveKeyframeStateAt(layer, 7))
    assertEquals(FrameCellKind.BLANK_KEYFRAME, TimelineController.resolveKeyframeStateAt(layer, 8))
  }

  @Test
  fun `playback controller advances frames accurately across supported FPS and handles pause stop and loop`() {
    var fakeNano = 0L
    val recorded = mutableListOf<Pair<Int, Boolean>>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val controller =
      PlaybackController(
        scope = scope,
        nanoTimeProvider = { fakeNano },
        onFrameChanged = { frame, playing -> recorded.add(frame to playing) },
      )

    assertEquals(listOf(12, 15, 24, 25, 30, 60), SupportedFpsPresets.all)

    controller.play(totalFrames = 5, fps = 24, startFromFrame = 1, isLooping = true)
    assertTrue(controller.state.value.isPlaying)
    assertEquals(1, controller.state.value.currentFrame)

    controller.advanceBySteps(3)
    assertEquals(4, controller.state.value.currentFrame)

    // Loop past frame 5 wraps to frame 2 on +3 steps (4 + 3 = 7 -> wrapped = 2)
    controller.advanceBySteps(3)
    assertEquals(2, controller.state.value.currentFrame)

    // Pause holds current frame
    val pausedFrame = controller.pause()
    assertEquals(2, pausedFrame)
    assertFalse(controller.state.value.isPlaying)

    // Stop resets playhead to frame 1
    controller.play(totalFrames = 5, fps = 60, startFromFrame = 3, isLooping = false)
    val stoppedFrame = controller.stop()
    assertEquals(1, stoppedFrame)
    assertFalse(controller.state.value.isPlaying)

    // Non-looping playback stops at last frame
    controller.play(totalFrames = 4, fps = 15, startFromFrame = 2, isLooping = false)
    controller.advanceBySteps(5)
    assertFalse(controller.state.value.isPlaying)
    assertEquals(4, controller.state.value.currentFrame)

    controller.dispose()
  }

  @Test
  fun `timeline renderer computes virtualized visible ranges and zoom ruler ticks`() {
    val zoomOut = TimelineZoomConfig(zoomLevel = 0.6f)
    val zoomIn = TimelineZoomConfig(zoomLevel = 1.8f)
    assertEquals(10, TimelineRenderer.computeRulerStep(zoomOut.clampedZoom))
    assertEquals(1, TimelineRenderer.computeRulerStep(zoomIn.clampedZoom))
    assertTrue(zoomIn.cellWidthDp > zoomOut.cellWidthDp)

    val visible = TimelineRenderer.computeVisibleFrameRange(firstVisibleIndex = 40, visibleItemCount = 20, totalFrames = 1200)
    assertTrue(visible.first >= 1)
    assertTrue(visible.last <= 1200)
    assertTrue(visible.count() < 50)

    val ticks = TimelineRenderer.buildRulerTicks(1..15, currentFrame = 5, zoomConfig = TimelineZoomConfig(1.0f))
    assertEquals(15, ticks.size)
    assertTrue(ticks[0].isMajor)
    assertTrue(ticks[4].isMajor)
    assertTrue(ticks[4].isPlayhead)
    assertNotEquals(true, ticks[2].isMajor)
  }
}
