package com.akstudio.animate.feature.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

data class Mp4EncoderConfig(
  val width: Int,
  val height: Int,
  val fps: Int,
  val videoMimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC,
  val videoBitrateBps: Int = 12_000_000,
  val iFrameIntervalSec: Int = 1,
  val includeAudio: Boolean = true,
  val audioSampleRateHz: Int = 44_100,
  val audioChannelCount: Int = 2,
  val audioBitrateBps: Int = 192_000,
) {
  val evenWidth: Int get() = (width and 1.inv()).coerceAtLeast(16)
  val evenHeight: Int get() = (height and 1.inv()).coerceAtLeast(16)
}

class ExportCodecException(
  message: String,
  cause: Throwable? = null,
) : Exception(message, cause)

interface Mp4EncodingSession : AutoCloseable {
  fun encodeVideoFrame(bitmap: Bitmap, ptsUs: Long)

  fun encodeAudioPcm16(
    interleavedStereoPcm: ShortArray,
    sampleCountPerChannel: Int,
    ptsUs: Long,
  )

  fun finish()

  fun abortAndCleanup()
}

interface Mp4EncodingBackend {
  fun openSession(outputFile: File, config: Mp4EncoderConfig): Mp4EncodingSession
}

enum class Yuv420Layout {
  PLANAR_I420,
  SEMI_PLANAR_NV12,
}

/**
 * Memory-efficient BT.601 ARGB -> YUV420 converter.
 * Reads at most 2 rows of pixels at a time (`2 * width` ints) so 4K conversion never allocates
 * a full-frame `IntArray(width * height)`.
 */
object RgbaToYuv420Converter {

  fun requiredYuvByteSize(width: Int, height: Int): Int = width * height * 3 / 2

  fun convertBitmap(
    bitmap: Bitmap,
    width: Int,
    height: Int,
    layout: Yuv420Layout,
    outYuv: ByteArray,
    rowBufferEven: IntArray,
    rowBufferOdd: IntArray,
  ) {
    val frameSize = width * height
    val uvPlaneOffset = frameSize
    val vPlaneOffset = frameSize + (frameSize / 4)
    val srcW = minOf(width, bitmap.width)
    val srcH = minOf(height, bitmap.height)

    var yIdx = 0
    var uvIdx = uvPlaneOffset
    var uIdx = uvPlaneOffset
    var vIdx = vPlaneOffset

    var y = 0
    while (y < height) {
      if (y < srcH) {
        bitmap.getPixels(rowBufferEven, 0, width, 0, y, srcW, 1)
      } else {
        rowBufferEven.fill(Color.BLACK)
      }
      if (y + 1 < srcH) {
        bitmap.getPixels(rowBufferOdd, 0, width, 0, y + 1, srcW, 1)
      } else {
        rowBufferOdd.fill(Color.BLACK)
      }

      // Luma row (even)
      for (x in 0 until width) {
        val argb = rowBufferEven[x]
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val yVal = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
        outYuv[yIdx++] = yVal.coerceIn(0, 255).toByte()
      }

      // Luma row (odd) + 2x2 subsampled Chroma (BT.601)
      if (y + 1 < height) {
        var x = 0
        while (x < width) {
          val argb0 = rowBufferOdd[x]
          val r0 = (argb0 ushr 16) and 0xFF
          val g0 = (argb0 ushr 8) and 0xFF
          val b0 = argb0 and 0xFF
          outYuv[yIdx++] = (((66 * r0 + 129 * g0 + 25 * b0 + 128) shr 8) + 16).coerceIn(0, 255).toByte()

          if (x + 1 < width) {
            val argb1 = rowBufferOdd[x + 1]
            val r1 = (argb1 ushr 16) and 0xFF
            val g1 = (argb1 ushr 8) and 0xFF
            val b1 = argb1 and 0xFF
            outYuv[yIdx++] = (((66 * r1 + 129 * g1 + 25 * b1 + 128) shr 8) + 16).coerceIn(0, 255).toByte()
          }

          val topLeft = rowBufferEven[x]
          val r = (topLeft ushr 16) and 0xFF
          val g = (topLeft ushr 8) and 0xFF
          val b = topLeft and 0xFF
          val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
          val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)

          when (layout) {
            Yuv420Layout.PLANAR_I420 -> {
              outYuv[uIdx++] = uVal.toByte()
              outYuv[vIdx++] = vVal.toByte()
            }
            Yuv420Layout.SEMI_PLANAR_NV12 -> {
              outYuv[uvIdx++] = uVal.toByte()
              outYuv[uvIdx++] = vVal.toByte()
            }
          }
          x += 2
        }
      }
      y += 2
    }
  }
}

class AndroidMediaCodecMp4Backend : Mp4EncodingBackend {

  override fun openSession(outputFile: File, config: Mp4EncoderConfig): Mp4EncodingSession {
    val width = config.evenWidth
    val height = config.evenHeight
    val selectedVideo = selectVideoEncoder(config.videoMimeType, width, height)
      ?: throw ExportCodecException(
        "No compatible hardware or software encoder found for ${config.videoMimeType} at ${width}x${height}.",
      )

    var videoCodec: MediaCodec? = null
    var audioCodec: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var inputSurface: Surface? = null

    try {
      val videoFormat =
        MediaFormat.createVideoFormat(selectedVideo.mimeType, width, height).apply {
          setInteger(MediaFormat.KEY_COLOR_FORMAT, selectedVideo.colorFormat)
          setInteger(MediaFormat.KEY_BIT_RATE, config.videoBitrateBps)
          setInteger(MediaFormat.KEY_FRAME_RATE, config.fps.coerceAtLeast(1))
          setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, config.iFrameIntervalSec.coerceAtLeast(1))
        }

      videoCodec = MediaCodec.createByCodecName(selectedVideo.codecInfo.name)
      videoCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      if (selectedVideo.useSurface) {
        inputSurface = videoCodec.createInputSurface()
      }
      videoCodec.start()

      if (config.includeAudio) {
        val audioFormat =
          MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            config.audioSampleRateHz,
            config.audioChannelCount,
          ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, config.audioBitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
          }
        audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        audioCodec.start()
      }

      outputFile.parentFile?.mkdirs()
      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      return MediaCodecMp4Session(
        outputFile = outputFile,
        width = width,
        height = height,
        videoCodec = videoCodec,
        audioCodec = audioCodec,
        muxer = muxer,
        inputSurface = inputSurface,
        yuvLayout = selectedVideo.yuvLayout,
      )
    } catch (e: ExportCodecException) {
      runCatching { inputSurface?.release() }
      runCatching { videoCodec?.stop() }
      runCatching { videoCodec?.release() }
      runCatching { audioCodec?.stop() }
      runCatching { audioCodec?.release() }
      runCatching { muxer?.release() }
      throw e
    } catch (e: Exception) {
      runCatching { inputSurface?.release() }
      runCatching { videoCodec?.stop() }
      runCatching { videoCodec?.release() }
      runCatching { audioCodec?.stop() }
      runCatching { audioCodec?.release() }
      runCatching { muxer?.release() }
      throw ExportCodecException(
        "Failed to initialize MP4 encoder (${selectedVideo.mimeType} ${width}x${height}): ${e.message ?: "codec error"}",
        e,
      )
    }
  }

  private data class SelectedVideoEncoder(
    val codecInfo: MediaCodecInfo,
    val mimeType: String,
    val colorFormat: Int,
    val yuvLayout: Yuv420Layout,
    val useSurface: Boolean,
  )

  @Suppress("DEPRECATION")
  private fun selectVideoEncoder(
    preferredMime: String,
    width: Int,
    height: Int,
  ): SelectedVideoEncoder? {
    val candidates =
      if (preferredMime == MediaFormat.MIMETYPE_VIDEO_AVC) {
        listOf(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_HEVC)
      } else {
        listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
      }

    val list =
      try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS)
      } catch (_: Exception) {
        return null
      }

    for (mime in candidates) {
      val matchingInfos =
        list.codecInfos.filter { info ->
          info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
      for (info in matchingInfos) {
        val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
        val vCaps = caps.videoCapabilities ?: continue
        if (!vCaps.isSizeSupported(width, height)) continue

        val formats = caps.colorFormats
        if (formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)) {
          return SelectedVideoEncoder(
            codecInfo = info,
            mimeType = mime,
            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            yuvLayout = Yuv420Layout.SEMI_PLANAR_NV12,
            useSurface = false,
          )
        }
        if (formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)) {
          return SelectedVideoEncoder(
            codecInfo = info,
            mimeType = mime,
            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
            yuvLayout = Yuv420Layout.PLANAR_I420,
            useSurface = false,
          )
        }
        if (formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
          return SelectedVideoEncoder(
            codecInfo = info,
            mimeType = mime,
            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            yuvLayout = Yuv420Layout.PLANAR_I420,
            useSurface = false,
          )
        }
        if (formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) {
          return SelectedVideoEncoder(
            codecInfo = info,
            mimeType = mime,
            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            yuvLayout = Yuv420Layout.PLANAR_I420,
            useSurface = true,
          )
        }
      }
    }
    return null
  }
}

private class MediaCodecMp4Session(
  private val outputFile: File,
  private val width: Int,
  private val height: Int,
  private val videoCodec: MediaCodec,
  private val audioCodec: MediaCodec?,
  private val muxer: MediaMuxer,
  private val inputSurface: Surface?,
  private val yuvLayout: Yuv420Layout,
) : Mp4EncodingSession {

  private data class PendingSample(
    val isVideo: Boolean,
    val bytes: ByteArray,
    val info: MediaCodec.BufferInfo,
  )

  private val yuvBuffer: ByteArray? =
    if (inputSurface == null) ByteArray(RgbaToYuv420Converter.requiredYuvByteSize(width, height)) else null
  private val rowEven = IntArray(width)
  private val rowOdd = IntArray(width)
  private val surfacePaint = Paint(Paint.FILTER_BITMAP_FLAG)

  private var videoTrackIndex = -1
  private var audioTrackIndex = -1
  private var muxerStarted = false
  private var closed = false
  private var lastVideoPtsUs = -1L
  private var lastAudioPtsUs = -1L
  private val pendingSamples = ArrayList<PendingSample>()

  override fun encodeVideoFrame(bitmap: Bitmap, ptsUs: Long) {
    check(!closed) { "Session already closed" }
    val safePtsUs = if (ptsUs <= lastVideoPtsUs) lastVideoPtsUs + 1L else ptsUs
    lastVideoPtsUs = safePtsUs

    if (inputSurface != null) {
      val canvas = inputSurface.lockCanvas(null)
      try {
        canvas.drawBitmap(bitmap, 0f, 0f, surfacePaint)
      } finally {
        inputSurface.unlockCanvasAndPost(canvas)
      }
      drainEncoder(isVideo = true, endOfStream = false)
      return
    }

    val yuv = yuvBuffer ?: return
    RgbaToYuv420Converter.convertBitmap(
      bitmap = bitmap,
      width = width,
      height = height,
      layout = yuvLayout,
      outYuv = yuv,
      rowBufferEven = rowEven,
      rowBufferOdd = rowOdd,
    )

    val inIdx = videoCodec.dequeueInputBuffer(TimeUnit.MILLISECONDS.toMicros(50))
    if (inIdx >= 0) {
      val inputBuf = videoCodec.getInputBuffer(inIdx)
      if (inputBuf != null) {
        inputBuf.clear()
        val toWrite = minOf(inputBuf.remaining(), yuv.size)
        inputBuf.put(yuv, 0, toWrite)
        videoCodec.queueInputBuffer(inIdx, 0, toWrite, safePtsUs, 0)
      }
    }
    drainEncoder(isVideo = true, endOfStream = false)
  }

  override fun encodeAudioPcm16(
    interleavedStereoPcm: ShortArray,
    sampleCountPerChannel: Int,
    ptsUs: Long,
  ) {
    val codec = audioCodec ?: return
    check(!closed) { "Session already closed" }
    if (sampleCountPerChannel <= 0 || interleavedStereoPcm.isEmpty()) return

    val totalShorts = minOf(interleavedStereoPcm.size, sampleCountPerChannel * 2)
    var shortOffset = 0
    var runningPtsUs = if (ptsUs <= lastAudioPtsUs) lastAudioPtsUs + 1L else ptsUs

    while (shortOffset < totalShorts) {
      val inIdx = codec.dequeueInputBuffer(TimeUnit.MILLISECONDS.toMicros(50))
      if (inIdx < 0) {
        drainEncoder(isVideo = false, endOfStream = false)
        continue
      }
      val inputBuf = codec.getInputBuffer(inIdx) ?: break
      inputBuf.clear()
      val maxShorts = inputBuf.remaining() / 2
      val shortsThisChunk = minOf(maxShorts, totalShorts - shortOffset)
      for (i in 0 until shortsThisChunk) {
        val sample = interleavedStereoPcm[shortOffset + i].toInt()
        inputBuf.put((sample and 0xFF).toByte())
        inputBuf.put(((sample ushr 8) and 0xFF).toByte())
      }
      val chunkBytes = shortsThisChunk * 2
      codec.queueInputBuffer(inIdx, 0, chunkBytes, runningPtsUs, 0)
      val framesInChunk = shortsThisChunk / 2
      runningPtsUs += (framesInChunk.toLong() * 1_000_000L) / 44_100L
      lastAudioPtsUs = runningPtsUs - 1L
      shortOffset += shortsThisChunk
      drainEncoder(isVideo = false, endOfStream = false)
    }
  }

  override fun finish() {
    if (closed) return
    try {
      if (inputSurface != null) {
        videoCodec.signalEndOfInputStream()
      } else {
        val inIdx = videoCodec.dequeueInputBuffer(TimeUnit.MILLISECONDS.toMicros(50))
        if (inIdx >= 0) {
          videoCodec.queueInputBuffer(
            inIdx,
            0,
            0,
            maxOf(0L, lastVideoPtsUs + 1L),
            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
          )
        }
      }
      drainEncoder(isVideo = true, endOfStream = true)

      audioCodec?.let { aCodec ->
        val inIdx = aCodec.dequeueInputBuffer(TimeUnit.MILLISECONDS.toMicros(50))
        if (inIdx >= 0) {
          aCodec.queueInputBuffer(
            inIdx,
            0,
            0,
            maxOf(0L, lastAudioPtsUs + 1L),
            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
          )
        }
        drainEncoder(isVideo = false, endOfStream = true)
      }

      if (!muxerStarted && videoTrackIndex >= 0) {
        muxer.start()
        muxerStarted = true
        flushPendingSamples()
      }
    } finally {
      releaseResources(stopMuxer = true)
    }
  }

  override fun abortAndCleanup() {
    releaseResources(stopMuxer = false)
    if (outputFile.exists()) {
      runCatching { outputFile.delete() }
    }
  }

  override fun close() {
    if (!closed) {
      abortAndCleanup()
    }
  }

  private fun drainEncoder(isVideo: Boolean, endOfStream: Boolean) {
    val codec = if (isVideo) videoCodec else (audioCodec ?: return)
    val info = MediaCodec.BufferInfo()
    var loopGuard = 0
    while (loopGuard < 4_000) {
      loopGuard++
      val status = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
      when {
        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
          if (!endOfStream) break
        }
        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          val track = muxer.addTrack(codec.outputFormat)
          if (isVideo) videoTrackIndex = track else audioTrackIndex = track
          val readyForAudio = audioCodec == null || audioTrackIndex >= 0
          if (videoTrackIndex >= 0 && readyForAudio && !muxerStarted) {
            muxer.start()
            muxerStarted = true
            flushPendingSamples()
          }
        }
        status >= 0 -> {
          val outBuf = codec.getOutputBuffer(status)
          if (outBuf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
            outBuf.position(info.offset)
            outBuf.limit(info.offset + info.size)
            if (muxerStarted) {
              val trackIdx = if (isVideo) videoTrackIndex else audioTrackIndex
              if (trackIdx >= 0) {
                muxer.writeSampleData(trackIdx, outBuf, info)
              }
            } else {
              val copyBytes = ByteArray(info.size)
              outBuf.get(copyBytes)
              val copyInfo =
                MediaCodec.BufferInfo().apply {
                  set(0, copyBytes.size, info.presentationTimeUs, info.flags)
                }
              pendingSamples.add(PendingSample(isVideo = isVideo, bytes = copyBytes, info = copyInfo))
            }
          }
          codec.releaseOutputBuffer(status, false)
          if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            break
          }
        }
      }
    }
  }

  private fun flushPendingSamples() {
    if (!muxerStarted || pendingSamples.isEmpty()) return
    for (sample in pendingSamples) {
      val trackIdx = if (sample.isVideo) videoTrackIndex else audioTrackIndex
      if (trackIdx >= 0) {
        muxer.writeSampleData(trackIdx, ByteBuffer.wrap(sample.bytes), sample.info)
      }
    }
    pendingSamples.clear()
  }

  private fun releaseResources(stopMuxer: Boolean) {
    if (closed) return
    closed = true
    runCatching { inputSurface?.release() }
    runCatching { videoCodec.stop() }
    runCatching { videoCodec.release() }
    audioCodec?.let {
      runCatching { it.stop() }
      runCatching { it.release() }
    }
    if (stopMuxer && muxerStarted) {
      runCatching { muxer.stop() }
    }
    runCatching { muxer.release() }
  }
}
