package com.akstudio.animate.feature.audio.mouth

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.CharacterMouthLibrary
import com.akstudio.animate.core.model.FillStyle
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.MouthShapeAsset
import com.akstudio.animate.core.model.MouthSymbolSourceType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StrokeStyle
import com.akstudio.animate.core.model.StrokeType
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.feature.audio.lipsync.EvaluatedMouthPose

object MouthShapeLibraryEngine {

  fun createDefaultLibrary(
    characterId: String = IdGenerator.newId("char"),
    characterName: String = "Character 1",
  ): CharacterMouthLibrary {
    val shapes =
      Viseme.entries.associateWith { viseme ->
        MouthShapeAsset(
          shapeId = IdGenerator.newId("mshape"),
          viseme = viseme,
          label = viseme.label,
          sourceType = MouthSymbolSourceType.DEFAULT_PRESET,
        )
      }
    return CharacterMouthLibrary(
      libraryId = IdGenerator.newId("mlib"),
      characterId = characterId,
      characterName = characterName,
      shapes = shapes,
    )
  }

  fun assignSymbolToViseme(
    library: CharacterMouthLibrary,
    viseme: Viseme,
    symbolId: String,
    symbolLabel: String? = null,
  ): CharacterMouthLibrary {
    val existing =
      library.shapes[viseme]
        ?: MouthShapeAsset(
          shapeId = IdGenerator.newId("mshape"),
          viseme = viseme,
          label = viseme.label,
        )
    val updatedShape =
      existing.copy(
        label = symbolLabel?.ifBlank { null } ?: viseme.label,
        sourceType = MouthSymbolSourceType.PROJECT_SYMBOL,
        symbolId = symbolId,
      )
    return library.copy(shapes = library.shapes + (viseme to updatedShape))
  }

  fun assignCustomVectorToViseme(
    library: CharacterMouthLibrary,
    viseme: Viseme,
    objects: List<AnimationObject>,
  ): CharacterMouthLibrary {
    val existing =
      library.shapes[viseme]
        ?: MouthShapeAsset(
          shapeId = IdGenerator.newId("mshape"),
          viseme = viseme,
          label = viseme.label,
        )
    val updatedShape =
      existing.copy(
        sourceType = MouthSymbolSourceType.CUSTOM_VECTOR,
        symbolId = null,
        customObjects = objects,
      )
    return library.copy(shapes = library.shapes + (viseme to updatedShape))
  }

  fun resetVisemeToDefault(
    library: CharacterMouthLibrary,
    viseme: Viseme,
  ): CharacterMouthLibrary {
    val reset =
      MouthShapeAsset(
        shapeId = library.shapes[viseme]?.shapeId ?: IdGenerator.newId("mshape"),
        viseme = viseme,
        label = viseme.label,
        sourceType = MouthSymbolSourceType.DEFAULT_PRESET,
        symbolId = null,
        customObjects = emptyList(),
      )
    return library.copy(shapes = library.shapes + (viseme to reset))
  }

  fun buildProceduralMouthObjects(
    library: CharacterMouthLibrary,
    viseme: Viseme,
    centerX: Float = 0f,
    centerY: Float = 0f,
    poseOverride: EvaluatedMouthPose? = null,
  ): List<AnimationObject> {
    val w = library.mouthWidth.coerceIn(24f, 260f)
    val h = library.mouthHeight.coerceIn(16f, 200f)
    val aperture = poseOverride?.aperture ?: viseme.defaultAperture
    val widthNorm = poseOverride?.width ?: viseme.defaultWidth
    val roundness = poseOverride?.roundness ?: viseme.defaultRoundness

    val effW = w * widthNorm.coerceIn(0.28f, 1.15f)
    val effH = (h * aperture).coerceIn(2f, h * 1.15f)
    val out = ArrayList<AnimationObject>(4)

    if (aperture <= 0.06f) {
      val lipThickness = (h * 0.14f).coerceIn(2f, 8f)
      val yOffset = if (viseme == Viseme.SMILE) -effW * 0.08f else 0f
      val pts =
        listOf(
          PathPoint(centerX - effW * 0.5f, centerY + yOffset),
          PathPoint(centerX, centerY - yOffset * 0.7f),
          PathPoint(centerX + effW * 0.5f, centerY + yOffset),
        )
      out.add(
        AnimationObject(
          objectId = IdGenerator.newId("mobj"),
          name = "${viseme.code}_Line",
          objectType = ObjectType.PEN_PATH,
          x = centerX - effW * 0.5f,
          y = centerY - lipThickness,
          width = effW,
          height = lipThickness * 2f,
          points = pts,
          fillColorArgb = null,
          strokeColorArgb = library.lipColorArgb,
          strokeWidth = lipThickness,
          fillStyle = FillStyle(type = FillType.NONE),
          strokeStyle = StrokeStyle(type = StrokeType.SOLID, colorArgb = library.lipColorArgb, width = lipThickness),
        ),
      )
      return out
    }

    // Outer cavity + lip ring
    val left = centerX - effW * 0.5f
    val top = centerY - effH * 0.5f
    out.add(
      AnimationObject(
        objectId = IdGenerator.newId("mobj"),
        name = "${viseme.code}_Cavity",
        objectType = if (roundness >= 0.45f) ObjectType.OVAL else ObjectType.RECTANGLE,
        x = left,
        y = top,
        width = effW,
        height = effH,
        cornerRadius = if (roundness >= 0.45f) 0f else (effH * 0.45f),
        fillColorArgb = library.innerMouthColorArgb,
        strokeColorArgb = library.lipColorArgb,
        strokeWidth = (h * 0.11f).coerceIn(2f, 7f),
      ),
    )

    // Upper teeth row for F/V, TH, WIDE, SMILE, E, L, A, OPEN
    if (viseme in setOf(Viseme.F_V, Viseme.TH, Viseme.WIDE, Viseme.SMILE, Viseme.E, Viseme.L, Viseme.A, Viseme.OPEN)) {
      val teethW = effW * 0.74f
      val teethH = (effH * 0.28f).coerceIn(3f, effH * 0.45f)
      out.add(
        AnimationObject(
          objectId = IdGenerator.newId("mobj"),
          name = "${viseme.code}_Teeth",
          objectType = ObjectType.RECTANGLE,
          x = centerX - teethW * 0.5f,
          y = top + 1.5f,
          width = teethW,
          height = teethH,
          cornerRadius = 3f,
          fillColorArgb = library.teethColorArgb,
          strokeColorArgb = null,
          strokeWidth = 0f,
          strokeStyle = StrokeStyle(type = StrokeType.NONE, width = 0f),
        ),
      )
    }

    // Tongue accent for OPEN, A, L, TH
    if (viseme in setOf(Viseme.OPEN, Viseme.A, Viseme.L, Viseme.TH)) {
      val tongueW = effW * 0.54f
      val tongueH = (effH * 0.36f).coerceIn(4f, effH * 0.55f)
      val tongueY = if (viseme == Viseme.L || viseme == Viseme.TH) centerY - tongueH * 0.2f else top + effH - tongueH
      out.add(
        AnimationObject(
          objectId = IdGenerator.newId("mobj"),
          name = "${viseme.code}_Tongue",
          objectType = ObjectType.OVAL,
          x = centerX - tongueW * 0.5f,
          y = tongueY,
          width = tongueW,
          height = tongueH,
          fillColorArgb = library.tongueColorArgb,
          strokeColorArgb = null,
          strokeWidth = 0f,
          strokeStyle = StrokeStyle(type = StrokeType.NONE, width = 0f),
        ),
      )
    }
    return out
  }

  /**
   * Converts any viseme preset (or custom mouth shape) into an editable Phase 5 Graphic Symbol.
   */
  fun convertVisemeToSymbol(
    library: CharacterMouthLibrary,
    viseme: Viseme,
    symbolName: String = "${library.characterName} - ${viseme.label}",
  ): Pair<Symbol, CharacterMouthLibrary> {
    val existingObjects =
      library.shapes[viseme]?.customObjects?.takeIf { it.isNotEmpty() }
        ?: buildProceduralMouthObjects(library, viseme, centerX = 100f, centerY = 100f)

    val now = System.currentTimeMillis()
    val symbolId = IdGenerator.newId("sym")
    val layerId = IdGenerator.newId("layer")
    val symbol =
      Symbol(
        symbolId = symbolId,
        symbolName = symbolName.trim().ifBlank { "Mouth ${viseme.label}" },
        symbolType = SymbolType.GRAPHIC,
        layers =
          listOf(
            AnimationLayer(
              layerId = layerId,
              layerName = "Mouth Vector",
              layerType = LayerType.NORMAL,
              frames =
                listOf(
                  AnimationFrame(
                    frameNumber = 1,
                    frameType = FrameType.KEYFRAME,
                    objects = existingObjects,
                  ),
                ),
            ),
          ),
        totalFrames = 1,
        registrationX = 0.5f,
        registrationY = 0.5f,
        createdAtMillis = now,
        updatedAtMillis = now,
      )
    val updatedLib = assignSymbolToViseme(library, viseme, symbolId, symbol.symbolName)
    return symbol to updatedLib
  }
}
