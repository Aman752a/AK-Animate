package com.akstudio.animate.feature.rigging

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PanToolAlt
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigPose
import com.akstudio.animate.core.model.RigPresetType
import com.akstudio.animate.core.model.RigTool
import com.akstudio.animate.core.model.WeightPaintMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RiggingWorkspacePanel(
  rigs: List<CharacterRig>,
  activeRig: CharacterRig?,
  evaluatedActiveRig: EvaluatedRig?,
  rigMode: RigMode,
  rigTool: RigTool,
  selectedBoneId: String?,
  selectedIkTargetId: String?,
  selectedStageObjects: List<AnimationObject>,
  weightPaintMode: WeightPaintMode,
  weightBrushRadius: Float,
  weightBrushStrength: Float,
  showWeightsOverlay: Boolean,
  hasCopiedPose: Boolean,
  currentFrame: Int,
  onSetRigMode: (RigMode) -> Unit,
  onSetRigTool: (RigTool) -> Unit,
  onCreatePresetRig: (RigPresetType) -> Unit,
  onCreateBlankRig: () -> Unit,
  onSelectRig: (String) -> Unit,
  onToggleRigVisibility: (String) -> Unit,
  onDeleteRig: (String) -> Unit,
  onSelectBone: (String?) -> Unit,
  onToggleBoneVisibility: (String) -> Unit,
  onToggleBoneLock: (String) -> Unit,
  onAddChildBone: (String?) -> Unit,
  onDuplicateBoneSubtree: (String) -> Unit,
  onReparentBone: (String, String?) -> Unit,
  onDeleteBone: (String, Boolean) -> Unit,
  onRenameBone: (String, String) -> Unit,
  onSetBoneColor: (String, Long) -> Unit,
  onUpdateBoneGeometry: (String, Float, Float) -> Unit,
  onUpdateBoneConstraint: (String, JointConstraint) -> Unit,
  onCaptureBindPose: () -> Unit,
  onResetToBindPose: () -> Unit,
  onToggleIkForBone: (String) -> Unit,
  onUpdateIkTarget: (String, (IkTarget) -> IkTarget) -> Unit,
  onDeleteIkTarget: (String) -> Unit,
  onBindSelectedAuto: () -> Unit,
  onBindSelectedToBone: (String) -> Unit,
  onUnbindSelected: () -> Unit,
  onSetWeightPaintMode: (WeightPaintMode) -> Unit,
  onSetWeightBrushRadius: (Float) -> Unit,
  onSetWeightBrushStrength: (Float) -> Unit,
  onToggleWeightsOverlay: () -> Unit,
  onSmoothAllWeights: () -> Unit,
  onNormalizeAllWeights: () -> Unit,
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
  modifier: Modifier = Modifier,
) {
  var showReparentMenu by remember { mutableStateOf(false) }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Mode Switch: Rigging vs Animation
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(
          imageVector = Icons.Default.AccessibilityNew,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Character Rigging",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }
      Text(
        text = "F$currentFrame",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      RigMode.entries.forEach { mode ->
        FilterChip(
          selected = rigMode == mode,
          onClick = { onSetRigMode(mode) },
          label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
          modifier =
            Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("rig_mode_${mode.name.lowercase()}"),
        )
      }
    }

    // 2. Rig Spawner & Active Rig Switcher
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "Skeleton Presets & Rigs",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          RigPresetType.entries.forEach { preset ->
            OutlinedButton(
              onClick = { onCreatePresetRig(preset) },
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("rig_preset_${preset.name.lowercase()}"),
            ) {
              Text("+ ${preset.label}", style = MaterialTheme.typography.labelSmall)
            }
          }
          OutlinedButton(
            onClick = onCreateBlankRig,
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .testTag("rig_create_blank"),
          ) {
            Text("+ Blank Rig", style = MaterialTheme.typography.labelSmall)
          }
        }

        if (rigs.isNotEmpty()) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            rigs.forEach { rig ->
              FilterChip(
                selected = rig.rigId == activeRig?.rigId,
                onClick = { onSelectRig(rig.rigId) },
                label = {
                  Text(
                    text = "${rig.name} (${rig.bones.size})",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                modifier = Modifier.testTag("rig_select_${rig.rigId}"),
              )
            }
          }

          if (activeRig != null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Active: ${activeRig.name}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { onToggleRigVisibility(activeRig.rigId) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_visibility_toggle"),
              ) {
                Icon(
                  imageVector = if (activeRig.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                  contentDescription = "Toggle Rig Visibility",
                  modifier = Modifier.size(18.dp),
                )
              }
              IconButton(
                onClick = { onDeleteRig(activeRig.rigId) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_delete_btn"),
              ) {
                Icon(
                  imageVector = Icons.Default.Delete,
                  contentDescription = "Delete Rig",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }

    // 3. Rigging Stage Tools
    Text(
      text = "Rigging Tools",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      RigTool.entries.forEach { tool ->
        val icon =
          when (tool) {
            RigTool.SELECT -> Icons.Default.PanToolAlt
            RigTool.CREATE_BONE -> Icons.Default.Add
            RigTool.FK_ROTATE -> Icons.Default.RotateRight
            RigTool.IK_DRAG -> Icons.Default.OpenWith
            RigTool.WEIGHT_PAINT -> Icons.Default.Brush
            RigTool.CONTROL_HANDLE -> Icons.Default.TouchApp
          }
        FilterChip(
          selected = rigTool == tool,
          onClick = { onSetRigTool(tool) },
          label = { Text(tool.label, style = MaterialTheme.typography.labelSmall) },
          leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp)) },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("rig_tool_${tool.name.lowercase()}"),
        )
      }
    }

    if (activeRig == null) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Add a skeleton preset or blank rig above to start rigging and bone animation.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(12.dp),
        )
      }
      return
    }

    // 4. Bone Hierarchy Tree
    val orderedTree = remember(activeRig.bones) { buildBoneTreeRows(activeRig.bones) }
    val selectedBone = activeRig.bones.firstOrNull { it.boneId == selectedBoneId }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Bone Hierarchy (${activeRig.bones.size})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
          OutlinedButton(
            onClick = { onAddChildBone(selectedBone?.boneId) },
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .testTag("rig_add_child_bone_btn"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (selectedBone != null) "+ Child" else "+ Root", style = MaterialTheme.typography.labelSmall)
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          orderedTree.forEach { (bone, depth) ->
            val isSel = bone.boneId == selectedBoneId
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(6.dp))
                  .background(
                    if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    else Color.Transparent,
                  )
                  .clickable { onSelectBone(bone.boneId) }
                  .padding(start = (6 + depth * 12).dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                  .testTag("rig_bone_row_${bone.boneId}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (depth == 0) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(Modifier.width(4.dp))
              Box(
                modifier =
                  Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(bone.colorArgb)),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = bone.name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { onToggleBoneVisibility(bone.boneId) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = if (bone.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                  contentDescription = "Toggle ${bone.name} visibility",
                  modifier = Modifier.size(15.dp),
                )
              }
              IconButton(
                onClick = { onToggleBoneLock(bone.boneId) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = if (bone.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                  contentDescription = "Toggle ${bone.name} lock",
                  modifier = Modifier.size(15.dp),
                )
              }
            }
          }
        }

        if (selectedBone != null) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            OutlinedButton(
              onClick = { onDuplicateBoneSubtree(selectedBone.boneId) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_duplicate_bone_btn"),
            ) {
              Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
              Spacer(Modifier.width(4.dp))
              Text("Dup Subtree", style = MaterialTheme.typography.labelSmall)
            }

            Box {
              OutlinedButton(
                onClick = { showReparentMenu = true },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_reparent_bone_btn"),
              ) {
                Text("Reparent", style = MaterialTheme.typography.labelSmall)
              }
              DropdownMenu(expanded = showReparentMenu, onDismissRequest = { showReparentMenu = false }) {
                DropdownMenuItem(
                  text = { Text("No Parent (Root)", style = MaterialTheme.typography.bodySmall) },
                  onClick = {
                    showReparentMenu = false
                    onReparentBone(selectedBone.boneId, null)
                  },
                )
                activeRig.bones.forEach { candidate ->
                  val valid = !RigHierarchyEngine.wouldCreateCycle(activeRig.bones, selectedBone.boneId, candidate.boneId)
                  if (valid) {
                    DropdownMenuItem(
                      text = { Text(candidate.name, style = MaterialTheme.typography.bodySmall) },
                      onClick = {
                        showReparentMenu = false
                        onReparentBone(selectedBone.boneId, candidate.boneId)
                      },
                    )
                  }
                }
              }
            }

            OutlinedButton(
              onClick = { onDeleteBone(selectedBone.boneId, false) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("rig_delete_bone_btn"),
            ) {
              Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
              Spacer(Modifier.width(4.dp))
              Text("Delete Bone", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    // 5. Bone Transform, Joint Constraints & IK Inspector
    RigBoneAndIkSection(
      activeRig = activeRig,
      selectedBone = selectedBone,
      selectedIkTargetId = selectedIkTargetId,
      onRenameBone = onRenameBone,
      onSetBoneColor = onSetBoneColor,
      onUpdateBoneGeometry = onUpdateBoneGeometry,
      onUpdateBoneConstraint = onUpdateBoneConstraint,
      onCaptureBindPose = onCaptureBindPose,
      onResetToBindPose = onResetToBindPose,
      onToggleIkForBone = onToggleIkForBone,
      onUpdateIkTarget = onUpdateIkTarget,
      onDeleteIkTarget = onDeleteIkTarget,
    )

    // 6. Skin Binding & Weight Painting Section
    RigSkinAndWeightsSection(
      activeRig = activeRig,
      selectedBone = selectedBone,
      selectedStageObjects = selectedStageObjects,
      weightPaintMode = weightPaintMode,
      weightBrushRadius = weightBrushRadius,
      weightBrushStrength = weightBrushStrength,
      showWeightsOverlay = showWeightsOverlay,
      onBindSelectedAuto = onBindSelectedAuto,
      onBindSelectedToBone = onBindSelectedToBone,
      onUnbindSelected = onUnbindSelected,
      onSetWeightPaintMode = onSetWeightPaintMode,
      onSetWeightBrushRadius = onSetWeightBrushRadius,
      onSetWeightBrushStrength = onSetWeightBrushStrength,
      onToggleWeightsOverlay = onToggleWeightsOverlay,
      onSmoothAllWeights = onSmoothAllWeights,
      onNormalizeAllWeights = onNormalizeAllWeights,
    )

    // 7. Pose Library, Character Controls & Timeline Keyframing
    RigPoseAndTimelineSection(
      activeRig = activeRig,
      evaluatedRig = evaluatedActiveRig,
      hasCopiedPose = hasCopiedPose,
      currentFrame = currentFrame,
      onToggleControlHandles = onToggleControlHandles,
      onToggleMirrorControls = onToggleMirrorControls,
      onInsertRigKeyframe = onInsertRigKeyframe,
      onCreateRigTween = onCreateRigTween,
      onSavePose = onSavePose,
      onApplyPose = onApplyPose,
      onDuplicatePose = onDuplicatePose,
      onDeletePose = onDeletePose,
      onMirrorPose = onMirrorPose,
      onCopyPose = onCopyPose,
      onPastePose = onPastePose,
    )
  }
}

private fun buildBoneTreeRows(bones: List<RigBone>): List<Pair<RigBone, Int>> {
  if (bones.isEmpty()) return emptyList()
  val byId = bones.associateBy { it.boneId }
  val children = bones.groupBy { it.parentBoneId }
  val visited = HashSet<String>()
  val rows = ArrayList<Pair<RigBone, Int>>(bones.size)

  fun visit(bone: RigBone, depth: Int) {
    if (!visited.add(bone.boneId)) return
    rows.add(bone to depth.coerceAtMost(8))
    children[bone.boneId].orEmpty().forEach { visit(it, depth + 1) }
  }

  bones.filter { it.parentBoneId == null || it.parentBoneId !in byId }.forEach { visit(it, 0) }
  bones.filter { it.boneId !in visited }.forEach { visit(it, 0) }
  return rows
}
