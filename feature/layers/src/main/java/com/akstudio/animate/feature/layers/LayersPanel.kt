package com.akstudio.animate.feature.layers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.LayerType

@Composable
fun LayersPanel(
  layers: List<AnimationLayer>,
  activeLayerId: String,
  onSelectLayer: (String) -> Unit,
  onAddLayer: (LayerType) -> Unit,
  onToggleVisibility: (String) -> Unit,
  onToggleLock: (String) -> Unit,
  onMoveLayer: (String, Int) -> Unit,
  onDeleteLayer: (String) -> Unit,
  onRenameLayer: (String, String) -> Unit = { _, _ -> },
  onDuplicateLayer: (String) -> Unit = {},
  onSetLayerColor: (String, Long) -> Unit = { _, _ -> },
  onToggleFolderExpanded: (String) -> Unit = {},
  onAssignLayerToFolder: (String, String?) -> Unit = { _, _ -> },
  modifier: Modifier = Modifier,
) {
  var showAddMenu by remember { mutableStateOf(false) }
  var renamingLayer by remember { mutableStateOf<AnimationLayer?>(null) }
  var menuLayerId by remember { mutableStateOf<String?>(null) }

  val visibleNodes = remember(layers) { LayerController.visibleTimelineLayers(layers) }
  val folders = remember(layers) { layers.filter { it.layerType == LayerType.FOLDER } }

  Column(modifier = modifier) {
    StudioPanelHeader(
      title = "Layers (${layers.size})",
      icon = Icons.Default.Layers,
      trailingIcon = Icons.Default.Add,
      trailingContentDescription = "Add Layer",
      onTrailingClick = { showAddMenu = true },
    )
    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
      listOf(
        LayerType.NORMAL to "Normal Vector Layer",
        LayerType.GUIDE to "Guide Layer",
        LayerType.MASK to "Mask Layer",
        LayerType.FOLDER to "Layer Folder",
      ).forEach { (type, label) ->
        DropdownMenuItem(
          text = { Text(label) },
          onClick = {
            showAddMenu = false
            onAddLayer(type)
          },
        )
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      items(visibleNodes, key = { it.layer.layerId }) { node ->
        val layer = node.layer
        val selected = layer.layerId == activeLayerId
        Surface(
          shape = RoundedCornerShape(8.dp),
          color =
            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.surfaceContainer,
          border =
            BorderStroke(
              1.dp,
              if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(start = (node.depth * 14).dp)
              .clickable { onSelectLayer(layer.layerId) }
              .testTag("layer_item_${layer.layerId}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (layer.layerType == LayerType.FOLDER) {
              IconButton(
                onClick = { onToggleFolderExpanded(layer.layerId) },
                modifier = Modifier.size(22.dp).testTag("layer_folder_toggle_${layer.layerId}"),
              ) {
                Icon(
                  imageVector = if (layer.isExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                  contentDescription = "Toggle Folder",
                  modifier = Modifier.size(16.dp),
                )
              }
            }
            Box(
              modifier =
                Modifier
                  .size(10.dp)
                  .clip(CircleShape)
                  .background(Color(layer.outlineColorArgb.toInt()))
                  .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
              imageVector =
                when (layer.layerType) {
                  LayerType.FOLDER -> if (layer.isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder
                  LayerType.GUIDE -> Icons.Default.Straighten
                  LayerType.MASK, LayerType.MASKED -> Icons.Default.FilterCenterFocus
                  LayerType.AUDIO -> Icons.Default.Audiotrack
                  LayerType.NORMAL -> Icons.Default.Layers
                },
              contentDescription = layer.layerType.name,
              tint = Color(layer.outlineColorArgb.toInt()),
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = layer.layerName,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onToggleVisibility(layer.layerId) }, modifier = Modifier.size(26.dp)) {
              Icon(
                imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                contentDescription = "Toggle Visibility",
                modifier = Modifier.size(15.dp),
              )
            }
            IconButton(onClick = { onToggleLock(layer.layerId) }, modifier = Modifier.size(26.dp)) {
              Icon(
                imageVector = if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                contentDescription = "Toggle Lock",
                modifier = Modifier.size(15.dp),
              )
            }
            IconButton(onClick = { onMoveLayer(layer.layerId, -1) }, modifier = Modifier.size(26.dp)) {
              Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(15.dp))
            }
            IconButton(onClick = { onMoveLayer(layer.layerId, 1) }, modifier = Modifier.size(26.dp)) {
              Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(15.dp))
            }
            Box {
              IconButton(
                onClick = { menuLayerId = layer.layerId },
                modifier = Modifier.size(26.dp).testTag("layer_menu_${layer.layerId}"),
              ) {
                Icon(Icons.Default.MoreVert, contentDescription = "Layer Options", modifier = Modifier.size(15.dp))
              }
              DropdownMenu(
                expanded = menuLayerId == layer.layerId,
                onDismissRequest = { menuLayerId = null },
              ) {
                DropdownMenuItem(
                  text = { Text("Rename Layer") },
                  leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                  onClick = {
                    menuLayerId = null
                    renamingLayer = layer
                  },
                )
                DropdownMenuItem(
                  text = { Text("Duplicate Layer") },
                  leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                  onClick = {
                    menuLayerId = null
                    onDuplicateLayer(layer.layerId)
                  },
                )
                if (layer.layerType != LayerType.FOLDER && folders.isNotEmpty()) {
                  HorizontalDivider()
                  folders.forEach { folder ->
                    val inFolder = layer.parentFolderId == folder.layerId
                    DropdownMenuItem(
                      text = { Text(if (inFolder) "✓ Inside ${folder.layerName}" else "Move to ${folder.layerName}") },
                      onClick = {
                        menuLayerId = null
                        onAssignLayerToFolder(layer.layerId, if (inFolder) null else folder.layerId)
                      },
                    )
                  }
                }
                HorizontalDivider()
                DropdownMenuItem(
                  text = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                      Text("Color:")
                      LayerController.layerColorPalette.take(6).forEach { col ->
                        Box(
                          modifier =
                            Modifier
                              .size(14.dp)
                              .clip(CircleShape)
                              .background(Color(col.toInt()))
                              .border(
                                width = if (layer.outlineColorArgb == col) 2.dp else 0.5.dp,
                                color = Color.White,
                                shape = CircleShape,
                              )
                              .clickable {
                                menuLayerId = null
                                onSetLayerColor(layer.layerId, col)
                              },
                        )
                      }
                    }
                  },
                  onClick = {},
                )
                if (layers.size > 1) {
                  HorizontalDivider()
                  DropdownMenuItem(
                    text = { Text("Delete Layer") },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    onClick = {
                      menuLayerId = null
                      onDeleteLayer(layer.layerId)
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  renamingLayer?.let { target ->
    var nameInput by remember(target.layerId) { mutableStateOf(target.layerName) }
    AlertDialog(
      onDismissRequest = { renamingLayer = null },
      title = { Text("Rename Layer") },
      text = {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Layer Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("layer_rename_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onRenameLayer(target.layerId, nameInput)
            renamingLayer = null
          },
          modifier = Modifier.testTag("layer_rename_confirm"),
        ) {
          Text("Rename")
        }
      },
      dismissButton = {
        TextButton(onClick = { renamingLayer = null }) { Text("Cancel") }
      },
    )
  }
}
