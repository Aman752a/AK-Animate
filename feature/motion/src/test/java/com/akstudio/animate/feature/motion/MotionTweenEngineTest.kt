package com.akstudio.animate.feature.motion

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.MotionTrackProperty
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenPropertyKeyframe
import com.akstudio.animate.core.model.TweenPropertyTrack
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.rendering.EasingEvaluator
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.MotionPathEvaluator
import com.akstudio.animate.core.rendering.ShapeMorphEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTweenEngineTest {

  private fun sampleRect(id: String, x: Float, y: Float, w: Float = 100f, h: Float = 80f, fill: Long = 0xFFE63946) =
    AnimationObject(
      objectId = id,
      name = "Rect",
      objectType = ObjectType.RECTANGLE,
      x = x,
      y = y,
      width = w,
      height = h,
      fillColorArgb = fill,
      strokeColorArgb = 0xFF141821,
      strokeWidth = 3f,
    )

  @Test
  fun `all 8 easing curves satisfy boundary invariants and custom bezier curve differs from linear`() {
    EasingType.entries.forEach { easing ->
      val start = EasingEvaluator.evaluate(0f, easing, 0.2f, 0.9f, 0.8f, 0.1f)
      val end = EasingEvaluator.evaluate(1f, easing, 0.2f, 0.9f, 0.8f, 0.1f)
      assertEquals("Start for $easing", 0f, start, 0.005f)
      assertEquals("End for $easing", 1f, end, 0.005f)
    }

    val easeInMid = EasingEvaluator.evaluate(0.5f, EasingType.EASE_IN)
    val easeOutMid = EasingEvaluator.evaluate(0.5f, EasingType.EASE_OUT)
    val customMid = EasingEvaluator.evaluate(0.5f, EasingType.CUBIC_BEZIER, 0.15f, 0.9f, 0.25f, 1.0f)
    assertTrue(easeInMid < 0.5f)
    assertTrue(easeOutMid > 0.5f)
    assertTrue(customMid > 0.65f)
    assertTrue(EasingEvaluator.evaluate(0.7f, EasingType.BACK) > 1.0f)
  }

  @Test
  fun `property tracks support normalized timing windows and intermediate keyframes`() {
    val track =
      TweenPropertyTrack(
        property = MotionTrackProperty.OPACITY,
        easingType = EasingType.LINEAR,
        startNormalizedTime = 0.25f,
        endNormalizedTime = 0.75f,
        keyframes = listOf(TweenPropertyKeyframe(0.5f, 0.9f)),
      )
    assertEquals(0f, EasingEvaluator.evaluateTrackProgress(0.1f, track, EasingType.LINEAR, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
    assertEquals(0f, EasingEvaluator.evaluateTrackProgress(0.25f, track, EasingType.LINEAR, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
    assertEquals(0.45f, EasingEvaluator.evaluateTrackProgress(0.375f, track, EasingType.LINEAR, 0.25f, 0.1f, 0.25f, 1f), 0.01f)
    assertEquals(0.9f, EasingEvaluator.evaluateTrackProgress(0.5f, track, EasingType.LINEAR, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
    assertEquals(1f, EasingEvaluator.evaluateTrackProgress(0.85f, track, EasingType.LINEAR, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
  }

  @Test
  fun `motion path evaluates straight curved and bezier modes with orient to path tangent`() {
    val straight = MotionPathEvaluator.createDefaultPath(MotionPathMode.STRAIGHT, 0f, 0f, 200f, 100f, orientToPath = true)
    val sMid = MotionPathEvaluator.evaluate(straight, 0.5f)!!
    assertEquals(100f, sMid.x, 0.5f)
    assertEquals(50f, sMid.y, 0.5f)
    assertTrue(sMid.tangentAngleDegrees > 20f && sMid.tangentAngleDegrees < 35f)

    val curved = MotionPathEvaluator.convertMode(straight, MotionPathMode.CURVED, 0f, 0f, 200f, 100f)
    assertEquals(3, curved.points.size)
    val cMid = MotionPathEvaluator.evaluate(curved, 0.5f)!!
    assertNotEquals(50f, cMid.y, 5f)

    val bezier = MotionPathEvaluator.convertMode(straight, MotionPathMode.BEZIER, 0f, 0f, 200f, 100f)
    assertEquals(2, bezier.points.size)
    assertNotNull(bezier.points.first().controlOutX)
    assertNotNull(bezier.points.last().controlInX)
    val bMid = MotionPathEvaluator.evaluate(bezier, 0.5f)!!
    assertEquals(100f, bMid.x, 10f)
    assertEquals(9, MotionPathEvaluator.samplePreview(bezier, 8).size)
  }

  @Test
  fun `shape morph evaluator interpolates geometry and colors and flags incompatible targets safely`() {
    val startRect = sampleRect("s1", 40f, 40f, 100f, 80f, fill = 0xFFFF0000)
    val endPoly =
      AnimationObject(
        objectId = "e1",
        name = "Pentagon",
        objectType = ObjectType.POLYGON,
        x = 200f,
        y = 120f,
        width = 160f,
        height = 160f,
        polygonSides = 5,
        fillColorArgb = 0xFF0000FF,
        strokeColorArgb = 0xFF00FF00,
        strokeWidth = 9f,
      )
    val compat = ShapeMorphEvaluator.analyzeCompatibility(listOf(startRect), listOf(endPoly))
    assertTrue(compat.isCompatible)

    val (morphed, morphedCompat) = ShapeMorphEvaluator.interpolateShapeObjects(listOf(startRect), listOf(endPoly), 0.5f)
    assertTrue(morphedCompat.isCompatible)
    assertEquals(1, morphed.size)
    assertEquals(ObjectType.PEN_PATH, morphed.first().objectType)
    assertTrue(morphed.first().isClosedPath)
    assertTrue(morphed.first().points.size >= 16)
    assertEquals(6f, morphed.first().strokeWidth, 0.2f)
    assertNotEquals(startRect.fillColorArgb, morphed.first().fillColorArgb)

    // Incompatible: Text vs Rectangle must report non-compatible and perform safe crossfade fallback
    val textObj =
      AnimationObject(
        objectId = "txt1",
        name = "Title",
        objectType = ObjectType.TEXT,
        x = 100f,
        y = 100f,
        textContent = "Hello",
      )
    val incompat = ShapeMorphEvaluator.analyzeCompatibility(listOf(startRect), listOf(textObj))
    assertFalse(incompat.isCompatible)
    assertNotNull(incompat.reason)
    val (fallbackLate, fallbackCompat) = ShapeMorphEvaluator.interpolateShapeObjects(listOf(startRect), listOf(textObj), 0.75f)
    assertFalse(fallbackCompat.isCompatible)
    assertEquals(1, fallbackLate.size)
    assertEquals(0.5f, fallbackLate.first().opacity, 0.05f)
  }

  @Test
  fun `tween controller supports multi-object motion tween and syncs keyframe edits`() {
    val a = sampleRect("a", 50f, 50f)
    val b = sampleRect("b", 180f, 140f)
    val layer =
      AnimationLayer(
        layerId = "l1",
        layerName = "Layer 1",
        frames = listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, objects = listOf(a, b))),
      )
    val scene = Scene(sceneId = "s1", sceneName = "Scene 1", layers = listOf(layer), totalFrames = 40)

    val created = TweenController.createMotionTween(scene, "l1", 1, requestedEndFrame = 11, easingType = EasingType.LINEAR)
    assertEquals(1, created.startFrame)
    assertEquals(11, created.endFrame)

    val animatedLayer = created.scene.layers.first()
    val mid = FrameEvaluator.resolveFrameForLayer(animatedLayer, 6)!!
    assertEquals(2, mid.objects.size)
    assertTrue(mid.objects[0].x > 50f)
    assertTrue(mid.objects[1].x > 180f)

    // Edit end keyframe object directly and verify sync updates TweenData & motion path endpoint
    val editedLayers =
      created.scene.layers.map { l ->
        l.copy(
          frames =
            l.frames.map { f ->
              if (f.frameNumber == 11) {
                f.copy(objects = f.objects.mapIndexed { i, o -> if (i == 0) o.copy(x = 500f, y = 300f, rotationDegrees = 180f) else o })
              } else {
                f
              }
            },
        )
      }
    val synced = TweenController.syncKeyframeEditIntoTweens(created.scene.copy(layers = editedLayers), "l1", 11)
    val syncedTw = synced.layers.first().frames.first { it.frameNumber == 1 }.tweenData!!
    assertEquals(500f, syncedTw.endX, 0.1f)
    assertEquals(300f, syncedTw.endY, 0.1f)
    assertEquals(180f, syncedTw.endRotation, 0.1f)
    assertEquals(TweenType.MOTION, syncedTw.tweenType)
  }
}
