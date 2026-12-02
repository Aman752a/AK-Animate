package com.akstudio.animate.feature.audio.speech

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.PhonemeTimestamp
import com.akstudio.animate.core.model.SpeechSegment
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object PcmResampler {
  const val TARGET_SAMPLE_RATE_HZ = 16000

  fun resampleTo16kMono(buffer: AudioPcmBuffer): FloatArray {
    val mono = buffer.toMonoSamples()
    if (mono.isEmpty() || buffer.sampleRateHz <= 0) return FloatArray(0)
    if (buffer.sampleRateHz == TARGET_SAMPLE_RATE_HZ) return mono

    val srcRate = buffer.sampleRateHz.toDouble()
    val outLength = max(1, ((mono.size.toDouble() * TARGET_SAMPLE_RATE_HZ) / srcRate).toInt())
    val out = FloatArray(outLength)
    val ratio = srcRate / TARGET_SAMPLE_RATE_HZ.toDouble()
    val lastSrc = mono.size - 1
    for (i in 0 until outLength) {
      val pos = i * ratio
      val idx0 = pos.toInt().coerceIn(0, lastSrc)
      val idx1 = min(lastSrc, idx0 + 1)
      val frac = (pos - idx0).toFloat()
      out[i] = mono[idx0] + (mono[idx1] - mono[idx0]) * frac
    }
    return out
  }

  fun to16kMonoPcm16Bytes(buffer: AudioPcmBuffer): ByteArray {
    val mono16k = resampleTo16kMono(buffer)
    val bytes = ByteArray(mono16k.size * 2)
    for (i in mono16k.indices) {
      val scaled = (mono16k[i].coerceIn(-1f, 1f) * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
      bytes[i * 2] = (scaled and 0xFF).toByte()
      bytes[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
    }
    return bytes
  }
}

/**
 * Bundled local acoustic DSP model (512-point Cooley-Tukey FFT + Hamming window + ZCR + Spectral
 * Centroid + F1/F2 formant peak tracking) that extracts real timestamped articulatory phoneme/viseme
 * events offline inside active VAD speech windows without fabricating transcript words.
 */
object AcousticFormantModel {
  const val MODEL_ID = "ak-acoustic-formant-v1"
  const val MODEL_VERSION = "1.0.0"

  private const val SAMPLE_RATE = PcmResampler.TARGET_SAMPLE_RATE_HZ
  private const val FFT_SIZE = 512
  private const val FRAME_SIZE = 480 // 30 ms
  private const val HOP_SIZE = 240 // 15 ms
  private const val BIN_HZ = SAMPLE_RATE.toFloat() / FFT_SIZE.toFloat() // 31.25 Hz

  private val hammingWindow =
    FloatArray(FRAME_SIZE) { i ->
      (0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1).toDouble())).toFloat()
    }

  private data class FrameClassification(
    val startMs: Long,
    val endMs: Long,
    val phoneme: String,
    val confidence: Float,
  )

  fun analyzeFormantPhonemes(
    buffer: AudioPcmBuffer,
    vadSegments: List<SpeechSegment>,
    silenceThresholdRms: Float = 0.012f,
  ): List<PhonemeTimestamp> {
    val samples = PcmResampler.resampleTo16kMono(buffer)
    if (samples.size < 64) return emptyList()

    val activeSpans = vadSegments.filter { it.isSpeech && it.endMs > it.startMs }
    if (activeSpans.isEmpty()) return emptyList()

    val re = FloatArray(FFT_SIZE)
    val im = FloatArray(FFT_SIZE)
    val mag = FloatArray(FFT_SIZE / 2)
    val smoothedMag = FloatArray(FFT_SIZE / 2)

    val rawFrames = ArrayList<FrameClassification>()
    val minActiveRms = max(0.006f, silenceThresholdRms * 0.75f)

    var pos = 0
    while (pos + 64 <= samples.size) {
      val frameLen = min(FRAME_SIZE, samples.size - pos)
      val startMs = (pos.toLong() * 1000L) / SAMPLE_RATE
      val endMs = max(startMs + 10L, ((pos + frameLen).toLong() * 1000L) / SAMPLE_RATE)
      val midMs = (startMs + endMs) / 2L

      val inSpeech = activeSpans.any { midMs in it.startMs..it.endMs }
      if (!inSpeech) {
        pos += HOP_SIZE
        continue
      }

      var sumSq = 0.0
      var zeroCrossings = 0
      var prev = samples[pos]
      for (i in 0 until FFT_SIZE) {
        if (i < frameLen) {
          val s = samples[pos + i]
          sumSq += (s * s).toDouble()
          if ((s >= 0f && prev < 0f) || (s < 0f && prev >= 0f)) zeroCrossings++
          prev = s
          re[i] = s * hammingWindow[i]
        } else {
          re[i] = 0f
        }
        im[i] = 0f
      }
      val rms = sqrt(sumSq / frameLen.toDouble()).toFloat()
      if (rms < minActiveRms) {
        pos += HOP_SIZE
        continue
      }
      val zcr = zeroCrossings.toFloat() / frameLen.toFloat()

      fftInPlace(re, im)

      var totalEnergy = 0f
      var weightedFreqSum = 0f
      var lowBandEnergy = 0f
      var sibilantEnergy = 0f
      val half = FFT_SIZE / 2
      for (bin in 1 until half) {
        val m = sqrt(re[bin] * re[bin] + im[bin] * im[bin])
        mag[bin] = m
        val freq = bin * BIN_HZ
        if (freq in 100f..7800f) {
          val p = m * m
          totalEnergy += p
          weightedFreqSum += freq * p
          if (freq < 380f) lowBandEnergy += p
          if (freq >= 3200f) sibilantEnergy += p
        }
      }
      mag[0] = 0f

      // Smooth 5-bin spectral envelope for robust F1 / F2 peak picking
      for (bin in 2 until half - 2) {
        smoothedMag[bin] =
          (mag[bin - 2] + 2f * mag[bin - 1] + 3f * mag[bin] + 2f * mag[bin + 1] + mag[bin + 2]) / 9f
      }

      val centroidHz = if (totalEnergy > 1e-8f) weightedFreqSum / totalEnergy else 0f
      val lowBandRatio = if (totalEnergy > 1e-8f) lowBandEnergy / totalEnergy else 0f
      val sibilantRatio = if (totalEnergy > 1e-8f) sibilantEnergy / totalEnergy else 0f

      val f1Peak = findPeak(smoothedMag, 220f, 960f)
      val f2Peak = findPeak(smoothedMag, max(f1Peak.freqHz + 240f, 700f), 2950f)

      val (phoneme, conf) =
        classifyAcousticFrame(
          rms = rms,
          zcr = zcr,
          centroidHz = centroidHz,
          lowBandRatio = lowBandRatio,
          sibilantRatio = sibilantRatio,
          f1Peak = f1Peak,
          f2Peak = f2Peak,
        )
      rawFrames.add(FrameClassification(startMs, endMs, phoneme, conf))
      pos += HOP_SIZE
    }

    if (rawFrames.isEmpty()) return emptyList()

    // Merge consecutive frames with identical phoneme token into clean PhonemeTimestamp intervals
    val merged = ArrayList<PhonemeTimestamp>()
    var runStart = rawFrames[0].startMs
    var runEnd = rawFrames[0].endMs
    var runPhoneme = rawFrames[0].phoneme
    var confSum = rawFrames[0].confidence
    var runCount = 1

    for (i in 1 until rawFrames.size) {
      val f = rawFrames[i]
      val gapMs = f.startMs - runEnd
      if (f.phoneme == runPhoneme && gapMs <= 25L) {
        runEnd = max(runEnd, f.endMs)
        confSum += f.confidence
        runCount++
      } else {
        merged.add(
          PhonemeTimestamp(
            phonemeId = IdGenerator.newId("ph"),
            phoneme = runPhoneme,
            word = "[Acoustic]",
            startMs = runStart,
            endMs = max(runStart + 25L, runEnd),
            confidence = (confSum / runCount.toFloat()).coerceIn(0.45f, 0.96f),
          ),
        )
        runStart = f.startMs
        runEnd = f.endMs
        runPhoneme = f.phoneme
        confSum = f.confidence
        runCount = 1
      }
    }
    merged.add(
      PhonemeTimestamp(
        phonemeId = IdGenerator.newId("ph"),
        phoneme = runPhoneme,
        word = "[Acoustic]",
        startMs = runStart,
        endMs = max(runStart + 25L, runEnd),
        confidence = (confSum / runCount.toFloat()).coerceIn(0.45f, 0.96f),
      ),
    )
    return merged
  }

  private data class SpectralPeak(
    val freqHz: Float,
    val magnitude: Float,
    val isInteriorPeak: Boolean,
  )

  private fun classifyAcousticFrame(
    rms: Float,
    zcr: Float,
    centroidHz: Float,
    lowBandRatio: Float,
    sibilantRatio: Float,
    f1Peak: SpectralPeak,
    f2Peak: SpectralPeak,
  ): Pair<String, Float> {
    val f1Hz = f1Peak.freqHz
    val f2Hz = f2Peak.freqHz

    // High-frequency unvoiced fricatives / sibilants (must lack strong low-frequency voicing)
    val isFricative =
      sibilantRatio > 0.38f ||
        (zcr > 0.28f && lowBandRatio < 0.22f) ||
        (centroidHz > 2800f && lowBandRatio < 0.18f)
    if (isFricative) {
      return when {
        centroidHz > 3600f || zcr > 0.34f -> "S" to 0.86f
        centroidHz > 2200f -> "SH" to 0.82f
        else -> "F" to 0.76f
      }
    }

    // Closed-mouth nasal / bilabial murmur: dominant low fundamental <360 Hz WITHOUT an oral F2 formant peak
    val f2ToF1Ratio = if (f1Peak.magnitude > 1e-6f) f2Peak.magnitude / f1Peak.magnitude else 0f
    val hasOralF2 = f2Peak.isInteriorPeak && f2ToF1Ratio >= 0.05f
    if (lowBandRatio > 0.80f && f1Hz < 360f && !hasOralF2 && rms < 0.35f) {
      return "M" to 0.80f
    }

    // Vowel / sonorant articulatory formant mapping (F1 jaw openness vs F2 front/back)
    return when {
      f1Hz >= 580f -> {
        if (f2Hz < 1050f) "AO" to 0.84f else "AA" to 0.88f
      }
      f1Hz >= 420f -> {
        when {
          f2Hz >= 1750f -> "EY" to 0.84f
          f2Hz < 1100f -> "OW" to 0.84f
          else -> "AH" to 0.82f
        }
      }
      else -> {
        when {
          f2Hz >= 1700f -> "IY" to 0.86f
          f2Hz < 1150f -> "UW" to 0.86f
          else -> "IH" to 0.78f
        }
      }
    }
  }

  private fun findPeak(smoothedMag: FloatArray, minHz: Float, maxHz: Float): SpectralPeak {
    val startBin = (minHz / BIN_HZ).toInt().coerceIn(1, smoothedMag.lastIndex)
    val endBin = (maxHz / BIN_HZ).toInt().coerceIn(startBin, smoothedMag.lastIndex)
    var bestBin = startBin
    var bestVal = -1f
    for (b in startBin..endBin) {
      if (smoothedMag[b] > bestVal) {
        bestVal = smoothedMag[b]
        bestBin = b
      }
    }
    val leftNeighbor = smoothedMag[(bestBin - 1).coerceAtLeast(1)]
    val rightNeighbor = smoothedMag[(bestBin + 1).coerceAtMost(smoothedMag.lastIndex)]
    val isInteriorPeak = bestBin > startBin && bestVal >= leftNeighbor && bestVal >= rightNeighbor
    return SpectralPeak(
      freqHz = bestBin * BIN_HZ,
      magnitude = bestVal.coerceAtLeast(0f),
      isInteriorPeak = isInteriorPeak,
    )
  }

  private fun fftInPlace(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
      var bit = n shr 1
      while (j and bit != 0) {
        j = j xor bit
        bit = bit shr 1
      }
      j = j xor bit
      if (i < j) {
        val tr = re[i]
        re[i] = re[j]
        re[j] = tr
        val ti = im[i]
        im[i] = im[j]
        im[j] = ti
      }
    }

    var len = 2
    while (len <= n) {
      val halfLen = len shr 1
      val ang = -2.0 * PI / len.toDouble()
      val wLenRe = cos(ang).toFloat()
      val wLenIm = sin(ang).toFloat()
      var i = 0
      while (i < n) {
        var wRe = 1f
        var wIm = 0f
        for (k in 0 until halfLen) {
          val evenIdx = i + k
          val oddIdx = evenIdx + halfLen
          val uRe = re[evenIdx]
          val uIm = im[evenIdx]
          val vRe = re[oddIdx] * wRe - im[oddIdx] * wIm
          val vIm = re[oddIdx] * wIm + im[oddIdx] * wRe
          re[evenIdx] = uRe + vRe
          im[evenIdx] = uIm + vIm
          re[oddIdx] = uRe - vRe
          im[oddIdx] = uIm - vIm
          val nextWRe = wRe * wLenRe - wIm * wLenIm
          wIm = wRe * wLenIm + wIm * wLenRe
          wRe = nextWRe
        }
        i += len
      }
      len = len shl 1
    }
  }
}
