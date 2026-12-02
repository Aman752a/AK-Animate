package com.akstudio.animate.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.AudioMixerSettings
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.feature.audio.mixer.MixerMeterSnapshot
import kotlin.math.roundToInt

@Composable
fun AudioMixerPanel(
  tracks: List<AudioTrack>,
  mixerSettings: AudioMixerSettings,
  meters: MixerMeterSnapshot,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Master Bus Channel
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
      modifier = Modifier.fillMaxWidth().testTag("mixer_master_channel"),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text("Master Bus", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
              text = "${(mixerSettings.masterVolume * 100).roundToInt()}% • ${if (meters.isClipping) "CLIPPING" else "Clean"}",
              style = MaterialTheme.typography.labelSmall,
              color = if (meters.isClipping) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
              selected = mixerSettings.limiterEnabled,
              onClick = callbacks.onToggleLimiter,
              label = { Text("Limiter", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("mixer_limiter_toggle"),
            )
            IconButton(
              onClick = callbacks.onToggleMasterMute,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("mixer_master_mute"),
            ) {
              Icon(
                imageVector =
                  if (mixerSettings.masterMuted) Icons.AutoMirrored.Filled.VolumeOff
                  else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Toggle Master Mute",
              )
            }
          }
        }

        StereoLevelMeterBar(
          leftRms = meters.masterRmsLeft,
          rightRms = meters.masterRmsRight,
          isClipping = meters.isClipping,
        )

        Slider(
          value = mixerSettings.masterVolume,
          onValueChange = callbacks.onSetMasterVolume,
          valueRange = 0f..1.5f,
          modifier = Modifier.testTag("mixer_master_volume"),
        )
      }
    }

    // Track Channels
    if (tracks.isEmpty()) {
      Text(
        text = "Add audio tracks in the Tracks tab to mix individual channel volumes, pan, mute, and solo.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      tracks.forEach { track ->
        val level = meters.trackMeters[track.trackId]
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().testTag("mixer_track_${track.trackId}"),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                  modifier =
                    Modifier
                      .width(6.dp)
                      .height(20.dp)
                      .clip(RoundedCornerShape(3.dp))
                      .background(Color(track.colorArgb.toInt())),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                  Text(track.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                  Text(
                    text = "Vol ${(track.volume * 100).roundToInt()}% • Pan ${formatPanLabel(track.pan)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                  selected = track.isMuted,
                  onClick = { callbacks.onToggleTrackMute(track.trackId) },
                  label = { Text("Mute", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                  selected = track.isSolo,
                  onClick = { callbacks.onToggleTrackSolo(track.trackId) },
                  label = { Text("Solo", style = MaterialTheme.typography.labelSmall) },
                )
              }
            }

            StereoLevelMeterBar(
              leftRms = level?.rmsLeft ?: 0f,
              rightRms = level?.rmsRight ?: 0f,
              isClipping = level?.isClipping ?: false,
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Vol", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(28.dp))
              Slider(
                value = track.volume,
                onValueChange = { callbacks.onSetTrackVolume(track.trackId, it) },
                valueRange = 0f..1.5f,
                modifier = Modifier.weight(1f),
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Pan", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(28.dp))
              Slider(
                value = track.pan,
                onValueChange = { callbacks.onSetTrackPan(track.trackId, it) },
                valueRange = -1f..1f,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun StereoLevelMeterBar(
  leftRms: Float,
  rightRms: Float,
  isClipping: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    SingleMeterStrip(level = leftRms, isClipping = isClipping)
    SingleMeterStrip(level = rightRms, isClipping = isClipping)
  }
}

@Composable
private fun SingleMeterStrip(
  level: Float,
  isClipping: Boolean,
) {
  val norm = level.coerceIn(0f, 1f)
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .height(6.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth(norm)
          .fillMaxHeight()
          .background(
            when {
              isClipping || norm > 0.92f -> Color(0xFFEF4444)
              norm > 0.72f -> Color(0xFFF59E0B)
              else -> Color(0xFF10B981)
            },
          ),
    )
  }
}

private fun formatPanLabel(pan: Float): String =
  when {
    pan < -0.05f -> "L${(-pan * 100).roundToInt()}"
    pan > 0.05f -> "R${(pan * 100).roundToInt()}"
    else -> "C"
  }
