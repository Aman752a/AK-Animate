package com.akstudio.animate.feature.audio.engine

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.akstudio.animate.core.common.AppDispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

enum class AudioDecodeStatus {
  OK,
  MISSING_FILE,
  CORRUPT_OR_UNSUPPORTED,
  DECODE_ERROR,
}

data class AudioDecodeResult(
  val status: AudioDecodeStatus,
  val buffer: AudioPcmBuffer? = null,
  val message: String = "",
)

class AudioDecoder(
  private val dispatchers: AppDispatchers = AppDispatchers(),
) {
  private data class CacheKey(
    val path: String,
    val lastModified: Long,
    val length: Long,
  )

  private val decodedCache = ConcurrentHashMap<CacheKey, AudioPcmBuffer>()

  fun clearCache() {
    decodedCache.clear()
  }

  fun probeDurationMs(file: File): Long {
    if (!file.exists() || !file.isFile) return 0L
    if (WavFileCodec.isWavFile(file)) {
      WavFileCodec.readWav(file)?.let { return it.durationMs }
    }
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    } catch (_: Exception) {
      0L
    } finally {
      runCatching { retriever.release() }
    }
  }

  suspend fun decodeFile(file: File): AudioDecodeResult =
    withContext(dispatchers.io) {
      decodeFileBlocking(file)
    }

  fun decodeFileBlocking(file: File): AudioDecodeResult {
    if (!file.exists() || !file.isFile) {
      return AudioDecodeResult(
        status = AudioDecodeStatus.MISSING_FILE,
        message = "Audio file missing: ${file.name}",
      )
    }
    if (file.length() < 16L) {
      return AudioDecodeResult(
        status = AudioDecodeStatus.CORRUPT_OR_UNSUPPORTED,
        message = "Audio file is empty or corrupt: ${file.name}",
      )
    }
    val key = CacheKey(file.absolutePath, file.lastModified(), file.length())
    decodedCache[key]?.let { cached ->
      return AudioDecodeResult(AudioDecodeStatus.OK, cached)
    }

    if (WavFileCodec.isWavFile(file) || file.extension.equals("wav", ignoreCase = true)) {
      val wav = WavFileCodec.readWav(file)
      return if (wav != null) {
        decodedCache[key] = wav
        AudioDecodeResult(AudioDecodeStatus.OK, wav)
      } else {
        AudioDecodeResult(
          status = AudioDecodeStatus.CORRUPT_OR_UNSUPPORTED,
          message = "Invalid or unsupported WAV PCM encoding in ${file.name}",
        )
      }
    }

    return decodeCompressedWithMediaCodec(file, key)
  }

  private fun decodeCompressedWithMediaCodec(file: File, key: CacheKey): AudioDecodeResult {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      extractor.setDataSource(file.absolutePath)
      var trackIdx = -1
      var format: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val candidate = extractor.getTrackFormat(i)
        val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("audio/")) {
          trackIdx = i
          format = candidate
          break
        }
      }
      if (trackIdx < 0 || format == null) {
        return AudioDecodeResult(
          status = AudioDecodeStatus.CORRUPT_OR_UNSUPPORTED,
          message = "No audio track found in ${file.name}",
        )
      }
      extractor.selectTrack(trackIdx)
      val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(format, null, null, 0)
      codec.start()

      var sampleRate = format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
      var channels = format.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceIn(1, 2)
      val collected = ArrayList<Float>(sampleRate * channels * 4)
      // Cap single decoded file in RAM at ~18M float samples (~72MB) to stay OOM-safe on mobile
      val maxSamples = 18_000_000
      val info = MediaCodec.BufferInfo()
      var sawInputEos = false
      var sawOutputEos = false
      var iterations = 0

      while (!sawOutputEos && iterations < 120_000 && collected.size < maxSamples) {
        iterations++
        if (!sawInputEos) {
          val inIdx = codec.dequeueInputBuffer(5_000L)
          if (inIdx >= 0) {
            val inBuf = codec.getInputBuffer(inIdx)
            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
            if (sampleSize < 0) {
              codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              sawInputEos = true
            } else {
              codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
              extractor.advance()
            }
          }
        }

        val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
        when {
          outIdx >= 0 -> {
            val outBuf = codec.getOutputBuffer(outIdx)
            if (outBuf != null && info.size > 0) {
              outBuf.position(info.offset)
              outBuf.limit(info.offset + info.size)
              val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
              val shorts = ShortArray(shortBuf.remaining())
              shortBuf.get(shorts)
              val allowCount = min(shorts.size, maxSamples - collected.size)
              for (i in 0 until allowCount) {
                collected.add((shorts[i] / 32768f).coerceIn(-1f, 1f))
              }
            }
            codec.releaseOutputBuffer(outIdx, false)
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              sawOutputEos = true
            }
          }
          outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val outFmt = codec.outputFormat
            sampleRate = outFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
            channels = outFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceIn(1, 2)
          }
        }
      }

      if (collected.isEmpty()) {
        return AudioDecodeResult(
          status = AudioDecodeStatus.CORRUPT_OR_UNSUPPORTED,
          message = "Decoded zero PCM samples from ${file.name}",
        )
      }

      val samples = collected.toFloatArray()
      val frameCount = samples.size / channels.coerceAtLeast(1)
      val durationMs = ((frameCount.toLong() * 1000L) / sampleRate.toLong().coerceAtLeast(1L)).coerceAtLeast(1L)
      val buffer = AudioPcmBuffer(sampleRateHz = sampleRate, channels = channels, samplesFloat = samples, durationMs = durationMs)
      decodedCache[key] = buffer
      return AudioDecodeResult(AudioDecodeStatus.OK, buffer)
    } catch (e: Exception) {
      return AudioDecodeResult(
        status = AudioDecodeStatus.DECODE_ERROR,
        message = "Failed to decode ${file.name}: ${e.message ?: "Unknown codec error"}",
      )
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
    }
  }

  private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
    if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
}
