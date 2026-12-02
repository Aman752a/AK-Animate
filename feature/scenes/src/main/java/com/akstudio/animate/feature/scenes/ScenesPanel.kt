package com.akstudio.animate.feature.scenes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.model.Scene

@Composable
fun ScenesPanel(
  scenes: List<Scene>,
  activeSceneId: String,
  onSelectScene: (String) -> Unit,
  onAddScene: () -> Unit,
  onDeleteScene: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(
      title = "Scene Manager (${scenes.size})",
      icon = Icons.Default.Movie,
      trailingIcon = Icons.Default.Add,
      trailingContentDescription = "Add Scene",
      onTrailingClick = onAddScene,
    )
    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      items(scenes, key = { it.sceneId }) { scene ->
        val selected = scene.sceneId == activeSceneId
        Surface(
          shape = RoundedCornerShape(8.dp),
          color =
            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.surfaceContainer,
          border =
            BorderStroke(
              1.dp,
              if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          modifier = Modifier.fillMaxWidth().clickable { onSelectScene(scene.sceneId) },
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(scene.sceneName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
              Text(
                "${scene.layers.size} layers • ${scene.totalFrames} frames",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (scenes.size > 1) {
              IconButton(onClick = { onDeleteScene(scene.sceneId) }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Scene", modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }
    }
  }
}
