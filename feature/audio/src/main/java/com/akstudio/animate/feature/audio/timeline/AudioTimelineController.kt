package com.akstudio.animate.feature.audio.timeline

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioTrack
import kotlin.math.max
import kotlin.math.roundToInt

object AudioTimelineController {

  private val trackColors =
    listOf(
      0xFF38BDF8L,
      0xFF34D399L,
      0xFFA78BFAL,
      0xFFFBBF24L,
      0xFFF472B6L,
      0xFF60A5FAL,
    )

  fun frameToTimeMs(frameNumber: Int, fps: Int): Long {
    val safeFps = fps.coerceAtLeast(1)
    return ((frameNumber - 1).coerceAtLeast(0) * 1000L) / safeFps.toLong()
  }

  fun timeMsToFrame(timeMs: Long, fps: Int): Int {
    val safeFps = fps.coerceAtLeast(1)
    return ((timeMs.coerceAtLeast(0L) * safeFps.toDouble()) / 1000.0).roundToInt() + 1
  }

  /**
   * Changes project FPS while keeping all audio clip startTimeMs, lip-sync ms timestamps,
   * and speech analysis word/phoneme timestamps unchanged (only frame-rate mapping updates).
   */
  fun changeFpsPreservingAudioTiming(project: AnimationProject, newFps: Int): AnimationProject {
    val safeFps = newFps.coerceIn(1, 120)
    return project.copy(fps = safeFps)
  }

  fun addTrack(project: AnimationProject, name: String? = null): Pair<AnimationProject, AudioTrack> {
    val idx = project.audioTracks.size
    val track =
      AudioTrack(
        trackId = IdGenerator.newId("atrk"),
        name = name?.trim()?.ifBlank { null } ?: "Audio ${idx + 1}",
        colorArgb = trackColors[idx % trackColors.size],
      )
    return project.copy(audioTracks = project.audioTracks + track) to track
  }

  fun deleteTrack(project: AnimationProject, trackId: String): AnimationProject =
    project.copy(audioTracks = project.audioTracks.filterNot { it.trackId == trackId })

  fun renameTrack(project: AnimationProject, trackId: String, newName: String): AnimationProject {
    val clean = newName.trim()
    if (clean.isEmpty()) return project
    return updateTrack(project, trackId) { it.copy(name = clean) }
  }

  fun duplicateTrack(project: AnimationProject, trackId: String): Pair<AnimationProject, AudioTrack?> {
    val source = project.audioTracks.firstOrNull { it.trackId == trackId } ?: return project to null
    val copyTrack =
      source.copy(
        trackId = IdGenerator.newId("atrk"),
        name = "${source.name} Copy",
        clips = source.clips.map { it.copy(clipId = IdGenerator.newId("aclip")) },
      )
    val idx = project.audioTracks.indexOfFirst { it.trackId == trackId }
    val mutable = project.audioTracks.toMutableList()
    mutable.add((idx + 1).coerceIn(0, mutable.size), copyTrack)
    return project.copy(audioTracks = mutable) to copyTrack
  }

  fun reorderTrack(project: AnimationProject, trackId: String, delta: Int): AnimationProject {
    val idx = project.audioTracks.indexOfFirst { it.trackId == trackId }
    if (idx < 0) return project
    val targetIdx = (idx + delta).coerceIn(0, project.audioTracks.lastIndex)
    if (targetIdx == idx) return project
    val mutable = project.audioTracks.toMutableList()
    val moved = mutable.removeAt(idx)
    mutable.add(targetIdx, moved)
    return project.copy(audioTracks = mutable)
  }

  fun toggleTrackMute(project: AnimationProject, trackId: String): AnimationProject =
    updateTrack(project, trackId) { it.copy(isMuted = !it.isMuted) }

  fun toggleTrackSolo(project: AnimationProject, trackId: String): AnimationProject =
    updateTrack(project, trackId) { it.copy(isSolo = !it.isSolo) }

  fun toggleTrackLock(project: AnimationProject, trackId: String): AnimationProject =
    updateTrack(project, trackId) { it.copy(isLocked = !it.isLocked) }

  fun toggleTrackVisibility(project: AnimationProject, trackId: String): AnimationProject =
    updateTrack(project, trackId) { it.copy(isVisible = !it.isVisible) }

  fun setTrackVolume(project: AnimationProject, trackId: String, volume: Float): AnimationProject =
    updateTrack(project, trackId) { it.copy(volume = volume.coerceIn(0f, 1.5f)) }

  fun setTrackPan(project: AnimationProject, trackId: String, pan: Float): AnimationProject =
    updateTrack(project, trackId) { it.copy(pan = pan.coerceIn(-1f, 1f)) }

  fun addClipToTrack(
    project: AnimationProject,
    trackId: String?,
    asset: AssetItem,
    startTimeMs: Long,
    resolvedDurationMs: Long = asset.durationMs.coerceAtLeast(1000L),
  ): Pair<AnimationProject, AudioClip> {
    var workingProj = project
    val targetTrack =
      trackId?.let { id -> workingProj.audioTracks.firstOrNull { it.trackId == id } }
        ?: workingProj.audioTracks.firstOrNull { !it.isLocked }
        ?: run {
          val (withTrack, created) = addTrack(workingProj, asset.name.substringBeforeLast('.'))
          workingProj = withTrack
          created
        }

    val safeDur = resolvedDurationMs.coerceAtLeast(100L)
    val clip =
      AudioClip(
        clipId = IdGenerator.newId("aclip"),
        name = asset.name.substringBeforeLast('.').ifBlank { asset.name },
        assetId = asset.assetId,
        startTimeMs = startTimeMs.coerceAtLeast(0L),
        trimStartMs = 0L,
        durationMs = safeDur,
        sourceDurationMs = safeDur,
      )
    val updated =
      updateTrack(workingProj, targetTrack.trackId) { tr ->
        val migratedLegacy =
          if (tr.clips.isEmpty() && tr.assetId.isNotBlank() && tr.assetId != asset.assetId) {
            listOf(
              AudioClip(
                clipId = "${tr.trackId}_legacy",
                name = tr.name,
                assetId = tr.assetId,
                startTimeMs = frameToTimeMs(tr.startFrame, workingProj.fps),
                durationMs = safeDur,
                sourceDurationMs = safeDur,
              ),
            )
          } else {
            tr.clips
          }
        tr.copy(
          assetId = tr.assetId.ifBlank { asset.assetId },
          clips = (migratedLegacy + clip).sortedBy { it.startTimeMs },
        )
      }
    return updated to clip
  }

  fun moveClip(
    project: AnimationProject,
    trackId: String,
    clipId: String,
    newStartTimeMs: Long,
  ): AnimationProject =
    updateClip(project, trackId, clipId) { tr, clip ->
      if (tr.isLocked || clip.isLocked) clip
      else clip.copy(startTimeMs = newStartTimeMs.coerceAtLeast(0L))
    }

  fun trimClip(
    project: AnimationProject,
    trackId: String,
    clipId: String,
    newTrimStartMs: Long,
    newDurationMs: Long,
    adjustStartTime: Boolean = false,
  ): AnimationProject =
    updateClip(project, trackId, clipId) { tr, clip ->
      if (tr.isLocked || clip.isLocked) return@updateClip clip
      val srcDur = max(clip.sourceDurationMs, clip.trimStartMs + clip.durationMs).coerceAtLeast(100L)
      val clampedTrim = newTrimStartMs.coerceIn(0L, (srcDur - 50L).coerceAtLeast(0L))
      val maxDur = (srcDur - clampedTrim).coerceAtLeast(50L)
      val clampedDur = newDurationMs.coerceIn(50L, maxDur)
      val deltaTrim = clampedTrim - clip.trimStartMs
      val nextStart =
        if (adjustStartTime) (clip.startTimeMs + deltaTrim).coerceAtLeast(0L)
        else clip.startTimeMs
      clip.copy(
        startTimeMs = nextStart,
        trimStartMs = clampedTrim,
        durationMs = clampedDur,
        fadeInMs = clip.fadeInMs.coerceAtMost(clampedDur),
        fadeOutMs = clip.fadeOutMs.coerceAtMost(clampedDur),
      )
    }

  fun splitClipAtTime(
    project: AnimationProject,
    trackId: String,
    clipId: String,
    splitTimeMs: Long,
  ): Pair<AnimationProject, AudioClip?> {
    val track = project.audioTracks.firstOrNull { it.trackId == trackId } ?: return project to null
    if (track.isLocked) return project to null
    val clip = track.clips.firstOrNull { it.clipId == clipId } ?: return project to null
    if (clip.isLocked) return project to null

    val localOffset = splitTimeMs - clip.startTimeMs
    if (localOffset <= 40L || localOffset >= clip.durationMs - 40L) {
      return project to null
    }

    val left =
      clip.copy(
        durationMs = localOffset,
        fadeOutMs = clip.fadeOutMs.coerceAtMost(localOffset),
        loopCount = 1,
      )
    val rightDur = (clip.durationMs - localOffset).coerceAtLeast(40L)
    val right =
      clip.copy(
        clipId = IdGenerator.newId("aclip"),
        name = "${clip.name} (2)",
        startTimeMs = splitTimeMs,
        trimStartMs = clip.trimStartMs + localOffset,
        durationMs = rightDur,
        fadeInMs = 0L,
        fadeOutMs = clip.fadeOutMs.coerceAtMost(rightDur),
        loopCount = 1,
      )
    val nextProj =
      updateTrack(project, trackId) { tr ->
        val remaining = tr.clips.filterNot { it.clipId == clipId }
        tr.copy(clips = (remaining + left + right).sortedBy { it.startTimeMs })
      }
    return nextProj to right
  }

  fun mergeClips(
    project: AnimationProject,
    trackId: String,
    firstClipId: String,
    secondClipId: String,
  ): AnimationProject {
    if (firstClipId == secondClipId) return project
    val track = project.audioTracks.firstOrNull { it.trackId == trackId } ?: return project
    if (track.isLocked) return project
    val c1 = track.clips.firstOrNull { it.clipId == firstClipId } ?: return project
    val c2 = track.clips.firstOrNull { it.clipId == secondClipId } ?: return project
    if (c1.isLocked || c2.isLocked || c1.assetId != c2.assetId) return project

    val ordered = listOf(c1, c2).sortedBy { it.startTimeMs }
    val first = ordered[0]
    val second = ordered[1]
    val mergedEnd = max(first.endTimeMs, second.endTimeMs)
    val mergedDuration = (mergedEnd - first.startTimeMs).coerceAtLeast(first.durationMs)
    val maxSourceAllow = (first.sourceDurationMs - first.trimStartMs).coerceAtLeast(mergedDuration)
    val merged =
      first.copy(
        name = "${first.name} +",
        durationMs = mergedDuration.coerceAtMost(maxSourceAllow),
        loopCount = 1,
        fadeOutMs = second.fadeOutMs,
      )
    return updateTrack(project, trackId) { tr ->
      tr.copy(
        clips = (tr.clips.filterNot { it.clipId == first.clipId || it.clipId == second.clipId } + merged)
          .sortedBy { it.startTimeMs },
      )
    }
  }

  fun pasteClip(
    project: AnimationProject,
    targetTrackId: String,
    copiedClip: AudioClip,
    atTimeMs: Long,
  ): Pair<AnimationProject, AudioClip?> {
    val track = project.audioTracks.firstOrNull { it.trackId == targetTrackId } ?: return project to null
    if (track.isLocked) return project to null
    val pasted =
      copiedClip.copy(
        clipId = IdGenerator.newId("aclip"),
        name = "${copiedClip.name} Copy",
        startTimeMs = atTimeMs.coerceAtLeast(0L),
      )
    val next =
      updateTrack(project, targetTrackId) { tr ->
        tr.copy(clips = (tr.clips + pasted).sortedBy { it.startTimeMs })
      }
    return next to pasted
  }

  fun deleteClip(project: AnimationProject, trackId: String, clipId: String): AnimationProject =
    updateTrack(project, trackId) { tr ->
      if (tr.isLocked) tr else tr.copy(clips = tr.clips.filterNot { it.clipId == clipId })
    }

  fun updateClipProperties(
    project: AnimationProject,
    trackId: String,
    clipId: String,
    transform: (AudioClip) -> AudioClip,
  ): AnimationProject =
    updateClip(project, trackId, clipId) { tr, clip ->
      if (tr.isLocked) clip else transform(clip)
    }

  fun findClip(project: AnimationProject, clipId: String): Pair<AudioTrack, AudioClip>? {
    for (tr in project.audioTracks) {
      val clip = tr.clips.firstOrNull { it.clipId == clipId }
      if (clip != null) return tr to clip
    }
    return null
  }

  private fun updateTrack(
    project: AnimationProject,
    trackId: String,
    transform: (AudioTrack) -> AudioTrack,
  ): AnimationProject =
    project.copy(
      audioTracks = project.audioTracks.map { if (it.trackId == trackId) transform(it) else it },
    )

  private fun updateClip(
    project: AnimationProject,
    trackId: String,
    clipId: String,
    transform: (AudioTrack, AudioClip) -> AudioClip,
  ): AnimationProject =
    updateTrack(project, trackId) { tr ->
      tr.copy(
        clips =
          tr.clips.map { clip ->
            if (clip.clipId == clipId) transform(tr, clip) else clip
          },
      )
    }
}
