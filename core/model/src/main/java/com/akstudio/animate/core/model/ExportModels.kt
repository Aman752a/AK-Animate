package com.akstudio.animate.core.model

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Serializable
enum class ExportFpsOption(val fps: Int, val label: String) {
  FPS_24(24, "24 FPS"),
  FPS_30(30, "30 FPS"),
  FPS_60(60, "60 FPS"),
}

@Serializable
enum class VideoCodecOption(val mimeType: String, val displayLabel: String) {
  H264_AVC("video/avc", "H.264 (AVC)"),
  HEVC_H265("video/hevc", "H.265 (HEVC)"),
}

@Serializable
enum class ExportBitratePreset(val label: String, val multiplier: Float) {
  LOW("Low", 0.55f),
  MEDIUM("Medium", 0.80f),
  HIGH("High", 1.0f),
  ULTRA("Ultra", 1.45f),
  CUSTOM("Custom", 1.0f),
}

object ExportBitrateCalculator {
  fun resolveTargetVideoBitrateKbps(
    widthPx: Int,
    heightPx: Int,
    fps: Int,
    preset: ExportBitratePreset,
    qualityPercent: Int,
    customBitrateKbps: Int,
  ): Int {
    if (preset == ExportBitratePreset.CUSTOM) {
      return customBitrateKbps.coerceIn(500, 120_000)
    }
    val pixels = widthPx.toLong() * heightPx.toLong()
    val base30FpsKbps =
      when {
        pixels >= 3840L * 2160L -> 35_000
        pixels >= 1920L * 1080L -> 12_000
        pixels >= 1280L * 720L -> 6_000
        else -> 3_500
      }
    val fpsFactor =
      when {
        fps >= 55 -> 1.50f
        fps >= 29 -> 1.00f
        else -> 0.85f
      }
    val qualityFactor = (qualityPercent.coerceIn(20, 100) / 90f).coerceIn(0.35f, 1.15f)
    return (base30FpsKbps * fpsFactor * preset.multiplier * qualityFactor)
      .roundToInt()
      .coerceIn(800, 100_000)
  }

  fun estimateFileSizeBytes(
    format: ExportFormat,
    widthPx: Int,
    heightPx: Int,
    durationMs: Long,
    videoBitrateKbps: Int,
    audioBitrateKbps: Int,
    includeAudio: Boolean,
    outputFrameCount: Int,
  ): Long {
    val sec = (durationMs.coerceAtLeast(100L) / 1000.0)
    return when (format) {
      ExportFormat.MP4 -> {
        val totalKbps = videoBitrateKbps + if (includeAudio) audioBitrateKbps else 0
        ((totalKbps * 1000.0 / 8.0) * sec).roundToLong().coerceAtLeast(4096L)
      }
      ExportFormat.GIF -> {
        val approxBytesPerFrame = max(4096L, (widthPx.toLong() * heightPx.toLong()) / 12L)
        approxBytesPerFrame * outputFrameCount.coerceAtLeast(1)
      }
      ExportFormat.PNG -> max(8192L, (widthPx.toLong() * heightPx.toLong()) / 5L)
      ExportFormat.PNG_SEQUENCE -> max(8192L, (widthPx.toLong() * heightPx.toLong()) / 5L) * outputFrameCount.coerceAtLeast(1)
    }
  }
}

@Serializable
enum class ExportJobStatus(val label: String, val isTerminal: Boolean) {
  IDLE("Ready", true),
  PREPARING("Preparing", false),
  RENDERING_VIDEO("Rendering Video", false),
  ENCODING_AUDIO("Encoding Audio", false),
  MUXING("Finalizing Container", false),
  SAVING_TO_GALLERY("Saving to Gallery", false),
  PAUSED("Paused", false),
  COMPLETED("Completed", true),
  CANCELLED("Cancelled", true),
  FAILED("Failed", true),
}

data class ExportProgressState(
  val jobId: String = "",
  val status: ExportJobStatus = ExportJobStatus.IDLE,
  val format: ExportFormat = ExportFormat.MP4,
  val resolutionLabel: String = "",
  val fps: Int = 24,
  val currentFrame: Int = 0,
  val totalFrames: Int = 0,
  val progress: Float = 0f,
  val elapsedMs: Long = 0L,
  val estimatedRemainingMs: Long = 0L,
  val stageMessage: String = "",
  val isPaused: Boolean = false,
  val canPauseResume: Boolean = false,
  val outputFilePath: String? = null,
  val mediaStoreUri: String? = null,
  val historyEntry: ExportHistoryEntry? = null,
  val errorMessage: String? = null,
) {
  val isActive: Boolean
    get() = !status.isTerminal
}

@Serializable
data class ExportHistoryEntry(
  val exportId: String,
  val projectId: String,
  val projectName: String,
  val fileName: String,
  val filePath: String,
  val mediaStoreUri: String? = null,
  val format: ExportFormat,
  val widthPx: Int,
  val heightPx: Int,
  val fps: Int,
  val frameCount: Int,
  val durationMs: Long,
  val bitrateKbps: Int = 0,
  val hasAudio: Boolean = false,
  val fileSizeBytes: Long = 0L,
  val createdAtMillis: Long = 0L,
  val statusMessage: String = "",
)
