package com.akstudio.animate.feature.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodecList
import android.media.MediaFormat
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.ExportBitrateCalculator
import com.akstudio.animate.core.model.ExportFormat
import com.akstudio.animate.core.model.ExportHistoryEntry
import com.akstudio.animate.core.model.ExportJobStatus
import com.akstudio.animate.core.model.ExportProgressState
import com.akstudio.animate.core.model.ExportResolution
import com.akstudio.animate.core.model.ExportSettings
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.feature.audio.engine.AudioDecodeStatus
import com.akstudio.animate.feature.audio.engine.AudioDecoder
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.mixer.AudioMixerEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DeviceExportCapabilities(
  val supportsAvc1080p: Boolean,
  val supportsHevc4K: Boolean,
  val maxAvcWidth: Int,
  val maxAvcHeight: Int,
  val supportsAvc720p: Boolean = supportsAvc1080p,
  val supportsAvc4K: Boolean = supportsHevc4K,
  val supportsAac: Boolean = true,
  val avcEncoderNames: List<String> = emptyList(),
  val hevcEncoderNames: List<String> = emptyList(),
)

object HardwareCodecInspector {
  fun inspect(): DeviceExportCapabilities {
    var supports720 = false
    var supports1080 = false
    var supportsAvc4K = false
    var supportsHevc4K = false
    var supportsAac = false
    var maxW = 1280
    var maxH = 720
    val avcNames = mutableListOf<String>()
    val hevcNames = mutableListOf<String>()
    try {
      val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
      for (info in list.codecInfos) {
        if (!info.isEncoder) continue
        for (mime in info.supportedTypes) {
          when {
            mime.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) -> {
              avcNames.add(info.name)
              val caps = runCatching { info.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() ?: continue
              maxW = maxOf(maxW, caps.supportedWidths.upper)
              maxH = maxOf(maxH, caps.supportedHeights.upper)
              if (caps.isSizeSupported(1280, 720)) supports720 = true
              if (caps.isSizeSupported(1920, 1080)) supports1080 = true
              if (caps.isSizeSupported(3840, 2160)) supportsAvc4K = true
            }
            mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true) -> {
              hevcNames.add(info.name)
              val caps = runCatching { info.getCapabilitiesForType(mime).videoCapabilities }.getOrNull() ?: continue
              maxW = maxOf(maxW, caps.supportedWidths.upper)
              maxH = maxOf(maxH, caps.supportedHeights.upper)
              if (caps.isSizeSupported(3840, 2160)) supportsHevc4K = true
            }
            mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) -> {
              supportsAac = true
            }
          }
        }
      }
    } catch (_: Exception) {
      // Safe fallback on restricted/JVM environments
    }
    return DeviceExportCapabilities(
      supportsAvc1080p = supports1080,
      supportsHevc4K = supportsHevc4K || supportsAvc4K,
      maxAvcWidth = maxW,
      maxAvcHeight = maxH,
      supportsAvc720p = supports720,
      supportsAvc4K = supportsAvc4K,
      supportsAac = supportsAac,
      avcEncoderNames = avcNames.distinct(),
      hevcEncoderNames = hevcNames.distinct(),
    )
  }
}

private class PauseGate {
  @Volatile
  private var paused = false

  @Volatile
  private var resumeSignal: CompletableDeferred<Unit>? = null

  val isPaused: Boolean
    get() = paused

  fun pause() {
    if (!paused) {
      paused = true
      resumeSignal = CompletableDeferred()
    }
  }

  fun resume() {
    paused = false
    resumeSignal?.complete(Unit)
    resumeSignal = null
  }

  fun reset() {
    resume()
  }

  suspend fun awaitIfPaused() {
    while (paused) {
      coroutineContext.ensureActive()
      val signal = resumeSignal ?: break
      signal.await()
    }
  }
}

class FrameExportService(
  private val context: Context,
  private val renderer: StageRenderer,
  private val dispatchers: AppDispatchers = AppDispatchers(),
  private val mp4Backend: Mp4EncodingBackend = AndroidMediaCodecMp4Backend(),
  private val historyStore: ExportHistoryStore = ExportHistoryStore(context),
  private val mediaPublisher: ExportMediaPublisher = MediaStoreExportPublisher,
  private val audioDecoder: AudioDecoder = AudioDecoder(dispatchers),
) {
  private val serviceScope = CoroutineScope(SupervisorJob() + dispatchers.io)
  private val pauseGate = PauseGate()

  private val _progressState = MutableStateFlow(ExportProgressState())
  val progressState: StateFlow<ExportProgressState> = _progressState.asStateFlow()

  val history: StateFlow<List<ExportHistoryEntry>> = historyStore.history

  @Volatile
  private var activeJob: Job? = null

  init {
    historyStore.cleanupStaleTempFiles()
  }

  fun startProjectExport(
    project: AnimationProject,
    assetsDirectory: File?,
    settings: ExportSettings,
    currentFrame: Int = 1,
  ): Job {
    activeJob?.cancel()
    pauseGate.reset()

    val job =
      serviceScope.launch {
        executeExport(
          project = project,
          assetsDirectory = assetsDirectory,
          settings = settings,
          currentFrame = currentFrame,
        )
      }
    activeJob = job
    return job
  }

  fun pauseExport() {
    val state = _progressState.value
    if (state.isActive && state.canPauseResume && !state.isPaused) {
      pauseGate.pause()
      _progressState.value =
        state.copy(
          status = ExportJobStatus.PAUSED,
          isPaused = true,
          stageMessage = "Export paused at frame ${state.currentFrame}/${state.totalFrames}.",
        )
    }
  }

  fun resumeExport() {
    val state = _progressState.value
    if (state.isPaused) {
      pauseGate.resume()
      _progressState.value =
        state.copy(
          status = ExportJobStatus.RENDERING_VIDEO,
          isPaused = false,
          stageMessage = "Resuming export (${state.currentFrame}/${state.totalFrames})...",
        )
    }
  }

  fun cancelExport() {
    pauseGate.reset()
    val job = activeJob
    if (job != null && job.isActive) {
      job.cancel()
    } else if (_progressState.value.isActive) {
      _progressState.value =
        _progressState.value.copy(
          status = ExportJobStatus.CANCELLED,
          isPaused = false,
          canPauseResume = false,
          stageMessage = "Export cancelled.",
        )
    }
  }

  fun dismissProgressState() {
    if (!_progressState.value.isActive) {
      _progressState.value = ExportProgressState()
    }
  }

  suspend fun deleteHistoryEntry(
    exportId: String,
    deleteFileAndGallery: Boolean = true,
  ): Boolean =
    withContext(dispatchers.io) {
      historyStore.deleteExport(
        exportId = exportId,
        deleteBackingFile = deleteFileAndGallery,
        deleteFromMediaStore = deleteFileAndGallery,
      )
    }

  suspend fun pruneMissingHistory(): Int =
    withContext(dispatchers.io) {
      historyStore.pruneMissingFiles()
    }

  fun cleanupTempFiles(): Int = historyStore.cleanupStaleTempFiles()

  suspend fun exportCurrentFramePng(
    project: AnimationProject,
    frameNumber: Int,
    resolution: ExportResolution,
    assetsDirectory: File?,
  ): StudioResult<File> =
    withContext(dispatchers.io) {
      try {
        val scene = project.activeScene ?: return@withContext StudioResult.Error("No active scene")
        val targetW = if (resolution == ExportResolution.PROJECT_NATIVE) project.canvasWidth else resolution.widthPx
        val targetH = if (resolution == ExportResolution.PROJECT_NATIVE) project.canvasHeight else resolution.heightPx
        val bitmap =
          renderer.renderFrameToBitmap(
            project = project,
            scene = scene,
            frameNumber = frameNumber,
            targetWidth = targetW,
            targetHeight = targetH,
            mode = RenderMode.FINAL_EXPORT,
            assetsDirectory = assetsDirectory,
          )
        val outDir = historyStore.getExportsDirectory()
        val safeName = sanitizeName(project.projectName)
        val outFile = File(outDir, "${safeName}_f${frameNumber}_${targetW}x${targetH}.png")
        val tmpFile = File(historyStore.getTempDirectory(), "${outFile.name}.${UUID.randomUUID()}.tmp")
        try {
          FileOutputStream(tmpFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
          }
          moveTempToFinal(tmpFile, outFile)
        } finally {
          bitmap.recycle()
          if (tmpFile.exists()) runCatching { tmpFile.delete() }
        }

        val entry =
          ExportHistoryEntry(
            exportId = UUID.randomUUID().toString(),
            projectId = project.projectId,
            projectName = project.projectName,
            fileName = outFile.name,
            filePath = outFile.absolutePath,
            format = ExportFormat.PNG,
            widthPx = targetW,
            heightPx = targetH,
            fps = project.fps,
            frameCount = 1,
            durationMs = 0L,
            bitrateKbps = 0,
            hasAudio = false,
            fileSizeBytes = outFile.length(),
            createdAtMillis = System.currentTimeMillis(),
            statusMessage = "Single-frame PNG exported",
          )
        historyStore.recordExport(entry)
        StudioResult.Success(outFile)
      } catch (e: Exception) {
        StudioResult.Error("PNG export failed: ${e.message}", e)
      }
    }

  private suspend fun executeExport(
    project: AnimationProject,
    assetsDirectory: File?,
    settings: ExportSettings,
    currentFrame: Int,
  ) {
    val jobId = UUID.randomUUID().toString()
    val startClockMs = System.currentTimeMillis()
    val scene = project.activeScene
    if (scene == null) {
      _progressState.value =
        ExportProgressState(
          jobId = jobId,
          status = ExportJobStatus.FAILED,
          format = settings.format,
          errorMessage = "No active scene to export.",
          stageMessage = "Export failed: no active scene.",
        )
      return
    }

    val rawW = if (settings.resolution == ExportResolution.PROJECT_NATIVE) project.canvasWidth else settings.resolution.widthPx
    val rawH = if (settings.resolution == ExportResolution.PROJECT_NATIVE) project.canvasHeight else settings.resolution.heightPx
    val targetW = if (settings.format == ExportFormat.MP4) (rawW and 1.inv()).coerceAtLeast(16) else rawW.coerceAtLeast(16)
    val targetH = if (settings.format == ExportFormat.MP4) (rawH and 1.inv()).coerceAtLeast(16) else rawH.coerceAtLeast(16)
    val exportFps = (settings.fpsOverride ?: project.fps).coerceIn(1, 120)

    val maxFrames = scene.totalFrames.coerceAtLeast(1)
    val startFrame = settings.startFrame.coerceIn(1, maxFrames)
    val endFrame = (settings.endFrame ?: maxFrames).coerceIn(startFrame, maxFrames)
    val frameRangeCount = (endFrame - startFrame + 1).coerceAtLeast(1)
    val projectFps = project.fps.coerceAtLeast(1)

    val totalDurationMs =
      if (settings.format == ExportFormat.PNG) 0L
      else ((frameRangeCount.toLong() * 1000L) / projectFps.toLong()).coerceAtLeast(40L)

    val outputFrameCount =
      if (settings.format == ExportFormat.PNG) 1
      else max(1, ((totalDurationMs.toDouble() * exportFps) / 1000.0).roundToInt())

    val targetBitrateKbps =
      if (settings.format == ExportFormat.MP4) {
        ExportBitrateCalculator.resolveTargetVideoBitrateKbps(
          widthPx = targetW,
          heightPx = targetH,
          fps = exportFps,
          preset = settings.bitratePreset,
          qualityPercent = settings.qualityPercent,
          customBitrateKbps = settings.customBitrateKbps,
        )
      } else {
        0
      }

    val resLabel = "${targetW}×${targetH}"
    _progressState.value =
      ExportProgressState(
        jobId = jobId,
        status = ExportJobStatus.PREPARING,
        format = settings.format,
        resolutionLabel = resLabel,
        fps = exportFps,
        currentFrame = 0,
        totalFrames = outputFrameCount,
        progress = 0f,
        canPauseResume = settings.format != ExportFormat.PNG,
        stageMessage = "Preparing ${settings.format.displayLabel} ($resLabel @ ${exportFps}fps)...",
      )

    val safeProjectName = sanitizeName(project.projectName)
    val timestamp = startClockMs / 1000L
    val finalFileName =
      if (settings.format == ExportFormat.PNG) {
        "${safeProjectName}_f${currentFrame}_${targetW}x${targetH}_${timestamp}.png"
      } else {
        "${safeProjectName}_${targetW}x${targetH}_${exportFps}fps_${timestamp}.${settings.format.extension}"
      }

    val exportsDir = historyStore.getExportsDirectory()
    val tmpDir = historyStore.getTempDirectory()
    val tmpFile = File(tmpDir, "${finalFileName}.${jobId.take(8)}.tmp")
    val finalFile = File(exportsDir, finalFileName)

    var reusableBitmap: Bitmap? = null
    var mp4Session: Mp4EncodingSession? = null
    var zipOut: ZipOutputStream? = null

    try {
      ensureMemoryBudget(width = targetW, height = targetH, isMp4 = settings.format == ExportFormat.MP4)
      reusableBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
      val reusableCanvas = Canvas(reusableBitmap)

      // Pre-decode referenced audio buffers once if MP4 + includeAudio
      val audioBuffers: Map<String, AudioPcmBuffer> =
        if (settings.format == ExportFormat.MP4 && settings.includeAudio && project.audioTracks.isNotEmpty()) {
          decodeProjectAudioBuffers(project, assetsDirectory)
        } else {
          emptyMap()
        }
      val hasActualAudio =
        settings.format == ExportFormat.MP4 &&
          settings.includeAudio &&
          audioBuffers.isNotEmpty() &&
          project.audioTracks.any { track ->
            track.isVisible && !track.isMuted &&
              AudioMixerEngine.resolveEffectiveClips(track, projectFps).any { clip ->
                !clip.isMuted && audioBuffers.containsKey(clip.assetId)
              }
          }

      when (settings.format) {
        ExportFormat.PNG -> {
          coroutineContext.ensureActive()
          val frameToRender = currentFrame.coerceIn(1, maxFrames)
          val frameTimeMs = ((frameToRender - 1).toLong() * 1000L) / projectFps.toLong()
          renderer.renderFrameIntoBitmap(
            targetBitmap = reusableBitmap,
            reusableCanvas = reusableCanvas,
            project = project,
            scene = scene,
            frameNumber = frameToRender,
            mode = RenderMode.FINAL_EXPORT,
            assetsDirectory = assetsDirectory,
            timelineTimeMsOverride = frameTimeMs,
            transparentBackgroundOverride = settings.transparentBackground,
          )
          FileOutputStream(tmpFile).use { stream ->
            reusableBitmap.compress(Bitmap.CompressFormat.PNG, settings.qualityPercent.coerceIn(50, 100), stream)
          }
          updateProgress(
            jobId = jobId,
            status = ExportJobStatus.MUXING,
            format = settings.format,
            resLabel = resLabel,
            fps = exportFps,
            frame = 1,
            totalFrames = 1,
            startClockMs = startClockMs,
            canPauseResume = false,
            stageMessage = "Finalizing PNG...",
          )
        }

        ExportFormat.GIF -> {
          val encoder =
            AnimatedGifEncoder(
              width = targetW,
              height = targetH,
              fps = exportFps,
              loopForever = settings.gifLoopForever,
              transparentBackground = settings.transparentBackground,
            )
          val delayCs = max(2, (100f / exportFps.toFloat()).roundToInt())
          encoder.start(tmpFile)
          try {
            for (idx in 0 until outputFrameCount) {
              coroutineContext.ensureActive()
              pauseGate.awaitIfPaused()
              renderResampledFrame(
                reusableBitmap = reusableBitmap,
                reusableCanvas = reusableCanvas,
                project = project,
                scene = scene,
                startFrame = startFrame,
                endFrame = endFrame,
                projectFps = projectFps,
                exportFps = exportFps,
                outputFrameIndex = idx,
                transparentBackground = settings.transparentBackground,
                assetsDirectory = assetsDirectory,
              )
              encoder.addFrame(reusableBitmap, delayCs)
              updateProgress(
                jobId = jobId,
                status = ExportJobStatus.RENDERING_VIDEO,
                format = settings.format,
                resLabel = resLabel,
                fps = exportFps,
                frame = idx + 1,
                totalFrames = outputFrameCount,
                startClockMs = startClockMs,
                canPauseResume = true,
                stageMessage = "Encoding GIF frame ${idx + 1}/$outputFrameCount...",
              )
            }
            encoder.finish()
          } catch (t: Throwable) {
            encoder.abort()
            throw t
          }
        }

        ExportFormat.PNG_SEQUENCE -> {
          zipOut = ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile), 64 * 1024))
          val compressionQuality = settings.qualityPercent.coerceIn(50, 100)
          for (idx in 0 until outputFrameCount) {
            coroutineContext.ensureActive()
            pauseGate.awaitIfPaused()
            renderResampledFrame(
              reusableBitmap = reusableBitmap,
              reusableCanvas = reusableCanvas,
              project = project,
              scene = scene,
              startFrame = startFrame,
              endFrame = endFrame,
              projectFps = projectFps,
              exportFps = exportFps,
              outputFrameIndex = idx,
              transparentBackground = settings.transparentBackground,
              assetsDirectory = assetsDirectory,
            )
            val entryName = String.format(Locale.US, "frame_%05d.png", idx + 1)
            zipOut.putNextEntry(ZipEntry(entryName))
            reusableBitmap.compress(Bitmap.CompressFormat.PNG, compressionQuality, zipOut)
            zipOut.closeEntry()

            updateProgress(
              jobId = jobId,
              status = ExportJobStatus.RENDERING_VIDEO,
              format = settings.format,
              resLabel = resLabel,
              fps = exportFps,
              frame = idx + 1,
              totalFrames = outputFrameCount,
              startClockMs = startClockMs,
              canPauseResume = true,
              stageMessage = "Compressing PNG ${idx + 1}/$outputFrameCount...",
            )
          }
          zipOut.flush()
          zipOut.close()
          zipOut = null
        }

        ExportFormat.MP4 -> {
          val encoderConfig =
            Mp4EncoderConfig(
              width = targetW,
              height = targetH,
              fps = exportFps,
              videoMimeType = settings.videoCodec.mimeType,
              videoBitrateBps = targetBitrateKbps * 1000,
              iFrameIntervalSec = 1,
              includeAudio = hasActualAudio,
              audioSampleRateHz = 44_100,
              audioChannelCount = 2,
              audioBitrateBps = settings.audioBitrateKbps.coerceIn(64, 320) * 1000,
            )
          mp4Session = mp4Backend.openSession(tmpFile, encoderConfig)

          for (idx in 0 until outputFrameCount) {
            coroutineContext.ensureActive()
            pauseGate.awaitIfPaused()
            renderResampledFrame(
              reusableBitmap = reusableBitmap,
              reusableCanvas = reusableCanvas,
              project = project,
              scene = scene,
              startFrame = startFrame,
              endFrame = endFrame,
              projectFps = projectFps,
              exportFps = exportFps,
              outputFrameIndex = idx,
              transparentBackground = false,
              assetsDirectory = assetsDirectory,
            )
            val ptsUs = (idx.toLong() * 1_000_000L) / exportFps.toLong()
            mp4Session.encodeVideoFrame(reusableBitmap, ptsUs)

            updateProgress(
              jobId = jobId,
              status = ExportJobStatus.RENDERING_VIDEO,
              format = settings.format,
              resLabel = resLabel,
              fps = exportFps,
              frame = idx + 1,
              totalFrames = outputFrameCount,
              startClockMs = startClockMs,
              canPauseResume = true,
              stageMessage = "Encoding video frame ${idx + 1}/$outputFrameCount...",
            )
          }

          if (hasActualAudio) {
            updateProgress(
              jobId = jobId,
              status = ExportJobStatus.ENCODING_AUDIO,
              format = settings.format,
              resLabel = resLabel,
              fps = exportFps,
              frame = outputFrameCount,
              totalFrames = outputFrameCount,
              startClockMs = startClockMs,
              canPauseResume = true,
              stageMessage = "Mixing & encoding AAC audio track...",
            )
            streamMixedAudioToMp4(
              session = mp4Session,
              project = project,
              audioBuffers = audioBuffers,
              startOffsetMs = ((startFrame - 1).toLong() * 1000L) / projectFps.toLong(),
              totalDurationMs = totalDurationMs,
              projectFps = projectFps,
            )
          }

          updateProgress(
            jobId = jobId,
            status = ExportJobStatus.MUXING,
            format = settings.format,
            resLabel = resLabel,
            fps = exportFps,
            frame = outputFrameCount,
            totalFrames = outputFrameCount,
            startClockMs = startClockMs,
            canPauseResume = false,
            stageMessage = "Finalizing MP4 container...",
          )
          mp4Session.finish()
          mp4Session = null
        }
      }

      // Free the large bitmap immediately before MediaStore file copy
      reusableBitmap.recycle()
      reusableBitmap = null

      coroutineContext.ensureActive()
      moveTempToFinal(tmpFile, finalFile)

      var galleryUri: String? = null
      var galleryMessage = "Saved in export vault"
      if (settings.saveToGallery) {
        updateProgress(
          jobId = jobId,
          status = ExportJobStatus.SAVING_TO_GALLERY,
          format = settings.format,
          resLabel = resLabel,
          fps = exportFps,
          frame = outputFrameCount,
          totalFrames = outputFrameCount,
          startClockMs = startClockMs,
          canPauseResume = false,
          stageMessage = "Publishing to MediaStore...",
        )
        val pubResult = mediaPublisher.publishToGallery(context, finalFile, finalFile.name, settings.format)
        galleryUri = pubResult.uriString
        galleryMessage = pubResult.message
      }

      val entry =
        ExportHistoryEntry(
          exportId = jobId,
          projectId = project.projectId,
          projectName = project.projectName,
          fileName = finalFile.name,
          filePath = finalFile.absolutePath,
          mediaStoreUri = galleryUri,
          format = settings.format,
          widthPx = targetW,
          heightPx = targetH,
          fps = exportFps,
          frameCount = outputFrameCount,
          durationMs = totalDurationMs,
          bitrateKbps = targetBitrateKbps,
          hasAudio = hasActualAudio,
          fileSizeBytes = finalFile.length(),
          createdAtMillis = System.currentTimeMillis(),
          statusMessage = galleryMessage,
        )
      historyStore.recordExport(entry)

      val elapsed = (System.currentTimeMillis() - startClockMs).coerceAtLeast(1L)
      _progressState.value =
        ExportProgressState(
          jobId = jobId,
          status = ExportJobStatus.COMPLETED,
          format = settings.format,
          resolutionLabel = resLabel,
          fps = exportFps,
          currentFrame = outputFrameCount,
          totalFrames = outputFrameCount,
          progress = 1f,
          elapsedMs = elapsed,
          estimatedRemainingMs = 0L,
          stageMessage = "Export complete (${formatBytes(finalFile.length())}) • $galleryMessage",
          isPaused = false,
          canPauseResume = false,
          outputFilePath = finalFile.absolutePath,
          mediaStoreUri = galleryUri,
          historyEntry = entry,
        )
    } catch (_: CancellationException) {
      runCatching { mp4Session?.abortAndCleanup() }
      runCatching { zipOut?.close() }
      if (tmpFile.exists()) runCatching { tmpFile.delete() }
      if (finalFile.exists() && finalFile.length() == 0L) runCatching { finalFile.delete() }
      _progressState.value =
        ExportProgressState(
          jobId = jobId,
          status = ExportJobStatus.CANCELLED,
          format = settings.format,
          resolutionLabel = resLabel,
          fps = exportFps,
          stageMessage = "Export cancelled and temporary files cleaned up.",
        )
    } catch (e: OutOfMemoryError) {
      runCatching { mp4Session?.abortAndCleanup() }
      runCatching { zipOut?.close() }
      if (tmpFile.exists()) runCatching { tmpFile.delete() }
      System.gc()
      _progressState.value =
        ExportProgressState(
          jobId = jobId,
          status = ExportJobStatus.FAILED,
          format = settings.format,
          resolutionLabel = resLabel,
          fps = exportFps,
          errorMessage = "Insufficient heap memory for ${resLabel} export. Try 1080p or 720p.",
          stageMessage = "Out of memory during ${resLabel} render.",
        )
    } catch (t: Throwable) {
      runCatching { mp4Session?.abortAndCleanup() }
      runCatching { zipOut?.close() }
      if (tmpFile.exists()) runCatching { tmpFile.delete() }
      val msg = t.message?.takeIf { it.isNotBlank() } ?: "Unexpected export failure"
      _progressState.value =
        ExportProgressState(
          jobId = jobId,
          status = ExportJobStatus.FAILED,
          format = settings.format,
          resolutionLabel = resLabel,
          fps = exportFps,
          errorMessage = msg,
          stageMessage = "Export failed: $msg",
        )
    } finally {
      pauseGate.reset()
      runCatching { zipOut?.close() }
      reusableBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
      if (tmpFile.exists()) runCatching { tmpFile.delete() }
    }
  }

  private fun renderResampledFrame(
    reusableBitmap: Bitmap,
    reusableCanvas: Canvas,
    project: AnimationProject,
    scene: com.akstudio.animate.core.model.Scene,
    startFrame: Int,
    endFrame: Int,
    projectFps: Int,
    exportFps: Int,
    outputFrameIndex: Int,
    transparentBackground: Boolean,
    assetsDirectory: File?,
  ) {
    val startOffsetMs = ((startFrame - 1).toLong() * 1000L) / projectFps.toLong()
    val timelineTimeMs = startOffsetMs + (outputFrameIndex.toLong() * 1000L) / exportFps.toLong()
    val sourceFrame =
      (startFrame + ((outputFrameIndex.toDouble() * projectFps.toDouble()) / exportFps.toDouble()).toInt())
        .coerceIn(startFrame, endFrame)
    val movieClipTick = max(1, ((outputFrameIndex.toDouble() * projectFps.toDouble()) / exportFps.toDouble()).toInt() + 1)

    renderer.renderFrameIntoBitmap(
      targetBitmap = reusableBitmap,
      reusableCanvas = reusableCanvas,
      project = project,
      scene = scene,
      frameNumber = sourceFrame,
      mode = RenderMode.FINAL_EXPORT,
      assetsDirectory = assetsDirectory,
      movieClipTick = movieClipTick,
      timelineTimeMsOverride = timelineTimeMs,
      transparentBackgroundOverride = transparentBackground,
    )
  }

  private fun decodeProjectAudioBuffers(
    project: AnimationProject,
    assetsDirectory: File?,
  ): Map<String, AudioPcmBuffer> {
    if (assetsDirectory == null) return emptyMap()
    val referencedAssetIds =
      project.audioTracks
        .filter { it.isVisible && !it.isMuted }
        .flatMap { track ->
          AudioMixerEngine.resolveEffectiveClips(track, project.fps.coerceAtLeast(1)).map { it.assetId }
        }
        .toSet()
    if (referencedAssetIds.isEmpty()) return emptyMap()

    val assetsById = project.assets.associateBy { it.assetId }
    val buffers = HashMap<String, AudioPcmBuffer>()
    for (assetId in referencedAssetIds) {
      val asset = assetsById[assetId] ?: continue
      val file = File(assetsDirectory, asset.relativePath)
      val decoded = audioDecoder.decodeFileBlocking(file)
      if (decoded.status == AudioDecodeStatus.OK && decoded.buffer != null) {
        buffers[assetId] = decoded.buffer!!
      }
    }
    return buffers
  }

  private suspend fun streamMixedAudioToMp4(
    session: Mp4EncodingSession,
    project: AnimationProject,
    audioBuffers: Map<String, AudioPcmBuffer>,
    startOffsetMs: Long,
    totalDurationMs: Long,
    projectFps: Int,
  ) {
    val sampleRateHz = 44_100
    val windowDurationMs = 250L
    val targetTotalFrames = ((totalDurationMs.coerceAtLeast(1L) * sampleRateHz.toLong()) / 1000L).toInt().coerceAtLeast(1)
    var framesWritten = 0
    var cursorOffsetMs = 0L

    while (cursorOffsetMs < totalDurationMs && framesWritten < targetTotalFrames) {
      coroutineContext.ensureActive()
      pauseGate.awaitIfPaused()
      val remainingMs = (totalDurationMs - cursorOffsetMs).coerceAtMost(windowDurationMs)
      val window =
        AudioMixerEngine.mixWindow(
          tracks = project.audioTracks,
          mixerSettings = project.audioMixer,
          buffersByAssetId = audioBuffers,
          windowStartMs = startOffsetMs + cursorOffsetMs,
          windowDurationMs = remainingMs,
          outputSampleRateHz = sampleRateHz,
          fps = projectFps,
        )
      val mixedFrames = window.interleavedStereo.size / 2
      val framesToEmit = min(mixedFrames, targetTotalFrames - framesWritten)
      if (framesToEmit > 0) {
        val pcm16 = ShortArray(framesToEmit * 2)
        for (i in 0 until pcm16.size) {
          val clamped = window.interleavedStereo[i].coerceIn(-1f, 1f)
          pcm16[i] = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        val ptsUs = (framesWritten.toLong() * 1_000_000L) / sampleRateHz.toLong()
        session.encodeAudioPcm16(pcm16, framesToEmit, ptsUs)
        framesWritten += framesToEmit
      }
      cursorOffsetMs += remainingMs
    }
  }

  private fun ensureMemoryBudget(
    width: Int,
    height: Int,
    isMp4: Boolean,
  ) {
    val bitmapBytes = width.toLong() * height.toLong() * 4L
    val yuvBytes = if (isMp4) (width.toLong() * height.toLong() * 3L) / 2L else 0L
    val requiredBytes = bitmapBytes + yuvBytes + 4L * 1024L * 1024L
    val rt = Runtime.getRuntime()
    val freeHeadroom = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
    if (freeHeadroom < requiredBytes) {
      System.gc()
      val afterGcHeadroom = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
      if (afterGcHeadroom < bitmapBytes) {
        throw OutOfMemoryError("Need ${bitmapBytes / (1024 * 1024)}MB for ${width}x${height} frame")
      }
    }
  }

  private fun updateProgress(
    jobId: String,
    status: ExportJobStatus,
    format: ExportFormat,
    resLabel: String,
    fps: Int,
    frame: Int,
    totalFrames: Int,
    startClockMs: Long,
    canPauseResume: Boolean,
    stageMessage: String,
  ) {
    val now = System.currentTimeMillis()
    val elapsedMs = (now - startClockMs).coerceAtLeast(1L)
    val fraction = if (totalFrames <= 0) 0f else (frame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
    val etaMs =
      if (frame in 1 until totalFrames) {
        val perFrame = elapsedMs.toDouble() / frame.toDouble()
        ((totalFrames - frame) * perFrame).toLong().coerceAtLeast(0L)
      } else {
        0L
      }
    val effectiveStatus = if (pauseGate.isPaused) ExportJobStatus.PAUSED else status
    val effectiveMessage =
      if (pauseGate.isPaused) "Export paused at frame $frame/$totalFrames." else stageMessage
    _progressState.value =
      ExportProgressState(
        jobId = jobId,
        status = effectiveStatus,
        format = format,
        resolutionLabel = resLabel,
        fps = fps,
        currentFrame = frame,
        totalFrames = totalFrames,
        progress = fraction,
        elapsedMs = elapsedMs,
        estimatedRemainingMs = etaMs,
        stageMessage = effectiveMessage,
        isPaused = pauseGate.isPaused,
        canPauseResume = canPauseResume,
      )
  }

  private fun moveTempToFinal(tmpFile: File, finalFile: File) {
    finalFile.parentFile?.mkdirs()
    if (finalFile.exists()) finalFile.delete()
    if (!tmpFile.renameTo(finalFile)) {
      tmpFile.copyTo(finalFile, overwrite = true)
      tmpFile.delete()
    }
  }

  private fun sanitizeName(name: String): String =
    name.trim().ifBlank { "AK_Animation" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")

  private fun formatBytes(bytes: Long): String =
    when {
      bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
      bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
      else -> "$bytes B"
    }
}
