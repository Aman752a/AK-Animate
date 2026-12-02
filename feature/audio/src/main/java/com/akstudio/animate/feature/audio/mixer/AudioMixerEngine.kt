package com.akstudio.animate.feature.audio.mixer

import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioMixerSettings
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

data class TrackMeterLevel(
  val trackId: String,
  val rmsLeft: Float = 0f,
  val rmsRight: Float = 0f,
  val peakLeft: Float = 0f,
  val peakRight: Float = 0f,
  val isClipping: Boolean = false,
)

data class MixerMeterSnapshot(
  val masterRmsLeft: Float = 0f,
  val masterRmsRight: Float = 0f,
  val masterPeakLeft: Float = 0f,
  val masterPeakRight: Float = 0f,
  val isClipping: Boolean = false,
  val trackMeters: Map<String, TrackMeterLevel> = emptyMap(),
)

data class MixedAudioWindow(
  val sampleRateHz: Int,
  val interleavedStereo: FloatArray,
  val meters: MixerMeterSnapshot,
)

object AudioMixerEngine {

  fun dbToLinearGain(gainDb: Float): Float =
    10.0.pow((gainDb.coerceIn(-48f, 24f) / 20.0)).toFloat()

  fun computeClipEnvelopeGain(clip: AudioClip, positionInsideClipMs: Long): Float {
    if (clip.durationMs <= 0L) return 0f
    val localPos = positionInsideClipMs.coerceIn(0L, clip.durationMs)
    val fadeIn = clip.fadeInMs.coerceIn(0L, clip.durationMs)
    val fadeOut = clip.fadeOutMs.coerceIn(0L, clip.durationMs)

    var env = 1f
    if (fadeIn > 0L && localPos < fadeIn) {
      env = min(env, localPos.toFloat() / fadeIn.toFloat())
    }
    if (fadeOut > 0L && localPos > clip.durationMs - fadeOut) {
      val remaining = (clip.durationMs - localPos).coerceAtLeast(0L)
      env = min(env, remaining.toFloat() / fadeOut.toFloat())
    }
    return env.coerceIn(0f, 1f)
  }

  /**
   * Resolves effective clips for a track, honoring legacy Phase 1 `track.assetId` if `track.clips` is empty.
   */
  fun resolveEffectiveClips(track: AudioTrack, fps: Int): List<AudioClip> {
    if (track.clips.isNotEmpty()) return track.clips
    if (track.assetId.isBlank()) return emptyList()
    val startMs = (((track.startFrame - 1).coerceAtLeast(0)) * 1000L) / fps.coerceAtLeast(1)
    return listOf(
      AudioClip(
        clipId = "${track.trackId}_legacy",
        name = track.name,
        assetId = track.assetId,
        startTimeMs = startMs,
        trimStartMs = 0L,
        durationMs = 0L,
      ),
    )
  }

  fun mixWindow(
    tracks: List<AudioTrack>,
    mixerSettings: AudioMixerSettings,
    buffersByAssetId: Map<String, AudioPcmBuffer>,
    windowStartMs: Long,
    windowDurationMs: Long,
    outputSampleRateHz: Int = 44100,
    fps: Int = 24,
  ): MixedAudioWindow {
    val frameCount = ((windowDurationMs.coerceAtLeast(1L) * outputSampleRateHz) / 1000L).toInt().coerceAtLeast(1)
    val masterStereo = FloatArray(frameCount * 2)
    val hasAnySolo = tracks.any { it.isSolo && it.isVisible }
    val trackMeters = HashMap<String, TrackMeterLevel>()

    for (track in tracks) {
      if (!track.isVisible) {
        trackMeters[track.trackId] = TrackMeterLevel(track.trackId)
        continue
      }
      val audibleBySolo = !hasAnySolo || track.isSolo
      if (track.isMuted || !audibleBySolo || mixerSettings.masterMuted) {
        trackMeters[track.trackId] = TrackMeterLevel(track.trackId)
        continue
      }

      val clips = resolveEffectiveClips(track, fps)
      val trackBuf = FloatArray(frameCount * 2)
      val panAngle = ((track.pan.coerceIn(-1f, 1f) + 1f) * 0.5f) * (PI.toFloat() * 0.5f)
      val panLeft = cos(panAngle)
      val panRight = sin(panAngle)
      val trackVol = track.volume.coerceIn(0f, 2f)

      for (clip in clips) {
        if (clip.isMuted) continue
        val src = buffersByAssetId[clip.assetId] ?: continue
        if (src.frameCount == 0) continue

        val effectiveSingleDurMs =
          if (clip.durationMs > 0L) clip.durationMs
          else (src.durationMs - clip.trimStartMs).coerceAtLeast(0L)
        if (effectiveSingleDurMs <= 0L) continue
        val effectiveClip = if (clip.durationMs > 0L) clip else clip.copy(durationMs = effectiveSingleDurMs)
        val totalPlayMs = effectiveClip.totalPlayDurationMs
        val clipEndMs = effectiveClip.startTimeMs + totalPlayMs
        val windowEndMs = windowStartMs + windowDurationMs
        if (clipEndMs <= windowStartMs || effectiveClip.startTimeMs >= windowEndMs) continue

        val clipGain = effectiveClip.volume.coerceIn(0f, 2f) * dbToLinearGain(effectiveClip.gainDb) * trackVol

        for (i in 0 until frameCount) {
          val absTimeMs = windowStartMs + (i * 1000L) / outputSampleRateHz
          if (absTimeMs < effectiveClip.startTimeMs || absTimeMs >= clipEndMs) continue
          val offsetInTotal = absTimeMs - effectiveClip.startTimeMs
          val posInLoopMs = offsetInTotal % effectiveSingleDurMs
          val env = computeClipEnvelopeGain(effectiveClip, posInLoopMs)
          val sourceTimeMs = effectiveClip.trimStartMs + posInLoopMs
          val srcSamplePos = (sourceTimeMs * src.sampleRateHz.toDouble()) / 1000.0
          val idx0 = srcSamplePos.toInt()
          if (idx0 !in 0 until src.frameCount) continue
          val idx1 = min(idx0 + 1, src.frameCount - 1)
          val frac = (srcSamplePos - idx0).toFloat().coerceIn(0f, 1f)

          val leftSample: Float
          val rightSample: Float
          if (src.channels == 1) {
            val s = src.samplesFloat[idx0] * (1f - frac) + src.samplesFloat[idx1] * frac
            leftSample = s
            rightSample = s
          } else {
            val b0 = idx0 * src.channels
            val b1 = idx1 * src.channels
            leftSample = src.samplesFloat[b0] * (1f - frac) + src.samplesFloat[b1] * frac
            rightSample = src.samplesFloat[b0 + 1] * (1f - frac) + src.samplesFloat[b1 + 1] * frac
          }

          val g = clipGain * env
          val outL = leftSample * g * panLeft * 1.4142f
          val outR = rightSample * g * panRight * 1.4142f
          trackBuf[i * 2] += outL
          trackBuf[i * 2 + 1] += outR
        }
      }

      var sumSqL = 0.0
      var sumSqR = 0.0
      var peakL = 0f
      var peakR = 0f
      for (i in 0 until frameCount) {
        val l = trackBuf[i * 2]
        val r = trackBuf[i * 2 + 1]
        masterStereo[i * 2] += l
        masterStereo[i * 2 + 1] += r
        sumSqL += (l * l).toDouble()
        sumSqR += (r * r).toDouble()
        peakL = max(peakL, abs(l))
        peakR = max(peakR, abs(r))
      }
      trackMeters[track.trackId] =
        TrackMeterLevel(
          trackId = track.trackId,
          rmsLeft = sqrt(sumSqL / frameCount.toDouble()).toFloat().coerceIn(0f, 1.5f),
          rmsRight = sqrt(sumSqR / frameCount.toDouble()).toFloat().coerceIn(0f, 1.5f),
          peakLeft = peakL,
          peakRight = peakR,
          isClipping = peakL > 0.99f || peakR > 0.99f,
        )
    }

    val masterVol = if (mixerSettings.masterMuted) 0f else mixerSettings.masterVolume.coerceIn(0f, 2f)
    var mSumSqL = 0.0
    var mSumSqR = 0.0
    var mPeakL = 0f
    var mPeakR = 0f
    var preLimitClipped = false

    for (i in 0 until frameCount) {
      val rawL = masterStereo[i * 2] * masterVol
      val rawR = masterStereo[i * 2 + 1] * masterVol
      if (abs(rawL) > 0.99f || abs(rawR) > 0.99f) {
        preLimitClipped = true
      }
      val finalL = applyLimiter(rawL, mixerSettings.limiterEnabled)
      val finalR = applyLimiter(rawR, mixerSettings.limiterEnabled)
      masterStereo[i * 2] = finalL
      masterStereo[i * 2 + 1] = finalR
      mSumSqL += (finalL * finalL).toDouble()
      mSumSqR += (finalR * finalR).toDouble()
      mPeakL = max(mPeakL, abs(finalL))
      mPeakR = max(mPeakR, abs(finalR))
    }

    return MixedAudioWindow(
      sampleRateHz = outputSampleRateHz,
      interleavedStereo = masterStereo,
      meters =
        MixerMeterSnapshot(
          masterRmsLeft = sqrt(mSumSqL / frameCount.toDouble()).toFloat().coerceIn(0f, 1f),
          masterRmsRight = sqrt(mSumSqR / frameCount.toDouble()).toFloat().coerceIn(0f, 1f),
          masterPeakLeft = mPeakL.coerceIn(0f, 1f),
          masterPeakRight = mPeakR.coerceIn(0f, 1f),
          isClipping = preLimitClipped && !mixerSettings.limiterEnabled,
          trackMeters = trackMeters,
        ),
    )
  }

  fun applyLimiter(sample: Float, limiterEnabled: Boolean): Float {
    if (!limiterEnabled) return sample.coerceIn(-1f, 1f)
    val a = abs(sample)
    if (a <= 0.85f) return sample
    // Smooth soft-knee tanh ceiling strictly inside [-1f, 1f]
    val sign = if (sample >= 0f) 1f else -1f
    val excess = (a - 0.85f) / 0.15f
    val shaped = 0.85f + 0.15f * tanh(excess.toDouble()).toFloat()
    return (sign * shaped).coerceIn(-0.999f, 0.999f)
  }
}
