package com.akstudio.animate.core.rendering

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.GraphicLoopMode
import com.akstudio.animate.core.model.MotionPathData
import com.akstudio.animate.core.model.MotionTrackProperty
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.ProjectOnionSkinSettings
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenPropertyTrack
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.RigTimelineEvaluator
import com.akstudio.animate.feature.rigging.SkinningEngine
import com.akstudio.animate.feature.rigging.WeightOverlayPoint

enum class RenderMode {
  EDITOR,
  STAGE_PREVIEW,
  TIMELINE_THUMBNAIL,
  ONION_SKIN,
  FINAL_EXPORT,
}

data class OnionSkinConfig(
  val enabled: Boolean = false,
  val framesBefore: Int = 2,
  val framesAfter: Int = 2,
  val beforeTintArgb: Long = 0xFF29B6F6,
  val afterTintArgb: Long = 0xFFFF7043,
  val baseOpacity: Float = 0.28f,
) {
  fun toProjectSettings(): ProjectOnionSkinSettings =
    ProjectOnionSkinSettings(
      enabled = enabled,
      framesBefore = framesBefore.coerceIn(0, 10),
      framesAfter = framesAfter.coerceIn(0, 10),
      beforeTintArgb = beforeTintArgb,
      afterTintArgb = afterTintArgb,
      baseOpacity = baseOpacity.coerceIn(0.05f, 0.9f),
    )

  companion object {
    fun fromProjectSettings(settings: ProjectOnionSkinSettings): OnionSkinConfig =
      OnionSkinConfig(
        enabled = settings.enabled,
        framesBefore = settings.framesBefore.coerceIn(0, 10),
        framesAfter = settings.framesAfter.coerceIn(0, 10),
        beforeTintArgb = settings.beforeTintArgb,
        afterTintArgb = settings.afterTintArgb,
        baseOpacity = settings.baseOpacity.coerceIn(0.05f, 0.9f),
      )
  }
}

data class RenderSelectionOverlay(
  val selectedObjectIds: Set<String> = emptySet(),
  val marqueeRect: FloatArray? = null, // [left, top, right, bottom] in stage coords
  val activePreviewObject: AnimationObject? = null,
  val activeTool: StudioTool = StudioTool.SELECTION,
  val selectedNodeIndex: Int? = null,
  val lassoPoints: List<PathPoint> = emptyList(),
  val penRubberBandTo: PathPoint? = null,
  val eraserCursor: PathPoint? = null,
  val eraserRadius: Float = 20f,
  val activePreviewObjects: List<AnimationObject> = emptyList(),
  val activeMotionPath: MotionPathData? = null,
  val motionPathFrameCount: Int = 0,
  val isTweenEditingMode: Boolean = false,
  val movieClipTick: Int = 1,
  val registrationMarkerX: Float? = null,
  val registrationMarkerY: Float? = null,
  val evaluatedRigs: List<EvaluatedRig> = emptyList(),
  val showRigOverlay: Boolean = false,
  val selectedBoneId: String? = null,
  val selectedIkTargetId: String? = null,
  val weightOverlayPoints: List<WeightOverlayPoint> = emptyList(),
  val weightPaintBrushCenter: PathPoint? = null,
  val weightPaintBrushRadius: Float = 60f,
  val timelineTimeMsOverride: Long? = null,
  val transparentBackgroundOverride: Boolean = false,
)

data class RenderViewportOptions(
  val showGrid: Boolean = false,
  val gridSpacingPx: Float = 64f,
  val showCanvasBorder: Boolean = true,
  val showGuideLayers: Boolean = true,
  val onionSkin: OnionSkinConfig = OnionSkinConfig(),
)

object FrameEvaluator {

  fun resolveFrameForLayer(layer: AnimationLayer, frameNumber: Int): AnimationFrame? {
    val frames = layer.frames
    if (frames.isEmpty()) return null
    val ordered = if (isSortedAscending(frames)) frames else frames.sortedBy { it.frameNumber }

    var candidate: AnimationFrame? = null
    for (i in ordered.indices) {
      val frame = ordered[i]
      if (frame.frameNumber <= frameNumber) {
        candidate = frame
      } else {
        break
      }
    }
    if (candidate == null) return null
    if (candidate.frameType == FrameType.BLANK_KEYFRAME && candidate.objects.isEmpty()) {
      return candidate
    }
    val tween = candidate.tweenData
    if (tween != null && frameNumber in tween.startFrame..tween.endFrame && tween.endFrame > tween.startFrame) {
      val rawT = ((frameNumber - tween.startFrame).toFloat() / (tween.endFrame - tween.startFrame).toFloat()).coerceIn(0f, 1f)
      if (tween.tweenType == TweenType.SHAPE) {
        val easedT =
          EasingEvaluator.evaluate(
            rawT = rawT,
            easingType = tween.easingType,
            p1x = tween.customBezierP1X,
            p1y = tween.customBezierP1Y,
            p2x = tween.customBezierP2X,
            p2y = tween.customBezierP2Y,
            customCurvePoints = tween.customCurvePoints,
          )
        val endFrame = findExactFrame(ordered, tween.endFrame)
        val (morphed, _) =
          ShapeMorphEvaluator.interpolateShapeObjects(
            startObjects = candidate.objects,
            endObjects = endFrame?.objects ?: candidate.objects,
            t = easedT,
          )
        return candidate.copy(objects = morphed)
      }

      val interpolated = interpolateMotionOrClassicObjects(candidate.objects, tween, rawT)
      return candidate.copy(objects = interpolated)
    }
    return candidate
  }

  fun evaluateSceneRigsAtFrame(scene: Scene, frameNumber: Int): List<EvaluatedRig> {
    if (scene.rigs.isEmpty()) return emptyList()
    return RigTimelineEvaluator.evaluateAllSceneRigs(scene, frameNumber) { startKf, fNum ->
      val tw = startKf.tweenData ?: return@evaluateAllSceneRigs null
      if (tw.endFrame <= tw.startFrame) return@evaluateAllSceneRigs null
      val rawT = ((fNum - tw.startFrame).toFloat() / (tw.endFrame - tw.startFrame).toFloat()).coerceIn(0f, 1f)
      EasingEvaluator.evaluate(
        rawT = rawT,
        easingType = tw.easingType,
        p1x = tw.customBezierP1X,
        p1y = tw.customBezierP1Y,
        p2x = tw.customBezierP2X,
        p2y = tw.customBezierP2Y,
        customCurvePoints = tw.customCurvePoints,
      )
    }
  }

  fun resolveSceneObjects(scene: Scene, frameNumber: Int): Map<String, AnimationFrame?> {
    val evaluatedRigs = evaluateSceneRigsAtFrame(scene, frameNumber)
    return scene.layers.associate { layer ->
      val frame = resolveFrameForLayer(layer, frameNumber)
      val deformed =
        if (frame != null && evaluatedRigs.isNotEmpty()) {
          frame.copy(objects = SkinningEngine.applySkinningToObjects(frame.objects, evaluatedRigs))
        } else {
          frame
        }
      layer.layerId to deformed
    }
  }

  fun resolveSymbolFrameNumber(
    symbol: Symbol,
    instance: AnimationObject,
    parentFrameNumber: Int,
    movieClipTick: Int = parentFrameNumber,
  ): Int {
    val total = symbol.totalFrames.coerceAtLeast(1)
    return when (symbol.symbolType) {
      SymbolType.GRAPHIC -> {
        val start = instance.symbolStartFrame.coerceIn(1, total)
        val delta = (parentFrameNumber - 1).coerceAtLeast(0)
        when (instance.graphicLoopMode) {
          GraphicLoopMode.SINGLE_FRAME -> start
          GraphicLoopMode.PLAY_ONCE -> (start + delta).coerceAtMost(total)
          GraphicLoopMode.LOOP -> ((start - 1 + delta) % total) + 1
        }
      }
      SymbolType.MOVIE_CLIP -> {
        val tick = (movieClipTick - 1).coerceAtLeast(0)
        (tick % total) + 1
      }
      SymbolType.BUTTON -> {
        instance.buttonState.frameNumber
      }
    }
  }

  private fun isSortedAscending(frames: List<AnimationFrame>): Boolean {
    for (i in 1 until frames.size) {
      if (frames[i].frameNumber < frames[i - 1].frameNumber) return false
    }
    return true
  }

  private fun findExactFrame(ordered: List<AnimationFrame>, frameNumber: Int): AnimationFrame? {
    for (i in ordered.indices) {
      val f = ordered[i]
      if (f.frameNumber == frameNumber) return f
      if (f.frameNumber > frameNumber) break
    }
    return null
  }

  private fun interpolateMotionOrClassicObjects(
    objects: List<AnimationObject>,
    tween: TweenData,
    rawT: Float,
  ): List<AnimationObject> {
    if (objects.isEmpty()) return objects

    val trackX = findTrack(tween.propertyTracks, MotionTrackProperty.POSITION_X)
    val trackY = findTrack(tween.propertyTracks, MotionTrackProperty.POSITION_Y)
    val trackRot = findTrack(tween.propertyTracks, MotionTrackProperty.ROTATION)
    val trackScale = findTrack(tween.propertyTracks, MotionTrackProperty.SCALE)
    val trackOpacity = findTrack(tween.propertyTracks, MotionTrackProperty.OPACITY)

    val tX =
      EasingEvaluator.evaluateTrackProgress(
        rawT, trackX, tween.easingType,
        tween.customBezierP1X, tween.customBezierP1Y, tween.customBezierP2X, tween.customBezierP2Y,
        tween.customCurvePoints,
      )
    val tY =
      EasingEvaluator.evaluateTrackProgress(
        rawT, trackY, tween.easingType,
        tween.customBezierP1X, tween.customBezierP1Y, tween.customBezierP2X, tween.customBezierP2Y,
        tween.customCurvePoints,
      )
    val tRot =
      EasingEvaluator.evaluateTrackProgress(
        rawT, trackRot, tween.easingType,
        tween.customBezierP1X, tween.customBezierP1Y, tween.customBezierP2X, tween.customBezierP2Y,
        tween.customCurvePoints,
      )
    val tScale =
      EasingEvaluator.evaluateTrackProgress(
        rawT, trackScale, tween.easingType,
        tween.customBezierP1X, tween.customBezierP1Y, tween.customBezierP2X, tween.customBezierP2Y,
        tween.customCurvePoints,
      )
    val tOp =
      EasingEvaluator.evaluateTrackProgress(
        rawT, trackOpacity, tween.easingType,
        tween.customBezierP1X, tween.customBezierP1Y, tween.customBezierP2X, tween.customBezierP2Y,
        tween.customCurvePoints,
      )

    val hasMotionPath = tween.motionPath.points.size >= 2
    val pathSampleX = if (hasMotionPath) MotionPathEvaluator.evaluate(tween.motionPath, tX) else null
    val pathSampleY =
      if (hasMotionPath) {
        if (tX == tY) pathSampleX else MotionPathEvaluator.evaluate(tween.motionPath, tY)
      } else {
        null
      }
    val orientAngle =
      if (hasMotionPath && tween.motionPath.orientToPath && pathSampleX != null) {
        pathSampleX.tangentAngleDegrees
      } else {
        0f
      }

    // Curvature offset above straight interpolation between motion path endpoints
    val pathCurvatureDx: Float
    val pathCurvatureDy: Float
    val groupDx: Float
    val groupDy: Float
    if (hasMotionPath && pathSampleX != null && pathSampleY != null) {
      val p0 = tween.motionPath.points.first()
      val pEnd = tween.motionPath.points.last()
      val linX = lerp(p0.x, pEnd.x, tX)
      val linY = lerp(p0.y, pEnd.y, tY)
      pathCurvatureDx = pathSampleX.x - linX
      pathCurvatureDy = pathSampleY.y - linY
      groupDx = pathSampleX.x - p0.x
      groupDy = pathSampleY.y - p0.y
    } else {
      pathCurvatureDx = 0f
      pathCurvatureDy = 0f
      groupDx = lerp(tween.startX, tween.endX, tX) - tween.startX
      groupDy = lerp(tween.startY, tween.endY, tY) - tween.startY
    }

    val startSnaps = if (tween.startObjectsSnapshot.isNotEmpty()) tween.startObjectsSnapshot.associateBy { it.objectId } else null
    val endSnaps = if (tween.endObjectsSnapshot.isNotEmpty()) tween.endObjectsSnapshot.associateBy { it.objectId } else null
    val targetSet = if (tween.targetObjectIds.isNotEmpty()) tween.targetObjectIds.toHashSet() else null

    val groupScaleX = lerp(tween.startScaleX, tween.endScaleX, tScale)
    val groupScaleY = lerp(tween.startScaleY, tween.endScaleY, tScale)
    val groupRotDelta = lerp(tween.startRotation, tween.endRotation, tRot) - tween.startRotation
    val groupOpMultiplier = lerp(tween.startOpacity, tween.endOpacity, tOp).coerceIn(0f, 1f)

    return objects.map { obj ->
      if (targetSet != null && obj.objectId !in targetSet) return@map obj

      val sSnap = startSnaps?.get(obj.objectId)
      val eSnap = endSnaps?.get(obj.objectId)

      val dx: Float
      val dy: Float
      val nextScaleX: Float
      val nextScaleY: Float
      val nextRotation: Float
      val nextOpacity: Float

      if (sSnap != null && eSnap != null) {
        dx = (lerp(sSnap.x, eSnap.x, tX) - obj.x) + pathCurvatureDx
        dy = (lerp(sSnap.y, eSnap.y, tY) - obj.y) + pathCurvatureDy
        nextScaleX = lerp(sSnap.scaleX, eSnap.scaleX, tScale)
        nextScaleY = lerp(sSnap.scaleY, eSnap.scaleY, tScale)
        nextRotation = lerp(sSnap.rotationDegrees, eSnap.rotationDegrees, tRot) + orientAngle
        nextOpacity = lerp(sSnap.opacity, eSnap.opacity, tOp).coerceIn(0f, 1f)
      } else {
        dx = groupDx
        dy = groupDy
        val baseSx = if (tween.startScaleX != 0f) groupScaleX / tween.startScaleX else groupScaleX
        val baseSy = if (tween.startScaleY != 0f) groupScaleY / tween.startScaleY else groupScaleY
        nextScaleX = obj.scaleX * baseSx
        nextScaleY = obj.scaleY * baseSy
        nextRotation = obj.rotationDegrees + groupRotDelta + orientAngle
        val baseOp = if (tween.startOpacity > 0.001f) groupOpMultiplier / tween.startOpacity else groupOpMultiplier
        nextOpacity = (obj.opacity * baseOp).coerceIn(0f, 1f)
      }

      val shiftedPoints =
        if (obj.points.isEmpty() || (dx == 0f && dy == 0f)) {
          obj.points
        } else {
          obj.points.map { pt ->
            pt.copy(
              x = pt.x + dx,
              y = pt.y + dy,
              controlInX = pt.controlInX?.plus(dx),
              controlInY = pt.controlInY?.plus(dy),
              controlOutX = pt.controlOutX?.plus(dx),
              controlOutY = pt.controlOutY?.plus(dy),
            )
          }
        }

      obj.copy(
        x = obj.x + dx,
        y = obj.y + dy,
        scaleX = nextScaleX,
        scaleY = nextScaleY,
        rotationDegrees = nextRotation,
        opacity = nextOpacity,
        points = shiftedPoints,
      )
    }
  }

  private fun findTrack(tracks: List<TweenPropertyTrack>, property: MotionTrackProperty): TweenPropertyTrack? {
    for (i in tracks.indices) {
      if (tracks[i].property == property) return tracks[i]
    }
    return null
  }

  private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
