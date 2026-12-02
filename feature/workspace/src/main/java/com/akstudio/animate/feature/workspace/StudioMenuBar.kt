package com.akstudio.animate.feature.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.WorkspacePanel

enum class TopMenuCategory(val label: String) {
  FILE("File"),
  EDIT("Edit"),
  VIEW("View"),
  INSERT("Insert"),
  MODIFY("Modify"),
  TEXT("Text"),
  COMMANDS("Commands"),
  CONTROL("Control"),
  WINDOW("Window"),
  HELP("Help"),
}

@Composable
fun StudioMenuBar(
  projectName: String,
  hasUnsavedChanges: Boolean,
  canUndo: Boolean,
  canRedo: Boolean,
  isPlaying: Boolean,
  hasSelection: Boolean,
  showRulers: Boolean,
  showGrid: Boolean,
  onionSkinEnabled: Boolean,
  onNavigateHome: () -> Unit,
  onSave: () -> Unit,
  onOpenSaveAs: () -> Unit,
  onBackup: () -> Unit,
  onOpenExport: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onCut: () -> Unit,
  onCopy: () -> Unit,
  onPaste: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  onSelectAll: () -> Unit,
  onOpenSettings: () -> Unit,
  onZoomIn: () -> Unit,
  onZoomOut: () -> Unit,
  onZoomFit: () -> Unit,
  onZoom100: () -> Unit,
  onToggleRulers: () -> Unit,
  onToggleGrid: () -> Unit,
  onToggleOnionSkin: () -> Unit,
  onInsertKeyframe: () -> Unit,
  onInsertBlankKeyframe: () -> Unit,
  onAddLayer: (LayerType) -> Unit,
  onAddScene: () -> Unit,
  onConvertSelectionToSymbol: () -> Unit,
  onBringToFront: () -> Unit,
  onSendToBack: () -> Unit,
  onFlipHorizontal: () -> Unit,
  onFlipVertical: () -> Unit,
  onApplyTween: (EasingType) -> Unit,
  onSelectTextTool: () -> Unit,
  onResizeText: (Float) -> Unit,
  onResetWorkspace: () -> Unit,
  onClearOutput: () -> Unit,
  onTogglePlay: () -> Unit,
  onRewind: () -> Unit,
  onStepForward: () -> Unit,
  onStepBackward: () -> Unit,
  onToggleLoop: () -> Unit,
  onOpenWindowPanel: (WorkspacePanel) -> Unit,
  onToggleToolsPanel: () -> Unit,
  onToggleTimelinePanel: () -> Unit,
  onShowShortcuts: () -> Unit,
  onShowAbout: () -> Unit,
  modifier: Modifier = Modifier,
  onStopPlayback: () -> Unit = onRewind,
  onLastFrame: () -> Unit = {},
  onInsertFrame: () -> Unit = {},
  onDuplicateFrame: () -> Unit = {},
  onClearFrame: () -> Unit = {},
  onDeleteFrame: () -> Unit = {},
  onCreateMotionTween: () -> Unit = {},
  onCreateShapeTween: () -> Unit = {},
  onRemoveTween: () -> Unit = {},
) {
  var openMenu by remember { mutableStateOf<TopMenuCategory?>(null) }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
    tonalElevation = 3.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onNavigateHome, modifier = Modifier.size(34.dp).testTag("menu_home_button")) {
          Icon(Icons.Default.Home, contentDescription = "Project Hub", modifier = Modifier.size(18.dp))
        }

        TopMenuCategory.entries.forEach { category ->
          Box {
            Surface(
              onClick = { openMenu = category },
              shape = RoundedCornerShape(6.dp),
              color =
                if (openMenu == category) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest,
              modifier = Modifier.testTag("menu_${category.name.lowercase()}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = category.label,
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Medium,
                )
              }
            }

            DropdownMenu(
              expanded = openMenu == category,
              onDismissRequest = { openMenu = null },
            ) {
              when (category) {
                TopMenuCategory.FILE -> {
                  MenuAction("Save (.akani)  Ctrl+S") { openMenu = null; onSave() }
                  MenuAction("Save As...") { openMenu = null; onOpenSaveAs() }
                  MenuAction("Create Backup") { openMenu = null; onBackup() }
                  HorizontalDivider()
                  MenuAction("Export Frame / Video Settings...") { openMenu = null; onOpenExport() }
                  HorizontalDivider()
                  MenuAction("Close to Project Hub") { openMenu = null; onNavigateHome() }
                }
                TopMenuCategory.EDIT -> {
                  MenuAction("Undo  Ctrl+Z", enabled = canUndo) { openMenu = null; onUndo() }
                  MenuAction("Redo  Ctrl+Shift+Z", enabled = canRedo) { openMenu = null; onRedo() }
                  HorizontalDivider()
                  MenuAction("Cut  Ctrl+X", enabled = hasSelection) { openMenu = null; onCut() }
                  MenuAction("Copy  Ctrl+C", enabled = hasSelection) { openMenu = null; onCopy() }
                  MenuAction("Paste  Ctrl+V") { openMenu = null; onPaste() }
                  MenuAction("Duplicate  Ctrl+D", enabled = hasSelection) { openMenu = null; onDuplicate() }
                  MenuAction("Delete  Del", enabled = hasSelection) { openMenu = null; onDelete() }
                  HorizontalDivider()
                  MenuAction("Select All  Ctrl+A") { openMenu = null; onSelectAll() }
                  MenuAction("Preferences...") { openMenu = null; onOpenSettings() }
                }
                TopMenuCategory.VIEW -> {
                  MenuAction("Zoom In  Ctrl++") { openMenu = null; onZoomIn() }
                  MenuAction("Zoom Out  Ctrl+-") { openMenu = null; onZoomOut() }
                  MenuAction("Fit Stage in Window") { openMenu = null; onZoomFit() }
                  MenuAction("Actual Size (100%)") { openMenu = null; onZoom100() }
                  HorizontalDivider()
                  MenuAction("${if (showRulers) "✓ " else ""}Rulers") { openMenu = null; onToggleRulers() }
                  MenuAction("${if (showGrid) "✓ " else ""}Stage Grid") { openMenu = null; onToggleGrid() }
                  MenuAction("${if (onionSkinEnabled) "✓ " else ""}Onion Skin") { openMenu = null; onToggleOnionSkin() }
                }
                TopMenuCategory.INSERT -> {
                  MenuAction("Frame  F5") { openMenu = null; onInsertFrame() }
                  MenuAction("Keyframe  F6") { openMenu = null; onInsertKeyframe() }
                  MenuAction("Blank Keyframe  F7") { openMenu = null; onInsertBlankKeyframe() }
                  MenuAction("Duplicate Frame") { openMenu = null; onDuplicateFrame() }
                  MenuAction("Clear Frame") { openMenu = null; onClearFrame() }
                  MenuAction("Delete Frame") { openMenu = null; onDeleteFrame() }
                  HorizontalDivider()
                  MenuAction("Normal Layer") { openMenu = null; onAddLayer(LayerType.NORMAL) }
                  MenuAction("Guide Layer") { openMenu = null; onAddLayer(LayerType.GUIDE) }
                  MenuAction("Mask Layer") { openMenu = null; onAddLayer(LayerType.MASK) }
                  MenuAction("Layer Folder") { openMenu = null; onAddLayer(LayerType.FOLDER) }
                  HorizontalDivider()
                  MenuAction("New Symbol...") { openMenu = null; onOpenWindowPanel(WorkspacePanel.LIBRARY) }
                  MenuAction("New Scene") { openMenu = null; onAddScene() }
                }
                TopMenuCategory.MODIFY -> {
                  MenuAction("Convert to Symbol", enabled = hasSelection) { openMenu = null; onConvertSelectionToSymbol() }
                  MenuAction("Bring to Front", enabled = hasSelection) { openMenu = null; onBringToFront() }
                  MenuAction("Send to Back", enabled = hasSelection) { openMenu = null; onSendToBack() }
                  MenuAction("Flip Horizontal", enabled = hasSelection) { openMenu = null; onFlipHorizontal() }
                  MenuAction("Flip Vertical", enabled = hasSelection) { openMenu = null; onFlipVertical() }
                  HorizontalDivider()
                  MenuAction("Create Motion Tween") { openMenu = null; onCreateMotionTween() }
                  MenuAction("Create Classic Tween") { openMenu = null; onApplyTween(EasingType.EASE_IN_OUT) }
                  MenuAction("Create Shape Tween") { openMenu = null; onCreateShapeTween() }
                  MenuAction("Remove Tween") { openMenu = null; onRemoveTween() }
                  HorizontalDivider()
                  MenuAction("Document Properties...") { openMenu = null; onOpenWindowPanel(WorkspacePanel.PROPERTIES) }
                }
                TopMenuCategory.TEXT -> {
                  MenuAction("Text Tool  T") { openMenu = null; onSelectTextTool() }
                  MenuAction("Increase Text Size (+4sp)", enabled = hasSelection) { openMenu = null; onResizeText(4f) }
                  MenuAction("Decrease Text Size (-4sp)", enabled = hasSelection) { openMenu = null; onResizeText(-4f) }
                }
                TopMenuCategory.COMMANDS -> {
                  MenuAction("Reset Workspace Layout") { openMenu = null; onResetWorkspace() }
                  MenuAction("Clear Output Panel") { openMenu = null; onClearOutput() }
                }
                TopMenuCategory.CONTROL -> {
                  MenuAction(if (isPlaying) "Pause  Space" else "Play  Space") { openMenu = null; onTogglePlay() }
                  MenuAction("Stop Playback") { openMenu = null; onStopPlayback() }
                  MenuAction("First Frame") { openMenu = null; onRewind() }
                  MenuAction("Last Frame") { openMenu = null; onLastFrame() }
                  MenuAction("Step Forward  .") { openMenu = null; onStepForward() }
                  MenuAction("Step Backward  ,") { openMenu = null; onStepBackward() }
                  MenuAction("Toggle Loop Playback") { openMenu = null; onToggleLoop() }
                }
                TopMenuCategory.WINDOW -> {
                  MenuAction("Toggle Tools Panel") { openMenu = null; onToggleToolsPanel() }
                  MenuAction("Toggle Timeline") { openMenu = null; onToggleTimelinePanel() }
                  HorizontalDivider()
                  MenuAction("Properties") { openMenu = null; onOpenWindowPanel(WorkspacePanel.PROPERTIES) }
                  MenuAction("Character Rigging") { openMenu = null; onOpenWindowPanel(WorkspacePanel.RIGGING) }
                  MenuAction("Library") { openMenu = null; onOpenWindowPanel(WorkspacePanel.LIBRARY) }
                  MenuAction("Layers") { openMenu = null; onOpenWindowPanel(WorkspacePanel.LAYERS) }
                  MenuAction("Color & Swatches") { openMenu = null; onOpenWindowPanel(WorkspacePanel.COLOR_SWATCHES) }
                  MenuAction("Motion Editor") { openMenu = null; onOpenWindowPanel(WorkspacePanel.MOTION) }
                  MenuAction("Scene Manager") { openMenu = null; onOpenWindowPanel(WorkspacePanel.SCENES) }
                  MenuAction("Audio & Lip Sync") { openMenu = null; onOpenWindowPanel(WorkspacePanel.AUDIO) }
                  MenuAction("History") { openMenu = null; onOpenWindowPanel(WorkspacePanel.HISTORY) }
                  MenuAction("Output") { openMenu = null; onOpenWindowPanel(WorkspacePanel.EXPORT) }
                }
                TopMenuCategory.HELP -> {
                  MenuAction("Keyboard Shortcuts") { openMenu = null; onShowShortcuts() }
                  MenuAction("About AK Animate Studio") { openMenu = null; onShowAbout() }
                }
              }
            }
          }
        }
      }

      // Quick Action Cluster: Undo, Redo, Save + Dirty Dot
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(34.dp).testTag("toolbar_undo")) {
          Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(34.dp).testTag("toolbar_redo")) {
          Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onSave, modifier = Modifier.size(34.dp).testTag("toolbar_save")) {
          Icon(
            Icons.Default.Save,
            contentDescription = "Save Project",
            tint = if (hasUnsavedChanges) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun MenuAction(
  text: String,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  DropdownMenuItem(
    text = { Text(text, style = MaterialTheme.typography.bodySmall) },
    enabled = enabled,
    onClick = onClick,
  )
}
