package com.akstudio.animate.feature.symbols

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.RegistrationPointPreset
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import kotlin.math.max
import kotlin.math.min

object SymbolFactory {

  fun createEmptySymbol(
    name: String,
    type: SymbolType,
    registrationPreset: RegistrationPointPreset = RegistrationPointPreset.CENTER,
    folderId: String? = null,
  ): Symbol =
    createEmptySymbol(
      name = name,
      type = type,
      registrationX = registrationPreset.normX,
      registrationY = registrationPreset.normY,
      folderId = folderId,
    )

  fun createEmptySymbol(
    name: String,
    type: SymbolType,
    registrationX: Float,
    registrationY: Float,
    folderId: String? = null,
  ): Symbol {
    val now = System.currentTimeMillis()
    val symId = IdGenerator.newId("sym")
    val cleanName = name.trim().ifBlank { "Symbol" }

    if (type == SymbolType.BUTTON) {
      val upObj =
        AnimationObject(
          objectId = IdGenerator.newId("obj"),
          name = "$cleanName Up",
          objectType = ObjectType.RECTANGLE,
          x = 0f,
          y = 0f,
          width = 180f,
          height = 64f,
          cornerRadius = 14f,
          fillColorArgb = 0xFF00B4D8,
          strokeColorArgb = 0xFF03045E,
          strokeWidth = 3f,
        )
      val overObj =
        upObj.copy(
          objectId = IdGenerator.newId("obj"),
          name = "$cleanName Over",
          fillColorArgb = 0xFF48CAE4,
          strokeColorArgb = 0xFFFFFFFF,
        )
      val downObj =
        upObj.copy(
          objectId = IdGenerator.newId("obj"),
          name = "$cleanName Down",
          y = 3f,
          fillColorArgb = 0xFF0077B6,
          strokeColorArgb = 0xFF90E0EF,
        )
      val hitObj =
        upObj.copy(
          objectId = IdGenerator.newId("obj"),
          name = "$cleanName Hit",
          opacity = 0.6f,
          fillColorArgb = 0xFF22C55E,
          strokeColorArgb = 0xFF14532D,
        )
      val layer =
        AnimationLayer(
          layerId = IdGenerator.newId("symlayer"),
          layerName = "Button States",
          frames =
            listOf(
              AnimationFrame(frameNumber = ButtonState.UP.frameNumber, frameType = FrameType.KEYFRAME, label = "Up", objects = listOf(upObj)),
              AnimationFrame(frameNumber = ButtonState.OVER.frameNumber, frameType = FrameType.KEYFRAME, label = "Over", objects = listOf(overObj)),
              AnimationFrame(frameNumber = ButtonState.DOWN.frameNumber, frameType = FrameType.KEYFRAME, label = "Down", objects = listOf(downObj)),
              AnimationFrame(frameNumber = ButtonState.HIT.frameNumber, frameType = FrameType.KEYFRAME, label = "Hit", objects = listOf(hitObj)),
            ),
        )
      return Symbol(
        symbolId = symId,
        symbolName = cleanName,
        symbolType = type,
        layers = listOf(layer),
        totalFrames = 4,
        registrationX = registrationX.coerceIn(0f, 1f),
        registrationY = registrationY.coerceIn(0f, 1f),
        folderId = folderId,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
    }

    val defaultObj =
      AnimationObject(
        objectId = IdGenerator.newId("obj"),
        name = cleanName,
        objectType = ObjectType.RECTANGLE,
        x = 0f,
        y = 0f,
        width = 160f,
        height = 160f,
        fillColorArgb = if (type == SymbolType.MOVIE_CLIP) 0xFF7C3AED else 0xFF00D2FF,
        strokeColorArgb = 0xFF141821,
        strokeWidth = 4f,
      )
    val layer =
      AnimationLayer(
        layerId = IdGenerator.newId("symlayer"),
        layerName = "Layer 1",
        frames = listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, objects = listOf(defaultObj))),
      )
    return Symbol(
      symbolId = symId,
      symbolName = cleanName,
      symbolType = type,
      layers = listOf(layer),
      totalFrames = if (type == SymbolType.MOVIE_CLIP) 24 else 1,
      registrationX = registrationX.coerceIn(0f, 1f),
      registrationY = registrationY.coerceIn(0f, 1f),
      folderId = folderId,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
  }

  fun createFromObject(
    source: AnimationObject,
    symbolName: String,
    type: SymbolType = SymbolType.GRAPHIC,
  ): Pair<Symbol, AnimationObject> =
    createFromObjects(
      sources = listOf(source),
      symbolName = symbolName,
      type = type,
    )

  fun createFromObjects(
    sources: List<AnimationObject>,
    symbolName: String,
    type: SymbolType = SymbolType.GRAPHIC,
    registrationX: Float = 0.5f,
    registrationY: Float = 0.5f,
    folderId: String? = null,
  ): Pair<Symbol, AnimationObject> {
    require(sources.isNotEmpty()) { "Cannot create symbol from empty selection" }
    val now = System.currentTimeMillis()
    val symId = IdGenerator.newId("sym")
    val cleanName = symbolName.trim().ifBlank { "Symbol" }

    val (minX, minY, maxX, maxY) = computeGroupBounds(sources)
    val totalW = max(16f, maxX - minX)
    val totalH = max(16f, maxY - minY)

    val normalizedChildren =
      sources.map { src ->
        shiftObject(
          obj = src.copy(objectId = IdGenerator.newId("obj")),
          dx = -minX,
          dy = -minY,
        )
      }

    val frames =
      if (type == SymbolType.BUTTON) {
        val overChildren =
          normalizedChildren.map { ch ->
            ch.copy(
              objectId = IdGenerator.newId("obj"),
              opacity = (ch.opacity * 0.9f).coerceIn(0.4f, 1f),
              strokeColorArgb = 0xFFFFFFFF,
            )
          }
        val downChildren =
          normalizedChildren.map { ch ->
            shiftObject(
              ch.copy(objectId = IdGenerator.newId("obj"), scaleX = ch.scaleX * 0.96f, scaleY = ch.scaleY * 0.96f),
              dx = 0f,
              dy = 3f,
            )
          }
        val hitBox =
          AnimationObject(
            objectId = IdGenerator.newId("obj"),
            name = "$cleanName Hit",
            objectType = ObjectType.RECTANGLE,
            x = 0f,
            y = 0f,
            width = totalW,
            height = totalH,
            opacity = 0.5f,
            fillColorArgb = 0xFF22C55E,
            strokeColorArgb = 0xFF14532D,
            strokeWidth = 2f,
          )
        listOf(
          AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, label = "Up", objects = normalizedChildren),
          AnimationFrame(frameNumber = 2, frameType = FrameType.KEYFRAME, label = "Over", objects = overChildren),
          AnimationFrame(frameNumber = 3, frameType = FrameType.KEYFRAME, label = "Down", objects = downChildren),
          AnimationFrame(frameNumber = 4, frameType = FrameType.KEYFRAME, label = "Hit", objects = listOf(hitBox)),
        )
      } else {
        listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.KEYFRAME, objects = normalizedChildren))
      }

    val layer =
      AnimationLayer(
        layerId = IdGenerator.newId("symlayer"),
        layerName = if (type == SymbolType.BUTTON) "Button States" else "Layer 1",
        frames = frames,
      )
    val totalFrames =
      when (type) {
        SymbolType.BUTTON -> 4
        SymbolType.MOVIE_CLIP -> 24
        SymbolType.GRAPHIC -> 1
      }
    val regX = registrationX.coerceIn(0f, 1f)
    val regY = registrationY.coerceIn(0f, 1f)

    val symbol =
      Symbol(
        symbolId = symId,
        symbolName = cleanName,
        symbolType = type,
        layers = listOf(layer),
        totalFrames = totalFrames,
        registrationX = regX,
        registrationY = regY,
        folderId = folderId,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
    val instance =
      AnimationObject(
        objectId = if (sources.size == 1) sources.first().objectId else IdGenerator.newId("symInst"),
        name = cleanName,
        objectType = ObjectType.SYMBOL_INSTANCE,
        x = minX,
        y = minY,
        width = totalW,
        height = totalH,
        pivotOffsetX = regX,
        pivotOffsetY = regY,
        symbolId = symId,
      )
    return symbol to instance
  }

  fun computeGroupBounds(objects: List<AnimationObject>): FloatArray {
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (obj in objects) {
      if (obj.points.isNotEmpty()) {
        for (pt in obj.points) {
          minX = min(minX, pt.x)
          minY = min(minY, pt.y)
          maxX = max(maxX, pt.x)
          maxY = max(maxY, pt.y)
        }
      }
      if (obj.width > 0f || obj.height > 0f || obj.points.isEmpty()) {
        minX = min(minX, obj.x)
        minY = min(minY, obj.y)
        maxX = max(maxX, obj.x + max(1f, obj.width))
        maxY = max(maxY, obj.y + max(1f, obj.height))
      }
    }
    if (!minX.isFinite()) return floatArrayOf(0f, 0f, 160f, 160f)
    return floatArrayOf(minX, minY, max(minX + 16f, maxX), max(minY + 16f, maxY))
  }

  private fun shiftObject(obj: AnimationObject, dx: Float, dy: Float): AnimationObject =
    obj.copy(
      x = obj.x + dx,
      y = obj.y + dy,
      points =
        if (obj.points.isEmpty()) obj.points
        else obj.points.map { pt ->
          pt.copy(
            x = pt.x + dx,
            y = pt.y + dy,
            controlInX = pt.controlInX?.plus(dx),
            controlInY = pt.controlInY?.plus(dy),
            controlOutX = pt.controlOutX?.plus(dx),
            controlOutY = pt.controlOutY?.plus(dy),
          )
        },
    )
}
