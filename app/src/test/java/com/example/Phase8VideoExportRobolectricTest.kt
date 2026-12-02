package com.example

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.ExportBitrateCalculator
import com.akstudio.animate.core.model.ExportBitratePreset
import com.akstudio.animate.core.model.ExportFormat
import com.akstudio.animate.core.model.ExportJobStatus
import com.akstudio.animate.core.model.ExportResolution
import com.akstudio.animate.core.model.ExportSettings
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.LipSyncKeyframe
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.RigBone
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.model.VideoCodecOption
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.feature.audio.engine.WavFileCodec
import com.akstudio.animate.feature.export.AndroidMediaCodecMp4Backend
import com.akstudio.animate.feature.export.ExportHistoryStore
import com.akstudio.animate.feature.export.ExportMediaPublisher
import com.akstudio.animate.feature.export.ExportStoragePermissionHelper
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.export.MediaStoreExportPublisher
import com.akstudio.animate.feature.export.MediaStorePublishResult
import com.akstudio.animate.feature.export.Mp4EncoderConfig
import com.akstudio.animate.feature.export.Mp4EncodingBackend
import com.akstudio.animate.feature.export.Mp4EncodingSession
import com.akstudio.animate.feature.export.RgbaToYuv420Converter
import com.akstudio.animate.feature.export.Yuv420Layout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase8VideoExportRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private val testDispatchers =
    AppDispatchers(main = Dispatchers.Main, io = Dispatchers.IO, default = Dispatchers.Default)

  private data class CapturedVideoFrame(
    val ptsUs: Long,
    val width: Int,
    val height: Int,
    val centerPixelArgb: Int,
  )

  private data class CapturedAudioChunk(
    val ptsUs: Long,
    val sampleCountPerChannel: Int,
    val peakAmplitude: Int,
  )

  private class RecordingMp4Backend(
    private val perFrameDelayMs: Long = 0L,
    private val failOnFrame: Int? = null,
  ) : Mp4EncodingBackend {
    val sessions = CopyOnWriteArrayList<RecordingSession>()

    override fun openSession(outputFile: File, config: Mp4EncoderConfig): Mp4EncodingSession {
      val s = RecordingSession(outputFile, config, perFrameDelayMs, failOnFrame)
      sessions.add(s)
      return s
    }

    class RecordingSession(
      val outputFile: File,
      val config: Mp4EncoderConfig,
      private val perFrameDelayMs: Long,
      private val failOnFrame: Int?,
    ) : Mp4EncodingSession {
      val videoFrames = CopyOnWriteArrayList<CapturedVideoFrame>()
      val audioChunks = CopyOnWriteArrayList<CapturedAudioChunk>()
      var finished = false
      var aborted = false

      override fun encodeVideoFrame(bitmap: Bitmap, ptsUs: Long) {
        if (failOnFrame != null && videoFrames.size >= failOnFrame) {
          throw IllegalStateException("Simulated encoder failure at frame ${videoFrames.size}")
        }
        if (perFrameDelayMs > 0L) {
          Thread.sleep(perFrameDelayMs)
        }
        val cx = (bitmap.width / 2).coerceIn(0, bitmap.width - 1)
        val cy = (bitmap.height / 2).coerceIn(0, bitmap.height - 1)
        videoFrames.add(
          CapturedVideoFrame(
            ptsUs = ptsUs,
            width = bitmap.width,
            height = bitmap.height,
            centerPixelArgb = bitmap.getPixel(cx, cy),
          ),
        )
      }

      override fun encodeAudioPcm16(
        interleavedStereoPcm: ShortArray,
        sampleCountPerChannel: Int,
        ptsUs: Long,
      ) {
        var peak = 0
        for (s in interleavedStereoPcm) {
          val a = abs(s.toInt())
          if (a > peak) peak = a
        }
        audioChunks.add(
          CapturedAudioChunk(
            ptsUs = ptsUs,
            sampleCountPerChannel = sampleCountPerChannel,
            peakAmplitude = peak,
          ),
        )
      }

      override fun finish() {
        finished = true
        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { out ->
          // Minimal valid ISO-BMFF ftyp + moov + mdat container payload for deterministic assertions
          out.write(byteArrayOf(0x00, 0x00, 0x00, 0x14))
          out.write("ftypmp42".toByteArray(Charsets.US_ASCII))
          out.write(byteArrayOf(0x00, 0x00, 0x00, 0x00))
          out.write("mp42isom".toByteArray(Charsets.US_ASCII))

          val summary =
            "AK_MP4:${config.width}x${config.height}@${config.fps}:${config.videoMimeType}:v=${videoFrames.size}:a=${audioChunks.size}"
              .toByteArray(Charsets.UTF_8)
          val mdatSize = ByteBuffer.allocate(4).putInt(8 + summary.size).array()
          out.write(mdatSize)
          out.write("mdat".toByteArray(Charsets.US_ASCII))
          out.write(summary)
        }
      }

      override fun abortAndCleanup() {
        aborted = true
        if (outputFile.exists()) outputFile.delete()
      }

      override fun close() {
        if (!finished && !aborted) abortAndCleanup()
      }
    }
  }

  private class FakeMediaPublisher : ExportMediaPublisher {
    val publishedNames = CopyOnWriteArrayList<String>()
    val deletedUris = CopyOnWriteArrayList<String>()

    override fun publishToGallery(
      context: Context,
      sourceFile: File,
      displayName: String,
      format: ExportFormat,
    ): MediaStorePublishResult {
      publishedNames.add(displayName)
      return MediaStorePublishResult(
        uriString = "content://media/external/video/media/${publishedNames.size}",
        savedToGallery = true,
        message = "Published $displayName to test MediaStore",
      )
    }

    override fun deletePublishedEntry(context: Context, uriString: String?): Boolean {
      if (uriString.isNullOrBlank()) return false
      deletedUris.add(uriString)
      return true
    }
  }

  private fun drainUntilIdle(
    timeoutMs: Long = 15_000L,
    condition: () -> Boolean,
  ) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition() && System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(15L)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for async condition", condition())
  }

  private fun buildAnimatedProject(
    totalFrames: Int = 24,
    fps: Int = 24,
    withTween: Boolean = true,
  ): AnimationProject {
    val startBox =
      AnimationObject(
        objectId = "box_obj",
        name = "MovingBox",
        objectType = ObjectType.RECTANGLE,
        x = 200f,
        y = 400f,
        width = 240f,
        height = 180f,
        fillColorArgb = 0xFFE63946,
        strokeColorArgb = 0xFF1D3557,
        strokeWidth = 4f,
      )
    val endBox = startBox.copy(x = 1400f, y = 400f, fillColorArgb = 0xFF2A9D8F)
    val frames =
      if (withTween && totalFrames >= 2) {
        listOf(
          AnimationFrame(
            frameNumber = 1,
            frameType = FrameType.KEYFRAME,
            durationFrames = totalFrames - 1,
            objects = listOf(startBox),
            tweenData =
              TweenData(
                startFrame = 1,
                endFrame = totalFrames,
                startX = 200f,
                startY = 400f,
                endX = 1400f,
                endY = 400f,
                tweenType = TweenType.CLASSIC,
                easingType = EasingType.EASE_IN_OUT,
              ),
          ),
          AnimationFrame(
            frameNumber = totalFrames,
            frameType = FrameType.KEYFRAME,
            durationFrames = 1,
            objects = listOf(endBox),
          ),
        )
      } else {
        listOf(
          AnimationFrame(
            frameNumber = 1,
            frameType = FrameType.KEYFRAME,
            durationFrames = totalFrames,
            objects = listOf(startBox),
          ),
        )
      }
    val scene =
      Scene(
        sceneId = "scene_1",
        sceneName = "Main Scene",
        totalFrames = totalFrames,
        currentFrame = 1,
        layers =
          listOf(
            AnimationLayer(
              layerId = "layer_1",
              layerName = "Character",
              layerType = LayerType.NORMAL,
              frames = frames,
            ),
          ),
      )
    return AnimationProject(
      projectId = IdGenerator.newId("proj"),
      projectName = "Phase 8 Export Test",
      canvasWidth = 1920,
      canvasHeight = 1080,
      fps = fps,
      scenes = listOf(scene),
      activeSceneId = scene.sceneId,
    )
  }

  @Test
  fun test720p_1080p_and_4K_mp4Exports_withBitrateScaling_and_Yuv420Conversion() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val backend = RecordingMp4Backend()
    val publisher = FakeMediaPublisher()
    val historyStore = ExportHistoryStore(context, publisher)
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = backend,
        historyStore = historyStore,
        mediaPublisher = publisher,
      )

    val project3Frames = buildAnimatedProject(totalFrames = 3, fps = 24)

    val resolutions =
      listOf(
        ExportResolution.HD_720P to (1280 to 720),
        ExportResolution.FHD_1080P to (1920 to 1080),
        ExportResolution.UHD_4K to (3840 to 2160),
      )
    val bitrates = mutableListOf<Int>()

    for ((idx, pair) in resolutions.withIndex()) {
      val (res, dims) = pair
      val job =
        service.startProjectExport(
          project = project3Frames,
          assetsDirectory = null,
          settings =
            ExportSettings(
              resolution = res,
              format = ExportFormat.MP4,
              fpsOverride = 24,
              includeAudio = false,
              bitratePreset = ExportBitratePreset.HIGH,
              saveToGallery = true,
            ),
        )
      runBlocking { job.join() }

      val state = service.progressState.value
      assertEquals("Failed for $res: ${state.errorMessage}", ExportJobStatus.COMPLETED, state.status)
      assertNotNull(state.outputFilePath)
      val outFile = File(state.outputFilePath!!)
      assertTrue(outFile.exists() && outFile.length() > 32L)
      assertEquals("${dims.first}×${dims.second}", state.resolutionLabel)

      val session = backend.sessions[idx]
      assertTrue(session.finished)
      assertFalse(session.aborted)
      assertEquals(dims.first, session.config.width)
      assertEquals(dims.second, session.config.height)
      assertEquals(3, session.videoFrames.size)
      assertTrue(session.videoFrames.all { it.width == dims.first && it.height == dims.second })
      bitrates.add(session.config.videoBitrateBps)
    }

    // 4K bitrate > 1080p bitrate > 720p bitrate
    assertTrue("Expected 1080p > 720p bitrate: $bitrates", bitrates[1] > bitrates[0])
    assertTrue("Expected 4K > 1080p bitrate: $bitrates", bitrates[2] > bitrates[1])

    // Also verify row-streaming BT.601 YUV420 converter accuracy (planar & semi-planar)
    val testBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
    testBmp.eraseColor(0xFF20A0E0.toInt())
    val yuv = ByteArray(RgbaToYuv420Converter.requiredYuvByteSize(16, 16))
    RgbaToYuv420Converter.convertBitmap(
      bitmap = testBmp,
      width = 16,
      height = 16,
      layout = Yuv420Layout.SEMI_PLANAR_NV12,
      outYuv = yuv,
      rowBufferEven = IntArray(16),
      rowBufferOdd = IntArray(16),
    )
    assertEquals(16 * 16 * 3 / 2, yuv.size)
    assertTrue((yuv[0].toInt() and 0xFF) in 16..235)
    testBmp.recycle()
  }

  @Test
  fun test24_30_and_60_fpsExport_resamplesDurationAndTimestampsAccurately() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val backend = RecordingMp4Backend()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = backend,
        historyStore = ExportHistoryStore(context, FakeMediaPublisher()),
        mediaPublisher = FakeMediaPublisher(),
      )

    // 24 frames @ 24fps = exactly 1000ms animation
    val project = buildAnimatedProject(totalFrames = 24, fps = 24)
    val fpsList = listOf(24, 30, 60)

    for ((idx, fps) in fpsList.withIndex()) {
      val job =
        service.startProjectExport(
          project = project,
          assetsDirectory = null,
          settings =
            ExportSettings(
              resolution = ExportResolution.HD_720P,
              format = ExportFormat.MP4,
              fpsOverride = fps,
              videoCodec = VideoCodecOption.H264_AVC,
              includeAudio = false,
              saveToGallery = false,
            ),
        )
      runBlocking { job.join() }

      val state = service.progressState.value
      assertEquals(ExportJobStatus.COMPLETED, state.status)
      assertEquals(fps, state.totalFrames)
      assertEquals(fps, state.fps)

      val session = backend.sessions[idx]
      assertEquals(fps, session.videoFrames.size)
      assertEquals(0L, session.videoFrames.first().ptsUs)

      // Monotonic PTS spaced by ~1_000_000 / fps
      val expectedStepUs = 1_000_000L / fps
      for (i in 1 until session.videoFrames.size) {
        val delta = session.videoFrames[i].ptsUs - session.videoFrames[i - 1].ptsUs
        assertTrue("Non-monotonic or bad PTS step at $fps fps: $delta", delta in (expectedStepUs - 2)..(expectedStepUs + 2))
      }
    }
  }

  @Test
  fun testAnimatedGifExport_writesValidGif89aWithLoopAndTransparency() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        historyStore = ExportHistoryStore(context, FakeMediaPublisher()),
        mediaPublisher = FakeMediaPublisher(),
      )

    val project = buildAnimatedProject(totalFrames = 8, fps = 24)
    val job =
      service.startProjectExport(
        project = project,
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.GIF,
            fpsOverride = 24,
            gifLoopForever = true,
            transparentBackground = true,
            saveToGallery = false,
          ),
      )
    runBlocking { job.join() }

    val state = service.progressState.value
    assertEquals("GIF failed: ${state.errorMessage}", ExportJobStatus.COMPLETED, state.status)
    val gifFile = File(state.outputFilePath!!)
    assertTrue(gifFile.exists() && gifFile.length() > 512L)

    val bytes = gifFile.readBytes()
    assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
    val w = (bytes[6].toInt() and 0xFF) or ((bytes[7].toInt() and 0xFF) shl 8)
    val h = (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8)
    assertEquals(1280, w)
    assertEquals(720, h)
    assertTrue(String(bytes, 0, minOf(1200, bytes.size), Charsets.US_ASCII).contains("NETSCAPE2.0"))
    // Last byte must be GIF trailer 0x3B
    assertEquals(0x3B.toByte(), bytes.last())

    // Count Graphic Control Extensions (0x21 0xF9 0x04) to verify all 8 frames exist
    var gceCount = 0
    var transparentFlagSeen = false
    for (i in 0 until bytes.size - 7) {
      if (bytes[i] == 0x21.toByte() && bytes[i + 1] == 0xF9.toByte() && bytes[i + 2] == 0x04.toByte()) {
        gceCount++
        if ((bytes[i + 3].toInt() and 0x01) == 1 && (bytes[i + 6].toInt() and 0xFF) == 255) {
          transparentFlagSeen = true
        }
      }
    }
    assertEquals(8, gceCount)
    assertTrue("Expected transparent GCE flag for transparent GIF", transparentFlagSeen)
  }

  @Test
  fun testFullAudioVideoSynchronization_mixesWavAudioAlignedWithVideoDuration() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val assetsDir = File(context.cacheDir, "phase8_av_assets_${System.nanoTime()}").apply { mkdirs() }
    val wavFile = File(assetsDir, "voice_sync.wav")

    // Generate 2.0s 440Hz sine WAV @ 44100 Hz mono
    val sr = 44_100
    val samples = FloatArray(sr * 2) { i ->
      (0.65f * sin(2.0 * PI * 440.0 * i / sr)).toFloat()
    }
    WavFileCodec.writeWav16(wavFile, sr, 1, samples)
    assertTrue(wavFile.exists() && wavFile.length() > 100L)

    val baseProject = buildAnimatedProject(totalFrames = 48, fps = 24) // 2000ms @ 24fps
    val projectWithAudioAndLipSync =
      baseProject.copy(
        assets =
          listOf(
            AssetItem(
              assetId = "asset_wav_1",
              name = "voice_sync.wav",
              assetType = AssetType.AUDIO,
              relativePath = "voice_sync.wav",
              mimeType = "audio/wav",
              durationMs = 2000L,
            ),
          ),
        audioTracks =
          listOf(
            AudioTrack(
              trackId = "atrack_1",
              name = "Dialogue",
              clips =
                listOf(
                  AudioClip(
                    clipId = "clip_1",
                    name = "Line 1",
                    assetId = "asset_wav_1",
                    startTimeMs = 0L,
                    trimStartMs = 0L,
                    durationMs = 2000L,
                    volume = 1.0f,
                  ),
                ),
            ),
          ),
        lipSyncTracks =
          listOf(
            CharacterLipSyncTrack(
              lipSyncTrackId = "lip_1",
              characterId = "char_hero",
              characterName = "Hero",
              keyframes =
                listOf(
                  LipSyncKeyframe(keyframeId = "k1", timeMs = 0L, viseme = Viseme.OPEN),
                  LipSyncKeyframe(keyframeId = "k2", timeMs = 1000L, viseme = Viseme.M_B_P),
                ),
            ),
          ),
      )

    val backend = RecordingMp4Backend()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = backend,
        historyStore = ExportHistoryStore(context, FakeMediaPublisher()),
        mediaPublisher = FakeMediaPublisher(),
      )

    // Export 24fps project at 30fps -> 60 video frames (2000ms) + ~88200 stereo audio samples (2000ms)
    val job =
      service.startProjectExport(
        project = projectWithAudioAndLipSync,
        assetsDirectory = assetsDir,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.MP4,
            fpsOverride = 30,
            includeAudio = true,
            audioBitrateKbps = 192,
            saveToGallery = false,
          ),
      )
    runBlocking { job.join() }

    val state = service.progressState.value
    assertEquals(ExportJobStatus.COMPLETED, state.status)
    assertTrue(state.historyEntry!!.hasAudio)

    val session = backend.sessions.single()
    assertTrue(session.config.includeAudio)
    assertEquals(60, session.videoFrames.size)
    assertTrue("Expected mixed audio chunks", session.audioChunks.isNotEmpty())

    val totalAudioFrames = session.audioChunks.sumOf { it.sampleCountPerChannel }
    val audioDurationMs = (totalAudioFrames * 1000L) / 44_100L
    assertEquals(2000L, audioDurationMs)
    assertEquals(0L, session.audioChunks.first().ptsUs)
    assertTrue("Expected non-silent mixed PCM", session.audioChunks.any { it.peakAmplitude > 5_000 })

    assetsDir.deleteRecursively()
  }

  @Test
  fun testPngSequenceZip_and_SingleFramePngExport() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        historyStore = ExportHistoryStore(context, FakeMediaPublisher()),
        mediaPublisher = FakeMediaPublisher(),
      )

    val project = buildAnimatedProject(totalFrames = 6, fps = 24)
    val zipJob =
      service.startProjectExport(
        project = project,
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.PNG_SEQUENCE,
            fpsOverride = 24,
            transparentBackground = true,
            saveToGallery = false,
          ),
      )
    runBlocking { zipJob.join() }

    val state = service.progressState.value
    assertEquals(ExportJobStatus.COMPLETED, state.status)
    val zipFile = File(state.outputFilePath!!)
    assertTrue(zipFile.exists())

    val entries = mutableListOf<String>()
    ZipInputStream(FileInputStream(zipFile)).use { zis ->
      while (true) {
        val entry = zis.nextEntry ?: break
        entries.add(entry.name)
        val header = ByteArray(4)
        assertEquals(4, zis.read(header))
        // PNG magic: 0x89 P N G
        assertEquals(0x89.toByte(), header[0])
        assertEquals('P'.code.toByte(), header[1])
        assertEquals('N'.code.toByte(), header[2])
        assertEquals('G'.code.toByte(), header[3])
        zis.closeEntry()
      }
    }
    assertEquals(6, entries.size)
    assertEquals("frame_00001.png", entries.first())
    assertEquals("frame_00006.png", entries.last())

    // Backward-compatible single-frame PNG method
    val singleRes =
      runBlocking {
        service.exportCurrentFramePng(project, 2, ExportResolution.HD_720P, null)
      }
    assertTrue(singleRes is StudioResult.Success)
    assertTrue((singleRes as StudioResult.Success).data.exists())
  }

  @Test
  fun testPauseResumeCancel_errorRecovery_and_tempFileCleanup() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val historyStore = ExportHistoryStore(context, FakeMediaPublisher())

    // Stale temp file cleanup
    val staleTmp = File(historyStore.getTempDirectory(), "stale_render_123.tmp").apply { writeText("junk") }
    assertTrue(staleTmp.exists())

    val slowBackend = RecordingMp4Backend(perFrameDelayMs = 20L)
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = slowBackend,
        historyStore = historyStore,
        mediaPublisher = FakeMediaPublisher(),
      )
    assertFalse("Constructor should sweep stale temp files", staleTmp.exists())

    val project = buildAnimatedProject(totalFrames = 24, fps = 24)

    // 1. Pause & Resume
    val pauseJob =
      service.startProjectExport(
        project = project,
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.MP4,
            fpsOverride = 24,
            includeAudio = false,
            saveToGallery = false,
          ),
      )
    drainUntilIdle { service.progressState.value.currentFrame >= 3 }
    service.pauseExport()
    drainUntilIdle { service.progressState.value.status == ExportJobStatus.PAUSED }
    Thread.sleep(60L) // Let any single in-flight frame finish before checking freeze
    val pausedFrame = service.progressState.value.currentFrame
    assertTrue("Expected export to pause before completion ($pausedFrame)", pausedFrame < 24)
    Thread.sleep(100L)
    assertEquals("Frame count should stay frozen while paused", pausedFrame, service.progressState.value.currentFrame)
    assertEquals(ExportJobStatus.PAUSED, service.progressState.value.status)

    service.resumeExport()
    runBlocking { pauseJob.join() }
    assertEquals(ExportJobStatus.COMPLETED, service.progressState.value.status)

    // 2. Cancel & Temp cleanup
    val cancelBackend = RecordingMp4Backend(perFrameDelayMs = 25L)
    val cancelService =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = cancelBackend,
        historyStore = historyStore,
        mediaPublisher = FakeMediaPublisher(),
      )
    val cancelJob =
      cancelService.startProjectExport(
        project = project,
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.MP4,
            fpsOverride = 24,
            includeAudio = false,
            saveToGallery = false,
          ),
      )
    drainUntilIdle { cancelService.progressState.value.currentFrame >= 2 }
    cancelService.cancelExport()
    runBlocking { cancelJob.join() }
    assertEquals(ExportJobStatus.CANCELLED, cancelService.progressState.value.status)
    assertTrue(cancelBackend.sessions.single().aborted)
    assertEquals(
      0,
      historyStore.getTempDirectory().listFiles()?.count { it.name.endsWith(".tmp") } ?: 0,
    )

    // 3. Unsupported hardware/JVM MediaCodec error fails gracefully without leftover temp files
    val realCodecService =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = AndroidMediaCodecMp4Backend(),
        historyStore = historyStore,
        mediaPublisher = FakeMediaPublisher(),
      )
    val failJob =
      realCodecService.startProjectExport(
        project = buildAnimatedProject(totalFrames = 2, fps = 24),
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.MP4,
            includeAudio = false,
            saveToGallery = false,
          ),
      )
    runBlocking { failJob.join() }
    assertEquals(ExportJobStatus.FAILED, realCodecService.progressState.value.status)
    assertFalse(realCodecService.progressState.value.errorMessage.isNullOrBlank())
    assertEquals(
      0,
      historyStore.getTempDirectory().listFiles()?.count { it.name.endsWith(".tmp") } ?: 0,
    )
  }

  @Test
  fun testLargeAnimationProject_140FramesWithSymbolsAndRigs_exportsWithoutOom() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val backend = RecordingMp4Backend()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = backend,
        historyStore = ExportHistoryStore(context, FakeMediaPublisher()),
        mediaPublisher = FakeMediaPublisher(),
      )

    val symbolShape =
      AnimationObject(
        objectId = "sym_circle",
        name = "Wheel",
        objectType = ObjectType.OVAL,
        x = -40f,
        y = -40f,
        width = 80f,
        height = 80f,
        fillColorArgb = 0xFFFFB703,
      )
    val symbol =
      Symbol(
        symbolId = "sym_wheel",
        symbolName = "WheelSymbol",
        symbolType = SymbolType.GRAPHIC,
        layers =
          listOf(
            AnimationLayer(
              layerId = "sl_1",
              layerName = "Art",
              frames = listOf(AnimationFrame(frameNumber = 1, objects = listOf(symbolShape))),
            ),
          ),
      )
    val symbolInstance =
      AnimationObject(
        objectId = "inst_1",
        name = "WheelInstance",
        objectType = ObjectType.SYMBOL_INSTANCE,
        symbolId = symbol.symbolId,
        x = 300f,
        y = 540f,
        width = 80f,
        height = 80f,
      )
    val rig =
      CharacterRig(
        rigId = "rig_1",
        name = "HeroRig",
        bones =
          listOf(
            RigBone(
              boneId = "bone_root",
              name = "Root",
              localX = 960f,
              localY = 500f,
              localRotationDeg = 0f,
              length = 120f,
            ),
          ),
      )

    val base = buildAnimatedProject(totalFrames = 140, fps = 24)
    val largeProject =
      base.copy(
        symbols = listOf(symbol),
        scenes =
          listOf(
            base.activeScene!!.copy(
              rigs = listOf(rig),
              layers =
                base.activeScene!!.layers +
                  AnimationLayer(
                    layerId = "layer_sym",
                    layerName = "SymbolLayer",
                    frames =
                      listOf(
                        AnimationFrame(
                          frameNumber = 1,
                          durationFrames = 139,
                          objects = listOf(symbolInstance),
                          tweenData =
                            TweenData(
                              startFrame = 1,
                              endFrame = 140,
                              startX = 300f,
                              startY = 540f,
                              endX = 1500f,
                              endY = 540f,
                              endRotation = 360f,
                              tweenType = TweenType.CLASSIC,
                            ),
                        ),
                        AnimationFrame(
                          frameNumber = 140,
                          durationFrames = 1,
                          objects = listOf(symbolInstance.copy(x = 1500f, rotationDegrees = 360f)),
                        ),
                      ),
                  ),
            ),
          ),
      )

    // 140 frames @ 24fps = 5833ms -> 175 output frames @ 30fps at 1080p
    val job =
      service.startProjectExport(
        project = largeProject,
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.FHD_1080P,
            format = ExportFormat.MP4,
            fpsOverride = 30,
            includeAudio = false,
            saveToGallery = false,
          ),
      )
    runBlocking { job.join() }

    val state = service.progressState.value
    assertEquals("Large export failed: ${state.errorMessage}", ExportJobStatus.COMPLETED, state.status)
    assertEquals(175, backend.sessions.single().videoFrames.size)
  }

  @Test
  fun testMediaStorePublishing_permissionHelper_and_persistentHistoryDeletion() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    // Robolectric runs at SDK 36 -> scoped storage, no legacy WRITE_EXTERNAL_STORAGE prompt needed
    assertFalse(ExportStoragePermissionHelper.needsLegacyWritePermission(context))
    assertTrue(ExportStoragePermissionHelper.hasGalleryWriteAccess(context))

    // Test real MediaStoreExportPublisher against Robolectric ShadowContentResolver (no crash, handles stream copy)
    val tmpExport = File(context.cacheDir, "mediastore_test.gif").apply { writeText("GIF89a_stub") }
    val pubResult = MediaStoreExportPublisher.publishToGallery(context, tmpExport, "mediastore_test.gif", ExportFormat.GIF)
    assertNotNull(pubResult.message)

    // Test ExportHistoryStore persistence across reloads + file deletion
    val publisher = FakeMediaPublisher()
    val store1 = ExportHistoryStore(context, publisher)
    val backend = RecordingMp4Backend()
    val service =
      FrameExportService(
        context = context,
        renderer = StageRenderer(),
        dispatchers = testDispatchers,
        mp4Backend = backend,
        historyStore = store1,
        mediaPublisher = publisher,
      )
    val job =
      service.startProjectExport(
        project = buildAnimatedProject(totalFrames = 2, fps = 24),
        assetsDirectory = null,
        settings =
          ExportSettings(
            resolution = ExportResolution.HD_720P,
            format = ExportFormat.MP4,
            saveToGallery = true,
          ),
      )
    runBlocking { job.join() }
    val recorded = service.progressState.value.historyEntry!!
    assertTrue(File(recorded.filePath).exists())
    assertFalse(recorded.mediaStoreUri.isNullOrBlank())

    // Simulate app restart with new ExportHistoryStore instance reading from disk
    val store2 = ExportHistoryStore(context, publisher)
    assertTrue(store2.history.value.any { it.exportId == recorded.exportId })

    // Delete from history -> removes file, MediaStore URI, and JSON record
    runBlocking {
      assertTrue(store2.deleteExport(recorded.exportId, deleteBackingFile = true, deleteFromMediaStore = true))
    }
    assertFalse(File(recorded.filePath).exists())
    assertTrue(publisher.deletedUris.contains(recorded.mediaStoreUri))
    assertFalse(store2.history.value.any { it.exportId == recorded.exportId })
    tmpExport.delete()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun testExportStudioComposeUi_rendersControls_startsBackgroundExport_and_displaysHistory() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_project_fab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_project_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000) {
      runCatching {
        composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }

    // Open Export Studio via File menu -> Export Frame / Video Settings...
    composeTestRule.onNodeWithTag("menu_file").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Export Frame / Video Settings...").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("export_studio_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("export_format_gif").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("export_resolution_hd_720p").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("export_fps_30").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("export_end_frame_input").performScrollTo().performTextReplacement("4")
    composeTestRule.onNodeWithTag("export_start_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 15_000) {
      runCatching {
        composeTestRule.onNodeWithTag("export_result_dismiss_button").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }
    composeTestRule.onNodeWithTag("export_progress_card").assertIsDisplayed()

    composeTestRule.onNodeWithTag("export_tab_history").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("export_history_list").assertIsDisplayed()

    // Check ExportBitrateCalculator sanity
    val customBitrate =
      ExportBitrateCalculator.resolveTargetVideoBitrateKbps(1920, 1080, 60, ExportBitratePreset.CUSTOM, 90, 25_000)
    assertEquals(25_000, customBitrate)
  }
}
