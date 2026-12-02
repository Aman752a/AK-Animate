package com.akstudio.animate.feature.audio.waveform

import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioWaveformCache
import com.akstudio.animate.feature.audio.engine.AudioDecodeResult
import com.akstudio.animate.feature.audio.engine.AudioDecodeStatus
import com.akstudio.animate.feature.audio.engine.AudioDecoder
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object WaveformEngine {

  fun extractPeaks(
    buffer: AudioPcmBuffer,
    assetId: String,
    peaksPerSecond: Int = 50,
  ): AudioWaveformCache {
    val safeRate = buffer.sampleRateHz.coerceAtLeast(1)
    val safeChannels = buffer.channels.coerceAtLeast(1)
    val safePps = peaksPerSecond.coerceIn(10, 200)
    val totalFrames = buffer.frameCount
    if (totalFrames == 0) {
      return AudioWaveformCache(
        assetId = assetId,
        sampleRateHz = safeRate,
        channels = safeChannels,
        durationMs = 0L,
        peaksPerSecond = safePps,
        peaks = emptyList(),
      )
    }

    val framesPerBin = max(1, safeRate / safePps)
    val binCount = ((totalFrames + framesPerBin - 1) / framesPerBin).coerceAtLeast(1)
    val peaks = ArrayList<Float>(binCount)

    // Process in bounded frame chunks so peak computation remains cache-friendly on large files
    var frameCursor = 0
    while (frameCursor < totalFrames) {
      val chunkEnd = min(totalFrames, frameCursor + framesPerBin)
      var maxAmp = 0f
      for (f in frameCursor until chunkEnd) {
        val base = f * safeChannels
        var framePeak = 0f
        for (c in 0 until safeChannels) {
          framePeak = max(framePeak, abs(buffer.samplesFloat[base + c]))
        }
        if (framePeak > maxAmp) maxAmp = framePeak
      }
      peaks.add(maxAmp.coerceIn(0f, 1f))
      frameCursor = chunkEnd
    }

    return AudioWaveformCache(
      assetId = assetId,
      sampleRateHz = safeRate,
      channels = safeChannels,
      durationMs = buffer.durationMs,
      peaksPerSecond = safePps,
      peaks = peaks,
    )
  }

  fun extractPeaksFromFile(
    file: File,
    assetId: String,
    decoder: AudioDecoder = AudioDecoder(),
    peaksPerSecond: Int = 50,
  ): Pair<AudioDecodeResult, AudioWaveformCache?> {
    val decoded = decoder.decodeFileBlocking(file)
    if (decoded.status != AudioDecodeStatus.OK || decoded.buffer == null) {
      return decoded to null
    }
    return decoded to extractPeaks(decoded.buffer, assetId, peaksPerSecond)
  }

  /**
   * Computes visible waveform bars for a trimmed & possibly looped AudioClip directly from cached peaks,
   * avoiding any file re-decode on trim, split, move, or zoom operations.
   */
  fun slicePeaksForClip(
    cache: AudioWaveformCache?,
    clip: AudioClip,
    targetBins: Int,
  ): List<Float> {
    val safeTarget = targetBins.coerceIn(4, 512)
    if (cache == null || cache.peaks.isEmpty() || cache.durationMs <= 0L) {
      return List(safeTarget) { 0.12f }
    }
    val singleDurMs =
      if (clip.durationMs > 0L) clip.durationMs
      else (cache.durationMs - clip.trimStartMs).coerceAtLeast(1L)
    val loops = clip.loopCount.coerceAtLeast(1)
    val totalDurMs = singleDurMs * loops
    val gainScale = (clip.volume.coerceIn(0f, 2f)).coerceIn(0.05f, 1.5f)
    val result = ArrayList<Float>(safeTarget)

    for (bin in 0 until safeTarget) {
      val t0 = (bin.toDouble() / safeTarget.toDouble()) * totalDurMs
      val t1 = ((bin + 1).toDouble() / safeTarget.toDouble()) * totalDurMs
      val midOffset = ((t0 + t1) * 0.5).toLong() % singleDurMs
      val srcMs = (clip.trimStartMs + midOffset).coerceIn(0L, cache.durationMs)
      val peakIdx =
        ((srcMs * cache.peaksPerSecond) / 1000L).toInt().coerceIn(0, cache.peaks.lastIndex)
      result.add((cache.peaks[peakIdx] * gainScale).coerceIn(0f, 1f))
    }
    return result
  }

  fun computeRangeRms(
    cache: AudioWaveformCache,
    startMs: Long,
    endMs: Long,
  ): Float {
    if (cache.peaks.isEmpty() || cache.durationMs <= 0L || endMs <= startMs) return 0f
    val sIdx = ((startMs.coerceAtLeast(0L) * cache.peaksPerSecond) / 1000L).toInt().coerceIn(0, cache.peaks.lastIndex)
    val eIdx = ((endMs.coerceAtLeast(startMs + 1L) * cache.peaksPerSecond) / 1000L).toInt().coerceIn(sIdx, cache.peaks.lastIndex)
    var sumSq = 0.0
    var count = 0
    for (i in sIdx..eIdx) {
      val v = cache.peaks[i]
      sumSq += (v * v).toDouble()
      count++
    }
    return if (count == 0) 0f else sqrt(sumSq / count.toDouble()).toFloat()
  }
}
