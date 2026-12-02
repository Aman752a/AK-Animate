package com.akstudio.animate.feature.drawing.colors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.ColorSwatchChip
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.common.StudioSectionLabel
import com.akstudio.animate.core.common.StudioSwatches
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.feature.drawing.models.ColorSlotTarget
import com.akstudio.animate.feature.drawing.models.ToolOptionsState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPanel(
  toolOptions: ToolOptionsState,
  onSelectTarget: (ColorSlotTarget) -> Unit,
  onApplyColorToTarget: (Long?) -> Unit,
  onSwapFillStroke: () -> Unit,
  onSwapForegroundBackground: () -> Unit,
  onFillTypeChange: (FillType) -> Unit,
  onSecondaryGradientColorChange: (Long) -> Unit,
  onGradientAngleChange: (Float) -> Unit,
  onFillOpacityChange: (Float) -> Unit,
  onStrokeOpacityChange: (Float) -> Unit,
  onBrushSizeChange: (Float) -> Unit,
  onStrokeWidthChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val activeColor =
    if (toolOptions.activeColorTarget == ColorSlotTarget.FILL) {
      toolOptions.fillColorArgb ?: toolOptions.foregroundColorArgb
    } else {
      toolOptions.strokeColorArgb ?: toolOptions.backgroundColorArgb
    }
  val hsv = remember(activeColor) { VectorColorSystem.toHsv(activeColor) }
  val rgba = remember(activeColor) { VectorColorSystem.toRgbaComponents(activeColor) }
  var hexInput by remember(activeColor) { mutableStateOf(VectorColorSystem.formatHex(activeColor, includeAlpha = false)) }
  val activeAlpha =
    if (toolOptions.activeColorTarget == ColorSlotTarget.FILL) toolOptions.fillOpacity else toolOptions.strokeOpacity

  Column(modifier = modifier) {
    StudioPanelHeader(title = "Color & Gradient", icon = Icons.Default.Palette)
    Column(
      modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Foreground / Background & Fill / Stroke target switch
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = toolOptions.activeColorTarget == ColorSlotTarget.FILL,
            onClick = { onSelectTarget(ColorSlotTarget.FILL) },
            label = { Text("Fill") },
            modifier = Modifier.testTag("color_target_fill"),
          )
          FilterChip(
            selected = toolOptions.activeColorTarget == ColorSlotTarget.STROKE,
            onClick = { onSelectTarget(ColorSlotTarget.STROKE) },
            label = { Text("Stroke") },
            modifier = Modifier.testTag("color_target_stroke"),
          )
        }
        IconButton(onClick = onSwapFillStroke, modifier = Modifier.testTag("color_swap_fill_stroke")) {
          Icon(Icons.Default.SwapHoriz, contentDescription = "Swap Fill and Stroke")
        }
      }

      // Foreground / Background well
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
              modifier =
                Modifier
                  .size(28.dp)
                  .clip(RoundedCornerShape(6.dp))
                  .background(Color(toolOptions.foregroundColorArgb.toInt()))
                  .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                  .clickable { onApplyColorToTarget(toolOptions.foregroundColorArgb) },
            )
            Box(
              modifier =
                Modifier
                  .size(28.dp)
                  .clip(RoundedCornerShape(6.dp))
                  .background(Color(toolOptions.backgroundColorArgb.toInt()))
                  .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                  .clickable { onApplyColorToTarget(toolOptions.backgroundColorArgb) },
            )
            Text("FG / BG", style = MaterialTheme.typography.labelSmall)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onSwapForegroundBackground) {
              Text("Swap FG/BG", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
              onClick = { onApplyColorToTarget(null) },
              modifier = Modifier.testTag("color_no_color_button"),
            ) {
              Text(
                if (toolOptions.activeColorTarget == ColorSlotTarget.FILL) "No Fill" else "No Stroke",
                style = MaterialTheme.typography.labelSmall,
              )
            }
          }
        }
      }

      // HSV Color Picker
      StudioSectionLabel("COLOR PICKER")
      SvColorSquare(
        hue = hsv[0],
        saturation = hsv[1],
        value = hsv[2],
        onSelectSv = { s, v ->
          onApplyColorToTarget(VectorColorSystem.fromHsv(hsv[0], s, v))
        },
        modifier = Modifier.fillMaxWidth().height(92.dp).testTag("color_sv_square"),
      )
      HueBarSlider(
        hue = hsv[0],
        onHueChange = { newHue ->
          onApplyColorToTarget(VectorColorSystem.fromHsv(newHue, hsv[1].coerceAtLeast(0.15f), hsv[2].coerceAtLeast(0.2f)))
        },
        modifier = Modifier.fillMaxWidth().height(24.dp).testTag("color_hue_bar"),
      )

      // HEX input
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(36.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(Color(activeColor.toInt()).copy(alpha = activeAlpha))
              .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
        )
        OutlinedTextField(
          value = hexInput,
          onValueChange = { raw ->
            hexInput = raw
            VectorColorSystem.parseHexArgb(raw)?.let { parsed ->
              onApplyColorToTarget(parsed)
            }
          },
          label = { Text("HEX (#RRGGBB)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("color_hex_input"),
        )
      }

      // RGB & Alpha Sliders
      RgbChannelRow("R", rgba[0], Color(0xFFE84855)) { nr ->
        onApplyColorToTarget(VectorColorSystem.fromRgba(nr, rgba[1], rgba[2]))
      }
      RgbChannelRow("G", rgba[1], Color(0xFF2EC4B6)) { ng ->
        onApplyColorToTarget(VectorColorSystem.fromRgba(rgba[0], ng, rgba[2]))
      }
      RgbChannelRow("B", rgba[2], Color(0xFF00D2FF)) { nb ->
        onApplyColorToTarget(VectorColorSystem.fromRgba(rgba[0], rgba[1], nb))
      }

      Text("Alpha: ${(activeAlpha * 100f).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
      Slider(
        value = activeAlpha,
        onValueChange = { a ->
          if (toolOptions.activeColorTarget == ColorSlotTarget.FILL) onFillOpacityChange(a)
          else onStrokeOpacityChange(a)
        },
        valueRange = 0f..1f,
        modifier = Modifier.testTag("color_alpha_slider"),
      )

      HorizontalDivider()

      // Gradient Fill System
      StudioSectionLabel("FILL STYLE & GRADIENT")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
          FillType.SOLID to "Solid",
          FillType.LINEAR_GRADIENT to "Linear",
          FillType.RADIAL_GRADIENT to "Radial",
          FillType.NONE to "None",
        ).forEach { (type, label) ->
          FilterChip(
            selected = toolOptions.fillType == type,
            onClick = { onFillTypeChange(type) },
            label = { Text(label) },
            modifier = Modifier.testTag("fill_type_${type.name.lowercase()}"),
          )
        }
      }

      if (toolOptions.fillType == FillType.LINEAR_GRADIENT || toolOptions.fillType == FillType.RADIAL_GRADIENT) {
        Text("Gradient End Color", style = MaterialTheme.typography.labelSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          StudioSwatches.defaultPalette.take(8).forEach { argb ->
            ColorSwatchChip(
              colorArgb = argb,
              isSelected = toolOptions.fillSecondaryColorArgb == argb,
              contentDescription = "Gradient End Color",
              onClick = { onSecondaryGradientColorChange(argb) },
            )
          }
        }
        if (toolOptions.fillType == FillType.LINEAR_GRADIENT) {
          Text("Gradient Angle: ${toolOptions.gradientAngleDegrees.roundToInt()}°", style = MaterialTheme.typography.bodySmall)
          Slider(
            value = toolOptions.gradientAngleDegrees,
            onValueChange = onGradientAngleChange,
            valueRange = 0f..360f,
          )
        }
      }

      HorizontalDivider()

      // Recent Colors & Swatches
      StudioSectionLabel("RECENT COLORS")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        toolOptions.recentColors.forEach { argb ->
          ColorSwatchChip(
            colorArgb = argb,
            isSelected = activeColor == argb,
            contentDescription = "Recent color",
            onClick = { onApplyColorToTarget(argb) },
          )
        }
      }

      StudioSectionLabel("STUDIO SWATCHES")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioSwatches.defaultPalette.forEach { argb ->
          ColorSwatchChip(
            colorArgb = argb,
            isSelected = activeColor == argb,
            contentDescription = "Studio swatch",
            onClick = { onApplyColorToTarget(argb) },
          )
        }
      }

      HorizontalDivider()
      Text("Brush Size: ${toolOptions.brushSize.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
      Slider(value = toolOptions.brushSize, onValueChange = onBrushSizeChange, valueRange = 2f..64f)

      Text("Stroke Width: ${toolOptions.strokeWidth.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
      Slider(value = toolOptions.strokeWidth, onValueChange = onStrokeWidthChange, valueRange = 0.5f..48f)
    }
  }
}

@Composable
private fun RgbChannelRow(
  label: String,
  value: Int,
  accent: Color,
  onChange: (Int) -> Unit,
) {
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
    Text(
      text = "$label: $value",
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = accent,
      modifier = Modifier.width(48.dp),
    )
    Slider(
      value = value.toFloat(),
      onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
      valueRange = 0f..255f,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun SvColorSquare(
  hue: Float,
  saturation: Float,
  value: Float,
  onSelectSv: (Float, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val hueColor = remember(hue) { Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f) }
  Canvas(
    modifier =
      modifier
        .clip(RoundedCornerShape(8.dp))
        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
        .pointerInput(hue) {
          detectTapGestures { offset ->
            val s = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val v = 1f - (offset.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            onSelectSv(s, v)
          }
        }
        .pointerInput(hue) {
          detectDragGestures { change, _ ->
            change.consume()
            val s = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val v = 1f - (change.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            onSelectSv(s, v)
          }
        },
  ) {
    drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
    val cx = saturation.coerceIn(0f, 1f) * size.width
    val cy = (1f - value.coerceIn(0f, 1f)) * size.height
    drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
    drawCircle(Color.Black, radius = 5.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
  }
}

@Composable
private fun HueBarSlider(
  hue: Float,
  onHueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val spectrum =
    remember {
      listOf(
        Color.Red,
        Color.Yellow,
        Color.Green,
        Color.Cyan,
        Color.Blue,
        Color.Magenta,
        Color.Red,
      )
    }
  Canvas(
    modifier =
      modifier
        .clip(CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        .pointerInput(Unit) {
          detectTapGestures { offset ->
            val h = ((offset.x / size.width.toFloat().coerceAtLeast(1f)) * 360f).coerceIn(0f, 360f)
            onHueChange(h)
          }
        }
        .pointerInput(Unit) {
          detectDragGestures { change, _ ->
            change.consume()
            val h = ((change.position.x / size.width.toFloat().coerceAtLeast(1f)) * 360f).coerceIn(0f, 360f)
            onHueChange(h)
          }
        },
  ) {
    drawRect(Brush.horizontalGradient(spectrum))
    val x = (hue.coerceIn(0f, 360f) / 360f) * size.width
    drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(width = 2.dp.toPx()))
  }
}
