package com.akstudio.animate.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.StudioSectionLabel
import com.akstudio.animate.core.storage.StudioSettingsData
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  settings: StudioSettingsData,
  onUpdateSettings: (StudioSettingsData) -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = { Text("Studio Preferences") },
        navigationIcon = {
          IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("settings_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      StudioSectionLabel("APPEARANCE & STAGE")
      SettingSwitchRow(
        title = "Dark Studio Theme",
        subtitle = "Pro low-glare editing environment",
        checked = settings.darkTheme,
        onCheckedChange = { onUpdateSettings(settings.copy(darkTheme = it)) },
      )
      SettingSwitchRow(
        title = "Show Rulers by Default",
        subtitle = "Display pixel coordinate rulers around Stage",
        checked = settings.showRulersByDefault,
        onCheckedChange = { onUpdateSettings(settings.copy(showRulersByDefault = it)) },
      )
      SettingSwitchRow(
        title = "Show Stage Grid by Default",
        subtitle = "Display alignment grid overlay inside canvas",
        checked = settings.showGridByDefault,
        onCheckedChange = { onUpdateSettings(settings.copy(showGridByDefault = it)) },
      )

      HorizontalDivider()
      StudioSectionLabel("INPUT & STYLUS")
      SettingSwitchRow(
        title = "Stylus Pressure Sensitivity",
        subtitle = "Modulate Brush stroke width using pen pressure",
        checked = settings.stylusPressureSensitivity,
        onCheckedChange = { onUpdateSettings(settings.copy(stylusPressureSensitivity = it)) },
      )

      HorizontalDivider()
      StudioSectionLabel("AUTO-SAVE & RECOVERY")
      SettingSwitchRow(
        title = "Enable Auto-Save",
        subtitle = "Periodically write .akani.autosave crash recovery snapshots",
        checked = settings.autoSaveEnabled,
        onCheckedChange = { onUpdateSettings(settings.copy(autoSaveEnabled = it)) },
      )
      Text("Auto-Save Interval: ${settings.autoSaveIntervalSeconds}s", style = MaterialTheme.typography.bodySmall)
      Slider(
        value = settings.autoSaveIntervalSeconds.toFloat(),
        onValueChange = { onUpdateSettings(settings.copy(autoSaveIntervalSeconds = it.roundToInt())) },
        valueRange = 15f..180f,
      )

      HorizontalDivider()
      StudioSectionLabel("ONION SKIN")
      Text("Frames Before: ${settings.onionSkinBeforeFrames}", style = MaterialTheme.typography.bodySmall)
      Slider(
        value = settings.onionSkinBeforeFrames.toFloat(),
        onValueChange = { onUpdateSettings(settings.copy(onionSkinBeforeFrames = it.roundToInt())) },
        valueRange = 1f..5f,
      )
      Text("Frames After: ${settings.onionSkinAfterFrames}", style = MaterialTheme.typography.bodySmall)
      Slider(
        value = settings.onionSkinAfterFrames.toFloat(),
        onValueChange = { onUpdateSettings(settings.copy(onionSkinAfterFrames = it.roundToInt())) },
        valueRange = 1f..5f,
      )
    }
  }
}

@Composable
private fun SettingSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.bodyMedium)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
