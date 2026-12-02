package com.akstudio.animate.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.FacialExpressionPreset
import com.akstudio.animate.core.model.MouthSymbolSourceType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.feature.audio.facial.FacialAnimationEngine
import com.akstudio.animate.feature.audio.mouth.MouthShapeLibraryEngine
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MouthsAndFacialPanel(
  project: AnimationProject,
  currentFrame: Int,
  selectedLipSyncTrackId: String?,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
) {
  var selectedViseme by remember { mutableStateOf(Viseme.OPEN) }
  var showSymbolAssignMenu by remember { mutableStateOf(false) }

  val activeLipTrack =
    remember(project.lipSyncTracks, selectedLipSyncTrackId) {
      project.lipSyncTracks.firstOrNull { it.lipSyncTrackId == selectedLipSyncTrackId }
        ?: project.lipSyncTracks.firstOrNull()
    }
  val activeCharacterId = activeLipTrack?.characterId ?: project.mouthLibraries.firstOrNull()?.characterId ?: "char_default"
  val activeCharacterName = activeLipTrack?.characterName ?: "Character 1"
  val activeLibrary =
    remember(project.mouthLibraries, activeLipTrack) {
      project.mouthLibraries.firstOrNull {
        it.libraryId == activeLipTrack?.mouthLibraryId || it.characterId == activeCharacterId
      } ?: MouthShapeLibraryEngine.createDefaultLibrary(activeCharacterId, activeCharacterName)
    }

  val activeFacialTrack =
    remember(project.facialTracks, activeCharacterId, activeLipTrack) {
      project.facialTracks.firstOrNull {
        it.characterId == activeCharacterId || (activeLipTrack?.rigId != null && it.rigId == activeLipTrack.rigId)
      }
    }
  val evalFacial =
    remember(activeFacialTrack, activeLipTrack, currentFrame, project.fps) {
      FacialAnimationEngine.evaluateAtFrame(activeFacialTrack, activeLipTrack, currentFrame, project.fps)
    }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Character Mouth Shape Library (All 16 Visemes)
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().testTag("mouth_shape_editor_card"),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Mouth Shape Library • ${activeLibrary.characterName}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )

        // All 16 Visemes grid
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Viseme.entries.forEach { viseme ->
            val shape = activeLibrary.shapes[viseme]
            val isSel = viseme == selectedViseme
            val isSym = shape?.sourceType == MouthSymbolSourceType.PROJECT_SYMBOL && shape.symbolId != null
            Surface(
              onClick = { selectedViseme = viseme },
              shape = RoundedCornerShape(8.dp),
              color =
                if (isSel) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
              border =
                BorderStroke(
                  width = if (isSel) 2.dp else 1.dp,
                  color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
              modifier = Modifier.width(68.dp).testTag("mouth_viseme_tile_${viseme.name.lowercase()}"),
            ) {
              Column(
                modifier = Modifier.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                MouthPreviewCanvas(
                  library = activeLibrary,
                  viseme = viseme,
                  modifier = Modifier.size(44.dp, 30.dp),
                )
                Text(
                  text = if (isSym) "${viseme.code}*" else viseme.code,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                  maxLines = 1,
                )
              }
            }
          }
        }

        // Selected Viseme Controls (Symbol bind, Reset, Convert to Symbol)
        val selShape = activeLibrary.shapes[selectedViseme]
        val boundSymName =
          selShape?.symbolId?.let { id -> project.symbols.firstOrNull { it.symbolId == id }?.symbolName }
        Text(
          text = "Selected: ${selectedViseme.label} (${if (boundSymName != null) "Symbol: $boundSymName" else selShape?.sourceType?.name ?: "DEFAULT_PRESET"})",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box {
            OutlinedButton(
              onClick = { showSymbolAssignMenu = true },
              enabled = project.symbols.isNotEmpty(),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("assign_mouth_symbol_btn"),
            ) {
              Text("Assign Symbol", style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(expanded = showSymbolAssignMenu, onDismissRequest = { showSymbolAssignMenu = false }) {
              project.symbols.forEach { sym ->
                DropdownMenuItem(
                  text = { Text("${sym.symbolName} (${sym.symbolType.name})") },
                  onClick = {
                    showSymbolAssignMenu = false
                    callbacks.onAssignSymbolToViseme(activeLibrary.libraryId, selectedViseme, sym.symbolId)
                  },
                )
              }
            }
          }

          FilledTonalButton(
            onClick = { callbacks.onConvertVisemeToSymbol(activeLibrary.libraryId, selectedViseme) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("convert_viseme_to_symbol_btn"),
          ) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("To Symbol", style = MaterialTheme.typography.labelSmall)
          }

          IconButton(
            onClick = { callbacks.onResetVisemeToDefault(activeLibrary.libraryId, selectedViseme) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = "Reset Viseme Shape")
          }
        }

        // Mouth Size Sliders
        Text(
          text = "Mouth Scale: ${activeLibrary.mouthWidth.roundToInt()}×${activeLibrary.mouthHeight.roundToInt()}px",
          style = MaterialTheme.typography.labelSmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Slider(
            value = activeLibrary.mouthWidth,
            onValueChange = { w ->
              callbacks.onUpdateMouthLibraryStyle(activeLibrary.libraryId) { it.copy(mouthWidth = w) }
            },
            valueRange = 32f..220f,
            modifier = Modifier.weight(1f),
          )
          Slider(
            value = activeLibrary.mouthHeight,
            onValueChange = { h ->
              callbacks.onUpdateMouthLibraryStyle(activeLibrary.libraryId) { it.copy(mouthHeight = h) }
            },
            valueRange = 20f..160f,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // 2. Facial Animation & Rig Integration (Phase 6 Non-Destructive Layer)
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().testTag("facial_animation_card"),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Facial Animation (F$currentFrame)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-Jaw", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(4.dp))
            Switch(
              checked = activeFacialTrack?.autoJawFromLipSync ?: true,
              onCheckedChange = { enabled ->
                callbacks.onSetFacialAutoJaw(
                  activeCharacterId,
                  activeLipTrack?.rigId,
                  enabled,
                  activeFacialTrack?.jawSensitivity ?: 0.65f,
                )
              },
            )
          }
        }

        Text("Expression Presets", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          FacialExpressionPreset.entries.forEach { preset ->
            FilterChip(
              selected = evalFacial.expression == preset,
              onClick = {
                callbacks.onApplyFacialExpressionPreset(activeCharacterId, activeLipTrack?.rigId, currentFrame, preset)
              },
              label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("facial_preset_${preset.name.lowercase()}"),
            )
          }
        }

        Text(
          text = "Head Tilt: ${evalFacial.headTiltDeg.roundToInt()}° • Nod: ${evalFacial.headNodDeg.roundToInt()}° • Jaw: ${(evalFacial.jawOpen * 100).roundToInt()}%",
          style = MaterialTheme.typography.labelSmall,
        )
        Slider(
          value = evalFacial.headTiltDeg,
          onValueChange = { tilt ->
            callbacks.onUpsertFacialKeyframe(activeCharacterId, activeLipTrack?.rigId, currentFrame) {
              it.copy(headTiltDeg = tilt)
            }
          },
          valueRange = -25f..25f,
        )
        Slider(
          value = evalFacial.headNodDeg,
          onValueChange = { nod ->
            callbacks.onUpsertFacialKeyframe(activeCharacterId, activeLipTrack?.rigId, currentFrame) {
              it.copy(headNodDeg = nod)
            }
          },
          valueRange = -20f..20f,
        )

        Text(
          text = "Eyebrow: ${(evalFacial.eyebrowLift * 100).roundToInt()}% • Blink L: ${(evalFacial.eyeBlinkLeft * 100).roundToInt()}% • Blink R: ${(evalFacial.eyeBlinkRight * 100).roundToInt()}%",
          style = MaterialTheme.typography.labelSmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Slider(
            value = evalFacial.eyebrowLift,
            onValueChange = { brow ->
              callbacks.onUpsertFacialKeyframe(activeCharacterId, activeLipTrack?.rigId, currentFrame) {
                it.copy(eyebrowLift = brow)
              }
            },
            valueRange = -1f..1f,
            modifier = Modifier.weight(1f),
          )
          Slider(
            value = evalFacial.eyeBlinkLeft,
            onValueChange = { bl ->
              callbacks.onUpsertFacialKeyframe(activeCharacterId, activeLipTrack?.rigId, currentFrame) {
                it.copy(eyeBlinkLeft = bl, eyeBlinkRight = bl)
              }
            },
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
          )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilledTonalButton(
            onClick = {
              callbacks.onUpsertFacialKeyframe(activeCharacterId, activeLipTrack?.rigId, currentFrame) { it }
            },
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("insert_facial_keyframe_btn"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Key Facial Pose", style = MaterialTheme.typography.labelSmall)
          }
          IconButton(
            onClick = { callbacks.onDeleteFacialKeyframe(activeCharacterId, currentFrame) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Default.Delete, contentDescription = "Delete Facial Keyframe", tint = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}

@Composable
private fun MouthPreviewCanvas(
  library: com.akstudio.animate.core.model.CharacterMouthLibrary,
  viseme: Viseme,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val objects = MouthShapeLibraryEngine.buildProceduralMouthObjects(library, viseme, centerX = 0f, centerY = 0f)
    val sx = (size.width / library.mouthWidth.coerceAtLeast(24f)).coerceAtMost(0.8f)
    val sy = (size.height / library.mouthHeight.coerceAtLeast(16f)).coerceAtMost(0.8f)
    val scale = minOf(sx, sy).coerceAtLeast(0.25f)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f

    for (obj in objects) {
      val fill = obj.fillColorArgb?.let { Color(it.toInt()) }
      val stroke = obj.strokeColorArgb?.let { Color(it.toInt()) }
      val topLeft = Offset(cx + obj.x * scale, cy + obj.y * scale)
      val boxSize = Size(obj.width * scale, obj.height * scale)

      when (obj.objectType) {
        ObjectType.OVAL -> {
          if (fill != null) drawOval(color = fill, topLeft = topLeft, size = boxSize)
          if (stroke != null && obj.strokeWidth > 0f) {
            drawOval(color = stroke, topLeft = topLeft, size = boxSize, style = Stroke(width = (obj.strokeWidth * scale).coerceAtLeast(1.5f)))
          }
        }
        ObjectType.RECTANGLE -> {
          val cr = CornerRadius(obj.cornerRadius * scale, obj.cornerRadius * scale)
          if (fill != null) drawRoundRect(color = fill, topLeft = topLeft, size = boxSize, cornerRadius = cr)
          if (stroke != null && obj.strokeWidth > 0f) {
            drawRoundRect(
              color = stroke,
              topLeft = topLeft,
              size = boxSize,
              cornerRadius = cr,
              style = Stroke(width = (obj.strokeWidth * scale).coerceAtLeast(1.5f)),
            )
          }
        }
        ObjectType.PEN_PATH -> {
          if (obj.points.size >= 2 && stroke != null) {
            for (i in 0 until obj.points.lastIndex) {
              val p0 = obj.points[i]
              val p1 = obj.points[i + 1]
              drawLine(
                color = stroke,
                start = Offset(cx + p0.x * scale, cy + p0.y * scale),
                end = Offset(cx + p1.x * scale, cy + p1.y * scale),
                strokeWidth = (obj.strokeWidth * scale).coerceAtLeast(2f),
              )
            }
          }
        }
        else -> Unit
      }
    }
  }
}
