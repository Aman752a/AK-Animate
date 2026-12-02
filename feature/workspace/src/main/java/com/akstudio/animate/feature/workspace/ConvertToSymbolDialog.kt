package com.akstudio.animate.feature.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.RegistrationPointPreset
import com.akstudio.animate.core.model.SymbolType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConvertToSymbolDialog(
  initialName: String,
  selectedCount: Int,
  onDismiss: () -> Unit,
  onConfirm: (name: String, type: SymbolType, regX: Float, regY: Float, enterEditMode: Boolean) -> Unit,
) {
  var symbolName by remember(initialName) { mutableStateOf(initialName) }
  var symbolType by remember { mutableStateOf(SymbolType.GRAPHIC) }
  var registrationPreset by remember { mutableStateOf(RegistrationPointPreset.CENTER) }
  var enterEditMode by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Convert to Symbol ($selectedCount item${if (selectedCount == 1) "" else "s"})") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = symbolName,
          onValueChange = { symbolName = it },
          label = { Text("Symbol Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("convert_symbol_name_input"),
        )

        Text("Type", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SymbolType.entries.forEach { st ->
            FilterChip(
              selected = symbolType == st,
              onClick = { symbolType = st },
              label = { Text(st.name.replace("_", " ")) },
              modifier = Modifier.testTag("convert_symbol_type_${st.name.lowercase()}"),
            )
          }
        }

        Text("Registration Point", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        val rows =
          listOf(
            listOf(RegistrationPointPreset.TOP_LEFT, RegistrationPointPreset.TOP_CENTER, RegistrationPointPreset.TOP_RIGHT),
            listOf(RegistrationPointPreset.CENTER_LEFT, RegistrationPointPreset.CENTER, RegistrationPointPreset.CENTER_RIGHT),
            listOf(RegistrationPointPreset.BOTTOM_LEFT, RegistrationPointPreset.BOTTOM_CENTER, RegistrationPointPreset.BOTTOM_RIGHT),
          )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          rows.forEach { rowPresets ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              rowPresets.forEach { preset ->
                val selected = registrationPreset == preset
                Surface(
                  onClick = { registrationPreset = preset },
                  shape = RoundedCornerShape(4.dp),
                  color =
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                  modifier = Modifier.size(30.dp).testTag("reg_point_${preset.name.lowercase()}"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = preset.shortLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color =
                        if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                  }
                }
              }
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        ) {
          Checkbox(
            checked = enterEditMode,
            onCheckedChange = { enterEditMode = it },
            modifier = Modifier.testTag("convert_symbol_enter_edit_checkbox"),
          )
          Text("Edit symbol after creation", style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            symbolName.trim().ifBlank { "Symbol" },
            symbolType,
            registrationPreset.normX,
            registrationPreset.normY,
            enterEditMode,
          )
        },
        modifier = Modifier.testTag("convert_symbol_confirm_btn"),
      ) {
        Text("Convert")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
