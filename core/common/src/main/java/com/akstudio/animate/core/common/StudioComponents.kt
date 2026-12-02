package com.akstudio.animate.core.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

object StudioSwatches {
  val defaultPalette: List<Long> =
    listOf(
      0xFF141821,
      0xFFFFFFFF,
      0xFF00D2FF,
      0xFFFF6B4A,
      0xFFFFC857,
      0xFF2EC4B6,
      0xFF6C63FF,
      0xFFE84855,
      0xFF8AC926,
      0xFFFF9F1C,
      0xFF9B5DE5,
      0xFF475569,
    )
}

@Composable
fun StudioPanelHeader(
  title: String,
  icon: ImageVector? = null,
  trailingIcon: ImageVector? = null,
  trailingContentDescription: String? = null,
  onTrailingClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
      }
      Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (trailingIcon != null && onTrailingClick != null) {
      IconButton(
        onClick = onTrailingClick,
        modifier = Modifier.minimumInteractiveComponentSize().size(32.dp),
      ) {
        Icon(
          imageVector = trailingIcon,
          contentDescription = trailingContentDescription,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun StudioSectionLabel(
  text: String,
  modifier: Modifier = Modifier,
) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(top = 8.dp, bottom = 4.dp),
  )
}

@Composable
fun ColorSwatchChip(
  colorArgb: Long?,
  isSelected: Boolean,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  testTag: String? = null,
) {
  val chipModifier =
    modifier
      .minimumInteractiveComponentSize()
      .size(32.dp)
      .clip(CircleShape)
      .background(colorArgb?.let { Color(it.toInt()) } ?: Color.Transparent)
      .border(
        width = if (isSelected) 2.5.dp else 1.dp,
        color =
          if (isSelected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outline,
        shape = CircleShape,
      )
      .clickable(onClick = onClick)
      .let { if (testTag != null) it.testTag(testTag) else it }

  Box(modifier = chipModifier, contentAlignment = Alignment.Center) {
    if (colorArgb == null) {
      Surface(
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.width(22.dp).height(2.dp),
        shape = RoundedCornerShape(1.dp),
      ) {}
    }
  }
}
