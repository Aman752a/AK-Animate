package com.akstudio.animate.feature.audio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.SpeechModelInstallState
import com.akstudio.animate.feature.audio.engine.AudioPlaybackState
import com.akstudio.animate.feature.audio.recording.VoiceRecordingUiState
import com.akstudio.animate.feature.audio.ui.AudioMixerPanel
import com.akstudio.animate.feature.audio.ui.AudioStudioCallbacks
import com.akstudio.animate.feature.audio.ui.AudioStudioSubTab
import com.akstudio.animate.feature.audio.ui.MouthsAndFacialPanel
import com.akstudio.animate.feature.audio.ui.MultiTrackWaveformTimeline
import com.akstudio.animate.feature.audio.ui.SpeechAndLipSyncPanel
import com.akstudio.animate.feature.audio.ui.VoiceRecorderPanel
import com.akstudio.animate.feature.audio.ui.formatMsShort

@Composable
fun AudioStudioPanel(
  project: AnimationProject,
  currentFrame: Int,
  playbackState: AudioPlaybackState,
  recorderState: VoiceRecordingUiState,
  selectedTrackId: String?,
  selectedClipId: String?,
  selectedLipSyncTrackId: String?,
  hasCopiedClip: Boolean,
  hasCopiedLipSync: Boolean,
  isAnalyzingSpeech: Boolean,
  missingAudioAssets: List<AssetItem>,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
  onCollapse: (() -> Unit)? = null,
  speechModels: List<SpeechModelInstallState> = emptyList(),
  onlineBackendUrl: String = "",
  onlineBackendHasKey: Boolean = false,
) {
  var activeSubTab by remember { mutableStateOf(AudioStudioSubTab.TIMELINE) }
  val missingIds = remember(missingAudioAssets) { missingAudioAssets.mapTo(HashSet()) { it.assetId } }

  Column(modifier = modifier.fillMaxSize().testTag("audio_studio_panel")) {
    StudioPanelHeader(
      title = "Audio & Lip Sync (${project.audioTracks.size})",
      icon = Icons.Default.Audiotrack,
      trailingIcon = if (onCollapse != null) Icons.Default.Close else null,
      trailingContentDescription = if (onCollapse != null) "Close Audio Panel" else null,
      onTrailingClick = onCollapse,
    )

    // Audio Transport Strip
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = {
              if (playbackState.isPlaying) callbacks.onPauseAudio() else callbacks.onPlayAudio()
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_studio_play_pause"),
          ) {
            Icon(
              imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription = if (playbackState.isPlaying) "Pause Audio" else "Play Audio",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
          IconButton(
            onClick = callbacks.onStopAudio,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_studio_stop"),
          ) {
            Icon(Icons.Default.Stop, contentDescription = "Stop Audio")
          }
        }
        Text(
          text = "F$currentFrame • ${formatMsShort(playbackState.positionMs)}",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    if (missingAudioAssets.isNotEmpty()) {
      Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().testTag("missing_audio_banner"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            Icons.Default.Warning,
            contentDescription = "Missing Audio Warning",
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "${missingAudioAssets.size} missing audio file(s): ${missingAudioAssets.joinToString { it.name }}. Metadata preserved.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
          )
        }
      }
    }

    // Sub-Tab Selector
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 8.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      AudioStudioSubTab.entries.forEach { tab ->
        FilterChip(
          selected = activeSubTab == tab,
          onClick = { activeSubTab = tab },
          label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("audio_subtab_${tab.name.lowercase()}"),
        )
      }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    Column(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
    ) {
      when (activeSubTab) {
        AudioStudioSubTab.TIMELINE -> {
          MultiTrackWaveformTimeline(
            project = project,
            playheadMs = playbackState.positionMs,
            selectedTrackId = selectedTrackId,
            selectedClipId = selectedClipId,
            hasCopiedClip = hasCopiedClip,
            missingAssetIds = missingIds,
            callbacks = callbacks,
            modifier = Modifier.fillMaxSize(),
          )
        }
        AudioStudioSubTab.MIXER -> {
          AudioMixerPanel(
            tracks = project.audioTracks,
            mixerSettings = project.audioMixer,
            meters = playbackState.meters,
            callbacks = callbacks,
            modifier = Modifier.fillMaxSize(),
          )
        }
        AudioStudioSubTab.RECORDER -> {
          VoiceRecorderPanel(
            recorderState = recorderState,
            recordings = project.voiceRecordings,
            callbacks = callbacks,
            modifier = Modifier.fillMaxSize(),
          )
        }
        AudioStudioSubTab.SPEECH_LIP_SYNC -> {
          SpeechAndLipSyncPanel(
            project = project,
            playheadMs = playbackState.positionMs,
            selectedClipId = selectedClipId,
            selectedLipSyncTrackId = selectedLipSyncTrackId,
            hasCopiedLipSync = hasCopiedLipSync,
            isAnalyzingSpeech = isAnalyzingSpeech,
            callbacks = callbacks,
            speechModels = speechModels,
            onlineBackendUrl = onlineBackendUrl,
            onlineBackendHasKey = onlineBackendHasKey,
            modifier = Modifier.fillMaxSize(),
          )
        }
        AudioStudioSubTab.MOUTHS_FACIAL -> {
          MouthsAndFacialPanel(
            project = project,
            currentFrame = currentFrame,
            selectedLipSyncTrackId = selectedLipSyncTrackId,
            callbacks = callbacks,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
  }
}

/**
 * Backward-compatible simple track list overload preserved for existing Phase 1–6 callers/tests.
 */
@Composable
fun AudioPanel(
  tracks: List<AudioTrack>,
  onToggleMute: (String) -> Unit,
  onVolumeChange: (String, Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    StudioPanelHeader(title = "Audio Tracks (${tracks.size})", icon = Icons.Default.Audiotrack)
    if (tracks.isEmpty()) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(12.dp),
      ) {
        Text(
          text = "No audio tracks attached to this scene yet.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(14.dp),
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(tracks, key = { it.trackId }) { track ->
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(10.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = track.name,
                  style = MaterialTheme.typography.bodySmall,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { onToggleMute(track.trackId) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = if (track.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Toggle Mute",
                  )
                }
              }
              Slider(
                value = track.volume,
                onValueChange = { onVolumeChange(track.trackId, it) },
                valueRange = 0f..1.5f,
              )
            }
          }
        }
      }
    }
  }
}
