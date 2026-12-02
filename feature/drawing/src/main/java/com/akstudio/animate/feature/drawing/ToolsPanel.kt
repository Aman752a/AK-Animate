package com.akstudio.animate.feature.drawing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Hexagon
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.StudioTool

fun StudioTool.icon(): ImageVector =
  when (this) {
    StudioTool.SELECTION -> Icons.Default.NearMe
    StudioTool.SUBSELECTION -> Icons.Outlined.NearMe
    StudioTool.FREE_TRANSFORM -> Icons.Default.Transform
    StudioTool.LASSO -> Icons.Default.Gesture
    StudioTool.PEN -> Icons.Default.Create
    StudioTool.PENCIL -> Icons.Default.Edit
    StudioTool.BRUSH -> Icons.Default.Brush
    StudioTool.ERASER -> Icons.Default.AutoFixNormal
    StudioTool.LINE -> Icons.AutoMirrored.Filled.ShowChart
    StudioTool.RECTANGLE -> Icons.Default.CropSquare
    StudioTool.OVAL -> Icons.Default.Circle
    StudioTool.POLYGON -> Icons.Default.Hexagon
    StudioTool.PAINT_BUCKET -> Icons.Default.FormatColorFill
    StudioTool.INK_BOTTLE -> Icons.Default.SelectAll
    StudioTool.EYEDROPPER -> Icons.Default.Colorize
    StudioTool.HAND -> Icons.Default.PanTool
    StudioTool.ZOOM -> Icons.Default.Search
    StudioTool.TEXT -> Icons.Default.TextFields
  }

@Composable
fun ToolsPanel(
  toolOptions: ToolOptionsState,
  isExpanded: Boolean,
  onSelectTool: (StudioTool) -> Unit,
  onSwapFillStroke: () -> Unit,
  onOpenColorPanel: () -> Unit,
  onToggleExpand: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 2.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.fillMaxHeight().width(if (isExpanded) 96.dp else 56.dp),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.fillMaxHeight().padding(vertical = 6.dp),
    ) {
      Text(
        text = if (isExpanded) "TOOLS" else "TL",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier =
          Modifier
            .clickable(onClick = onToggleExpand)
            .padding(vertical = 4.dp, horizontal = 6.dp)
            .testTag("tools_panel_toggle"),
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (isExpanded) {
        LazyVerticalGrid(
          columns = GridCells.Fixed(2),
          modifier = Modifier.weight(1f).fillMaxWidth().testTag("tools_lazy_list"),
          contentPadding = PaddingValues(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(StudioTool.entries) { tool ->
            ToolButtonItem(
              tool = tool,
              isSelected = toolOptions.activeTool == tool,
              onClick = { onSelectTool(tool) },
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth().testTag("tools_lazy_list"),
          contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          items(StudioTool.entries) { tool ->
            ToolButtonItem(
              tool = tool,
              isSelected = toolOptions.activeTool == tool,
              onClick = { onSelectTool(tool) },
            )
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(Modifier.height(6.dp))

      // Active Fill / Stroke Swatch Dock (Adobe Animate style)
      FillStrokeIndicator(
        fillColorArgb = toolOptions.fillColorArgb,
        strokeColorArgb = toolOptions.strokeColorArgb,
        onOpenColorPanel = onOpenColorPanel,
        onSwap = onSwapFillStroke,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolButtonItem(
  tool: StudioTool,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  TooltipBox(
    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
    tooltip = { Text("${tool.label} (${tool.shortcut})") },
    state = rememberTooltipState(),
  ) {
    Surface(
      onClick = onClick,
      shape = RoundedCornerShape(8.dp),
      color =
        if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent,
      border =
        if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        else null,
      modifier =
        Modifier
          .minimumInteractiveComponentSize()
          .size(42.dp)
          .testTag("tool_${tool.id}"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = tool.icon(),
          contentDescription = "${tool.label} tool",
          tint =
            if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun FillStrokeIndicator(
  fillColorArgb: Long?,
  strokeColorArgb: Long?,
  onOpenColorPanel: () -> Unit,
  onSwap: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
    modifier = Modifier.padding(bottom = 4.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(38.dp)
          .clickable(onClick = onOpenColorPanel)
          .testTag("fill_stroke_indicator"),
    ) {
      // Stroke box (bottom-right)
      Box(
        modifier =
          Modifier
            .size(24.dp)
            .align(Alignment.BottomEnd)
            .clip(RoundedCornerShape(4.dp))
            .background(strokeColorArgb?.let { Color(it.toInt()) } ?: Color.Transparent)
            .border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
      )
      // Fill box (top-left)
      Box(
        modifier =
          Modifier
            .size(24.dp)
            .align(Alignment.TopStart)
            .clip(RoundedCornerShape(4.dp))
            .background(fillColorArgb?.let { Color(it.toInt()) } ?: Color.Transparent)
            .border(1.5.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(4.dp)),
      )
    }
    IconButton(
      onClick = onSwap,
      modifier = Modifier.size(30.dp).testTag("swap_fill_stroke_button"),
    ) {
      Icon(
        imageVector = Icons.Default.SwapHoriz,
        contentDescription = "Swap Fill and Stroke",
        modifier = Modifier.size(16.dp),
      )
    }
  }
}
