package com.akstudio.animate.feature.audio.engine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class AudioPcmBuffer(
  val sampleRateHz: Int,
  val channels: Int,
  /** Interleaved normalized PCM samples in [-1f, 1f]. */
  val samplesFloat: FloatArray,
  val durationMs: Long,
) {
  val frameCount: Int
    get() = if (channels <= 0) 0 else samplesFloat.size / channels

  fun toMonoSamples(): FloatArray {
    if (channels <= 1) return samplesFloat
    val frames = frameCount
    val mono = FloatArray(frames)
    val inv = 1f / channels.toFloat()
    for (i in 0 until frames) {
      var sum = 0f
      val base = i * channels
      for (c in 0 until channels) {
        sum += samplesFloat[base + c]
      }
      mono[i] = sum * inv
    }
    return mono
  }

  fun computeRms(): Float {
    if (samplesFloat.isEmpty()) return 0f
    var sumSq = 0.0
    for (s in samplesFloat) {
      sumSq += (s * s).toDouble()
    }
    return sqrt(sumSq / samplesFloat.size.toDouble()).toFloat()
  }

  fun computePeak(): Float {
    var peak = 0f
    for (s in samplesFloat) {
      val a = abs(s)
      if (a > peak) peak = a
    }
    return peak
  }

  fun sliceRange(startMs: Long, sliceDurationMs: Long): AudioPcmBuffer {
    if (frameCount == 0 || sampleRateHz <= 0 || channels <= 0) {
      return AudioPcmBuffer(sampleRateHz.coerceAtLeast(16000), channels.coerceAtLeast(1), FloatArray(0), 0L)
    }
    val startFrame = ((startMs.coerceAtLeast(0L) * sampleRateHz) / 1000L).toInt().coerceIn(0, frameCount)
    val wantedFrames = ((sliceDurationMs.coerceAtLeast(0L) * sampleRateHz) / 1000L).toInt()
    val endFrame = (startFrame + wantedFrames).coerceIn(startFrame, frameCount)
    val count = endFrame - startFrame
    val out = FloatArray(count * channels)
    System.arraycopy(samplesFloat, startFrame * channels, out, 0, out.size)
    val actualMs = (count * 1000L) / sampleRateHz.coerceAtLeast(1)
    return AudioPcmBuffer(sampleRateHz, channels, out, actualMs)
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AudioPcmBuffer) return false
    return sampleRateHz == other.sampleRateHz &&
      channels == other.channels &&
      durationMs == other.durationMs &&
      samplesFloat.contentEquals(other.samplesFloat)
  }

  override fun hashCode(): Int {
    var result = sampleRateHz
    result = 31 * result + channels
    result = 31 * result + durationMs.hashCode()
    result = 31 * result + samplesFloat.contentHashCode()
    return result
  }
}

object WavFileCodec {

  fun isWavFile(file: File): Boolean {
    if (!file.exists() || !file.isFile || file.length() < 12L) return false
    return runCatching {
      val header = ByteArray(12)
      file.inputStream().use { it.read(header) }
      String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
        String(header, 8, 4, Charsets.US_ASCII) == "WAVE"
    }.getOrDefault(false)
  }

  fun readWav(file: File): AudioPcmBuffer? {
    if (!file.exists() || !file.isFile) return null
    return runCatching {
      file.inputStream().buffered().use { readWav(it) }
    }.getOrNull()
  }

  fun readWav(bytes: ByteArray): AudioPcmBuffer? =
    runCatching {
      readWav(ByteArrayInputStream(bytes))
    }.getOrNull()

  fun readWav(input: InputStream): AudioPcmBuffer? {
    val all = input.readBytes()
    if (all.size < 44) return null
    if (String(all, 0, 4, Charsets.US_ASCII) != "RIFF" || String(all, 8, 4, Charsets.US_ASCII) != "WAVE") {
      return null
    }

    var audioFormat = 1
    var channels = 1
    var sampleRate = 44100
    var bitsPerSample = 16
    var dataOffset = -1
    var dataSize = 0

    var offset = 12
    while (offset + 8 <= all.size) {
      val chunkId = String(all, offset, 4, Charsets.US_ASCII)
      val chunkSize = readInt32LE(all, offset + 4)
      val chunkDataStart = offset + 8
      if (chunkSize < 0 || chunkDataStart > all.size) break
      val availableSize = (all.size - chunkDataStart).coerceAtLeast(0)
      val safeChunkSize = chunkSize.coerceAtMost(availableSize)

      if (chunkId == "fmt " && safeChunkSize >= 16) {
        audioFormat = readUInt16LE(all, chunkDataStart)
        channels = readUInt16LE(all, chunkDataStart + 2).coerceIn(1, 8)
        sampleRate = readInt32LE(all, chunkDataStart + 4).coerceIn(8000, 192000)
        bitsPerSample = readUInt16LE(all, chunkDataStart + 14)
      } else if (chunkId == "data") {
        dataOffset = chunkDataStart
        dataSize = safeChunkSize
        break
      }

      val paddedSize = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
      offset = chunkDataStart + paddedSize
    }

    if (dataOffset < 0 || dataSize <= 0) return null

    val samples: FloatArray =
      when {
        audioFormat == 1 && bitsPerSample == 16 -> {
          val sampleCount = dataSize / 2
          FloatArray(sampleCount) { idx ->
            val p = dataOffset + idx * 2
            val lo = all[p].toInt() and 0xFF
            val hi = all[p + 1].toInt()
            val s = ((hi shl 8) or lo).toShort().toInt()
            (s / 32768f).coerceIn(-1f, 1f)
          }
        }
        audioFormat == 1 && bitsPerSample == 8 -> {
          FloatArray(dataSize) { idx ->
            val unsigned = all[dataOffset + idx].toInt() and 0xFF
            ((unsigned - 128) / 128f).coerceIn(-1f, 1f)
          }
        }
        audioFormat == 1 && bitsPerSample == 24 -> {
          val sampleCount = dataSize / 3
          FloatArray(sampleCount) { idx ->
            val p = dataOffset + idx * 3
            val b0 = all[p].toInt() and 0xFF
            val b1 = all[p + 1].toInt() and 0xFF
            val b2 = all[p + 2].toInt()
            val v = (b2 shl 16) or (b1 shl 8) or b0
            (v / 8388608f).coerceIn(-1f, 1f)
          }
        }
        audioFormat == 3 && bitsPerSample == 32 -> {
          val sampleCount = dataSize / 4
          val bb = ByteBuffer.wrap(all, dataOffset, sampleCount * 4).order(ByteOrder.LITTLE_ENDIAN)
          FloatArray(sampleCount) { bb.float.coerceIn(-1f, 1f) }
        }
        else -> return null
      }

    val frames = samples.size / channels.coerceAtLeast(1)
    val durationMs = ((frames.toLong() * 1000L) / sampleRate.toLong().coerceAtLeast(1L)).coerceAtLeast(0L)
    return AudioPcmBuffer(
      sampleRateHz = sampleRate,
      channels = channels,
      samplesFloat = samples,
      durationMs = durationMs,
    )
  }

  fun writeWav16(
    file: File,
    sampleRateHz: Int,
    channels: Int,
    samplesFloat: FloatArray,
  ) {
    file.parentFile?.mkdirs()
    val bytes = encodeWav16Bytes(sampleRateHz, channels, samplesFloat)
    FileOutputStream(file).use { it.write(bytes) }
  }

  fun writeShort16Wav(
    file: File,
    sampleRateHz: Int,
    channels: Int,
    samples16: ShortArray,
  ) {
    val floats = FloatArray(samples16.size) { i -> (samples16[i] / 32768f).coerceIn(-1f, 1f) }
    writeWav16(file, sampleRateHz, channels, floats)
  }

  fun encodeWav16Bytes(
    sampleRateHz: Int,
    channels: Int,
    samplesFloat: FloatArray,
  ): ByteArray {
    val safeRate = sampleRateHz.coerceIn(8000, 192000)
    val safeChannels = channels.coerceIn(1, 2)
    val dataSize = samplesFloat.size * 2
    val riffSize = 36 + dataSize
    val byteRate = safeRate * safeChannels * 2
    val blockAlign = safeChannels * 2

    val out = ByteArrayOutputStream(44 + dataSize)
    out.write("RIFF".toByteArray(Charsets.US_ASCII))
    writeInt32LE(out, riffSize)
    out.write("WAVE".toByteArray(Charsets.US_ASCII))
    out.write("fmt ".toByteArray(Charsets.US_ASCII))
    writeInt32LE(out, 16)
    writeUInt16LE(out, 1) // PCM
    writeUInt16LE(out, safeChannels)
    writeInt32LE(out, safeRate)
    writeInt32LE(out, byteRate)
    writeUInt16LE(out, blockAlign)
    writeUInt16LE(out, 16)
    out.write("data".toByteArray(Charsets.US_ASCII))
    writeInt32LE(out, dataSize)

    val pcmBytes = ByteArray(dataSize)
    for (i in samplesFloat.indices) {
      val clamped = samplesFloat[i].coerceIn(-1f, 1f)
      val s = (clamped * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
      pcmBytes[i * 2] = (s and 0xFF).toByte()
      pcmBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
    }
    out.write(pcmBytes)
    return out.toByteArray()
  }

  private fun readUInt16LE(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

  private fun readInt32LE(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or
      ((data[offset + 1].toInt() and 0xFF) shl 8) or
      ((data[offset + 2].toInt() and 0xFF) shl 16) or
      ((data[offset + 3].toInt() and 0xFF) shl 24)

  private fun writeUInt16LE(out: ByteArrayOutputStream, v: Int) {
    out.write(v and 0xFF)
    out.write((v shr 8) and 0xFF)
  }

  private fun writeInt32LE(out: ByteArrayOutputStream, v: Int) {
    out.write(v and 0xFF)
    out.write((v shr 8) and 0xFF)
    out.write((v shr 16) and 0xFF)
    out.write((v shr 24) and 0xFF)
  }

  fun generateSineWaveBuffer(
    durationMs: Long,
    frequencyHz: Float = 440f,
    amplitude: Float = 0.5f,
    sampleRateHz: Int = 16000,
    channels: Int = 1,
  ): AudioPcmBuffer {
    val frames = ((durationMs.coerceAtLeast(1L) * sampleRateHz) / 1000L).toInt().coerceAtLeast(1)
    val out = FloatArray(frames * channels)
    val twoPiF = 2.0 * Math.PI * frequencyHz.toDouble()
    for (f in 0 until frames) {
      val sample = (Math.sin(twoPiF * f / sampleRateHz.toDouble()) * amplitude).toFloat().coerceIn(-1f, 1f)
      for (c in 0 until channels) {
        out[f * channels + c] = sample
      }
    }
    return AudioPcmBuffer(
      sampleRateHz = sampleRateHz,
      channels = channels,
      samplesFloat = out,
      durationMs = max(1L, durationMs),
    )
  }
}
