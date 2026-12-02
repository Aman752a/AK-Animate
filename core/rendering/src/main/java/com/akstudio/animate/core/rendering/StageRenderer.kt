package com.akstudio.animate.core.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.BackgroundMode
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.CharacterMouthLibrary
import com.akstudio.animate.core.model.MouthSymbolSourceType
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.FillStyle
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.StrokeCapStyle
import com.akstudio.animate.core.model.StrokeJoinStyle
import com.akstudio.animate.core.model.StrokeStyle
import com.akstudio.animate.core.model.StrokeType
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.feature.audio.facial.FacialAnimationEngine
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.mouth.MouthShapeLibraryEngine
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.KinematicsEngine
import com.akstudio.animate.feature.rigging.PoseController
import com.akstudio.animate.feature.rigging.SkinningEngine
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class StageRenderer(
  private val bitmapCache: BitmapAssetCache = BitmapAssetCache(),
) {
  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  private val strokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
  private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF }
  private val gridPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1f
      color = 0x2278859A
    }
  private val selectionPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2f
      color = 0xFF00D2FF.toInt()
    }
  private val nodeHandlePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.5f
      color = 0xFFFF9F1C.toInt()
    }
  private val handleFillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.WHITE
    }
  private val selectedNodeFillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = 0xFF00D2FF.toInt()
    }
  private val marqueePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.5f
      color = 0xFF00D2FF.toInt()
      pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
  private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val motionPathPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2f
      color = 0xFF00B4D8.toInt()
      pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
    }
  private val motionPathTickPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = 0xFF00B4D8.toInt()
    }

  // Reusable geometry scratch objects to minimize allocations per frame
  private val scratchRect = RectF()
  private val scratchPath = Path()
  private val scratchStageRect = RectF()

  private val cycleWarnPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.5f
      color = 0xFFEF4444.toInt()
    }
  private val regCrossPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2f
      color = 0xFFFFB703.toInt()
    }

  fun renderSceneToCanvas(
    canvas: Canvas,
    project: AnimationProject,
    scene: Scene,
    frameNumber: Int,
    mode: RenderMode,
    viewportOptions: RenderViewportOptions = RenderViewportOptions(),
    selectionOverlay: RenderSelectionOverlay = RenderSelectionOverlay(),
    assetsDirectory: File? = null,
    scaleFactorForStrokes: Float = 1f,
  ) {
    scratchStageRect.set(0f, 0f, project.canvasWidth.toFloat(), project.canvasHeight.toFloat())
    val symbolsById = project.symbols.associateBy { it.symbolId }
    val assetsById = project.assets.associateBy { it.assetId }
    val symbolBoundsCache = HashMap<String, RectF>()
    val effectiveTick = if (selectionOverlay.movieClipTick > 0) selectionOverlay.movieClipTick else frameNumber
    val baseEvaluatedRigs =
      if (selectionOverlay.evaluatedRigs.isNotEmpty()) {
        selectionOverlay.evaluatedRigs
      } else {
        FrameEvaluator.evaluateSceneRigsAtFrame(scene, frameNumber)
      }
    val sceneEvaluatedRigs =
      if (project.facialTracks.isEmpty() || baseEvaluatedRigs.isEmpty()) {
        baseEvaluatedRigs
      } else {
        baseEvaluatedRigs.map { eval ->
          val facialTrack = project.facialTracks.firstOrNull { it.rigId == eval.rig.rigId }
          if (facialTrack == null) {
            eval
          } else {
            val lipTrack = project.lipSyncTracks.firstOrNull { it.characterId == facialTrack.characterId || it.rigId == eval.rig.rigId }
            val facialState = FacialAnimationEngine.evaluateAtFrame(facialTrack, lipTrack, frameNumber, project.fps)
            FacialAnimationEngine.applyNonDestructivelyToEvaluatedRig(eval, facialState)
          }
        }
      }

    canvas.save()
    canvas.clipRect(scratchStageRect)

    drawStageBackground(
      canvas = canvas,
      project = project,
      mode = mode,
      stageRect = scratchStageRect,
      transparentOverride = selectionOverlay.transparentBackgroundOverride,
    )

    if (mode == RenderMode.EDITOR && viewportOptions.showGrid) {
      drawGrid(canvas, project.canvasWidth, project.canvasHeight, viewportOptions.gridSpacingPx)
    }

    if ((mode == RenderMode.EDITOR || mode == RenderMode.ONION_SKIN) && viewportOptions.onionSkin.enabled) {
      drawOnionSkin(
        canvas = canvas,
        project = project,
        scene = scene,
        currentFrame = frameNumber,
        config = viewportOptions.onionSkin,
        assetsDirectory = assetsDirectory,
        symbolsById = symbolsById,
        assetsById = assetsById,
        symbolBoundsCache = symbolBoundsCache,
        movieClipTick = effectiveTick,
      )
    }

    val effectivePreviews =
      if (selectionOverlay.activePreviewObjects.isNotEmpty()) {
        selectionOverlay.activePreviewObjects
      } else {
        listOfNotNull(selectionOverlay.activePreviewObject)
      }
    val previewIds = effectivePreviews.mapTo(HashSet()) { it.objectId }

    val layersById = scene.layers.associateBy { it.layerId }
    val layersBottomToTop = scene.layers.asReversed()
    for (layer in layersBottomToTop) {
      if (!isLayerEffectivelyVisible(layer, layersById)) continue
      if (layer.layerType == LayerType.FOLDER || layer.layerType == LayerType.AUDIO) continue
      if (layer.layerType == LayerType.GUIDE && (mode == RenderMode.FINAL_EXPORT || !viewportOptions.showGuideLayers)) {
        continue
      }

      val frame = FrameEvaluator.resolveFrameForLayer(layer, frameNumber) ?: continue
      val frameObjects =
        if (sceneEvaluatedRigs.isNotEmpty()) {
          SkinningEngine.applySkinningToObjects(frame.objects, sceneEvaluatedRigs)
        } else {
          frame.objects
        }
      val layerAlpha = (layer.opacity * 255f).toInt().coerceIn(0, 255)
      val saveCount =
        if (layerAlpha < 255) canvas.saveLayerAlpha(scratchStageRect, layerAlpha) else canvas.save()

      for (obj in frameObjects) {
        if (!obj.isVisible) continue
        if (mode == RenderMode.EDITOR && obj.objectId in previewIds) {
          continue
        }
        drawObject(
          canvas = canvas,
          project = project,
          obj = obj,
          overrideTintArgb = null,
          overrideTintAmount = 0f,
          opacityMultiplier = 1f,
          assetsDirectory = assetsDirectory,
          sceneFrameNumber = frameNumber,
          movieClipTick = effectiveTick,
          symbolsById = symbolsById,
          assetsById = assetsById,
          symbolBoundsCache = symbolBoundsCache,
          visitedSymbolIds = HashSet(),
          recursionDepth = 0,
        )
      }
      canvas.restoreToCount(saveCount)
    }

    if (project.lipSyncTracks.isNotEmpty()) {
      drawLipSyncAndFacialOverlays(
        canvas = canvas,
        project = project,
        scene = scene,
        frameNumber = frameNumber,
        sceneEvaluatedRigs = sceneEvaluatedRigs,
        assetsDirectory = assetsDirectory,
        movieClipTick = effectiveTick,
        symbolsById = symbolsById,
        assetsById = assetsById,
        symbolBoundsCache = symbolBoundsCache,
        timelineTimeMsOverride = selectionOverlay.timelineTimeMsOverride,
      )
    }

    if (mode == RenderMode.EDITOR) {
      for (preview in effectivePreviews) {
        if (preview.isVisible) {
          drawObject(
            canvas = canvas,
            project = project,
            obj = preview,
            overrideTintArgb = null,
            overrideTintAmount = 0f,
            opacityMultiplier = 1f,
            assetsDirectory = assetsDirectory,
            sceneFrameNumber = frameNumber,
            movieClipTick = effectiveTick,
            symbolsById = symbolsById,
            assetsById = assetsById,
            symbolBoundsCache = symbolBoundsCache,
            visitedSymbolIds = HashSet(),
            recursionDepth = 0,
          )
        }
      }

      val regX = selectionOverlay.registrationMarkerX
      val regY = selectionOverlay.registrationMarkerY
      if (regX != null && regY != null) {
        drawRegistrationCrosshair(canvas, regX, regY, scaleFactorForStrokes)
      }

      val activeObjects =
        layersBottomToTop
          .filter { isLayerEffectivelyVisible(it, layersById) }
          .flatMap {
            val resolved = FrameEvaluator.resolveFrameForLayer(it, frameNumber)?.objects.orEmpty()
            if (sceneEvaluatedRigs.isNotEmpty()) {
              SkinningEngine.applySkinningToObjects(resolved, sceneEvaluatedRigs)
            } else {
              resolved
            }
          }
          .associateBy { it.objectId }
          .toMutableMap()
      for (preview in effectivePreviews) {
        if (preview.objectId in activeObjects) {
          activeObjects[preview.objectId] = preview
        }
      }

      val selectedList = selectionOverlay.selectedObjectIds.mapNotNull { activeObjects[it] }
      if (selectionOverlay.activeTool == StudioTool.SUBSELECTION && selectedList.size == 1) {
        drawSubselectionOverlay(canvas, selectedList.first(), selectionOverlay.selectedNodeIndex, scaleFactorForStrokes)
      } else {
        for (selectedObj in selectedList) {
          drawSelectionBox(
            canvas = canvas,
            obj = selectedObj,
            strokeScale = scaleFactorForStrokes,
            showFreeTransformHandles = selectionOverlay.activeTool == StudioTool.FREE_TRANSFORM,
          )
        }
        if (selectedList.size > 1) {
          drawMultiSelectionBox(canvas, selectedList, scaleFactorForStrokes)
        }
      }

      if (selectionOverlay.activeTool == StudioTool.PEN && selectionOverlay.activePreviewObject != null) {
        drawSubselectionOverlay(
          canvas = canvas,
          obj = selectionOverlay.activePreviewObject,
          selectedNodeIndex = selectionOverlay.activePreviewObject.points.lastIndex,
          strokeScale = scaleFactorForStrokes,
        )
        val lastPt = selectionOverlay.activePreviewObject.points.lastOrNull()
        val rubber = selectionOverlay.penRubberBandTo
        if (lastPt != null && rubber != null) {
          val inv = 1f / scaleFactorForStrokes.coerceAtLeast(0.2f)
          marqueePaint.strokeWidth = 1.5f * inv
          canvas.drawLine(lastPt.x, lastPt.y, rubber.x, rubber.y, marqueePaint)
        }
      }

      if (selectionOverlay.lassoPoints.size >= 2) {
        val inv = 1f / scaleFactorForStrokes.coerceAtLeast(0.2f)
        marqueePaint.strokeWidth = 1.5f * inv
        scratchPath.reset()
        scratchPath.moveTo(selectionOverlay.lassoPoints[0].x, selectionOverlay.lassoPoints[0].y)
        for (i in 1 until selectionOverlay.lassoPoints.size) {
          scratchPath.lineTo(selectionOverlay.lassoPoints[i].x, selectionOverlay.lassoPoints[i].y)
        }
        canvas.drawPath(scratchPath, marqueePaint)
      }

      selectionOverlay.eraserCursor?.let { cursor ->
        val inv = 1f / scaleFactorForStrokes.coerceAtLeast(0.2f)
        marqueePaint.strokeWidth = 1.5f * inv
        canvas.drawCircle(cursor.x, cursor.y, selectionOverlay.eraserRadius, marqueePaint)
      }

      selectionOverlay.marqueeRect?.let { r ->
        if (r.size == 4) {
          val inv = 1f / scaleFactorForStrokes.coerceAtLeast(0.2f)
          marqueePaint.strokeWidth = 1.5f * inv
          canvas.drawRect(min(r[0], r[2]), min(r[1], r[3]), max(r[0], r[2]), max(r[1], r[3]), marqueePaint)
        }
      }

      selectionOverlay.activeMotionPath?.let { motionPath ->
        if (motionPath.points.size >= 2) {
          drawMotionPathOverlay(
            canvas = canvas,
            motionPath = motionPath,
            frameCount = selectionOverlay.motionPathFrameCount,
            isTweenEditingMode = selectionOverlay.isTweenEditingMode,
            strokeScale = scaleFactorForStrokes,
          )
        }
      }

      if (selectionOverlay.showRigOverlay && sceneEvaluatedRigs.isNotEmpty()) {
        drawWeightPaintOverlay(canvas, selectionOverlay, scaleFactorForStrokes)
        drawRigOverlay(canvas, sceneEvaluatedRigs, selectionOverlay, scaleFactorForStrokes)
      }
    }

    canvas.restore()
  }

  fun renderFrameToBitmap(
    project: AnimationProject,
    scene: Scene,
    frameNumber: Int,
    targetWidth: Int,
    targetHeight: Int,
    mode: RenderMode = RenderMode.FINAL_EXPORT,
    assetsDirectory: File? = null,
    movieClipTick: Int = frameNumber,
  ): Bitmap {
    val safeW = targetWidth.coerceIn(32, 3840)
    val safeH = targetHeight.coerceIn(32, 2160)
    val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
    renderFrameIntoBitmap(
      targetBitmap = bitmap,
      reusableCanvas = null,
      project = project,
      scene = scene,
      frameNumber = frameNumber,
      mode = mode,
      assetsDirectory = assetsDirectory,
      movieClipTick = movieClipTick,
    )
    return bitmap
  }

  fun renderFrameIntoBitmap(
    targetBitmap: Bitmap,
    reusableCanvas: Canvas? = null,
    project: AnimationProject,
    scene: Scene,
    frameNumber: Int,
    mode: RenderMode = RenderMode.FINAL_EXPORT,
    assetsDirectory: File? = null,
    movieClipTick: Int = frameNumber,
    timelineTimeMsOverride: Long? = null,
    transparentBackgroundOverride: Boolean = false,
  ) {
    val safeW = targetBitmap.width.coerceAtLeast(1)
    val safeH = targetBitmap.height.coerceAtLeast(1)
    targetBitmap.eraseColor(Color.TRANSPARENT)
    val canvas =
      if (reusableCanvas != null) {
        reusableCanvas.setBitmap(targetBitmap)
        reusableCanvas
      } else {
        Canvas(targetBitmap)
      }
    val sx = safeW.toFloat() / project.canvasWidth.toFloat().coerceAtLeast(1f)
    val sy = safeH.toFloat() / project.canvasHeight.toFloat().coerceAtLeast(1f)
    canvas.save()
    canvas.scale(sx, sy)
    renderSceneToCanvas(
      canvas = canvas,
      project = project,
      scene = scene,
      frameNumber = frameNumber,
      mode = mode,
      viewportOptions = RenderViewportOptions(showGrid = false, showGuideLayers = false),
      selectionOverlay =
        RenderSelectionOverlay(
          movieClipTick = movieClipTick,
          timelineTimeMsOverride = timelineTimeMsOverride,
          transparentBackgroundOverride = transparentBackgroundOverride,
        ),
      assetsDirectory = assetsDirectory,
    )
    canvas.restore()
  }

  private fun drawStageBackground(
    canvas: Canvas,
    project: AnimationProject,
    mode: RenderMode,
    stageRect: RectF,
    transparentOverride: Boolean = false,
  ) {
    fillPaint.shader = null
    if (transparentOverride && mode == RenderMode.FINAL_EXPORT) {
      canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
      return
    }
    when (project.background.mode) {
      BackgroundMode.WHITE -> {
        fillPaint.color = Color.WHITE
        canvas.drawRect(stageRect, fillPaint)
      }
      BackgroundMode.CUSTOM -> {
        fillPaint.color = project.background.colorArgb.toInt()
        canvas.drawRect(stageRect, fillPaint)
      }
      BackgroundMode.TRANSPARENT -> {
        if (mode == RenderMode.FINAL_EXPORT) {
          canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        } else {
          drawCheckerboard(canvas, stageRect, project.background.secondaryCheckerColorArgb.toInt())
        }
      }
    }
  }

  private fun drawCheckerboard(canvas: Canvas, rect: RectF, altColor: Int) {
    fillPaint.shader = null
    fillPaint.color = Color.WHITE
    canvas.drawRect(rect, fillPaint)
    fillPaint.color = altColor
    val tileSize = 32f
    var row = 0
    var y = 0f
    while (y < rect.bottom) {
      val col = row % 2
      var x = col * tileSize
      while (x < rect.right) {
        canvas.drawRect(x, y, min(x + tileSize, rect.right), min(y + tileSize, rect.bottom), fillPaint)
        x += tileSize * 2f
      }
      row++
      y += tileSize
    }
  }

  private fun drawGrid(canvas: Canvas, width: Int, height: Int, spacing: Float) {
    val step = spacing.coerceAtLeast(16f)
    var x = step
    while (x < width) {
      canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
      x += step
    }
    var y = step
    while (y < height) {
      canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
      y += step
    }
  }

  private fun drawOnionSkin(
    canvas: Canvas,
    project: AnimationProject,
    scene: Scene,
    currentFrame: Int,
    config: OnionSkinConfig,
    assetsDirectory: File?,
    symbolsById: Map<String, Symbol>,
    assetsById: Map<String, AssetItem>,
    symbolBoundsCache: MutableMap<String, RectF>,
    movieClipTick: Int,
  ) {
    for (offset in 1..config.framesBefore) {
      val f = currentFrame - offset
      if (f < 1) continue
      val factor = config.baseOpacity * (1f - (offset - 1) * 0.25f).coerceAtLeast(0.2f)
      drawGhostFrame(
        canvas, project, scene, f, config.beforeTintArgb, factor, assetsDirectory,
        symbolsById, assetsById, symbolBoundsCache, movieClipTick,
      )
    }
    for (offset in 1..config.framesAfter) {
      val f = currentFrame + offset
      if (f > scene.totalFrames) continue
      val factor = config.baseOpacity * (1f - (offset - 1) * 0.25f).coerceAtLeast(0.2f)
      drawGhostFrame(
        canvas, project, scene, f, config.afterTintArgb, factor, assetsDirectory,
        symbolsById, assetsById, symbolBoundsCache, movieClipTick,
      )
    }
  }

  private fun drawGhostFrame(
    canvas: Canvas,
    project: AnimationProject,
    scene: Scene,
    frameNumber: Int,
    tintArgb: Long,
    opacityFactor: Float,
    assetsDirectory: File?,
    symbolsById: Map<String, Symbol>,
    assetsById: Map<String, AssetItem>,
    symbolBoundsCache: MutableMap<String, RectF>,
    movieClipTick: Int,
  ) {
    val layersById = scene.layers.associateBy { it.layerId }
    val ghostRigs = FrameEvaluator.evaluateSceneRigsAtFrame(scene, frameNumber)
    for (layer in scene.layers.asReversed()) {
      if (!isLayerEffectivelyVisible(layer, layersById) ||
        layer.layerType == LayerType.FOLDER ||
        layer.layerType == LayerType.AUDIO ||
        layer.layerType == LayerType.GUIDE
      ) {
        continue
      }
      val frame = FrameEvaluator.resolveFrameForLayer(layer, frameNumber) ?: continue
      val ghostObjects =
        if (ghostRigs.isNotEmpty()) SkinningEngine.applySkinningToObjects(frame.objects, ghostRigs)
        else frame.objects
      for (obj in ghostObjects) {
        if (!obj.isVisible) continue
        drawObject(
          canvas = canvas,
          project = project,
          obj = obj,
          overrideTintArgb = tintArgb,
          overrideTintAmount = 1f,
          opacityMultiplier = opacityFactor,
          assetsDirectory = assetsDirectory,
          sceneFrameNumber = frameNumber,
          movieClipTick = movieClipTick,
          symbolsById = symbolsById,
          assetsById = assetsById,
          symbolBoundsCache = symbolBoundsCache,
          visitedSymbolIds = HashSet(),
          recursionDepth = 0,
        )
      }
    }
  }

  private fun isLayerEffectivelyVisible(
    layer: com.akstudio.animate.core.model.AnimationLayer,
    layersById: Map<String, com.akstudio.animate.core.model.AnimationLayer>,
  ): Boolean {
    if (!layer.isVisible) return false
    var currentParentId = layer.parentFolderId
    var guard = 0
    while (currentParentId != null && guard < 16) {
      val parent = layersById[currentParentId] ?: break
      if (!parent.isVisible) return false
      currentParentId = parent.parentFolderId
      guard++
    }
    return true
  }

  private fun drawObject(
    canvas: Canvas,
    project: AnimationProject,
    obj: AnimationObject,
    overrideTintArgb: Long?,
    overrideTintAmount: Float,
    opacityMultiplier: Float,
    assetsDirectory: File?,
    sceneFrameNumber: Int,
    movieClipTick: Int,
    symbolsById: Map<String, Symbol>,
    assetsById: Map<String, AssetItem>,
    symbolBoundsCache: MutableMap<String, RectF>,
    visitedSymbolIds: MutableSet<String>,
    recursionDepth: Int,
  ) {
    val alpha = ((obj.opacity * opacityMultiplier).coerceIn(0f, 1f) * 255f).toInt()
    if (alpha <= 0) return

    canvas.save()
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    val pivotY = obj.y + obj.height * obj.pivotOffsetY
    canvas.translate(pivotX, pivotY)
    if (obj.rotationDegrees != 0f) canvas.rotate(obj.rotationDegrees)
    if (obj.scaleX != 1f || obj.scaleY != 1f) canvas.scale(obj.scaleX, obj.scaleY)
    canvas.translate(-pivotX, -pivotY)

    val effectiveTint = overrideTintArgb
    val effectiveTintAmount = if (effectiveTint != null) overrideTintAmount.coerceIn(0f, 1f) else 0f

    val rawFill = obj.resolvedFillStyle()
    val fillStyle =
      if (effectiveTint != null && effectiveTintAmount > 0.01f && rawFill.type != FillType.NONE) {
        rawFill.copy(
          colorArgb = blendColorArgb(rawFill.colorArgb, effectiveTint, effectiveTintAmount),
          secondaryColorArgb = blendColorArgb(rawFill.secondaryColorArgb, effectiveTint, effectiveTintAmount),
          stops = rawFill.stops.map { it.copy(colorArgb = blendColorArgb(it.colorArgb, effectiveTint, effectiveTintAmount)) },
        )
      } else {
        rawFill
      }
    val rawStroke = obj.resolvedStrokeStyle()
    val strokeStyle =
      if (effectiveTint != null && effectiveTintAmount > 0.01f && rawStroke.type != StrokeType.NONE) {
        rawStroke.copy(colorArgb = blendColorArgb(rawStroke.colorArgb, effectiveTint, effectiveTintAmount))
      } else {
        rawStroke
      }

    scratchRect.set(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height)

    when (obj.objectType) {
      ObjectType.RECTANGLE -> {
        val r = obj.cornerRadius.coerceIn(0f, min(obj.width, obj.height) / 2f)
        if (configureFillPaint(fillStyle, scratchRect, alpha)) {
          if (r > 0.5f) canvas.drawRoundRect(scratchRect, r, r, fillPaint)
          else canvas.drawRect(scratchRect, fillPaint)
        }
        if (configureStrokePaint(strokeStyle, alpha)) {
          if (r > 0.5f) canvas.drawRoundRect(scratchRect, r, r, strokePaint)
          else canvas.drawRect(scratchRect, strokePaint)
        }
      }
      ObjectType.OVAL -> {
        if (configureFillPaint(fillStyle, scratchRect, alpha)) {
          canvas.drawOval(scratchRect, fillPaint)
        }
        if (configureStrokePaint(strokeStyle, alpha)) {
          canvas.drawOval(scratchRect, strokePaint)
        }
      }
      ObjectType.POLYGON -> {
        buildPolygonOrStarPath(
          outPath = scratchPath,
          x = obj.x,
          y = obj.y,
          w = obj.width,
          h = obj.height,
          sides = obj.polygonSides.coerceIn(3, 24),
          isStar = obj.isStarShape,
          innerRatio = obj.starInnerRatio.coerceIn(0.15f, 0.9f),
        )
        if (configureFillPaint(fillStyle, scratchRect, alpha)) {
          canvas.drawPath(scratchPath, fillPaint)
        }
        if (configureStrokePaint(strokeStyle, alpha)) {
          canvas.drawPath(scratchPath, strokePaint)
        }
      }
      ObjectType.LINE -> {
        if (configureStrokePaint(strokeStyle, alpha)) {
          if (obj.points.size >= 2) {
            canvas.drawLine(obj.points.first().x, obj.points.first().y, obj.points.last().x, obj.points.last().y, strokePaint)
          } else {
            canvas.drawLine(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height, strokePaint)
          }
        }
      }
      ObjectType.BRUSH_STROKE -> {
        val baseBrushColor =
          when {
            rawFill.type != FillType.NONE -> rawFill.colorArgb
            rawStroke.type != StrokeType.NONE -> rawStroke.colorArgb
            else -> 0xFF00D2FF
          }
        val brushColor =
          if (effectiveTint != null && effectiveTintAmount > 0.01f) {
            blendColorArgb(baseBrushColor, effectiveTint, effectiveTintAmount)
          } else {
            baseBrushColor
          }
        drawBrushPresetStroke(
          canvas = canvas,
          points = obj.points,
          colorArgb = brushColor,
          baseWidth = obj.strokeWidth,
          alpha = alpha,
          presetId = obj.brushPresetId,
        )
      }
      ObjectType.PENCIL_STROKE, ObjectType.PEN_PATH -> {
        if (obj.points.size == 1) {
          if (configureStrokePaint(strokeStyle, alpha)) {
            fillPaint.shader = null
            fillPaint.color = strokePaint.color
            canvas.drawCircle(obj.points[0].x, obj.points[0].y, max(1.5f, strokeStyle.width / 2f), fillPaint)
          }
        } else {
          buildVectorPath(scratchPath, obj.points, obj.isClosedPath)
          if (obj.isClosedPath && configureFillPaint(fillStyle, scratchRect, alpha)) {
            canvas.drawPath(scratchPath, fillPaint)
          }
          if (configureStrokePaint(strokeStyle, alpha)) {
            canvas.drawPath(scratchPath, strokePaint)
          }
        }
      }
      ObjectType.TEXT -> {
        val baseTextCol = obj.fillColorArgb ?: obj.strokeColorArgb ?: 0xFF141821
        val textCol =
          if (effectiveTint != null && effectiveTintAmount > 0.01f) {
            blendColorArgb(baseTextCol, effectiveTint, effectiveTintAmount)
          } else {
            baseTextCol
          }
        textPaint.color = withAlpha(textCol.toInt(), alpha)
        textPaint.textSize = obj.textSizeSp.coerceIn(8f, 300f)
        val lines = obj.textContent.ifEmpty { "Text" }.split("\n")
        val lineHeight = textPaint.fontSpacing
        lines.forEachIndexed { idx, line ->
          canvas.drawText(line, obj.x, obj.y + textPaint.textSize + idx * lineHeight, textPaint)
        }
      }
      ObjectType.RASTER_IMAGE -> {
        val asset = assetsById[obj.assetId]
        if (asset != null && asset.assetType == AssetType.VECTOR && asset.parsedObjects.isNotEmpty()) {
          val vecW = asset.widthPx.toFloat().coerceAtLeast(1f)
          val vecH = asset.heightPx.toFloat().coerceAtLeast(1f)
          canvas.save()
          canvas.translate(obj.x, obj.y)
          canvas.scale(obj.width / vecW, obj.height / vecH)
          for (vecObj in asset.parsedObjects) {
            if (!vecObj.isVisible) continue
            drawObject(
              canvas = canvas,
              project = project,
              obj = vecObj,
              overrideTintArgb = effectiveTint,
              overrideTintAmount = effectiveTintAmount,
              opacityMultiplier = opacityMultiplier * obj.opacity,
              assetsDirectory = assetsDirectory,
              sceneFrameNumber = sceneFrameNumber,
              movieClipTick = movieClipTick,
              symbolsById = symbolsById,
              assetsById = assetsById,
              symbolBoundsCache = symbolBoundsCache,
              visitedSymbolIds = visitedSymbolIds,
              recursionDepth = recursionDepth + 1,
            )
          }
          canvas.restore()
        } else {
          val file = if (asset != null && assetsDirectory != null) File(assetsDirectory, asset.relativePath) else null
          val bmp = asset?.let { bitmapCache.getOrLoad(it.assetId, file) }
          if (bmp != null) {
            bmpPaint.alpha = alpha
            bmpPaint.colorFilter =
              if (effectiveTint != null && effectiveTintAmount > 0.05f) {
                val tinted = withAlpha(effectiveTint.toInt(), (effectiveTintAmount * 255f).toInt().coerceIn(0, 255))
                PorterDuffColorFilter(tinted, PorterDuff.Mode.SRC_ATOP)
              } else {
                null
              }
            canvas.drawBitmap(bmp, null, scratchRect, bmpPaint)
          } else {
            strokePaint.color = withAlpha(0xFF64748B.toInt(), alpha)
            strokePaint.strokeWidth = 2f
            canvas.drawRect(scratchRect, strokePaint)
          }
        }
      }
      ObjectType.SYMBOL_INSTANCE -> {
        val symbol = obj.symbolId?.let { symbolsById[it] }
        if (symbol == null || symbol.layers.isEmpty()) {
          strokePaint.color = withAlpha((effectiveTint ?: obj.strokeColorArgb ?: 0xFF00D2FF).toInt(), alpha)
          strokePaint.strokeWidth = 2f
          canvas.drawRect(scratchRect, strokePaint)
        } else if (symbol.symbolId in visitedSymbolIds || recursionDepth >= MAX_SYMBOL_DEPTH) {
          canvas.drawRect(scratchRect, cycleWarnPaint)
          canvas.drawLine(scratchRect.left, scratchRect.top, scratchRect.right, scratchRect.bottom, cycleWarnPaint)
          canvas.drawLine(scratchRect.right, scratchRect.top, scratchRect.left, scratchRect.bottom, cycleWarnPaint)
        } else {
          val refBounds = symbolBoundsCache.getOrPut(symbol.symbolId) { computeSymbolReferenceBounds(symbol) }
          val refW = max(1f, refBounds.width())
          val refH = max(1f, refBounds.height())
          val resolvedFrame = FrameEvaluator.resolveSymbolFrameNumber(symbol, obj, sceneFrameNumber, movieClipTick)

          val combinedTintColor: Long?
          val combinedTintAmt: Float
          if (effectiveTint != null && effectiveTintAmount > 0.01f) {
            combinedTintColor = effectiveTint
            combinedTintAmt = effectiveTintAmount
          } else if (obj.tintColorArgb != null && obj.tintAmount > 0.01f) {
            combinedTintColor = obj.tintColorArgb
            combinedTintAmt = obj.tintAmount.coerceIn(0f, 1f)
          } else {
            combinedTintColor = null
            combinedTintAmt = 0f
          }

          val childSceneFrame =
            when (symbol.symbolType) {
              SymbolType.BUTTON -> resolvedFrame
              SymbolType.GRAPHIC -> resolvedFrame
              SymbolType.MOVIE_CLIP -> resolvedFrame
            }

          val symbolEvaluatedRigs: List<EvaluatedRig> =
            if (symbol.rigs.isEmpty()) {
              emptyList()
            } else {
              val overrideMap = obj.rigOverrides.associateBy { it.rigId }
              if (overrideMap.isNotEmpty()) {
                symbol.rigs.map { rig ->
                  val ov = overrideMap[rig.rigId]
                  val posed = if (ov != null) PoseController.applyKeyframeState(rig, ov) else rig
                  KinematicsEngine.evaluateRig(posed, applyIk = false)
                }
              } else {
                FrameEvaluator.evaluateSceneRigsAtFrame(
                  Scene(
                    sceneId = symbol.symbolId,
                    sceneName = symbol.symbolName,
                    layers = symbol.layers,
                    totalFrames = symbol.totalFrames.coerceAtLeast(1),
                    currentFrame = resolvedFrame,
                    rigs = symbol.rigs,
                  ),
                  resolvedFrame,
                )
              }
            }

          visitedSymbolIds.add(symbol.symbolId)
          canvas.save()
          canvas.translate(obj.x, obj.y)
          canvas.scale(obj.width / refW, obj.height / refH)
          canvas.translate(-refBounds.left, -refBounds.top)
          try {
            val symLayersById = symbol.layers.associateBy { it.layerId }
            var drewAnyButtonFrameObj = false
            for (layer in symbol.layers.asReversed()) {
              if (!isLayerEffectivelyVisible(layer, symLayersById)) continue
              if (layer.layerType == LayerType.FOLDER || layer.layerType == LayerType.AUDIO) continue
              val frame = FrameEvaluator.resolveFrameForLayer(layer, resolvedFrame) ?: continue
              val childObjects =
                if (symbolEvaluatedRigs.isNotEmpty()) {
                  SkinningEngine.applySkinningToObjects(frame.objects, symbolEvaluatedRigs)
                } else {
                  frame.objects
                }
              if (childObjects.isNotEmpty()) drewAnyButtonFrameObj = true
              val layerAlphaMul = layer.opacity.coerceIn(0f, 1f)
              for (child in childObjects) {
                if (!child.isVisible) continue
                drawObject(
                  canvas = canvas,
                  project = project,
                  obj = child,
                  overrideTintArgb = combinedTintColor,
                  overrideTintAmount = combinedTintAmt,
                  opacityMultiplier = opacityMultiplier * obj.opacity * layerAlphaMul,
                  assetsDirectory = assetsDirectory,
                  sceneFrameNumber = childSceneFrame,
                  movieClipTick = movieClipTick,
                  symbolsById = symbolsById,
                  assetsById = assetsById,
                  symbolBoundsCache = symbolBoundsCache,
                  visitedSymbolIds = visitedSymbolIds,
                  recursionDepth = recursionDepth + 1,
                )
              }
            }
            if (symbol.symbolType == SymbolType.BUTTON && !drewAnyButtonFrameObj && resolvedFrame != 1) {
              for (layer in symbol.layers.asReversed()) {
                if (!isLayerEffectivelyVisible(layer, symLayersById)) continue
                val fallback = FrameEvaluator.resolveFrameForLayer(layer, 1) ?: continue
                val childObjects =
                  if (symbolEvaluatedRigs.isNotEmpty()) {
                    SkinningEngine.applySkinningToObjects(fallback.objects, symbolEvaluatedRigs)
                  } else {
                    fallback.objects
                  }
                for (child in childObjects) {
                  if (!child.isVisible) continue
                  drawObject(
                    canvas = canvas,
                    project = project,
                    obj = child,
                    overrideTintArgb = combinedTintColor,
                    overrideTintAmount = combinedTintAmt,
                    opacityMultiplier = opacityMultiplier * obj.opacity,
                    assetsDirectory = assetsDirectory,
                    sceneFrameNumber = 1,
                    movieClipTick = movieClipTick,
                    symbolsById = symbolsById,
                    assetsById = assetsById,
                    symbolBoundsCache = symbolBoundsCache,
                    visitedSymbolIds = visitedSymbolIds,
                    recursionDepth = recursionDepth + 1,
                  )
                }
              }
            }
          } finally {
            canvas.restore()
            visitedSymbolIds.remove(symbol.symbolId)
          }
        }
      }
    }

    canvas.restore()
  }

  private fun drawRegistrationCrosshair(
    canvas: Canvas,
    regX: Float,
    regY: Float,
    strokeScale: Float,
  ) {
    val inv = 1f / strokeScale.coerceAtLeast(0.2f)
    val arm = 10f * inv
    regCrossPaint.strokeWidth = 2f * inv
    canvas.drawCircle(regX, regY, 4.5f * inv, regCrossPaint)
    canvas.drawLine(regX - arm, regY, regX + arm, regY, regCrossPaint)
    canvas.drawLine(regX, regY - arm, regX, regY + arm, regCrossPaint)
  }

  private fun computeSymbolReferenceBounds(symbol: Symbol): RectF {
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY

    fun includeObjects(objects: List<AnimationObject>) {
      for (child in objects) {
        if (child.points.isNotEmpty()) {
          for (pt in child.points) {
            minX = min(minX, pt.x)
            minY = min(minY, pt.y)
            maxX = max(maxX, pt.x)
            maxY = max(maxY, pt.y)
          }
        }
        if (child.width > 0f || child.height > 0f || child.points.isEmpty()) {
          minX = min(minX, child.x)
          minY = min(minY, child.y)
          maxX = max(maxX, child.x + max(1f, child.width))
          maxY = max(maxY, child.y + max(1f, child.height))
        }
      }
    }

    for (layer in symbol.layers) {
      val f1 = FrameEvaluator.resolveFrameForLayer(layer, 1)
      if (f1 != null && f1.objects.isNotEmpty()) {
        includeObjects(f1.objects)
      }
    }
    if (!minX.isFinite()) {
      for (layer in symbol.layers) {
        for (frame in layer.frames) {
          if (frame.objects.isNotEmpty()) includeObjects(frame.objects)
        }
      }
    }
    if (!minX.isFinite()) {
      return RectF(0f, 0f, 160f, 160f)
    }
    val w = max(16f, maxX - minX)
    val h = max(16f, maxY - minY)
    return RectF(minX, minY, minX + w, minY + h)
  }

  private fun blendColorArgb(baseArgb: Long, tintArgb: Long, amount: Float): Long {
    val t = amount.coerceIn(0f, 1f)
    val bInt = baseArgb.toInt()
    val tInt = tintArgb.toInt()
    val a = Color.alpha(bInt)
    val r = (Color.red(bInt) * (1f - t) + Color.red(tInt) * t).roundToInt().coerceIn(0, 255)
    val g = (Color.green(bInt) * (1f - t) + Color.green(tInt) * t).roundToInt().coerceIn(0, 255)
    val b = (Color.blue(bInt) * (1f - t) + Color.blue(tInt) * t).roundToInt().coerceIn(0, 255)
    return (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
  }

  companion object {
    const val MAX_SYMBOL_DEPTH = 16
  }

  private fun configureFillPaint(fillStyle: FillStyle, bounds: RectF, objectAlpha: Int): Boolean {
    if (fillStyle.type == FillType.NONE) {
      fillPaint.shader = null
      return false
    }
    val combinedAlpha = ((objectAlpha / 255f) * fillStyle.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
    if (combinedAlpha <= 0) return false

    when (fillStyle.type) {
      FillType.NONE -> return false
      FillType.SOLID -> {
        fillPaint.shader = null
        fillPaint.color = withAlpha(fillStyle.colorArgb.toInt(), combinedAlpha)
      }
      FillType.LINEAR_GRADIENT -> {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val rx = max(1f, bounds.width() / 2f)
        val ry = max(1f, bounds.height() / 2f)
        val rad = Math.toRadians(fillStyle.gradientAngleDegrees.toDouble())
        val dx = (cos(rad) * rx).toFloat()
        val dy = (sin(rad) * ry).toFloat()
        val c0 = withAlpha(fillStyle.colorArgb.toInt(), combinedAlpha)
        val c1 = withAlpha(fillStyle.secondaryColorArgb.toInt(), combinedAlpha)
        fillPaint.color = Color.WHITE
        fillPaint.shader =
          if (fillStyle.stops.size >= 2) {
            val colors = fillStyle.stops.map { withAlpha(it.colorArgb.toInt(), combinedAlpha) }.toIntArray()
            val pos = fillStyle.stops.map { it.offset.coerceIn(0f, 1f) }.toFloatArray()
            LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, pos, Shader.TileMode.CLAMP)
          } else {
            LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, c0, c1, Shader.TileMode.CLAMP)
          }
      }
      FillType.RADIAL_GRADIENT -> {
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val radius = max(1f, max(bounds.width(), bounds.height()) / 2f)
        val c0 = withAlpha(fillStyle.colorArgb.toInt(), combinedAlpha)
        val c1 = withAlpha(fillStyle.secondaryColorArgb.toInt(), combinedAlpha)
        fillPaint.color = Color.WHITE
        fillPaint.shader =
          if (fillStyle.stops.size >= 2) {
            val colors = fillStyle.stops.map { withAlpha(it.colorArgb.toInt(), combinedAlpha) }.toIntArray()
            val pos = fillStyle.stops.map { it.offset.coerceIn(0f, 1f) }.toFloatArray()
            RadialGradient(cx, cy, radius, colors, pos, Shader.TileMode.CLAMP)
          } else {
            RadialGradient(cx, cy, radius, c0, c1, Shader.TileMode.CLAMP)
          }
      }
    }
    return true
  }

  private fun configureStrokePaint(strokeStyle: StrokeStyle, objectAlpha: Int): Boolean {
    if (strokeStyle.type == StrokeType.NONE || strokeStyle.width <= 0f) return false
    val combinedAlpha = ((objectAlpha / 255f) * strokeStyle.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
    if (combinedAlpha <= 0) return false
    strokePaint.color = withAlpha(strokeStyle.colorArgb.toInt(), combinedAlpha)
    strokePaint.strokeWidth = strokeStyle.width.coerceAtLeast(0.5f)
    strokePaint.strokeCap =
      when (strokeStyle.cap) {
        StrokeCapStyle.BUTT -> Paint.Cap.BUTT
        StrokeCapStyle.ROUND -> Paint.Cap.ROUND
        StrokeCapStyle.SQUARE -> Paint.Cap.SQUARE
      }
    strokePaint.strokeJoin =
      when (strokeStyle.join) {
        StrokeJoinStyle.MITER -> Paint.Join.MITER
        StrokeJoinStyle.ROUND -> Paint.Join.ROUND
        StrokeJoinStyle.BEVEL -> Paint.Join.BEVEL
      }
    return true
  }

  private fun drawBrushPresetStroke(
    canvas: Canvas,
    points: List<PathPoint>,
    colorArgb: Long,
    baseWidth: Float,
    alpha: Int,
    presetId: String,
  ) {
    if (points.isEmpty()) return
    val effectiveAlpha =
      when (presetId) {
        "marker" -> (alpha * 0.72f).toInt().coerceIn(0, 255)
        "airbrush" -> (alpha * 0.45f).toInt().coerceIn(0, 255)
        else -> alpha
      }
    strokePaint.color = withAlpha(colorArgb.toInt(), effectiveAlpha)
    strokePaint.strokeCap = if (presetId == "calligraphy" || presetId == "marker") Paint.Cap.SQUARE else Paint.Cap.ROUND
    strokePaint.strokeJoin = Paint.Join.ROUND

    if (points.size == 1) {
      fillPaint.shader = null
      fillPaint.color = withAlpha(colorArgb.toInt(), effectiveAlpha)
      canvas.drawCircle(points[0].x, points[0].y, (baseWidth * points[0].pressure) / 2f, fillPaint)
      return
    }
    for (i in 0 until points.lastIndex) {
      val p0 = points[i]
      val p1 = points[i + 1]
      val avgPressure = ((p0.pressure + p1.pressure) / 2f).coerceIn(0.15f, 1.5f)
      val factor =
        when (presetId) {
          "ink" -> avgPressure * 0.85f
          "calligraphy" -> avgPressure * 1.15f
          else -> avgPressure
        }
      strokePaint.strokeWidth = (baseWidth * factor).coerceAtLeast(1f)
      canvas.drawLine(p0.x, p0.y, p1.x, p1.y, strokePaint)
    }
  }

  private fun buildVectorPath(outPath: Path, points: List<PathPoint>, closed: Boolean) {
    outPath.reset()
    if (points.isEmpty()) return
    outPath.moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
      val prev = points[i - 1]
      val curr = points[i]
      val cOutX = prev.controlOutX
      val cOutY = prev.controlOutY
      val cInX = curr.controlInX
      val cInY = curr.controlInY
      if (cOutX != null && cOutY != null && cInX != null && cInY != null) {
        outPath.cubicTo(cOutX, cOutY, cInX, cInY, curr.x, curr.y)
      } else if (cOutX != null && cOutY != null) {
        outPath.quadTo(cOutX, cOutY, curr.x, curr.y)
      } else if (cInX != null && cInY != null) {
        outPath.quadTo(cInX, cInY, curr.x, curr.y)
      } else {
        outPath.lineTo(curr.x, curr.y)
      }
    }
    if (closed && points.size > 2) {
      val last = points.last()
      val first = points.first()
      val cOutX = last.controlOutX
      val cOutY = last.controlOutY
      val cInX = first.controlInX
      val cInY = first.controlInY
      when {
        cOutX != null && cOutY != null && cInX != null && cInY != null ->
          outPath.cubicTo(cOutX, cOutY, cInX, cInY, first.x, first.y)
        cOutX != null && cOutY != null ->
          outPath.quadTo(cOutX, cOutY, first.x, first.y)
        cInX != null && cInY != null ->
          outPath.quadTo(cInX, cInY, first.x, first.y)
      }
      outPath.close()
    }
  }

  private fun buildPolygonOrStarPath(
    outPath: Path,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    sides: Int,
    isStar: Boolean,
    innerRatio: Float,
  ) {
    outPath.reset()
    val cx = x + w / 2f
    val cy = y + h / 2f
    val rx = w / 2f
    val ry = h / 2f
    val totalVerts = if (isStar) sides * 2 else sides
    for (i in 0 until totalVerts) {
      val angle = -PI / 2.0 + (2.0 * PI * i / totalVerts)
      val scale = if (isStar && i % 2 == 1) innerRatio else 1f
      val px = cx + (rx * scale * cos(angle)).toFloat()
      val py = cy + (ry * scale * sin(angle)).toFloat()
      if (i == 0) outPath.moveTo(px, py) else outPath.lineTo(px, py)
    }
    outPath.close()
  }

  private fun drawSelectionBox(
    canvas: Canvas,
    obj: AnimationObject,
    strokeScale: Float,
    showFreeTransformHandles: Boolean,
  ) {
    val inv = (1f / strokeScale.coerceAtLeast(0.2f))
    selectionPaint.strokeWidth = 2f * inv
    val pad = 4f * inv
    val left = obj.x - pad
    val top = obj.y - pad
    val right = obj.x + obj.width + pad
    val bottom = obj.y + obj.height + pad

    canvas.save()
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    val pivotY = obj.y + obj.height * obj.pivotOffsetY
    if (obj.rotationDegrees != 0f) canvas.rotate(obj.rotationDegrees, pivotX, pivotY)
    canvas.drawRect(left, top, right, bottom, selectionPaint)

    val handleR = 6f * inv
    val handles =
      listOf(
        left to top,
        (left + right) / 2f to top,
        right to top,
        right to (top + bottom) / 2f,
        right to bottom,
        (left + right) / 2f to bottom,
        left to bottom,
        left to (top + bottom) / 2f,
      )
    for ((hx, hy) in handles) {
      canvas.drawCircle(hx, hy, handleR, handleFillPaint)
      canvas.drawCircle(hx, hy, handleR, selectionPaint)
    }

    if (showFreeTransformHandles) {
      val rotY = top - 24f * inv
      canvas.drawLine((left + right) / 2f, top, (left + right) / 2f, rotY, selectionPaint)
      canvas.drawCircle((left + right) / 2f, rotY, handleR, handleFillPaint)
      canvas.drawCircle((left + right) / 2f, rotY, handleR, selectionPaint)

      // Pivot crosshair
      val pr = 7f * inv
      canvas.drawCircle(pivotX, pivotY, pr, handleFillPaint)
      canvas.drawCircle(pivotX, pivotY, pr, nodeHandlePaint)
      canvas.drawLine(pivotX - pr * 1.4f, pivotY, pivotX + pr * 1.4f, pivotY, nodeHandlePaint)
      canvas.drawLine(pivotX, pivotY - pr * 1.4f, pivotX, pivotY + pr * 1.4f, nodeHandlePaint)
    }
    canvas.restore()
  }

  private fun drawMultiSelectionBox(canvas: Canvas, objects: List<AnimationObject>, strokeScale: Float) {
    val inv = (1f / strokeScale.coerceAtLeast(0.2f))
    val minX = objects.minOf { it.x } - 8f * inv
    val minY = objects.minOf { it.y } - 8f * inv
    val maxX = objects.maxOf { it.x + it.width } + 8f * inv
    val maxY = objects.maxOf { it.y + it.height } + 8f * inv
    marqueePaint.strokeWidth = 1.5f * inv
    canvas.drawRect(minX, minY, maxX, maxY, marqueePaint)
  }

  private fun drawSubselectionOverlay(
    canvas: Canvas,
    obj: AnimationObject,
    selectedNodeIndex: Int?,
    strokeScale: Float,
  ) {
    val inv = (1f / strokeScale.coerceAtLeast(0.2f))
    selectionPaint.strokeWidth = 1.5f * inv
    nodeHandlePaint.strokeWidth = 1.5f * inv
    val nodeHalf = 5f * inv
    val tangentR = 4.5f * inv

    canvas.save()
    val pivotX = obj.x + obj.width * obj.pivotOffsetX
    val pivotY = obj.y + obj.height * obj.pivotOffsetY
    if (obj.rotationDegrees != 0f) canvas.rotate(obj.rotationDegrees, pivotX, pivotY)

    obj.points.forEachIndexed { idx, pt ->
      val cInX = pt.controlInX
      val cInY = pt.controlInY
      if (cInX != null && cInY != null) {
        canvas.drawLine(pt.x, pt.y, cInX, cInY, nodeHandlePaint)
        canvas.drawCircle(cInX, cInY, tangentR, handleFillPaint)
        canvas.drawCircle(cInX, cInY, tangentR, nodeHandlePaint)
      }
      val cOutX = pt.controlOutX
      val cOutY = pt.controlOutY
      if (cOutX != null && cOutY != null) {
        canvas.drawLine(pt.x, pt.y, cOutX, cOutY, nodeHandlePaint)
        canvas.drawCircle(cOutX, cOutY, tangentR, handleFillPaint)
        canvas.drawCircle(cOutX, cOutY, tangentR, nodeHandlePaint)
      }
      val isSel = idx == selectedNodeIndex
      canvas.drawRect(
        pt.x - nodeHalf,
        pt.y - nodeHalf,
        pt.x + nodeHalf,
        pt.y + nodeHalf,
        if (isSel) selectedNodeFillPaint else handleFillPaint,
      )
      canvas.drawRect(
        pt.x - nodeHalf,
        pt.y - nodeHalf,
        pt.x + nodeHalf,
        pt.y + nodeHalf,
        selectionPaint,
      )
    }
    canvas.restore()
  }

  private fun drawMotionPathOverlay(
    canvas: Canvas,
    motionPath: com.akstudio.animate.core.model.MotionPathData,
    frameCount: Int,
    isTweenEditingMode: Boolean,
    strokeScale: Float,
  ) {
    val inv = 1f / strokeScale.coerceAtLeast(0.2f)
    motionPathPaint.strokeWidth = (if (isTweenEditingMode) 2.5f else 2f) * inv
    nodeHandlePaint.strokeWidth = 1.5f * inv
    selectionPaint.strokeWidth = 1.5f * inv

    val samples = MotionPathEvaluator.samplePreview(motionPath, steps = 36)
    if (samples.size >= 2) {
      scratchPath.reset()
      scratchPath.moveTo(samples[0].x, samples[0].y)
      for (i in 1 until samples.size) {
        scratchPath.lineTo(samples[i].x, samples[i].y)
      }
      canvas.drawPath(scratchPath, motionPathPaint)
    }

    // Frame tick dots along the motion path
    val tickCount = frameCount.coerceIn(2, 24)
    val tickR = 2.6f * inv
    for (i in 1 until tickCount) {
      val s = MotionPathEvaluator.evaluate(motionPath, i / tickCount.toFloat())
      canvas.drawCircle(s.x, s.y, tickR, motionPathTickPaint)
    }

    // Endpoints and Curved/Bezier control handles
    val anchorR = 5.5f * inv
    val ctrlR = 5f * inv
    motionPath.points.forEachIndexed { idx, pt ->
      val cOutX = pt.controlOutX
      val cOutY = pt.controlOutY
      if (cOutX != null && cOutY != null) {
        canvas.drawLine(pt.x, pt.y, cOutX, cOutY, nodeHandlePaint)
        canvas.drawCircle(cOutX, cOutY, ctrlR, handleFillPaint)
        canvas.drawCircle(cOutX, cOutY, ctrlR, nodeHandlePaint)
      }
      val cInX = pt.controlInX
      val cInY = pt.controlInY
      if (cInX != null && cInY != null) {
        canvas.drawLine(pt.x, pt.y, cInX, cInY, nodeHandlePaint)
        canvas.drawCircle(cInX, cInY, ctrlR, handleFillPaint)
        canvas.drawCircle(cInX, cInY, ctrlR, nodeHandlePaint)
      }
      val isControlMid =
        motionPath.mode == com.akstudio.animate.core.model.MotionPathMode.CURVED &&
          idx in 1 until motionPath.points.lastIndex
      val fillP = if (isControlMid) nodeHandlePaint else selectedNodeFillPaint
      canvas.drawCircle(pt.x, pt.y, anchorR, handleFillPaint)
      canvas.drawCircle(pt.x, pt.y, anchorR, if (isControlMid) nodeHandlePaint else selectionPaint)
      if (!isControlMid) {
        canvas.drawCircle(pt.x, pt.y, anchorR * 0.55f, fillP)
      }
    }
  }

  private fun withAlpha(argb: Int, alpha: Int): Int {
    val origAlpha = Color.alpha(argb)
    val finalAlpha = ((origAlpha / 255f) * alpha).toInt().coerceIn(0, 255)
    return Color.argb(finalAlpha, Color.red(argb), Color.green(argb), Color.blue(argb))
  }

  private fun drawWeightPaintOverlay(
    canvas: Canvas,
    selectionOverlay: RenderSelectionOverlay,
    strokeScale: Float,
  ) {
    val inv = 1f / strokeScale.coerceAtLeast(0.2f)
    if (selectionOverlay.weightOverlayPoints.isNotEmpty()) {
      val dotR = 7f * inv
      for (pt in selectionOverlay.weightOverlayPoints) {
        val w = pt.weight.coerceIn(0f, 1f)
        val heatColor =
          when {
            w < 0.35f -> blendColorArgb(0xFF3B82F6, 0xFF10B981, w / 0.35f)
            w < 0.7f -> blendColorArgb(0xFF10B981, 0xFFFACC15, (w - 0.35f) / 0.35f)
            else -> blendColorArgb(0xFFFACC15, 0xFFEF4444, (w - 0.7f) / 0.3f)
          }
        fillPaint.shader = null
        fillPaint.color = withAlpha(heatColor.toInt(), (110 + (w * 135f).toInt()).coerceIn(90, 245))
        canvas.drawCircle(pt.x, pt.y, dotR * (0.75f + 0.5f * w), fillPaint)
        strokePaint.strokeWidth = 1.5f * inv
        strokePaint.color = Color.WHITE
        canvas.drawCircle(pt.x, pt.y, dotR * (0.75f + 0.5f * w), strokePaint)
      }
    }
    selectionOverlay.weightPaintBrushCenter?.let { center ->
      marqueePaint.strokeWidth = 2f * inv
      marqueePaint.color = 0xFFFF9F1C.toInt()
      canvas.drawCircle(center.x, center.y, selectionOverlay.weightPaintBrushRadius, marqueePaint)
      marqueePaint.color = 0xFF00D2FF.toInt()
    }
  }

  private fun drawRigOverlay(
    canvas: Canvas,
    evaluatedRigs: List<EvaluatedRig>,
    selectionOverlay: RenderSelectionOverlay,
    strokeScale: Float,
  ) {
    val inv = 1f / strokeScale.coerceAtLeast(0.2f)
    val jointR = 6.5f * inv
    val tailR = 4.5f * inv
    val baseHalfWidth = 9.5f * inv

    for (eval in evaluatedRigs) {
      val rig = eval.rig
      if (!rig.isVisible) continue

      // Draw parent->child connector dashed links when bone has local offset from parent tail
      for (bone in rig.bones) {
        if (!bone.isVisible || bone.parentBoneId == null) continue
        val wt = eval.worldTransforms[bone.boneId] ?: continue
        val pWt = eval.worldTransforms[bone.parentBoneId] ?: continue
        if (kotlin.math.hypot((wt.headX - pWt.tailX).toDouble(), (wt.headY - pWt.tailY).toDouble()) > 2.5) {
          marqueePaint.strokeWidth = 1.25f * inv
          marqueePaint.color = 0xAA94A3B8.toInt()
          canvas.drawLine(pWt.tailX, pWt.tailY, wt.headX, wt.headY, marqueePaint)
        }
      }

      // Draw Bones
      for (bone in rig.bones) {
        if (!bone.isVisible) continue
        val wt = eval.worldTransforms[bone.boneId] ?: continue
        val isSelected = bone.boneId == selectionOverlay.selectedBoneId
        val angleRad = atan2((wt.tailY - wt.headY).toDouble(), (wt.tailX - wt.headX).toDouble())
        val perpX = (-sin(angleRad) * baseHalfWidth).toFloat()
        val perpY = (cos(angleRad) * baseHalfWidth).toFloat()
        val shoulderX = wt.headX + (cos(angleRad) * min(wt.length * 0.22f, 18f * inv)).toFloat()
        val shoulderY = wt.headY + (sin(angleRad) * min(wt.length * 0.22f, 18f * inv)).toFloat()

        scratchPath.reset()
        scratchPath.moveTo(wt.headX, wt.headY)
        scratchPath.lineTo(shoulderX + perpX, shoulderY + perpY)
        scratchPath.lineTo(wt.tailX, wt.tailY)
        scratchPath.lineTo(shoulderX - perpX, shoulderY - perpY)
        scratchPath.close()

        fillPaint.shader = null
        val fillAlpha = if (bone.isLocked || bone.constraint.isLocked) 95 else if (isSelected) 185 else 135
        fillPaint.color = withAlpha(bone.colorArgb.toInt(), fillAlpha)
        canvas.drawPath(scratchPath, fillPaint)

        strokePaint.strokeWidth = (if (isSelected) 2.8f else 1.7f) * inv
        strokePaint.color = if (isSelected) Color.WHITE else withAlpha(bone.colorArgb.toInt(), 245)
        canvas.drawPath(scratchPath, strokePaint)

        // Joint Pivot & Tail Handle
        fillPaint.color = if (isSelected) 0xFFFFBE0B.toInt() else Color.WHITE
        canvas.drawCircle(wt.headX, wt.headY, jointR, fillPaint)
        strokePaint.strokeWidth = 1.8f * inv
        strokePaint.color = if (isSelected) 0xFF0F172A.toInt() else withAlpha(bone.colorArgb.toInt(), 255)
        canvas.drawCircle(wt.headX, wt.headY, jointR, strokePaint)

        fillPaint.color = withAlpha(bone.colorArgb.toInt(), 230)
        canvas.drawCircle(wt.tailX, wt.tailY, tailR, fillPaint)
        canvas.drawCircle(wt.tailX, wt.tailY, tailR, strokePaint)
      }

      // Draw IK Targets & Pole Targets
      val ikSize = 9.5f * inv
      for (target in rig.ikTargets) {
        if (!target.enabled) continue
        val endWt = eval.worldTransforms[target.endBoneId]
        val isSel = target.targetId == selectionOverlay.selectedIkTargetId
        if (endWt != null) {
          marqueePaint.strokeWidth = 1.6f * inv
          marqueePaint.color = 0xFFE879F9.toInt()
          canvas.drawLine(endWt.tailX, endWt.tailY, target.x, target.y, marqueePaint)
        }
        if (target.hasPoleTarget) {
          marqueePaint.strokeWidth = 1.4f * inv
          marqueePaint.color = 0xFF38BDF8.toInt()
          canvas.drawLine(target.x, target.y, target.poleX, target.poleY, marqueePaint)
          fillPaint.shader = null
          fillPaint.color = 0xFF38BDF8.toInt()
          canvas.drawCircle(target.poleX, target.poleY, 6f * inv, fillPaint)
        }
        scratchPath.reset()
        scratchPath.moveTo(target.x, target.y - ikSize)
        scratchPath.lineTo(target.x + ikSize, target.y)
        scratchPath.lineTo(target.x, target.y + ikSize)
        scratchPath.lineTo(target.x - ikSize, target.y)
        scratchPath.close()
        fillPaint.shader = null
        fillPaint.color = if (isSel) 0xFFFFBE0B.toInt() else 0xFFD946EF.toInt()
        canvas.drawPath(scratchPath, fillPaint)
        strokePaint.strokeWidth = (if (isSel) 2.5f else 1.8f) * inv
        strokePaint.color = Color.WHITE
        canvas.drawPath(scratchPath, strokePaint)
      }

      // Draw Character Control Handles
      if (rig.showControlHandles) {
        val ctrlR = 12f * inv
        for (ctrl in eval.controlHandles) {
          fillPaint.shader = null
          fillPaint.color = 0xD90F172A.toInt()
          canvas.drawCircle(ctrl.x, ctrl.y, ctrlR, fillPaint)
          strokePaint.strokeWidth = 2.2f * inv
          strokePaint.color = 0xFF00D2FF.toInt()
          canvas.drawCircle(ctrl.x, ctrl.y, ctrlR, strokePaint)
          textPaint.color = Color.WHITE
          textPaint.textSize = 9.5f * inv
          val code =
            when (ctrl.role) {
              com.akstudio.animate.core.model.RigControlRole.BODY -> "BD"
              com.akstudio.animate.core.model.RigControlRole.HIP -> "HP"
              com.akstudio.animate.core.model.RigControlRole.HEAD -> "HD"
              com.akstudio.animate.core.model.RigControlRole.SHOULDER_L -> "LS"
              com.akstudio.animate.core.model.RigControlRole.SHOULDER_R -> "RS"
              com.akstudio.animate.core.model.RigControlRole.HAND_L -> "LH"
              com.akstudio.animate.core.model.RigControlRole.HAND_R -> "RH"
              com.akstudio.animate.core.model.RigControlRole.FOOT_L -> "LF"
              com.akstudio.animate.core.model.RigControlRole.FOOT_R -> "RF"
              com.akstudio.animate.core.model.RigControlRole.NONE -> "C"
            }
          val tw = textPaint.measureText(code)
          canvas.drawText(code, ctrl.x - tw * 0.5f, ctrl.y + textPaint.textSize * 0.35f, textPaint)
        }
      }
    }
    marqueePaint.color = 0xFF00D2FF.toInt()
  }

  private fun drawLipSyncAndFacialOverlays(
    canvas: Canvas,
    project: AnimationProject,
    scene: Scene,
    frameNumber: Int,
    sceneEvaluatedRigs: List<EvaluatedRig>,
    assetsDirectory: File?,
    movieClipTick: Int,
    symbolsById: Map<String, Symbol>,
    assetsById: Map<String, AssetItem>,
    symbolBoundsCache: MutableMap<String, RectF>,
    timelineTimeMsOverride: Long? = null,
  ) {
    val timeMs = timelineTimeMsOverride ?: AudioTimelineController.frameToTimeMs(frameNumber, project.fps)
    val layersById = scene.layers.associateBy { it.layerId }
    val resolvedFrameObjectsById =
      scene.layers
        .asReversed()
        .filter { isLayerEffectivelyVisible(it, layersById) }
        .flatMap { FrameEvaluator.resolveFrameForLayer(it, frameNumber)?.objects.orEmpty() }
        .associateBy { it.objectId }
    val rigMap = sceneEvaluatedRigs.associateBy { it.rig.rigId }

    for (lipTrack in project.lipSyncTracks) {
      if (!lipTrack.isEnabled) continue
      if (lipTrack.targetLayerId.isNotBlank()) {
        val targetLayer = layersById[lipTrack.targetLayerId]
        if (targetLayer != null && !isLayerEffectivelyVisible(targetLayer, layersById)) continue
      }

      val pose = LipSyncEngine.evaluateAtTimeMs(lipTrack, timeMs)
      val facialTrack =
        project.facialTracks.firstOrNull {
          it.characterId == lipTrack.characterId || (lipTrack.rigId != null && it.rigId == lipTrack.rigId)
        }
      val facialState =
        if (facialTrack != null) {
          FacialAnimationEngine.evaluateAtFrame(facialTrack, lipTrack, frameNumber, project.fps)
        } else {
          null
        }

      val (anchorX, anchorY) =
        resolveCharacterMouthAnchor(lipTrack, resolvedFrameObjectsById, rigMap)
      val jawShiftY = (facialState?.jawOpen ?: 0f) * 8f

      val library =
        project.mouthLibraries.firstOrNull {
          it.libraryId == lipTrack.mouthLibraryId || it.characterId == lipTrack.characterId
        } ?: MouthShapeLibraryEngine.createDefaultLibrary(lipTrack.characterId, lipTrack.characterName)

      val shapeAsset = library.shapes[pose.viseme]
      when (shapeAsset?.sourceType) {
        MouthSymbolSourceType.PROJECT_SYMBOL -> {
          val symId = shapeAsset.symbolId
          if (!symId.isNullOrBlank() && symId in symbolsById) {
            val w = library.mouthWidth.coerceIn(24f, 320f)
            val h = library.mouthHeight.coerceIn(16f, 240f)
            val mouthSymInstance =
              AnimationObject(
                objectId = "mouth_sym_${lipTrack.lipSyncTrackId}",
                name = "${lipTrack.characterName} Mouth",
                objectType = ObjectType.SYMBOL_INSTANCE,
                x = anchorX - w * 0.5f,
                y = anchorY - h * 0.5f + jawShiftY,
                width = w,
                height = h,
                symbolId = symId,
              )
            drawObject(
              canvas = canvas,
              project = project,
              obj = mouthSymInstance,
              overrideTintArgb = null,
              overrideTintAmount = 0f,
              opacityMultiplier = 1f,
              assetsDirectory = assetsDirectory,
              sceneFrameNumber = frameNumber,
              movieClipTick = movieClipTick,
              symbolsById = symbolsById,
              assetsById = assetsById,
              symbolBoundsCache = symbolBoundsCache,
              visitedSymbolIds = HashSet(),
              recursionDepth = 0,
            )
          } else {
            drawProceduralMouthObjects(
              canvas, project, library, pose, anchorX, anchorY + jawShiftY,
              assetsDirectory, frameNumber, movieClipTick, symbolsById, assetsById, symbolBoundsCache,
            )
          }
        }
        MouthSymbolSourceType.CUSTOM_VECTOR -> {
          if (shapeAsset.customObjects.isNotEmpty()) {
            canvas.save()
            canvas.translate(anchorX, anchorY + jawShiftY)
            for (customObj in shapeAsset.customObjects) {
              drawObject(
                canvas = canvas,
                project = project,
                obj = customObj,
                overrideTintArgb = null,
                overrideTintAmount = 0f,
                opacityMultiplier = 1f,
                assetsDirectory = assetsDirectory,
                sceneFrameNumber = frameNumber,
                movieClipTick = movieClipTick,
                symbolsById = symbolsById,
                assetsById = assetsById,
                symbolBoundsCache = symbolBoundsCache,
                visitedSymbolIds = HashSet(),
                recursionDepth = 0,
              )
            }
            canvas.restore()
          } else {
            drawProceduralMouthObjects(
              canvas, project, library, pose, anchorX, anchorY + jawShiftY,
              assetsDirectory, frameNumber, movieClipTick, symbolsById, assetsById, symbolBoundsCache,
            )
          }
        }
        else -> {
          drawProceduralMouthObjects(
            canvas, project, library, pose, anchorX, anchorY + jawShiftY,
            assetsDirectory, frameNumber, movieClipTick, symbolsById, assetsById, symbolBoundsCache,
          )
        }
      }
    }
  }

  private fun drawProceduralMouthObjects(
    canvas: Canvas,
    project: AnimationProject,
    library: CharacterMouthLibrary,
    pose: com.akstudio.animate.feature.audio.lipsync.EvaluatedMouthPose,
    centerX: Float,
    centerY: Float,
    assetsDirectory: File?,
    frameNumber: Int,
    movieClipTick: Int,
    symbolsById: Map<String, Symbol>,
    assetsById: Map<String, AssetItem>,
    symbolBoundsCache: MutableMap<String, RectF>,
  ) {
    val mouthObjs =
      MouthShapeLibraryEngine.buildProceduralMouthObjects(
        library = library,
        viseme = pose.viseme,
        centerX = centerX,
        centerY = centerY,
        poseOverride = pose,
      )
    for (mObj in mouthObjs) {
      drawObject(
        canvas = canvas,
        project = project,
        obj = mObj,
        overrideTintArgb = null,
        overrideTintAmount = 0f,
        opacityMultiplier = 1f,
        assetsDirectory = assetsDirectory,
        sceneFrameNumber = frameNumber,
        movieClipTick = movieClipTick,
        symbolsById = symbolsById,
        assetsById = assetsById,
        symbolBoundsCache = symbolBoundsCache,
        visitedSymbolIds = HashSet(),
        recursionDepth = 0,
      )
    }
  }

  private fun resolveCharacterMouthAnchor(
    lipTrack: CharacterLipSyncTrack,
    objectsById: Map<String, AnimationObject>,
    rigsById: Map<String, EvaluatedRig>,
  ): Pair<Float, Float> {
    lipTrack.targetObjectId?.let { oid ->
      objectsById[oid]?.let { obj ->
        return (obj.x + obj.width * 0.5f) to (obj.y + obj.height * 0.5f)
      }
    }
    lipTrack.rigId?.let { rid ->
      rigsById[rid]?.let { eval ->
        val headBone =
          eval.rig.bones.firstOrNull {
            it.partRole == BonePartRole.HEAD || it.name.contains("head", ignoreCase = true)
          }
        if (headBone != null) {
          eval.worldTransforms[headBone.boneId]?.let { wt ->
            return ((wt.headX + wt.tailX) * 0.5f) to ((wt.headY + wt.tailY) * 0.5f)
          }
        }
      }
    }
    return lipTrack.anchorX to lipTrack.anchorY
  }
}
