package com.akstudio.animate.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.ColorSwatchChip
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.common.StudioSectionLabel
import com.akstudio.animate.core.common.StudioSwatches
import com.akstudio.animate.core.undo.UndoUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatchesPanel(
  fillColorArgb: Long?,
  strokeColorArgb: Long?,
  brushSize: Float,
  strokeWidth: Float,
  onSelectFill: (Long?) -> Unit,
  onSelectStroke: (Long?) -> Unit,
  onBrushSizeChange: (Float) -> Unit,
  onStrokeWidthChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(title = "Color & Swatches", icon = Icons.Default.Palette)
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      StudioSectionLabel("FILL COLOR")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ColorSwatchChip(
          colorArgb = null,
          isSelected = fillColorArgb == null,
          contentDescription = "No Fill",
          onClick = { onSelectFill(null) },
        )
        StudioSwatches.defaultPalette.forEach { argb ->
          ColorSwatchChip(
            colorArgb = argb,
            isSelected = fillColorArgb == argb,
            contentDescription = "Fill Swatch",
            onClick = { onSelectFill(argb) },
          )
        }
      }

      StudioSectionLabel("STROKE COLOR")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ColorSwatchChip(
          colorArgb = null,
          isSelected = strokeColorArgb == null,
          contentDescription = "No Stroke",
          onClick = { onSelectStroke(null) },
        )
        StudioSwatches.defaultPalette.forEach { argb ->
          ColorSwatchChip(
            colorArgb = argb,
            isSelected = strokeColorArgb == argb,
            contentDescription = "Stroke Swatch",
            onClick = { onSelectStroke(argb) },
          )
        }
      }

      Text("Brush Size: ${brushSize.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
      Slider(value = brushSize, onValueChange = onBrushSizeChange, valueRange = 2f..64f)

      Text("Stroke Width: ${strokeWidth.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
      Slider(value = strokeWidth, onValueChange = onStrokeWidthChange, valueRange = 1f..48f)
    }
  }
}

@Composable
fun HistoryPanel(
  undoState: UndoUiState,
  onJumpToIndex: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(title = "History (${undoState.entries.size})", icon = Icons.Default.History)
    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      itemsIndexed(undoState.entries) { idx, entry ->
        val isCurrent = idx == undoState.currentIndex
        val isFuture = idx > undoState.currentIndex
        Surface(
          shape = RoundedCornerShape(8.dp),
          color =
            if (isCurrent) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainer,
          border =
            BorderStroke(
              1.dp,
              if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          modifier = Modifier.fillMaxWidth().clickable { onJumpToIndex(idx) },
        ) {
          Text(
            text = "${idx + 1}. ${entry.label}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            color =
              if (isFuture) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
              else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    }
  }
}

@Composable
fun OutputPanel(
  logs: List<String>,
  onClearLogs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(
      title = "Output Log",
      icon = Icons.Default.Terminal,
      trailingIcon = Icons.Default.DeleteSweep,
      trailingContentDescription = "Clear Log",
      onTrailingClick = onClearLogs,
    )
    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(logs.asReversed()) { line ->
        Text(
          text = "> $line",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun TextPlacementDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var text by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Insert Stage Text") },
    text = {
      OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text("Text Content") },
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { onConfirm(text) }) { Text("Insert") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
fun SaveAsDialog(
  currentName: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember { mutableStateOf("$currentName Copy") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Save Project As (.akani)") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("New Project Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { onConfirm(name) }) { Text("Save Copy") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
fun ShortcutsDialog(onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Studio Keyboard Shortcuts") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Tools: V Select • Q Transform • B Brush • Y Pencil • P Pen • N Line • R Rect • O Oval • E Eraser • K Bucket • H Hand • Z Zoom • T Text", style = MaterialTheme.typography.bodySmall)
        Text("Timeline: Space Play/Pause • , / . Step Frame • F6 Keyframe • F7 Blank Keyframe • F5 Extend", style = MaterialTheme.typography.bodySmall)
        Text("Editing: Ctrl+Z Undo • Ctrl+Shift+Z Redo • Ctrl+S Save • Ctrl+C/X/V/D Copy/Cut/Paste/Duplicate • Del Delete", style = MaterialTheme.typography.bodySmall)
        Text("Rigging: Window -> Character Rigging (Select, Add Bone, FK Rotate, IK Drag, Weight Paint, Char Control)", style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@Composable
fun AboutStudioDialog(onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("AK Animate Studio") },
    text = {
      Text(
        "Professional Android 2D Animation Authoring Studio\nArchitecture: Modular Clean Architecture + MVVM\nFormat: .akani Versioned Archive (Offline-First)",
        style = MaterialTheme.typography.bodySmall,
      )
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("OK") }
    },
  )
}
