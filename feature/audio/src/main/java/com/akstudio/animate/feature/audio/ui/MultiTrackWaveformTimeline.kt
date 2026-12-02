package com.akstudio.animate.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.audio.waveform.WaveformEngine
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun MultiTrackWaveformTimeline(
  project: AnimationProject,
  playheadMs: Long,
  selectedTrackId: String?,
  selectedClipId: String?,
  hasCopiedClip: Boolean,
  missingAssetIds: Set<String>,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
) {
  var pxPerSecond by remember { mutableFloatStateOf(96f) }
  var trackBeingRenamed by remember { mutableStateOf<AudioTrack?>(null) }
  var renameDraft by remember { mutableStateOf("") }
  val hScroll = rememberScrollState()
  val density = LocalDensity.current
  val pxPerSecondPx = with(density) { pxPerSecond.dp.toPx() }.coerceAtLeast(16f)

  val audioAssets = remember(project.assets) { project.assets.filter { it.assetType == AssetType.AUDIO } }
  val cachesByAsset = remember(project.waveformCaches) { project.waveformCaches.associateBy { it.assetId } }
  val maxTimelineMs =
    remember(project.audioTracks, project.activeScene?.totalFrames, project.fps) {
      val sceneMs = ((project.activeScene?.totalFrames ?: 120).toLong() * 1000L) / project.fps.coerceAtLeast(1)
      val clipsEnd = project.audioTracks.flatMap { it.clips }.maxOfOrNull { it.endTimeMs } ?: 0L
      maxOf(sceneMs, clipsEnd + 2000L, 6000L)
    }
  val timelineWidthDp = ((maxTimelineMs / 1000f) * pxPerSecond).coerceAtLeast(320f).dp

  val selectedClipPair =
    remember(project.audioTracks, selectedClipId) {
      selectedClipId?.let { AudioTimelineController.findClip(project, it) }
    }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Top Toolbar
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilledTonalButton(
        onClick = callbacks.onImportAudioFile,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_import_button"),
      ) {
        Icon(Icons.Default.FileOpen, contentDescription = "Import Audio", modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Import Audio", style = MaterialTheme.typography.labelSmall)
      }
      OutlinedButton(
        onClick = { callbacks.onAddTrack(null) },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_add_track_button"),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Add Audio Track", modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Add Track", style = MaterialTheme.typography.labelSmall)
      }
      IconButton(
        onClick = { pxPerSecond = (pxPerSecond * 0.8f).coerceIn(36f, 360f) },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_zoom_out"),
      ) {
        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out Waveform")
      }
      IconButton(
        onClick = { pxPerSecond = (pxPerSecond * 1.25f).coerceIn(36f, 360f) },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_zoom_in"),
      ) {
        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In Waveform")
      }
      Text(
        text = "${pxPerSecond.roundToInt()}dp/s",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    // Audio Assets Quick-Attach Strip
    if (audioAssets.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Assets:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        audioAssets.forEach { asset ->
          val isMissing = asset.assetId in missingAssetIds
          FilterChip(
            selected = false,
            onClick = { callbacks.onAddAssetToTrack(asset, selectedTrackId) },
            label = {
              Text(
                text = if (isMissing) "${asset.name} (Missing)" else "+ ${asset.name}",
                style = MaterialTheme.typography.labelSmall,
              )
            },
            modifier = Modifier.testTag("attach_audio_asset_${asset.assetId}"),
          )
        }
      }
    }

    // Multi-Track Waveform Canvas
    if (project.audioTracks.isEmpty()) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "No audio tracks yet. Import WAV/MP3/AAC audio or record voice takes to layer multi-track clips.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(14.dp),
        )
      }
    } else {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          // Time Scrub Ruler
          Row(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Box(
              modifier = Modifier.width(126.dp).padding(6.dp),
              contentAlignment = Alignment.CenterStart,
            ) {
              Text(
                text = "F${AudioTimelineController.timeMsToFrame(playheadMs, project.fps)} • ${formatMsShort(playheadMs)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
              )
            }
            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .horizontalScroll(hScroll)
                  .height(28.dp)
                  .pointerInput(pxPerSecondPx) {
                    detectHorizontalDragGestures { change, _ ->
                      val timeMs = ((change.position.x / pxPerSecondPx) * 1000f).roundToLong().coerceAtLeast(0L)
                      callbacks.onScrubAudioMs(timeMs)
                      change.consume()
                    }
                  },
            ) {
              Canvas(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                val totalSec = (maxTimelineMs / 1000L).toInt().coerceAtLeast(1)
                for (s in 0..totalSec) {
                  val x = s * pxPerSecondPx
                  drawLine(
                    color = Color(0xFF64748B),
                    start = Offset(x, size.height * 0.4f),
                    end = Offset(x, size.height),
                    strokeWidth = 1.5f,
                  )
                }
                val headX = (playheadMs / 1000f) * pxPerSecondPx
                drawLine(
                  color = Color(0xFFEF4444),
                  start = Offset(headX, 0f),
                  end = Offset(headX, size.height),
                  strokeWidth = 3f,
                )
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          project.audioTracks.forEach { track ->
            val clips = resolveDisplayTrackClips(track, project.fps)
            val isSelTrack = track.trackId == selectedTrackId
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .background(
                    if (isSelTrack) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                    else Color.Transparent,
                  )
                  .height(74.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              // Track Header
              Column(
                modifier =
                  Modifier
                    .width(126.dp)
                    .fillMaxHeight()
                    .clickable { callbacks.onSelectClip(track.trackId, selectedClipId) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(track.colorArgb.toInt())),
                  )
                  Text(
                    text = track.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                      Modifier
                        .weight(1f)
                        .clickable {
                          trackBeingRenamed = track
                          renameDraft = track.name
                        },
                  )
                }
                Row(
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  FilterChip(
                    selected = track.isMuted,
                    onClick = { callbacks.onToggleTrackMute(track.trackId) },
                    label = { Text("M", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.height(26.dp).testTag("track_mute_${track.trackId}"),
                  )
                  FilterChip(
                    selected = track.isSolo,
                    onClick = { callbacks.onToggleTrackSolo(track.trackId) },
                    label = { Text("S", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.height(26.dp).testTag("track_solo_${track.trackId}"),
                  )
                  IconButton(
                    onClick = { callbacks.onToggleTrackLock(track.trackId) },
                    modifier = Modifier.size(24.dp),
                  ) {
                    Icon(
                      imageVector = if (track.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                      contentDescription = "Lock Track",
                      modifier = Modifier.size(13.dp),
                    )
                  }
                  IconButton(
                    onClick = { callbacks.onToggleTrackVisibility(track.trackId) },
                    modifier = Modifier.size(24.dp),
                  ) {
                    Icon(
                      imageVector = if (track.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                      contentDescription = "Toggle Track Visibility",
                      modifier = Modifier.size(13.dp),
                    )
                  }
                }
              }

              // Track Clips + Waveform Lane
              Box(
                modifier =
                  Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(hScroll)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
              ) {
                Box(modifier = Modifier.width(timelineWidthDp).fillMaxHeight()) {
                  clips.forEach { clip ->
                    val clipLeftDp = ((clip.startTimeMs / 1000f) * pxPerSecond).dp
                    val clipWidthDp = ((clip.totalPlayDurationMs / 1000f) * pxPerSecond).coerceAtLeast(36f).dp
                    val isSelectedClip = clip.clipId == selectedClipId
                    val isMissing = clip.assetId in missingAssetIds
                    val cache = cachesByAsset[clip.assetId]
                    val peaks =
                      remember(cache, clip, pxPerSecond) {
                        val bins = ((clipWidthDp.value / 3f).toInt()).coerceIn(12, 220)
                        WaveformEngine.slicePeaksForClip(cache, clip, bins)
                      }
                    val trackColor = Color(track.colorArgb.toInt())

                    Box(
                      modifier =
                        Modifier
                          .offset { IntOffset(with(density) { clipLeftDp.roundToPx() }, 6) }
                          .width(clipWidthDp)
                          .height(62.dp)
                          .clip(RoundedCornerShape(6.dp))
                          .background(
                            if (isMissing) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            else trackColor.copy(alpha = if (clip.isMuted) 0.14f else 0.28f),
                          )
                          .border(
                            width = if (isSelectedClip) 2.dp else 1.dp,
                            color = if (isSelectedClip) MaterialTheme.colorScheme.primary else trackColor,
                            shape = RoundedCornerShape(6.dp),
                          )
                          .clickable { callbacks.onSelectClip(track.trackId, clip.clipId) }
                          .pointerInput(track.trackId, clip.clipId, clip.startTimeMs, pxPerSecondPx) {
                            var dragStartMs = clip.startTimeMs
                            var accumDx = 0f
                            detectHorizontalDragGestures(
                              onDragStart = {
                                dragStartMs = clip.startTimeMs
                                accumDx = 0f
                                callbacks.onBeginClipDrag("Move Audio Clip '${clip.name}'")
                              },
                              onDragEnd = { callbacks.onCommitClipDrag() },
                              onDragCancel = { callbacks.onCommitClipDrag() },
                            ) { change, dragAmount ->
                              accumDx += dragAmount
                              val deltaMs = ((accumDx / pxPerSecondPx) * 1000f).roundToLong()
                              callbacks.onMoveClipPreview(
                                track.trackId,
                                clip.clipId,
                                (dragStartMs + deltaMs).coerceAtLeast(0L),
                              )
                              change.consume()
                            }
                          }
                          .testTag("audio_clip_${clip.clipId}"),
                    ) {
                      Canvas(modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 3.dp, start = 2.dp, end = 2.dp)) {
                        val count = peaks.size.coerceAtLeast(1)
                        val barW = size.width / count.toFloat()
                        val midY = size.height * 0.5f
                        peaks.forEachIndexed { idx, amp ->
                          val h = (amp * size.height * 0.9f).coerceAtLeast(2f)
                          val x = idx * barW + barW * 0.5f
                          drawLine(
                            color = if (isMissing) Color(0xFFEF4444) else trackColor,
                            start = Offset(x, midY - h * 0.5f),
                            end = Offset(x, midY + h * 0.5f),
                            strokeWidth = (barW * 0.7f).coerceIn(1.5f, 4f),
                          )
                        }
                      }
                      Text(
                        text = if (isMissing) "Missing: ${clip.name}" else "${clip.name} (${clip.loopCount}x)",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 4.dp, vertical = 1.dp),
                      )
                    }
                  }

                  // Playhead cursor line
                  val headOffsetPx = with(density) { ((playheadMs / 1000f) * pxPerSecond).dp.roundToPx() }
                  Box(
                    modifier =
                      Modifier
                        .offset { IntOffset(headOffsetPx, 0) }
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(Color(0xFFEF4444)),
                  )
                }
              }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          }
        }
      }
    }

    // Selected Track Management Strip
    val selTrack = project.audioTracks.firstOrNull { it.trackId == selectedTrackId }
    if (selTrack != null) {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Track: ${selTrack.name}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
              IconButton(
                onClick = { callbacks.onReorderTrack(selTrack.trackId, -1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Move Track Up")
              }
              IconButton(
                onClick = { callbacks.onReorderTrack(selTrack.trackId, 1) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Move Track Down")
              }
              IconButton(
                onClick = { callbacks.onDuplicateTrack(selTrack.trackId) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Track")
              }
              if (hasCopiedClip) {
                IconButton(
                  onClick = { callbacks.onPasteClip(selTrack.trackId) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("paste_audio_clip_btn"),
                ) {
                  Icon(Icons.Default.ContentPaste, contentDescription = "Paste Audio Clip")
                }
              }
              IconButton(
                onClick = { callbacks.onDeleteTrack(selTrack.trackId) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Track", tint = MaterialTheme.colorScheme.error)
              }
            }
          }
        }
      }
    }

    // Selected Clip Inspector
    if (selectedClipPair != null) {
      val (clipTrack, clip) = selectedClipPair
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("audio_clip_inspector"),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Clip: ${clip.name} (${formatMsShort(clip.startTimeMs)} – ${formatMsShort(clip.endTimeMs)})",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                callbacks.onUpdateClipProperties(clipTrack.trackId, clip.clipId) {
                  it.copy(isMuted = !it.isMuted)
                }
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(
                if (clip.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Mute Clip",
              )
            }
            IconButton(
              onClick = { callbacks.onDeleteClip(clipTrack.trackId, clip.clipId) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_audio_clip_btn"),
            ) {
              Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = MaterialTheme.colorScheme.error)
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedButton(
              onClick = { callbacks.onSplitClipAtPlayhead(clipTrack.trackId, clip.clipId) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("split_audio_clip_btn"),
            ) {
              Icon(Icons.Default.ContentCut, contentDescription = "Split Clip", modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text("Split", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
              onClick = { callbacks.onMergeWithNextClip(clipTrack.trackId, clip.clipId) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("merge_audio_clip_btn"),
            ) {
              Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = "Merge Next Clip", modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text("Merge Next", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
              onClick = { callbacks.onCopyClip(clip) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("copy_audio_clip_btn"),
            ) {
              Icon(Icons.Default.ContentCopy, contentDescription = "Copy Clip", modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text("Copy", style = MaterialTheme.typography.labelSmall)
            }
            FilterChip(
              selected = clip.loopCount > 1,
              onClick = {
                callbacks.onUpdateClipProperties(clipTrack.trackId, clip.clipId) {
                  it.copy(loopCount = if (it.loopCount >= 4) 1 else it.loopCount + 1)
                }
              },
              label = { Text("Loop ${clip.loopCount}x", style = MaterialTheme.typography.labelSmall) },
              leadingIcon = { Icon(Icons.Default.Loop, contentDescription = null, modifier = Modifier.size(14.dp)) },
            )
          }

          // Trim & Fade Sliders
          val maxSrcDur = maxOf(clip.sourceDurationMs, clip.trimStartMs + clip.durationMs, 500L).toFloat()
          Text(
            text = "Trim Start: ${clip.trimStartMs}ms • Length: ${clip.durationMs}ms",
            style = MaterialTheme.typography.labelSmall,
          )
          Slider(
            value = clip.trimStartMs.toFloat(),
            onValueChange = { nextTrim ->
              callbacks.onBeginClipDrag("Trim Audio Clip")
              callbacks.onTrimClipPreview(
                clipTrack.trackId,
                clip.clipId,
                nextTrim.roundToLong(),
                clip.durationMs,
                false,
              )
            },
            onValueChangeFinished = { callbacks.onCommitClipDrag() },
            valueRange = 0f..(maxSrcDur - 100f).coerceAtLeast(100f),
          )
          Slider(
            value = clip.durationMs.toFloat(),
            onValueChange = { nextDur ->
              callbacks.onBeginClipDrag("Resize Audio Clip")
              callbacks.onTrimClipPreview(
                clipTrack.trackId,
                clip.clipId,
                clip.trimStartMs,
                nextDur.roundToLong(),
                false,
              )
            },
            onValueChangeFinished = { callbacks.onCommitClipDrag() },
            valueRange = 80f..(maxSrcDur - clip.trimStartMs).coerceAtLeast(100f),
          )

          Text(
            text = "Gain: ${"%.1f".format(clip.gainDb)} dB • Fade In ${clip.fadeInMs}ms • Fade Out ${clip.fadeOutMs}ms",
            style = MaterialTheme.typography.labelSmall,
          )
          Slider(
            value = clip.gainDb,
            onValueChange = { db ->
              callbacks.onUpdateClipProperties(clipTrack.trackId, clip.clipId) { it.copy(gainDb = db) }
            },
            valueRange = -24f..12f,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Slider(
              value = clip.fadeInMs.toFloat(),
              onValueChange = { fin ->
                callbacks.onUpdateClipProperties(clipTrack.trackId, clip.clipId) {
                  it.copy(fadeInMs = fin.roundToLong().coerceIn(0L, it.durationMs))
                }
              },
              valueRange = 0f..clip.durationMs.coerceAtLeast(100L).toFloat(),
              modifier = Modifier.weight(1f),
            )
            Slider(
              value = clip.fadeOutMs.toFloat(),
              onValueChange = { fout ->
                callbacks.onUpdateClipProperties(clipTrack.trackId, clip.clipId) {
                  it.copy(fadeOutMs = fout.roundToLong().coerceIn(0L, it.durationMs))
                }
              },
              valueRange = 0f..clip.durationMs.coerceAtLeast(100L).toFloat(),
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }

  trackBeingRenamed?.let { target ->
    AlertDialog(
      onDismissRequest = { trackBeingRenamed = null },
      title = { Text("Rename Audio Track") },
      text = {
        OutlinedTextField(
          value = renameDraft,
          onValueChange = { renameDraft = it },
          singleLine = true,
          label = { Text("Track Name") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            callbacks.onRenameTrack(target.trackId, renameDraft)
            trackBeingRenamed = null
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { trackBeingRenamed = null }) { Text("Cancel") }
      },
    )
  }
}
