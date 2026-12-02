package com.akstudio.animate.feature.motion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.rendering.EasingEvaluator
import kotlin.math.hypot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EasingCurveEditor(
  easingType: EasingType,
  p1x: Float,
  p1y: Float,
  p2x: Float,
  p2y: Float,
  onSelectEasing: (EasingType) -> Unit,
  onBezierControlPointsChanged: (p1x: Float, p1y: Float, p2x: Float, p2y: Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val tertiary = MaterialTheme.colorScheme.tertiary
  val gridColor = MaterialTheme.colorScheme.outlineVariant
  val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest

  var activeHandle by remember { mutableStateOf(0) } // 1 = P1, 2 = P2

  Surface(
    color = surfaceBg,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, gridColor),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Easing Curve Editor", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Text(
          text = easingDisplayLabel(easingType),
          style = MaterialTheme.typography.labelSmall,
          color = primary,
          fontWeight = FontWeight.SemiBold,
        )
      }

      Canvas(
        modifier =
          Modifier
            .fillMaxWidth()
            .height(126.dp)
            .background(surfaceBg, RoundedCornerShape(6.dp))
            .testTag("easing_editor_canvas")
            .pointerInput(p1x, p1y, p2x, p2y) {
              detectDragGestures(
                onDragStart = { start ->
                  val padX = 16f
                  val padY = 22f
                  val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                  val plotH = (size.height - padY * 2f).coerceAtLeast(1f)
                  val h1x = padX + p1x.coerceIn(0f, 1f) * plotW
                  val h1y = padY + (1f - p1y) * plotH
                  val h2x = padX + p2x.coerceIn(0f, 1f) * plotW
                  val h2y = padY + (1f - p2y) * plotH
                  val d1 = hypot((start.x - h1x).toDouble(), (start.y - h1y).toDouble())
                  val d2 = hypot((start.x - h2x).toDouble(), (start.y - h2y).toDouble())
                  activeHandle = if (d1 <= d2) 1 else 2
                },
                onDrag = { change, _ ->
                  change.consume()
                  val padX = 16f
                  val padY = 22f
                  val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                  val plotH = (size.height - padY * 2f).coerceAtLeast(1f)
                  val nx = ((change.position.x - padX) / plotW).coerceIn(0.01f, 0.99f)
                  val ny = (1f - (change.position.y - padY) / plotH).coerceIn(-0.4f, 1.4f)
                  if (activeHandle == 1) {
                    onBezierControlPointsChanged(nx, ny, p2x, p2y)
                  } else {
                    onBezierControlPointsChanged(p1x, p1y, nx, ny)
                  }
                },
              )
            },
      ) {
        val padX = 16f
        val padY = 22f
        val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
        val plotH = (size.height - padY * 2f).coerceAtLeast(1f)

        fun toScreen(tx: Float, ty: Float): Offset =
          Offset(padX + tx * plotW, padY + (1f - ty) * plotH)

        // Normalized [0..1] box + 4x4 grid
        val topLeft = toScreen(0f, 1f)
        drawRect(
          color = gridColor,
          topLeft = topLeft,
          size = androidx.compose.ui.geometry.Size(plotW, plotH),
          style = Stroke(width = 1.2f),
        )
        for (g in 1..3) {
          val frac = g / 4f
          drawLine(gridColor.copy(alpha = 0.5f), toScreen(frac, 0f), toScreen(frac, 1f), strokeWidth = 1f)
          drawLine(gridColor.copy(alpha = 0.5f), toScreen(0f, frac), toScreen(1f, frac), strokeWidth = 1f)
        }

        // Linear reference diagonal
        drawLine(
          color = gridColor,
          start = toScreen(0f, 0f),
          end = toScreen(1f, 1f),
          strokeWidth = 1.2f,
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
        )

        // Evaluated easing curve
        val curvePath = Path()
        val steps = 48
        for (i in 0..steps) {
          val t = i / steps.toFloat()
          val y = EasingEvaluator.evaluate(t, easingType, p1x, p1y, p2x, p2y)
          val pt = toScreen(t, y)
          if (i == 0) curvePath.moveTo(pt.x, pt.y) else curvePath.lineTo(pt.x, pt.y)
        }
        drawPath(curvePath, color = primary, style = Stroke(width = 3.5f))

        // Endpoints
        drawCircle(primary, radius = 4.5f, center = toScreen(0f, 0f))
        drawCircle(primary, radius = 4.5f, center = toScreen(1f, 1f))

        // Editable Cubic Bezier control points
        val p0 = toScreen(0f, 0f)
        val p1 = toScreen(p1x.coerceIn(0f, 1f), p1y)
        val p2 = toScreen(p2x.coerceIn(0f, 1f), p2y)
        val p3 = toScreen(1f, 1f)
        val handleAlpha = if (easingType == EasingType.CUBIC_BEZIER) 1f else 0.4f

        drawLine(secondary.copy(alpha = handleAlpha), p0, p1, strokeWidth = 1.6f)
        drawLine(tertiary.copy(alpha = handleAlpha), p3, p2, strokeWidth = 1.6f)
        drawCircle(secondary.copy(alpha = handleAlpha), radius = 7f, center = p1)
        drawCircle(tertiary.copy(alpha = handleAlpha), radius = 7f, center = p2)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "P1(${String.format("%.2f", p1x)}, ${String.format("%.2f", p1y)})",
          style = MaterialTheme.typography.labelSmall,
          color = secondary,
          modifier = Modifier.testTag("easing_p1_label"),
        )
        Text(
          text = "P2(${String.format("%.2f", p2x)}, ${String.format("%.2f", p2y)})",
          style = MaterialTheme.typography.labelSmall,
          color = tertiary,
          modifier = Modifier.testTag("easing_p2_label"),
        )
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        EasingType.entries.forEach { preset ->
          FilterChip(
            selected = easingType == preset,
            onClick = { onSelectEasing(preset) },
            label = { Text(easingDisplayLabel(preset), style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("easing_chip_${preset.name.lowercase()}"),
          )
        }
      }
    }
  }
}

fun easingDisplayLabel(easing: EasingType): String =
  when (easing) {
    EasingType.LINEAR -> "Linear"
    EasingType.EASE_IN -> "Ease In"
    EasingType.EASE_OUT -> "Ease Out"
    EasingType.EASE_IN_OUT -> "Ease In-Out"
    EasingType.BOUNCE -> "Bounce"
    EasingType.ELASTIC -> "Elastic"
    EasingType.BACK -> "Back"
    EasingType.CUBIC_BEZIER -> "Custom Bezier"
  }
