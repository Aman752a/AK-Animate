package com.akstudio.animate.feature.audio.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.akstudio.animate.core.model.VoiceRecordingMeta
import com.akstudio.animate.feature.audio.recording.VoiceRecordingStatus
import com.akstudio.animate.feature.audio.recording.VoiceRecordingUiState

@Composable
fun VoiceRecorderPanel(
  recorderState: VoiceRecordingUiState,
  recordings: List<VoiceRecordingMeta>,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var permissionDeniedMessage by remember { mutableStateOf<String?>(null) }
  var takeNameDraft by remember { mutableStateOf("Dialogue_${recordings.size + 1}") }
  var renamingTake by remember { mutableStateOf<VoiceRecordingMeta?>(null) }
  var renameValue by remember { mutableStateOf("") }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        permissionDeniedMessage = null
        callbacks.onStartRecording()
      } else {
        permissionDeniedMessage =
          "Microphone permission (RECORD_AUDIO) was denied. Enable it in App Settings to record voiceovers, or import WAV/MP3 audio instead."
      }
    }

  val onTriggerRecord: () -> Unit = {
    val hasPermission =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (hasPermission) {
      permissionDeniedMessage = null
      callbacks.onStartRecording()
    } else {
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().testTag("voice_recorder_studio_card"),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text("Voice Recording Studio", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
              text = "Status: ${recorderState.status.name} • ${formatMsShort(recorderState.elapsedMs)}",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (recorderState.status == VoiceRecordingStatus.RECORDING) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
          }
        }

        StereoLevelMeterBar(
          leftRms = recorderState.inputRmsLevel,
          rightRms = recorderState.inputPeakLevel,
          isClipping = recorderState.inputPeakLevel > 0.96f,
        )

        val denialMsg = permissionDeniedMessage ?: recorderState.lastErrorMessage
        if (!denialMsg.isNullOrBlank()) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = denialMsg,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(8.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          when (recorderState.status) {
            VoiceRecordingStatus.RECORDING -> {
              OutlinedButton(
                onClick = callbacks.onPauseRecording,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_pause_button"),
              ) {
                Icon(Icons.Default.Pause, contentDescription = "Pause Recording", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Pause", style = MaterialTheme.typography.labelSmall)
              }
              FilledTonalButton(
                onClick = callbacks.onStopRecording,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_stop_button"),
              ) {
                Icon(Icons.Default.Stop, contentDescription = "Stop Recording", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop", style = MaterialTheme.typography.labelSmall)
              }
            }
            VoiceRecordingStatus.PAUSED -> {
              FilledTonalButton(
                onClick = callbacks.onResumeRecording,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_resume_button"),
              ) {
                Icon(Icons.Default.FiberManualRecord, contentDescription = "Resume Recording", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Resume", style = MaterialTheme.typography.labelSmall)
              }
              OutlinedButton(
                onClick = callbacks.onStopRecording,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_stop_button"),
              ) {
                Icon(Icons.Default.Stop, contentDescription = "Stop Recording", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop", style = MaterialTheme.typography.labelSmall)
              }
            }
            else -> {
              FilledTonalButton(
                onClick = onTriggerRecord,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_record_button"),
              ) {
                Icon(
                  Icons.Default.FiberManualRecord,
                  contentDescription = "Start Recording",
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Record", style = MaterialTheme.typography.labelSmall)
              }
              if (recorderState.lastSavedBuffer != null) {
                OutlinedButton(
                  onClick = callbacks.onPreviewRecordedAudio,
                  modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_preview_button"),
                ) {
                  Icon(Icons.Default.PlayArrow, contentDescription = "Preview Recording", modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Preview", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
          }
        }

        if (recorderState.lastSavedBuffer != null && recorderState.status != VoiceRecordingStatus.RECORDING) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = takeNameDraft,
              onValueChange = { takeNameDraft = it },
              singleLine = true,
              label = { Text("Take Name") },
              modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
              onClick = {
                callbacks.onSaveRecordedTake(takeNameDraft)
                takeNameDraft = "Dialogue_${recordings.size + 2}"
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_save_take_button"),
            ) {
              Icon(Icons.Default.Save, contentDescription = "Save Recording WAV", modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Save", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    Text(
      text = "Saved Voice Takes (${recordings.size})",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.Bold,
    )

    if (recordings.isEmpty()) {
      Text(
        text = "Recorded WAV takes appear here for renaming, deleting, or adding directly to the audio timeline.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      recordings.forEach { rec ->
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().testTag("voice_take_${rec.recordingId}"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(rec.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
              Text(
                text = "${formatMsShort(rec.durationMs)} • ${rec.sampleRateHz}Hz WAV",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { callbacks.onAddVoiceRecordingToTimeline(rec.recordingId) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Default.Add, contentDescription = "Add Recording to Timeline")
            }
            IconButton(
              onClick = {
                renamingTake = rec
                renameValue = rec.name
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Default.Edit, contentDescription = "Rename Recording")
            }
            IconButton(
              onClick = { callbacks.onDeleteVoiceRecording(rec.recordingId) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Default.Delete, contentDescription = "Delete Recording", tint = MaterialTheme.colorScheme.error)
            }
          }
        }
      }
    }
  }

  renamingTake?.let { target ->
    AlertDialog(
      onDismissRequest = { renamingTake = null },
      title = { Text("Rename Voice Take") },
      text = {
        OutlinedTextField(
          value = renameValue,
          onValueChange = { renameValue = it },
          singleLine = true,
          label = { Text("Name") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            callbacks.onRenameVoiceRecording(target.recordingId, renameValue)
            renamingTake = null
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { renamingTake = null }) { Text("Cancel") }
      },
    )
  }
}
