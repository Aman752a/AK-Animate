package com.akstudio.animate.feature.audio.lipsync

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.LipSyncKeyframe
import com.akstudio.animate.core.model.PhonemeVisemeMappingConfig
import com.akstudio.animate.core.model.SpeechAnalysisResult
import com.akstudio.animate.core.model.SpeechSegment
import com.akstudio.animate.core.model.Viseme
import kotlin.math.abs

data class EvaluatedMouthPose(
  val viseme: Viseme = Viseme.REST,
  val secondaryViseme: Viseme? = null,
  val blendFactor: Float = 0f,
  val aperture: Float = Viseme.REST.defaultAperture,
  val width: Float = Viseme.REST.defaultWidth,
  val roundness: Float = Viseme.REST.defaultRoundness,
  val intensity: Float = 1f,
  val activeWord: String = "",
  val activePhoneme: String = "",
)

object LipSyncEngine {

  fun generateKeyframesFromSpeech(
    analysis: SpeechAnalysisResult,
    mappingConfig: PhonemeVisemeMappingConfig = PhonemeVisemeMapper.defaultConfig(),
    clipStartTimeMs: Long = 0L,
    clipTrimStartMs: Long = 0L,
    clipDurationMs: Long = Long.MAX_VALUE,
    defaultSmoothing: Float = 0.25f,
  ): List<LipSyncKeyframe> {
    val result = ArrayList<LipSyncKeyframe>()
    val clipEndSrcMs =
      if (clipDurationMs == Long.MAX_VALUE) Long.MAX_VALUE
      else clipTrimStartMs + clipDurationMs

    if (analysis.phonemes.isNotEmpty()) {
      for (ph in analysis.phonemes) {
        if (ph.endMs <= clipTrimStartMs || ph.startMs >= clipEndSrcMs) continue
        val clampedStart = ph.startMs.coerceAtLeast(clipTrimStartMs)
        val clampedEnd = ph.endMs.coerceAtMost(clipEndSrcMs)
        val timelineMs = clipStartTimeMs + (clampedStart - clipTrimStartMs)
        val dur = (clampedEnd - clampedStart).coerceAtLeast(25L)
        val viseme = PhonemeVisemeMapper.mapPhoneme(ph.phoneme, mappingConfig)
        result.add(
          LipSyncKeyframe(
            keyframeId = IdGenerator.newId("lskf"),
            timeMs = timelineMs,
            durationMs = dur,
            viseme = viseme,
            phoneme = ph.phoneme,
            word = ph.word,
            intensity = ph.confidence.coerceIn(0.4f, 1f),
            smoothing = defaultSmoothing,
            isManualOverride = false,
          ),
        )
      }
      return insertRestOnSilenceGaps(result, clipStartTimeMs, analysis.segments, clipTrimStartMs, clipEndSrcMs)
    }

    if (analysis.words.isNotEmpty()) {
      for (w in analysis.words) {
        if (w.endMs <= clipTrimStartMs || w.startMs >= clipEndSrcMs) continue
        val phTokens = PhonemeVisemeMapper.wordToPhonemes(w.word).ifEmpty { listOf("AH") }
        val step = ((w.endMs - w.startMs).coerceAtLeast(40L)) / phTokens.size.coerceAtLeast(1)
        phTokens.forEachIndexed { idx, ph ->
          val srcMs = w.startMs + idx * step
          if (srcMs in clipTrimStartMs until clipEndSrcMs) {
            result.add(
              LipSyncKeyframe(
                keyframeId = IdGenerator.newId("lskf"),
                timeMs = clipStartTimeMs + (srcMs - clipTrimStartMs),
                durationMs = step.coerceAtLeast(25L),
                viseme = PhonemeVisemeMapper.mapPhoneme(ph, mappingConfig),
                phoneme = ph,
                word = w.word,
                intensity = w.confidence.coerceIn(0.4f, 1f),
                smoothing = defaultSmoothing,
                isManualOverride = false,
              ),
            )
          }
        }
      }
      return insertRestOnSilenceGaps(result, clipStartTimeMs, analysis.segments, clipTrimStartMs, clipEndSrcMs)
    }

    return emptyList()
  }

  /**
   * Explicit acoustic-energy cadence generator when no transcript/phonemes exist:
   * modulates mouth aperture strictly from real RMS speech segments without inventing phonemes.
   */
  fun generateAcousticCadenceFromVad(
    segments: List<SpeechSegment>,
    clipStartTimeMs: Long = 0L,
    clipTrimStartMs: Long = 0L,
    clipDurationMs: Long = Long.MAX_VALUE,
    defaultSmoothing: Float = 0.25f,
  ): List<LipSyncKeyframe> {
    if (segments.isEmpty()) return emptyList()
    val clipEndSrcMs =
      if (clipDurationMs == Long.MAX_VALUE) Long.MAX_VALUE
      else clipTrimStartMs + clipDurationMs
    val out = ArrayList<LipSyncKeyframe>()

    for (seg in segments) {
      if (seg.endMs <= clipTrimStartMs || seg.startMs >= clipEndSrcMs) continue
      val s = seg.startMs.coerceAtLeast(clipTrimStartMs)
      val e = seg.endMs.coerceAtMost(clipEndSrcMs)
      val dur = (e - s).coerceAtLeast(30L)
      val timelineMs = clipStartTimeMs + (s - clipTrimStartMs)
      if (!seg.isSpeech) {
        out.add(
          LipSyncKeyframe(
            keyframeId = IdGenerator.newId("lskf"),
            timeMs = timelineMs,
            durationMs = dur,
            viseme = Viseme.REST,
            intensity = 1f,
            smoothing = defaultSmoothing,
          ),
        )
      } else {
        val viseme =
          when {
            seg.averageRms >= 0.28f -> Viseme.OPEN
            seg.averageRms >= 0.14f -> Viseme.A
            seg.averageRms >= 0.06f -> Viseme.WIDE
            else -> Viseme.NARROW
          }
        out.add(
          LipSyncKeyframe(
            keyframeId = IdGenerator.newId("lskf"),
            timeMs = timelineMs,
            durationMs = dur,
            viseme = viseme,
            intensity = (seg.averageRms * 3.2f).coerceIn(0.45f, 1f),
            smoothing = defaultSmoothing,
          ),
        )
      }
    }
    return out.sortedBy { it.timeMs }
  }

  private fun insertRestOnSilenceGaps(
    keys: List<LipSyncKeyframe>,
    clipStartTimeMs: Long,
    segments: List<SpeechSegment>,
    clipTrimStartMs: Long,
    clipEndSrcMs: Long,
  ): List<LipSyncKeyframe> {
    val combined = keys.toMutableList()
    val sortedExisting = combined.sortedBy { it.timeMs }
    for (seg in segments) {
      if (seg.isSpeech) continue
      if (seg.endMs <= clipTrimStartMs || seg.startMs >= clipEndSrcMs) continue
      val s = seg.startMs.coerceAtLeast(clipTrimStartMs)
      val e = seg.endMs.coerceAtMost(clipEndSrcMs)
      var cursor = clipStartTimeMs + (s - clipTrimStartMs)
      val segTimelineEnd = clipStartTimeMs + (e - clipTrimStartMs)

      for (existing in sortedExisting) {
        val exStart = existing.timeMs
        val exEnd = existing.timeMs + existing.durationMs
        if (exEnd <= cursor) continue
        if (exStart >= segTimelineEnd) break
        if (exStart > cursor && exStart - cursor >= 35L) {
          combined.add(
            LipSyncKeyframe(
              keyframeId = IdGenerator.newId("lskf"),
              timeMs = cursor,
              durationMs = exStart - cursor,
              viseme = Viseme.REST,
              intensity = 1f,
            ),
          )
        }
        cursor = maxOf(cursor, exEnd)
      }
      if (segTimelineEnd > cursor && segTimelineEnd - cursor >= 35L) {
        combined.add(
          LipSyncKeyframe(
            keyframeId = IdGenerator.newId("lskf"),
            timeMs = cursor,
            durationMs = segTimelineEnd - cursor,
            viseme = Viseme.REST,
            intensity = 1f,
          ),
        )
      }
    }
    return combined.sortedBy { it.timeMs }
  }

  fun regenerateRangePreservingManual(
    track: CharacterLipSyncTrack,
    rangeStartMs: Long,
    rangeEndMs: Long,
    newlyGenerated: List<LipSyncKeyframe>,
    preserveManualOverrides: Boolean = true,
  ): CharacterLipSyncTrack {
    val kept =
      track.keyframes.filter { kf ->
        val outsideRange = kf.timeMs < rangeStartMs || kf.timeMs > rangeEndMs
        outsideRange || (preserveManualOverrides && kf.isManualOverride)
      }
    val filteredNew =
      newlyGenerated.filter { kf ->
        kf.timeMs in rangeStartMs..rangeEndMs &&
          (!preserveManualOverrides || kept.none { abs(it.timeMs - kf.timeMs) < 15L && it.isManualOverride })
      }
    return track.copy(keyframes = (kept + filteredNew).sortedBy { it.timeMs })
  }

  fun upsertManualKeyframe(
    track: CharacterLipSyncTrack,
    timeMs: Long,
    viseme: Viseme,
    durationMs: Long = 70L,
    intensity: Float = 1f,
    phoneme: String = "",
    word: String = "",
  ): CharacterLipSyncTrack {
    val safeTime = timeMs.coerceAtLeast(0L)
    val existing = track.keyframes.firstOrNull { abs(it.timeMs - safeTime) <= 12L }
    val updated =
      if (existing != null) {
        track.keyframes.map {
          if (it.keyframeId == existing.keyframeId) {
            it.copy(
              timeMs = safeTime,
              viseme = viseme,
              durationMs = durationMs.coerceAtLeast(20L),
              intensity = intensity.coerceIn(0f, 1.5f),
              phoneme = phoneme.ifBlank { it.phoneme },
              word = word.ifBlank { it.word },
              isManualOverride = true,
            )
          } else {
            it
          }
        }
      } else {
        track.keyframes +
          LipSyncKeyframe(
            keyframeId = IdGenerator.newId("lskf"),
            timeMs = safeTime,
            durationMs = durationMs.coerceAtLeast(20L),
            viseme = viseme,
            phoneme = phoneme,
            word = word,
            intensity = intensity.coerceIn(0f, 1.5f),
            smoothing = track.transitionSmoothing,
            isManualOverride = true,
          )
      }
    return track.copy(keyframes = updated.sortedBy { it.timeMs })
  }

  fun moveKeyframe(
    track: CharacterLipSyncTrack,
    keyframeId: String,
    newTimeMs: Long,
  ): CharacterLipSyncTrack =
    track.copy(
      keyframes =
        track.keyframes
          .map {
            if (it.keyframeId == keyframeId) {
              it.copy(timeMs = newTimeMs.coerceAtLeast(0L), isManualOverride = true)
            } else {
              it
            }
          }
          .sortedBy { it.timeMs },
    )

  fun deleteKeyframe(track: CharacterLipSyncTrack, keyframeId: String): CharacterLipSyncTrack =
    track.copy(keyframes = track.keyframes.filterNot { it.keyframeId == keyframeId })

  fun evaluateAtTimeMs(track: CharacterLipSyncTrack, timeMs: Long): EvaluatedMouthPose {
    if (!track.isEnabled || track.keyframes.isEmpty()) {
      return EvaluatedMouthPose(viseme = Viseme.REST)
    }
    val adjustedMs = timeMs - track.timingOffsetMs
    val ordered = track.keyframes.sortedBy { it.timeMs }
    val first = ordered.first()
    if (adjustedMs < first.timeMs) {
      return EvaluatedMouthPose(viseme = Viseme.REST)
    }

    var currentIdx = 0
    for (i in ordered.indices) {
      if (ordered[i].timeMs <= adjustedMs) currentIdx = i else break
    }
    val cur = ordered[currentIdx]
    val next = ordered.getOrNull(currentIdx + 1)

    // If past active duration of the last keyframe and no next keyframe holds it, relax back to REST
    val curActiveEnd = cur.timeMs + cur.durationMs.coerceAtLeast(40L)
    if (next == null && adjustedMs > curActiveEnd + 90L) {
      return EvaluatedMouthPose(viseme = Viseme.REST)
    }

    val globalMul = track.globalIntensity.coerceIn(0f, 1.5f)
    val smooth = track.transitionSmoothing.coerceIn(0f, 1f)

    if (next != null && smooth > 0.02f) {
      val gap = (next.timeMs - cur.timeMs).coerceAtLeast(1L)
      val blendWindow = (gap.toFloat() * smooth.coerceAtMost(0.85f)).coerceAtLeast(1f)
      val distToNext = (next.timeMs - adjustedMs).toFloat()
      if (distToNext in 0f..blendWindow) {
        val t = (1f - distToNext / blendWindow).coerceIn(0f, 1f)
        val ap = lerp(cur.viseme.defaultAperture, next.viseme.defaultAperture, t) * cur.intensity * globalMul
        val wd = lerp(cur.viseme.defaultWidth, next.viseme.defaultWidth, t)
        val rd = lerp(cur.viseme.defaultRoundness, next.viseme.defaultRoundness, t)
        return EvaluatedMouthPose(
          viseme = if (t < 0.5f) cur.viseme else next.viseme,
          secondaryViseme = if (t < 0.5f) next.viseme else cur.viseme,
          blendFactor = t,
          aperture = ap.coerceIn(0f, 1.3f),
          width = wd.coerceIn(0.2f, 1.2f),
          roundness = rd.coerceIn(0f, 1f),
          intensity = lerp(cur.intensity, next.intensity, t) * globalMul,
          activeWord = cur.word,
          activePhoneme = cur.phoneme,
        )
      }
    }

    return EvaluatedMouthPose(
      viseme = cur.viseme,
      secondaryViseme = null,
      blendFactor = 0f,
      aperture = (cur.viseme.defaultAperture * cur.intensity * globalMul).coerceIn(0f, 1.3f),
      width = cur.viseme.defaultWidth,
      roundness = cur.viseme.defaultRoundness,
      intensity = cur.intensity * globalMul,
      activeWord = cur.word,
      activePhoneme = cur.phoneme,
    )
  }

  private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
