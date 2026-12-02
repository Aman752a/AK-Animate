package com.akstudio.animate.feature.motion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.common.StudioSectionLabel
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.MotionTrackProperty
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenPropertyTrack
import com.akstudio.animate.core.model.TweenType
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MotionEditorPanel(
  activeTween: TweenData?,
  currentFrameNumber: Int,
  shapeTweenWarning: String?,
  isTweenEditingMode: Boolean,
  onCreateMotionTween: () -> Unit,
  onCreateClassicTween: (EasingType) -> Unit,
  onCreateShapeTween: () -> Unit,
  onUpdateTween: ((TweenData) -> TweenData) -> Unit,
  onAdjustDuration: (Int) -> Unit,
  onSetMotionPathMode: (MotionPathMode) -> Unit,
  onToggleOrientToPath: (Boolean) -> Unit,
  onToggleTweenEditingMode: () -> Unit,
  onRemoveTween: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(title = "Motion Editor", icon = Icons.Default.Timeline)
    Column(
      modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (activeTween == null) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainer,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Frame $currentFrameNumber • No Active Tween",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Create a Motion Tween for object paths & property tracks, Classic Tween for keyframe interpolation, or Shape Tween to morph vector shapes.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              onClick = onCreateMotionTween,
              modifier = Modifier.fillMaxWidth().testTag("motion_create_motion_tween"),
            ) {
              Text("Create Motion Tween")
            }
            OutlinedButton(
              onClick = { onCreateClassicTween(EasingType.EASE_IN_OUT) },
              modifier = Modifier.fillMaxWidth().testTag("motion_create_classic_tween"),
            ) {
              Text("Create Classic Tween")
            }
            OutlinedButton(
              onClick = onCreateShapeTween,
              modifier = Modifier.fillMaxWidth().testTag("motion_create_shape_tween"),
            ) {
              Text("Create Shape Tween")
            }
          }
        }
        return@Column
      }

      val duration = (activeTween.endFrame - activeTween.startFrame).coerceAtLeast(1)
      val normPlayhead =
        ((currentFrameNumber - activeTween.startFrame).toFloat() / duration.toFloat()).coerceIn(0f, 1f)

      // Active Tween Header + Duration + Editing Mode
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${activeTween.tweenType.name} TWEEN",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "F${activeTween.startFrame} → F${activeTween.endFrame} ($duration f)",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Duration", style = MaterialTheme.typography.labelSmall)
              Spacer(Modifier.width(6.dp))
              IconButton(
                onClick = { onAdjustDuration(-1) },
                enabled = duration > 1,
                modifier = Modifier.size(28.dp).testTag("motion_duration_minus"),
              ) {
                Icon(Icons.Default.Remove, contentDescription = "Decrease Duration", modifier = Modifier.size(16.dp))
              }
              Text("$duration f", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
              IconButton(
                onClick = { onAdjustDuration(1) },
                modifier = Modifier.size(28.dp).testTag("motion_duration_plus"),
              ) {
                Icon(Icons.Default.Add, contentDescription = "Increase Duration", modifier = Modifier.size(16.dp))
              }
            }

            FilterChip(
              selected = isTweenEditingMode,
              onClick = onToggleTweenEditingMode,
              label = { Text("Edit Mode", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("motion_edit_mode_chip"),
            )
          }
        }
      }

      if (!shapeTweenWarning.isNullOrBlank() && activeTween.tweenType == TweenType.SHAPE) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth().testTag("motion_shape_warning"),
        ) {
          Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(16.dp))
            Text(
              text = shapeTweenWarning,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }

      // Motion Path Controls (for Motion Tween)
      if (activeTween.tweenType == TweenType.MOTION) {
        StudioSectionLabel("MOTION PATH")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(
            MotionPathMode.STRAIGHT to "Straight",
            MotionPathMode.CURVED to "Curved",
            MotionPathMode.BEZIER to "Bezier",
          ).forEach { (mode, label) ->
            FilterChip(
              selected = activeTween.motionPath.mode == mode,
              onClick = { onSetMotionPathMode(mode) },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("motion_path_${mode.name.lowercase()}"),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Orient Object Along Path", style = MaterialTheme.typography.bodySmall)
          Switch(
            checked = activeTween.motionPath.orientToPath,
            onCheckedChange = onToggleOrientToPath,
            modifier = Modifier.testTag("motion_orient_to_path"),
          )
        }
      }

      // Graphical Easing Curve Editor
      EasingCurveEditor(
        easingType = activeTween.easingType,
        p1x = activeTween.customBezierP1X,
        p1y = activeTween.customBezierP1Y,
        p2x = activeTween.customBezierP2X,
        p2y = activeTween.customBezierP2Y,
        onSelectEasing = { preset ->
          onUpdateTween { tw -> tw.copy(easingType = preset) }
        },
        onBezierControlPointsChanged = { x1, y1, x2, y2 ->
          onUpdateTween { tw ->
            tw.copy(
              easingType = EasingType.CUBIC_BEZIER,
              customBezierP1X = x1,
              customBezierP1Y = y1,
              customBezierP2X = x2,
              customBezierP2Y = y2,
            )
          }
        },
      )

      if (activeTween.tweenType != TweenType.SHAPE) {
        HorizontalDivider()
        StudioSectionLabel("PROPERTY TRACKS")

        MotionTrackProperty.entries.forEach { prop ->
          val track =
            activeTween.propertyTracks.firstOrNull { it.property == prop }
              ?: TweenPropertyTrack(property = prop)
          MotionPropertyTrackCard(
            property = prop,
            tween = activeTween,
            track = track,
            normalizedPlayhead = normPlayhead,
            onUpdateTween = onUpdateTween,
          )
        }
      }

      OutlinedButton(
        onClick = onRemoveTween,
        modifier = Modifier.fillMaxWidth().testTag("motion_remove_tween"),
      ) {
        Text("Remove Tween")
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun MotionPropertyTrackCard(
  property: MotionTrackProperty,
  tween: TweenData,
  track: TweenPropertyTrack,
  normalizedPlayhead: Float,
  onUpdateTween: ((TweenData) -> TweenData) -> Unit,
) {
  var showTrackEasingMenu by remember { mutableStateOf(false) }

  val title =
    when (property) {
      MotionTrackProperty.POSITION_X -> "X Position"
      MotionTrackProperty.POSITION_Y -> "Y Position"
      MotionTrackProperty.ROTATION -> "Rotation"
      MotionTrackProperty.SCALE -> "Scale"
      MotionTrackProperty.OPACITY -> "Opacity"
    }

  val valueSummary =
    when (property) {
      MotionTrackProperty.POSITION_X -> "${tween.startX.roundToInt()} → ${tween.endX.roundToInt()} px"
      MotionTrackProperty.POSITION_Y -> "${tween.startY.roundToInt()} → ${tween.endY.roundToInt()} px"
      MotionTrackProperty.ROTATION -> "${tween.startRotation.roundToInt()}° → ${tween.endRotation.roundToInt()}°"
      MotionTrackProperty.SCALE ->
        "${String.format("%.2f", tween.startScaleX)}x → ${String.format("%.2f", tween.endScaleX)}x"
      MotionTrackProperty.OPACITY ->
        "${(tween.startOpacity * 100f).roundToInt()}% → ${(tween.endOpacity * 100f).roundToInt()}%"
    }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("motion_track_${property.name.lowercase()}"),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
          Text(valueSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Box {
          Surface(
            onClick = { showTrackEasingMenu = true },
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.testTag("motion_track_easing_${property.name.lowercase()}"),
          ) {
            Text(
              text = track.easingType?.let(::easingDisplayLabel) ?: "Inherit",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          DropdownMenu(expanded = showTrackEasingMenu, onDismissRequest = { showTrackEasingMenu = false }) {
            DropdownMenuItem(
              text = { Text("Inherit (${easingDisplayLabel(tween.easingType)})") },
              onClick = {
                showTrackEasingMenu = false
                onUpdateTween { tw ->
                  TweenController.upsertPropertyTrack(tw, property) { it.copy(easingType = null) }
                }
              },
            )
            EasingType.entries.forEach { easing ->
              DropdownMenuItem(
                text = { Text(easingDisplayLabel(easing)) },
                onClick = {
                  showTrackEasingMenu = false
                  onUpdateTween { tw ->
                    TweenController.upsertPropertyTrack(tw, property) { it.copy(easingType = easing) }
                  }
                },
              )
            }
          }
        }
      }

      // Direct End-Value adjustment slider for this track
      when (property) {
        MotionTrackProperty.POSITION_X -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("End X", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
            IconButton(
              onClick = { onUpdateTween { it.copy(endX = it.endX - 20f) } },
              modifier = Modifier.size(26.dp).testTag("motion_track_x_minus"),
            ) { Icon(Icons.Default.Remove, contentDescription = "Decrease End X", modifier = Modifier.size(14.dp)) }
            Slider(
              value = tween.endX.coerceIn(-400f, 2400f),
              onValueChange = { nx -> onUpdateTween { it.copy(endX = nx) } },
              valueRange = -400f..2400f,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = { onUpdateTween { it.copy(endX = it.endX + 20f) } },
              modifier = Modifier.size(26.dp).testTag("motion_track_x_plus"),
            ) { Icon(Icons.Default.Add, contentDescription = "Increase End X", modifier = Modifier.size(14.dp)) }
          }
        }
        MotionTrackProperty.POSITION_Y -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("End Y", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
            IconButton(
              onClick = { onUpdateTween { it.copy(endY = it.endY - 20f) } },
              modifier = Modifier.size(26.dp).testTag("motion_track_y_minus"),
            ) { Icon(Icons.Default.Remove, contentDescription = "Decrease End Y", modifier = Modifier.size(14.dp)) }
            Slider(
              value = tween.endY.coerceIn(-400f, 1600f),
              onValueChange = { ny -> onUpdateTween { it.copy(endY = ny) } },
              valueRange = -400f..1600f,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = { onUpdateTween { it.copy(endY = it.endY + 20f) } },
              modifier = Modifier.size(26.dp).testTag("motion_track_y_plus"),
            ) { Icon(Icons.Default.Add, contentDescription = "Increase End Y", modifier = Modifier.size(14.dp)) }
          }
        }
        MotionTrackProperty.ROTATION -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("End°", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
            Slider(
              value = tween.endRotation.coerceIn(-720f, 720f),
              onValueChange = { nr -> onUpdateTween { it.copy(endRotation = nr) } },
              valueRange = -720f..720f,
              modifier = Modifier.weight(1f).testTag("motion_track_rotation_slider"),
            )
          }
        }
        MotionTrackProperty.SCALE -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scale", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
            Slider(
              value = tween.endScaleX.coerceIn(0.1f, 4f),
              onValueChange = { ns -> onUpdateTween { it.copy(endScaleX = ns, endScaleY = ns) } },
              valueRange = 0.1f..4f,
              modifier = Modifier.weight(1f).testTag("motion_track_scale_slider"),
            )
          }
        }
        MotionTrackProperty.OPACITY -> {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Alpha", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
            Slider(
              value = tween.endOpacity.coerceIn(0f, 1f),
              onValueChange = { no -> onUpdateTween { it.copy(endOpacity = no) } },
              valueRange = 0f..1f,
              modifier = Modifier.weight(1f).testTag("motion_track_opacity_slider"),
            )
          }
        }
      }

      // Per-property Timing Window (Start .. End normalized span)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Timing: ${(track.startNormalizedTime * 100f).roundToInt()}% – ${(track.endNormalizedTime * 100f).roundToInt()}%",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (normalizedPlayhead in 0.05f..0.95f) {
          Surface(
            onClick = {
              onUpdateTween { tw ->
                TweenController.upsertPropertyTrack(tw, property) { tr ->
                  TweenController.addOrUpdateTrackKeyframe(tr, normalizedPlayhead, normalizedPlayhead)
                }
              }
            },
            shape = RoundedCornerShape(4.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.testTag("motion_track_add_kf_${property.name.lowercase()}"),
          ) {
            Text(
              text = "+ Key (${track.keyframes.size})",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }
      RangeSlider(
        value = track.startNormalizedTime.coerceIn(0f, 0.95f)..track.endNormalizedTime.coerceIn(0.05f, 1f),
        onValueChange = { range ->
          val s = range.start.coerceIn(0f, 0.94f)
          val e = range.endInclusive.coerceIn(s + 0.05f, 1f)
          onUpdateTween { tw ->
            TweenController.upsertPropertyTrack(tw, property) {
              it.copy(startNormalizedTime = s, endNormalizedTime = e)
            }
          }
        },
        valueRange = 0f..1f,
        modifier = Modifier.testTag("motion_track_timing_${property.name.lowercase()}"),
      )
    }
  }
}
