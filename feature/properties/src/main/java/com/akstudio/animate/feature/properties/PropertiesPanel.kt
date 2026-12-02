package com.akstudio.animate.feature.properties

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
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
import com.akstudio.animate.core.common.ColorSwatchChip
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.common.StudioSectionLabel
import com.akstudio.animate.core.common.StudioSwatches
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.BackgroundMode
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.GraphicLoopMode
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenType
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PropertiesPanel(
  project: AnimationProject,
  activeFrameNumber: Int,
  activeFrame: AnimationFrame?,
  selectedObject: AnimationObject?,
  activeTool: StudioTool,
  activeStrokeWidth: Float,
  activeBrushSize: Float,
  onUpdateDocument: (width: Int, height: Int, fps: Int, bgMode: BackgroundMode, bgColor: Long) -> Unit,
  onUpdateFrameLabel: (String) -> Unit,
  onUpdateObject: (AnimationObject) -> Unit,
  onConvertToSymbol: (AnimationObject) -> Unit,
  onDeleteSelectedObject: () -> Unit,
  onUpdateToolStrokeWidth: (Float) -> Unit,
  onUpdateToolBrushSize: (Float) -> Unit,
  onCollapse: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  activeTween: TweenData? = null,
  onUpdateTween: (((TweenData) -> TweenData) -> Unit)? = null,
  onAdjustTweenDuration: ((Int) -> Unit)? = null,
  onSetMotionPathMode: ((MotionPathMode) -> Unit)? = null,
  onRemoveTween: (() -> Unit)? = null,
  onEnterSymbolEditMode: ((String) -> Unit)? = null,
  onSwapSymbolInstance: ((AnimationObject, Symbol) -> Unit)? = null,
  onBreakApartSymbolInstance: ((AnimationObject) -> Unit)? = null,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(
      title =
        when {
          selectedObject != null -> "Properties • Object"
          activeTween != null -> "Properties • Tween"
          else -> "Properties • Document"
        },
      icon = Icons.Default.Tune,
      trailingIcon = if (onCollapse != null) Icons.Default.Close else null,
      trailingContentDescription = "Close Properties",
      onTrailingClick = onCollapse,
    )

    Column(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (selectedObject != null) {
        if (selectedObject.objectType == ObjectType.SYMBOL_INSTANCE) {
          SymbolInstancePropertiesSection(
            project = project,
            instance = selectedObject,
            onUpdateObject = onUpdateObject,
            onEnterSymbolEditMode = onEnterSymbolEditMode,
            onSwapSymbolInstance = onSwapSymbolInstance,
            onBreakApart = onBreakApartSymbolInstance,
          )
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }
        ObjectPropertiesSection(
          obj = selectedObject,
          onUpdateObject = onUpdateObject,
          onConvertToSymbol = { onConvertToSymbol(selectedObject) },
          onDelete = onDeleteSelectedObject,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
      }

      if (activeTween != null && onUpdateTween != null) {
        TweenPropertiesSection(
          tween = activeTween,
          onUpdateTween = onUpdateTween,
          onAdjustDuration = onAdjustTweenDuration,
          onSetMotionPathMode = onSetMotionPathMode,
          onRemoveTween = onRemoveTween,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
      }

      // Active Tool Properties
      StudioSectionLabel("TOOL: ${activeTool.label.uppercase()}")
      if (activeTool == StudioTool.BRUSH) {
        Text("Brush Size: ${activeBrushSize.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
        Slider(
          value = activeBrushSize,
          onValueChange = onUpdateToolBrushSize,
          valueRange = 2f..64f,
          modifier = Modifier.testTag("prop_brush_size_slider"),
        )
      } else {
        Text("Stroke Width: ${activeStrokeWidth.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
        Slider(
          value = activeStrokeWidth,
          onValueChange = onUpdateToolStrokeWidth,
          valueRange = 1f..48f,
          modifier = Modifier.testTag("prop_stroke_width_slider"),
        )
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

      // Frame Properties
      StudioSectionLabel("FRAME $activeFrameNumber")
      var frameLabel by remember(activeFrameNumber, activeFrame?.label) {
        mutableStateOf(activeFrame?.label.orEmpty())
      }
      OutlinedTextField(
        value = frameLabel,
        onValueChange = {
          frameLabel = it
          onUpdateFrameLabel(it)
        },
        label = { Text("Frame Label") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("prop_frame_label_input"),
      )

      HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

      // Document / Stage Properties
      StudioSectionLabel("DOCUMENT & STAGE")
      var widthInput by remember(project.canvasWidth) { mutableStateOf(project.canvasWidth.toString()) }
      var heightInput by remember(project.canvasHeight) { mutableStateOf(project.canvasHeight.toString()) }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = widthInput,
          onValueChange = { widthInput = it.filter(Char::isDigit) },
          label = { Text("W (px)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("prop_stage_width_input"),
        )
        OutlinedTextField(
          value = heightInput,
          onValueChange = { heightInput = it.filter(Char::isDigit) },
          label = { Text("H (px)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("prop_stage_height_input"),
        )
      }
      OutlinedButton(
        onClick = {
          val w = widthInput.toIntOrNull()?.coerceIn(64, 7680) ?: project.canvasWidth
          val h = heightInput.toIntOrNull()?.coerceIn(64, 4320) ?: project.canvasHeight
          onUpdateDocument(w, h, project.fps, project.background.mode, project.background.colorArgb)
        },
        modifier = Modifier.fillMaxWidth().testTag("prop_apply_stage_size"),
      ) {
        Text("Apply Stage Dimensions")
      }

      Text("FPS: ${project.fps}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(12, 15, 24, 25, 30, 60).forEach { fps ->
          FilterChip(
            selected = project.fps == fps,
            onClick = {
              onUpdateDocument(project.canvasWidth, project.canvasHeight, fps, project.background.mode, project.background.colorArgb)
            },
            label = { Text("$fps") },
            modifier = Modifier.testTag("prop_fps_$fps"),
          )
        }
      }

      Text("Stage Background", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BackgroundMode.entries.forEach { mode ->
          FilterChip(
            selected = project.background.mode == mode,
            onClick = {
              onUpdateDocument(project.canvasWidth, project.canvasHeight, project.fps, mode, project.background.colorArgb)
            },
            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
          )
        }
      }
      if (project.background.mode == BackgroundMode.CUSTOM) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          StudioSwatches.defaultPalette.forEach { argb ->
            ColorSwatchChip(
              colorArgb = argb,
              isSelected = project.background.colorArgb == argb,
              contentDescription = "Stage color",
              onClick = {
                onUpdateDocument(project.canvasWidth, project.canvasHeight, project.fps, BackgroundMode.CUSTOM, argb)
              },
            )
          }
        }
      }
      Spacer(Modifier.height(12.dp))
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ObjectPropertiesSection(
  obj: AnimationObject,
  onUpdateObject: (AnimationObject) -> Unit,
  onConvertToSymbol: () -> Unit,
  onDelete: () -> Unit,
) {
  StudioSectionLabel("SELECTED: ${obj.name.uppercase()} (${obj.objectType.name})")

  var xText by remember(obj.objectId, obj.x) { mutableStateOf(obj.x.roundToInt().toString()) }
  var yText by remember(obj.objectId, obj.y) { mutableStateOf(obj.y.roundToInt().toString()) }
  var wText by remember(obj.objectId, obj.width) { mutableStateOf(obj.width.roundToInt().toString()) }
  var hText by remember(obj.objectId, obj.height) { mutableStateOf(obj.height.roundToInt().toString()) }

  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(
      value = xText,
      onValueChange = {
        xText = it
        it.toFloatOrNull()?.let { nx ->
          val dx = nx - obj.x
          val shiftedPts =
            obj.points.map { p ->
              p.copy(
                x = p.x + dx,
                controlInX = p.controlInX?.plus(dx),
                controlOutX = p.controlOutX?.plus(dx),
              )
            }
          onUpdateObject(obj.copy(x = nx, points = shiftedPts))
        }
      },
      label = { Text("X") },
      singleLine = true,
      modifier = Modifier.weight(1f),
    )
    OutlinedTextField(
      value = yText,
      onValueChange = {
        yText = it
        it.toFloatOrNull()?.let { ny ->
          val dy = ny - obj.y
          val shiftedPts =
            obj.points.map { p ->
              p.copy(
                y = p.y + dy,
                controlInY = p.controlInY?.plus(dy),
                controlOutY = p.controlOutY?.plus(dy),
              )
            }
          onUpdateObject(obj.copy(y = ny, points = shiftedPts))
        }
      },
      label = { Text("Y") },
      singleLine = true,
      modifier = Modifier.weight(1f),
    )
  }

  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(
      value = wText,
      onValueChange = {
        wText = it
        it.toFloatOrNull()?.takeIf { nw -> nw >= 1f }?.let { nw ->
          val sx = nw / obj.width.coerceAtLeast(1f)
          val scaledPts =
            obj.points.map { p ->
              p.copy(
                x = obj.x + (p.x - obj.x) * sx,
                controlInX = p.controlInX?.let { cx -> obj.x + (cx - obj.x) * sx },
                controlOutX = p.controlOutX?.let { cx -> obj.x + (cx - obj.x) * sx },
              )
            }
          onUpdateObject(obj.copy(width = nw, points = scaledPts))
        }
      },
      label = { Text("W") },
      singleLine = true,
      modifier = Modifier.weight(1f),
    )
    OutlinedTextField(
      value = hText,
      onValueChange = {
        hText = it
        it.toFloatOrNull()?.takeIf { nh -> nh >= 1f }?.let { nh ->
          val sy = nh / obj.height.coerceAtLeast(1f)
          val scaledPts =
            obj.points.map { p ->
              p.copy(
                y = obj.y + (p.y - obj.y) * sy,
                controlInY = p.controlInY?.let { cy -> obj.y + (cy - obj.y) * sy },
                controlOutY = p.controlOutY?.let { cy -> obj.y + (cy - obj.y) * sy },
              )
            }
          onUpdateObject(obj.copy(height = nh, points = scaledPts))
        }
      },
      label = { Text("H") },
      singleLine = true,
      modifier = Modifier.weight(1f),
    )
  }

  Text("Rotation: ${obj.rotationDegrees.roundToInt()}°", style = MaterialTheme.typography.bodySmall)
  Slider(
    value = obj.rotationDegrees.coerceIn(-180f, 180f),
    onValueChange = { onUpdateObject(obj.copy(rotationDegrees = it)) },
    valueRange = -180f..180f,
  )

  Text("Opacity: ${(obj.opacity * 100f).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
  Slider(
    value = obj.opacity.coerceIn(0f, 1f),
    onValueChange = { onUpdateObject(obj.copy(opacity = it)) },
    valueRange = 0f..1f,
  )

  val resolvedStroke = obj.resolvedStrokeStyle()
  Text("Object Stroke: ${resolvedStroke.width.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
  Slider(
    value = obj.strokeWidth.coerceIn(0.5f, 48f),
    onValueChange = { w ->
      val nextStyle = resolvedStroke.copy(width = w)
      onUpdateObject(obj.copy(strokeWidth = w, strokeStyle = nextStyle))
    },
    valueRange = 0.5f..48f,
  )

  if (obj.objectType == com.akstudio.animate.core.model.ObjectType.RECTANGLE) {
    Text("Corner Radius: ${obj.cornerRadius.roundToInt()} px", style = MaterialTheme.typography.bodySmall)
    Slider(
      value = obj.cornerRadius.coerceIn(0f, 120f),
      onValueChange = { r -> onUpdateObject(obj.copy(cornerRadius = r)) },
      valueRange = 0f..120f,
    )
  }

  val resolvedFill = obj.resolvedFillStyle()
  Text("Fill", style = MaterialTheme.typography.bodySmall)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    ColorSwatchChip(
      colorArgb = null,
      isSelected = resolvedFill.type == com.akstudio.animate.core.model.FillType.NONE,
      contentDescription = "No Fill",
      onClick = {
        onUpdateObject(
          obj.copy(
            fillColorArgb = null,
            fillStyle = resolvedFill.copy(type = com.akstudio.animate.core.model.FillType.NONE),
          ),
        )
      },
    )
    StudioSwatches.defaultPalette.take(7).forEach { argb ->
      ColorSwatchChip(
        colorArgb = argb,
        isSelected = resolvedFill.type != com.akstudio.animate.core.model.FillType.NONE && obj.fillColorArgb == argb,
        contentDescription = "Object Fill",
        onClick = {
          val nextType =
            if (resolvedFill.type == com.akstudio.animate.core.model.FillType.NONE) {
              com.akstudio.animate.core.model.FillType.SOLID
            } else {
              resolvedFill.type
            }
          onUpdateObject(
            obj.copy(
              fillColorArgb = argb,
              fillStyle = resolvedFill.copy(type = nextType, colorArgb = argb),
            ),
          )
        },
      )
    }
  }

  Text("Stroke", style = MaterialTheme.typography.bodySmall)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    ColorSwatchChip(
      colorArgb = null,
      isSelected = resolvedStroke.type == com.akstudio.animate.core.model.StrokeType.NONE,
      contentDescription = "No Stroke",
      onClick = {
        onUpdateObject(
          obj.copy(
            strokeColorArgb = null,
            strokeStyle = resolvedStroke.copy(type = com.akstudio.animate.core.model.StrokeType.NONE),
          ),
        )
      },
    )
    StudioSwatches.defaultPalette.take(7).forEach { argb ->
      ColorSwatchChip(
        colorArgb = argb,
        isSelected = resolvedStroke.type != com.akstudio.animate.core.model.StrokeType.NONE && obj.strokeColorArgb == argb,
        contentDescription = "Object Stroke",
        onClick = {
          onUpdateObject(
            obj.copy(
              strokeColorArgb = argb,
              strokeStyle = resolvedStroke.copy(type = com.akstudio.animate.core.model.StrokeType.SOLID, colorArgb = argb, width = obj.strokeWidth.coerceAtLeast(1f)),
            ),
          )
        },
      )
    }
  }

  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
    OutlinedButton(onClick = onConvertToSymbol, modifier = Modifier.weight(1f)) {
      Text("To Symbol", maxLines = 1)
    }
    Button(onClick = onDelete, modifier = Modifier.weight(1f)) {
      Text("Delete", maxLines = 1)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TweenPropertiesSection(
  tween: TweenData,
  onUpdateTween: ((TweenData) -> TweenData) -> Unit,
  onAdjustDuration: ((Int) -> Unit)?,
  onSetMotionPathMode: ((MotionPathMode) -> Unit)?,
  onRemoveTween: (() -> Unit)?,
) {
  var showEasingMenu by remember { mutableStateOf(false) }
  val duration = (tween.endFrame - tween.startFrame).coerceAtLeast(1)

  StudioSectionLabel("TWEEN: ${tween.tweenType.name} (F${tween.startFrame}–F${tween.endFrame})")

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(8.dp),
    modifier = Modifier.fillMaxWidth().testTag("prop_tween_section"),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (tween.tweenType != TweenType.SHAPE) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(TweenType.MOTION to "Motion", TweenType.CLASSIC to "Classic").forEach { (type, label) ->
            FilterChip(
              selected = tween.tweenType == type,
              onClick = { onUpdateTween { it.copy(tweenType = type) } },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("prop_tween_type_${type.name.lowercase()}"),
            )
          }
        }
      } else {
        Text(
          text = "Type: Shape Tween",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.testTag("prop_tween_type_shape"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Start: F${tween.startFrame}  •  End: F${tween.endFrame}",
          style = MaterialTheme.typography.labelSmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Dur: ${duration}f", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
          if (onAdjustDuration != null) {
            IconButton(
              onClick = { onAdjustDuration(-1) },
              enabled = duration > 1,
              modifier = Modifier.size(24.dp).testTag("prop_tween_duration_minus"),
            ) {
              Icon(Icons.Default.Remove, contentDescription = "Decrease Tween Duration", modifier = Modifier.size(14.dp))
            }
            IconButton(
              onClick = { onAdjustDuration(1) },
              modifier = Modifier.size(24.dp).testTag("prop_tween_duration_plus"),
            ) {
              Icon(Icons.Default.Add, contentDescription = "Increase Tween Duration", modifier = Modifier.size(14.dp))
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Easing", style = MaterialTheme.typography.bodySmall)
        Box {
          OutlinedButton(
            onClick = { showEasingMenu = true },
            modifier = Modifier.testTag("prop_tween_easing_button"),
          ) {
            Text(tweenEasingLabel(tween.easingType), style = MaterialTheme.typography.labelSmall)
          }
          DropdownMenu(expanded = showEasingMenu, onDismissRequest = { showEasingMenu = false }) {
            EasingType.entries.forEach { easing ->
              DropdownMenuItem(
                text = { Text(tweenEasingLabel(easing)) },
                onClick = {
                  showEasingMenu = false
                  onUpdateTween { it.copy(easingType = easing) }
                },
                modifier = Modifier.testTag("prop_tween_easing_${easing.name.lowercase()}"),
              )
            }
          }
        }
      }

      if (tween.tweenType != TweenType.SHAPE) {
        var endXText by remember(tween.startFrame, tween.endX) { mutableStateOf(tween.endX.roundToInt().toString()) }
        var endYText by remember(tween.startFrame, tween.endY) { mutableStateOf(tween.endY.roundToInt().toString()) }

        Text(
          text = "Start Pos: (${tween.startX.roundToInt()}, ${tween.startY.roundToInt()})",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OutlinedTextField(
            value = endXText,
            onValueChange = { txt ->
              endXText = txt
              txt.toFloatOrNull()?.let { nx -> onUpdateTween { it.copy(endX = nx) } }
            },
            label = { Text("End X") },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("prop_tween_end_x"),
          )
          OutlinedTextField(
            value = endYText,
            onValueChange = { txt ->
              endYText = txt
              txt.toFloatOrNull()?.let { ny -> onUpdateTween { it.copy(endY = ny) } }
            },
            label = { Text("End Y") },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("prop_tween_end_y"),
          )
        }

        Text(
          text = "End Rotation: ${tween.endRotation.roundToInt()}° (from ${tween.startRotation.roundToInt()}°)",
          style = MaterialTheme.typography.bodySmall,
        )
        Slider(
          value = tween.endRotation.coerceIn(-720f, 720f),
          onValueChange = { nr -> onUpdateTween { it.copy(endRotation = nr) } },
          valueRange = -720f..720f,
          modifier = Modifier.testTag("prop_tween_end_rotation_slider"),
        )

        Text(
          text = "End Scale: ${String.format("%.2f", tween.endScaleX)}x (from ${String.format("%.2f", tween.startScaleX)}x)",
          style = MaterialTheme.typography.bodySmall,
        )
        Slider(
          value = tween.endScaleX.coerceIn(0.1f, 4f),
          onValueChange = { ns -> onUpdateTween { it.copy(endScaleX = ns, endScaleY = ns) } },
          valueRange = 0.1f..4f,
          modifier = Modifier.testTag("prop_tween_end_scale_slider"),
        )

        Text(
          text = "End Opacity: ${(tween.endOpacity * 100f).roundToInt()}% (from ${(tween.startOpacity * 100f).roundToInt()}%)",
          style = MaterialTheme.typography.bodySmall,
        )
        Slider(
          value = tween.endOpacity.coerceIn(0f, 1f),
          onValueChange = { no -> onUpdateTween { it.copy(endOpacity = no) } },
          valueRange = 0f..1f,
          modifier = Modifier.testTag("prop_tween_end_opacity_slider"),
        )
      }

      if (tween.tweenType == TweenType.MOTION) {
        Text("Motion Path", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          MotionPathMode.entries.forEach { mode ->
            FilterChip(
              selected = tween.motionPath.mode == mode,
              onClick = { onSetMotionPathMode?.invoke(mode) },
              label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("prop_motion_path_${mode.name.lowercase()}"),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Orient to Path", style = MaterialTheme.typography.bodySmall)
          Switch(
            checked = tween.motionPath.orientToPath,
            onCheckedChange = { enabled ->
              onUpdateTween { it.copy(motionPath = it.motionPath.copy(orientToPath = enabled)) }
            },
            modifier = Modifier.testTag("prop_motion_orient_to_path"),
          )
        }
      }

      if (onRemoveTween != null) {
        OutlinedButton(
          onClick = onRemoveTween,
          modifier = Modifier.fillMaxWidth().testTag("prop_tween_remove_button"),
        ) {
          Text("Remove Tween")
        }
      }
    }
  }
}

private fun tweenEasingLabel(easing: EasingType): String =
  when (easing) {
    EasingType.LINEAR -> "Linear"
    EasingType.EASE_IN -> "Ease In"
    EasingType.EASE_OUT -> "Ease Out"
    EasingType.EASE_IN_OUT -> "Ease In-Out"
    EasingType.BOUNCE -> "Bounce"
    EasingType.ELASTIC -> "Elastic"
    EasingType.BACK -> "Back"
    EasingType.CUBIC_BEZIER -> "Bezier Curve"
  }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolInstancePropertiesSection(
  project: AnimationProject,
  instance: AnimationObject,
  onUpdateObject: (AnimationObject) -> Unit,
  onEnterSymbolEditMode: ((String) -> Unit)?,
  onSwapSymbolInstance: ((AnimationObject, Symbol) -> Unit)?,
  onBreakApart: ((AnimationObject) -> Unit)?,
) {
  val symbol = project.symbols.firstOrNull { it.symbolId == instance.symbolId }
  var instanceName by remember(instance.objectId, instance.name) { mutableStateOf(instance.name) }
  var showSwapMenu by remember { mutableStateOf(false) }

  StudioSectionLabel("SYMBOL INSTANCE")
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(8.dp),
    modifier = Modifier.fillMaxWidth().testTag("prop_symbol_instance_section"),
  ) {
    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text =
          if (symbol != null) {
            "Definition: ${symbol.symbolName} (${symbol.symbolType.name.replace("_", " ")})"
          } else {
            "Missing Symbol Definition"
          },
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )

      OutlinedTextField(
        value = instanceName,
        onValueChange = {
          instanceName = it
          onUpdateObject(instance.copy(name = it))
        },
        label = { Text("Instance Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("prop_instance_name_input"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        if (symbol != null && onEnterSymbolEditMode != null) {
          Button(
            onClick = { onEnterSymbolEditMode(symbol.symbolId) },
            modifier = Modifier.weight(1f).testTag("prop_symbol_edit_btn"),
          ) {
            Text("Edit Symbol", maxLines = 1, style = MaterialTheme.typography.labelSmall)
          }
        }
        if (onSwapSymbolInstance != null && project.symbols.isNotEmpty()) {
          Box(modifier = Modifier.weight(1f)) {
            OutlinedButton(
              onClick = { showSwapMenu = true },
              modifier = Modifier.fillMaxWidth().testTag("prop_symbol_swap_btn"),
            ) {
              Text("Swap", maxLines = 1, style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(expanded = showSwapMenu, onDismissRequest = { showSwapMenu = false }) {
              project.symbols.forEach { target ->
                DropdownMenuItem(
                  text = { Text("${target.symbolName} (${target.symbolType.name.replace("_", " ")})") },
                  onClick = {
                    showSwapMenu = false
                    onSwapSymbolInstance(instance, target)
                  },
                  modifier = Modifier.testTag("prop_symbol_swap_item_${target.symbolId}"),
                )
              }
            }
          }
        }
      }

      if (onBreakApart != null && symbol != null) {
        OutlinedButton(
          onClick = { onBreakApart(instance) },
          modifier = Modifier.fillMaxWidth().testTag("prop_symbol_break_apart_btn"),
        ) {
          Text("Break Apart Instance", style = MaterialTheme.typography.labelSmall)
        }
      }

      Text("Instance Tint (${(instance.tintAmount * 100f).roundToInt()}%)", style = MaterialTheme.typography.bodySmall)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ColorSwatchChip(
          colorArgb = null,
          isSelected = instance.tintColorArgb == null || instance.tintAmount <= 0.01f,
          contentDescription = "No Tint",
          onClick = { onUpdateObject(instance.copy(tintColorArgb = null, tintAmount = 0f)) },
        )
        StudioSwatches.defaultPalette.take(7).forEach { argb ->
          ColorSwatchChip(
            colorArgb = argb,
            isSelected = instance.tintColorArgb == argb && instance.tintAmount > 0.01f,
            contentDescription = "Tint Color",
            onClick = {
              val amt = if (instance.tintAmount <= 0.05f) 0.65f else instance.tintAmount
              onUpdateObject(instance.copy(tintColorArgb = argb, tintAmount = amt))
            },
          )
        }
      }
      Slider(
        value = instance.tintAmount.coerceIn(0f, 1f),
        onValueChange = { amt ->
          val col = instance.tintColorArgb ?: StudioSwatches.defaultPalette.first()
          onUpdateObject(instance.copy(tintColorArgb = if (amt <= 0.01f) null else col, tintAmount = amt))
        },
        valueRange = 0f..1f,
        modifier = Modifier.testTag("prop_instance_tint_slider"),
      )

      if (symbol != null) {
        when (symbol.symbolType) {
          SymbolType.GRAPHIC -> {
            Text("Graphic Looping", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              GraphicLoopMode.entries.forEach { mode ->
                FilterChip(
                  selected = instance.graphicLoopMode == mode,
                  onClick = { onUpdateObject(instance.copy(graphicLoopMode = mode)) },
                  label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                  modifier = Modifier.testTag("prop_graphic_loop_${mode.name.lowercase()}"),
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("First Frame: ${instance.symbolStartFrame}", style = MaterialTheme.typography.bodySmall)
              Row {
                IconButton(
                  onClick = {
                    val prev = (instance.symbolStartFrame - 1).coerceAtLeast(1)
                    onUpdateObject(instance.copy(symbolStartFrame = prev))
                  },
                  modifier = Modifier.size(28.dp).testTag("prop_graphic_first_frame_minus"),
                ) {
                  Icon(Icons.Default.Remove, contentDescription = "Previous Start Frame", modifier = Modifier.size(16.dp))
                }
                IconButton(
                  onClick = {
                    val next = (instance.symbolStartFrame + 1).coerceAtMost(symbol.totalFrames.coerceAtLeast(1))
                    onUpdateObject(instance.copy(symbolStartFrame = next))
                  },
                  modifier = Modifier.size(28.dp).testTag("prop_graphic_first_frame_plus"),
                ) {
                  Icon(Icons.Default.Add, contentDescription = "Next Start Frame", modifier = Modifier.size(16.dp))
                }
              }
            }
          }
          SymbolType.MOVIE_CLIP -> {
            Text(
              text = "Independent Playback • ${symbol.totalFrames} frames",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          SymbolType.BUTTON -> {
            Text("Button State Preview", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              ButtonState.entries.forEach { state ->
                FilterChip(
                  selected = instance.buttonState == state,
                  onClick = { onUpdateObject(instance.copy(buttonState = state)) },
                  label = { Text(state.label, style = MaterialTheme.typography.labelSmall) },
                  modifier = Modifier.testTag("prop_button_state_${state.name.lowercase()}"),
                )
              }
            }
          }
        }
      }
    }
  }
}

