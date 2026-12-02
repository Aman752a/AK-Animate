package com.akstudio.animate.feature.rigging

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.IkSolverMode
import com.akstudio.animate.core.model.IkTarget
import com.akstudio.animate.core.model.JointConstraint
import com.akstudio.animate.core.model.JointConstraintType
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigPose
import com.akstudio.animate.core.model.WeightPaintMode
import kotlin.math.roundToInt

private val rigColorSwatches =
  listOf(
    0xFF00D2FFL,
    0xFF2EC4B6L,
    0xFFFF9F1CL,
    0xFFE71D36L,
    0xFF8338ECL,
    0xFFFFBE0BL,
  )

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RigBoneAndIkSection(
  activeRig: CharacterRig,
  selectedBone: RigBone?,
  selectedIkTargetId: String?,
  onRenameBone: (String, String) -> Unit,
  onSetBoneColor: (String, Long) -> Unit,
  onUpdateBoneGeometry: (String, Float, Float) -> Unit,
  onUpdateBoneConstraint: (String, JointConstraint) -> Unit,
  onCaptureBindPose: () -> Unit,
  onResetToBindPose: () -> Unit,
  onToggleIkForBone: (String) -> Unit,
  onUpdateIkTarget: (String, (IkTarget) -> IkTarget) -> Unit,
  onDeleteIkTarget: (String) -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Bone, Constraints & IK",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedButton(
            onClick = onCaptureBindPose,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_capture_bind_btn"),
          ) {
            Text("Set Bind", style = MaterialTheme.typography.labelSmall)
          }
          OutlinedButton(
            onClick = onResetToBindPose,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_reset_bind_btn"),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("Reset", style = MaterialTheme.typography.labelSmall)
          }
        }
      }

      if (selectedBone != null) {
        var nameDraft by remember(selectedBone.boneId, selectedBone.name) { mutableStateOf(selectedBone.name) }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = nameDraft,
            onValueChange = { nameDraft = it },
            label = { Text("Bone Name") },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("rig_bone_name_input"),
          )
          OutlinedButton(
            onClick = { onRenameBone(selectedBone.boneId, nameDraft) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_rename_bone_btn"),
          ) {
            Text("Rename", style = MaterialTheme.typography.labelSmall)
          }
        }

        // Color swatches
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Color", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          rigColorSwatches.forEachIndexed { idx, argb ->
            val selected = selectedBone.colorArgb == argb
            Box(
              modifier =
                Modifier
                  .size(26.dp)
                  .clip(CircleShape)
                  .background(Color(argb))
                  .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                  )
                  .clickable { onSetBoneColor(selectedBone.boneId, argb) }
                  .testTag("rig_bone_color_$idx"),
            )
          }
        }

        // Length & Local Rotation sliders
        Text(
          text = "Length: ${selectedBone.length.roundToInt()}px • Local Rot: ${selectedBone.localRotationDeg.roundToInt()}°",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
          value = selectedBone.length.coerceIn(16f, 300f),
          onValueChange = { len -> onUpdateBoneGeometry(selectedBone.boneId, len, selectedBone.localRotationDeg) },
          valueRange = 16f..300f,
          modifier = Modifier.testTag("rig_bone_length_slider"),
        )
        Slider(
          value = selectedBone.localRotationDeg.coerceIn(-180f, 180f),
          onValueChange = { rot -> onUpdateBoneGeometry(selectedBone.boneId, selectedBone.length, rot) },
          valueRange = -180f..180f,
          modifier = Modifier.testTag("rig_bone_rotation_slider"),
        )

        // Joint Constraint Controls
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Joint Constraint", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Lock", style = MaterialTheme.typography.labelSmall)
            Switch(
              checked = selectedBone.constraint.isLocked,
              onCheckedChange = { locked ->
                onUpdateBoneConstraint(selectedBone.boneId, selectedBone.constraint.copy(isLocked = locked))
              },
              modifier = Modifier.testTag("rig_joint_lock_switch"),
            )
          }
        }
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          JointConstraintType.entries.forEach { cType ->
            FilterChip(
              selected = selectedBone.constraint.type == cType,
              onClick = {
                onUpdateBoneConstraint(selectedBone.boneId, selectedBone.constraint.copy(type = cType))
              },
              label = { Text(cType.name, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("rig_constraint_${cType.name.lowercase()}"),
            )
          }
        }
        if (selectedBone.constraint.type == JointConstraintType.HINGE ||
          selectedBone.constraint.type == JointConstraintType.LIMITED
        ) {
          Text(
            text = "Min: ${selectedBone.constraint.minRotationDeg.roundToInt()}°  •  Max: ${selectedBone.constraint.maxRotationDeg.roundToInt()}°",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Slider(
            value = selectedBone.constraint.minRotationDeg.coerceIn(-180f, 180f),
            onValueChange = { minV ->
              val safeMax = maxOf(minV, selectedBone.constraint.maxRotationDeg)
              onUpdateBoneConstraint(
                selectedBone.boneId,
                selectedBone.constraint.copy(minRotationDeg = minV, maxRotationDeg = safeMax),
              )
            },
            valueRange = -180f..180f,
            modifier = Modifier.testTag("rig_constraint_min_slider"),
          )
          Slider(
            value = selectedBone.constraint.maxRotationDeg.coerceIn(-180f, 180f),
            onValueChange = { maxV ->
              val safeMin = minOf(selectedBone.constraint.minRotationDeg, maxV)
              onUpdateBoneConstraint(
                selectedBone.boneId,
                selectedBone.constraint.copy(minRotationDeg = safeMin, maxRotationDeg = maxV),
              )
            },
            valueRange = -180f..180f,
            modifier = Modifier.testTag("rig_constraint_max_slider"),
          )
        }

        // IK Target Setup
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val boneIk =
          activeRig.ikTargets.firstOrNull { it.endBoneId == selectedBone.boneId }
            ?: selectedIkTargetId?.let { tid -> activeRig.ikTargets.firstOrNull { it.targetId == tid } }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (boneIk != null) "IK: ${boneIk.name}" else "Inverse Kinematics",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
          )
          OutlinedButton(
            onClick = { onToggleIkForBone(selectedBone.boneId) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_toggle_ik_btn"),
          ) {
            Text(
              text =
                when {
                  boneIk == null -> "+ Add IK Target"
                  boneIk.enabled -> "IK Enabled"
                  else -> "IK Paused"
                },
              style = MaterialTheme.typography.labelSmall,
            )
          }
        }

        if (boneIk != null) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            IkSolverMode.entries.forEach { solver ->
              FilterChip(
                selected = boneIk.solverMode == solver,
                onClick = { onUpdateIkTarget(boneIk.targetId) { it.copy(solverMode = solver) } },
                label = { Text(solver.name, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("rig_ik_solver_${solver.name.lowercase()}"),
              )
            }
            FilterChip(
              selected = boneIk.flipBend,
              onClick = { onUpdateIkTarget(boneIk.targetId) { it.copy(flipBend = !it.flipBend) } },
              label = { Text("Flip Bend", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("rig_ik_flip_bend_chip"),
            )
            FilterChip(
              selected = boneIk.hasPoleTarget,
              onClick = {
                onUpdateIkTarget(boneIk.targetId) { t ->
                  val nextHasPole = !t.hasPoleTarget
                  if (nextHasPole && t.poleX == 0f && t.poleY == 0f) {
                    t.copy(hasPoleTarget = true, poleX = t.x + 60f, poleY = t.y - 60f)
                  } else {
                    t.copy(hasPoleTarget = nextHasPole)
                  }
                }
              },
              label = { Text("Pole Target", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("rig_ik_pole_chip"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Chain Length: ${boneIk.chainLength}", style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedButton(
                onClick = {
                  onUpdateIkTarget(boneIk.targetId) { it.copy(chainLength = (it.chainLength - 1).coerceAtLeast(2)) }
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_ik_chain_minus"),
              ) { Text("-") }
              OutlinedButton(
                onClick = {
                  onUpdateIkTarget(boneIk.targetId) { it.copy(chainLength = (it.chainLength + 1).coerceAtMost(8)) }
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_ik_chain_plus"),
              ) { Text("+") }
              IconButton(
                onClick = { onDeleteIkTarget(boneIk.targetId) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_ik_delete_btn"),
              ) {
                Icon(Icons.Default.Delete, contentDescription = "Remove IK Target", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      } else {
        Text(
          text = "Select a bone in the hierarchy or on stage to inspect transforms, joint limits, and IK.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RigSkinAndWeightsSection(
  activeRig: CharacterRig,
  selectedBone: RigBone?,
  selectedStageObjects: List<AnimationObject>,
  weightPaintMode: WeightPaintMode,
  weightBrushRadius: Float,
  weightBrushStrength: Float,
  showWeightsOverlay: Boolean,
  onBindSelectedAuto: () -> Unit,
  onBindSelectedToBone: (String) -> Unit,
  onUnbindSelected: () -> Unit,
  onSetWeightPaintMode: (WeightPaintMode) -> Unit,
  onSetWeightBrushRadius: (Float) -> Unit,
  onSetWeightBrushStrength: (Float) -> Unit,
  onToggleWeightsOverlay: () -> Unit,
  onSmoothAllWeights: () -> Unit,
  onNormalizeAllWeights: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Skin Binding & Weights (${activeRig.skinBindings.size} bound)",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
        )
        FilterChip(
          selected = showWeightsOverlay,
          onClick = onToggleWeightsOverlay,
          label = { Text("Heatmap", style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("rig_weight_overlay_toggle"),
        )
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Button(
          onClick = onBindSelectedAuto,
          enabled = selectedStageObjects.isNotEmpty(),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_bind_auto_btn"),
        ) {
          Text("Bind Auto (${selectedStageObjects.size})", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = { selectedBone?.let { onBindSelectedToBone(it.boneId) } },
          enabled = selectedStageObjects.isNotEmpty() && selectedBone != null,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_bind_single_btn"),
        ) {
          Text("Bind to Bone", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onUnbindSelected,
          enabled = selectedStageObjects.isNotEmpty(),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_unbind_btn"),
        ) {
          Text("Unbind", style = MaterialTheme.typography.labelSmall)
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Text("Weight Paint Brush", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        WeightPaintMode.entries.forEach { mode ->
          FilterChip(
            selected = weightPaintMode == mode,
            onClick = { onSetWeightPaintMode(mode) },
            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("rig_weight_mode_${mode.name.lowercase()}"),
          )
        }
      }

      Text(
        text = "Radius: ${weightBrushRadius.roundToInt()}px • Strength: ${(weightBrushStrength * 100f).roundToInt()}%",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Slider(
        value = weightBrushRadius.coerceIn(15f, 180f),
        onValueChange = onSetWeightBrushRadius,
        valueRange = 15f..180f,
        modifier = Modifier.testTag("rig_weight_radius_slider"),
      )
      Slider(
        value = weightBrushStrength.coerceIn(0.1f, 1f),
        onValueChange = onSetWeightBrushStrength,
        valueRange = 0.1f..1f,
        modifier = Modifier.testTag("rig_weight_strength_slider"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onSmoothAllWeights,
          enabled = activeRig.skinBindings.isNotEmpty(),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("rig_weight_smooth_all_btn"),
        ) {
          Text("Smooth All", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onNormalizeAllWeights,
          enabled = activeRig.skinBindings.isNotEmpty(),
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("rig_weight_normalize_btn"),
        ) {
          Text("Normalize", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RigPoseAndTimelineSection(
  activeRig: CharacterRig,
  evaluatedRig: EvaluatedRig?,
  hasCopiedPose: Boolean,
  currentFrame: Int,
  onToggleControlHandles: () -> Unit,
  onToggleMirrorControls: () -> Unit,
  onInsertRigKeyframe: () -> Unit,
  onCreateRigTween: () -> Unit,
  onSavePose: (String) -> Unit,
  onApplyPose: (RigPose) -> Unit,
  onDuplicatePose: (String) -> Unit,
  onDeletePose: (String) -> Unit,
  onMirrorPose: () -> Unit,
  onCopyPose: () -> Unit,
  onPastePose: () -> Unit,
) {
  var poseNameDraft by remember { mutableStateOf("Pose ${activeRig.poses.size + 1}") }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Character Controls & Pose Library",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        FilterChip(
          selected = activeRig.showControlHandles,
          onClick = onToggleControlHandles,
          label = { Text("Control Handles (${evaluatedRig?.controlHandles?.size ?: 0})", style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("rig_show_controls_toggle"),
        )
        FilterChip(
          selected = activeRig.mirrorControls,
          onClick = onToggleMirrorControls,
          label = { Text("Mirror L↔R", style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("rig_mirror_controls_toggle"),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          onClick = onInsertRigKeyframe,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("rig_insert_keyframe_btn"),
        ) {
          Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Keyframe F$currentFrame", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onCreateRigTween,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("rig_create_tween_btn"),
        ) {
          Text("Rig Tween", style = MaterialTheme.typography.labelSmall)
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = poseNameDraft,
          onValueChange = { poseNameDraft = it },
          label = { Text("Pose Name") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("rig_pose_name_input"),
        )
        Button(
          onClick = {
            onSavePose(poseNameDraft)
            poseNameDraft = "Pose ${activeRig.poses.size + 2}"
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_save_pose_btn"),
        ) {
          Text("Save", style = MaterialTheme.typography.labelSmall)
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        OutlinedButton(
          onClick = onMirrorPose,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_mirror_pose_btn"),
        ) {
          Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Mirror Pose", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onCopyPose,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_copy_pose_btn"),
        ) {
          Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Copy", style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onPastePose,
          enabled = hasCopiedPose,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_paste_pose_btn"),
        ) {
          Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(4.dp))
          Text("Paste", style = MaterialTheme.typography.labelSmall)
        }
      }

      if (activeRig.poses.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          activeRig.poses.forEach { pose ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              shape = RoundedCornerShape(6.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = pose.name,
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                  onClick = { onApplyPose(pose) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_pose_apply_${pose.poseId}"),
                ) {
                  Text("Apply", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(
                  onClick = { onDuplicatePose(pose.poseId) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate ${pose.name}", modifier = Modifier.size(15.dp))
                }
                IconButton(
                  onClick = { onDeletePose(pose.poseId) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete ${pose.name}", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                }
              }
            }
          }
        }
      }
    }
  }
}
