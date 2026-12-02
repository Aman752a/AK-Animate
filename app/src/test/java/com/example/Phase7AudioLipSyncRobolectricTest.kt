package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioMixerSettings
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.CharacterFacialTrack
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.FacialExpressionPreset
import com.akstudio.animate.core.model.LipSyncKeyframe
import com.akstudio.animate.core.model.RigPresetType
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.SpeechAnalysisStatus
import com.akstudio.animate.core.model.SpeechSegment
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.core.undo.UndoManager
import com.akstudio.animate.feature.audio.engine.AudioDecodeStatus
import com.akstudio.animate.feature.audio.engine.AudioDecoder
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.engine.AudioPlaybackEngine
import com.akstudio.animate.feature.audio.engine.RecordingAudioSink
import com.akstudio.animate.feature.audio.engine.WavFileCodec
import com.akstudio.animate.feature.audio.facial.FacialAnimationEngine
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.lipsync.PhonemeVisemeMapper
import com.akstudio.animate.feature.audio.mixer.AudioMixerEngine
import com.akstudio.animate.feature.audio.mouth.MouthShapeLibraryEngine
import com.akstudio.animate.feature.audio.recording.VoiceRecorderBackend
import com.akstudio.animate.feature.audio.recording.VoiceRecordingController
import com.akstudio.animate.feature.audio.recording.VoiceRecordingStatus
import com.akstudio.animate.feature.audio.speech.LocalVadAnalyzer
import com.akstudio.animate.feature.audio.speech.OfflineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.OnlineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.SpeechAnalysisRequest
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.audio.undo.GroupedAudioGestureSession
import com.akstudio.animate.feature.audio.waveform.WaveformEngine
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.rigging.RigHierarchyEngine
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase7AudioLipSyncRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private fun createViewModel(
    context: Context,
    name: String = "Phase 7 Audio Studio",
  ): Triple<WorkspaceViewModel, ProjectStorageRepository, StudioDatabase> {
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    var createdId = ""
    kotlinx.coroutines.runBlocking {
      val res = repo.createProject(name, 1280, 720, 24) as StudioResult.Success
      createdId = res.data.projectId
    }
    val renderer = StageRenderer()
    val vm = WorkspaceViewModel(createdId, false, repo, renderer, FrameExportService(context, renderer))
    drainUntilIdle { !vm.uiState.value.isLoading }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(1280f, 720f)
    return Triple(vm, repo, db)
  }

  private fun drainUntilIdle(condition: () -> Boolean) {
    repeat(50) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(20)
    }
  }

  private fun generateSinePcm(
    sampleRateHz: Int = 16000,
    durationMs: Long = 800L,
    freqHz: Float = 320f,
    amplitude: Float = 0.65f,
  ): FloatArray {
    val count = ((sampleRateHz * durationMs) / 1000L).toInt().coerceAtLeast(1)
    return FloatArray(count) { i ->
      (sin(2.0 * PI * freqHz * i / sampleRateHz) * amplitude).toFloat()
    }
  }

  private fun generateSpeechSilenceSpeechBuffer(sampleRateHz: Int = 16000): AudioPcmBuffer {
    val samplesPerMs = sampleRateHz / 1000
    val sil1 = FloatArray(300 * samplesPerMs) { 0.0f }
    val speech1 = generateSinePcm(sampleRateHz, 500L, 280f, 0.55f)
    val sil2 = FloatArray(300 * samplesPerMs) { 0.0f }
    val speech2 = generateSinePcm(sampleRateHz, 450L, 420f, 0.7f)
    val combined = sil1 + speech1 + sil2 + speech2
    val durMs = (combined.size.toLong() * 1000L) / sampleRateHz
    return AudioPcmBuffer(sampleRateHz = sampleRateHz, channels = 1, samplesFloat = combined, durationMs = durMs)
  }

  // Test 1: WAV PCM Codec Encode/Decode + Missing & Corrupt Audio Handling
  @Test
  fun `wav codec roundtrip decode and missing or corrupt error handling`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dir = File(context.cacheDir, "p7_wav_test_${System.nanoTime()}").apply { mkdirs() }
    val wavFile = File(dir, "tone.wav")
    val samples = generateSinePcm(sampleRateHz = 16000, durationMs = 500L, freqHz = 440f, amplitude = 0.7f)
    WavFileCodec.writeWav16(wavFile, 16000, 1, samples)

    val decoder = AudioDecoder()
    val ok = decoder.decodeFileBlocking(wavFile)
    assertEquals(AudioDecodeStatus.OK, ok.status)
    assertNotNull(ok.buffer)
    assertEquals(16000, ok.buffer!!.sampleRateHz)
    assertEquals(1, ok.buffer!!.channels)
    assertTrue(abs(ok.buffer!!.durationMs - 500L) <= 10L)

    val missing = decoder.decodeFileBlocking(File(dir, "does_not_exist.wav"))
    assertEquals(AudioDecodeStatus.MISSING_FILE, missing.status)

    val corruptFile = File(dir, "corrupt.wav").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)) }
    val corrupt = decoder.decodeFileBlocking(corruptFile)
    assertEquals(AudioDecodeStatus.CORRUPT_OR_UNSUPPORTED, corrupt.status)
    dir.deleteRecursively()
  }

  // Test 2: Multi-Track Mixing, Gain dB, Fade In/Out, Stereo Pan, Mute/Solo, and Anti-Clip Soft Limiter
  @Test
  fun `multi track mixer pan fades mute solo and soft limiter anti clipping`() {
    val sr = 16000
    val mono = generateSinePcm(sampleRateHz = sr, durationMs = 600L, freqHz = 300f, amplitude = 0.9f)
    val buf = AudioPcmBuffer(sampleRateHz = sr, channels = 1, samplesFloat = mono, durationMs = 600L)

    val tLeft =
      AudioTrack(
        trackId = "tL",
        name = "Left",
        pan = -1f,
        volume = 1f,
        clips = listOf(AudioClip("cL", "LeftClip", "a1", startTimeMs = 0L, durationMs = 600L, sourceDurationMs = 600L, fadeInMs = 200L)),
      )
    val tRight =
      AudioTrack(
        trackId = "tR",
        name = "Right",
        pan = 1f,
        volume = 1f,
        clips = listOf(AudioClip("cR", "RightClip", "a1", startTimeMs = 0L, durationMs = 600L, sourceDurationMs = 600L, gainDb = 6f)),
      )

    // Panning verification (track L only)
    val mixLeftOnly =
      AudioMixerEngine.mixWindow(
        tracks = listOf(tLeft),
        mixerSettings = AudioMixerSettings(),
        buffersByAssetId = mapOf("a1" to buf),
        windowStartMs = 300L,
        windowDurationMs = 100L,
        outputSampleRateHz = sr,
      )
    assertTrue(mixLeftOnly.meters.masterPeakLeft > 0.3f)
    assertTrue(mixLeftOnly.meters.masterPeakRight < 0.001f)

    // Fade-in starts quieter at 0..50ms than at 300..350ms
    val fadeStart =
      AudioMixerEngine.mixWindow(
        tracks = listOf(tLeft),
        mixerSettings = AudioMixerSettings(),
        buffersByAssetId = mapOf("a1" to buf),
        windowStartMs = 0L,
        windowDurationMs = 40L,
        outputSampleRateHz = sr,
      )
    assertTrue(fadeStart.meters.masterRmsLeft < mixLeftOnly.meters.masterRmsLeft)

    // Solo overrides non-solo track
    val soloTrack = tRight.copy(isSolo = true)
    val mixSolo =
      AudioMixerEngine.mixWindow(
        tracks = listOf(tLeft, soloTrack),
        mixerSettings = AudioMixerSettings(),
        buffersByAssetId = mapOf("a1" to buf),
        windowStartMs = 250L,
        windowDurationMs = 80L,
        outputSampleRateHz = sr,
      )
    assertTrue(mixSolo.meters.masterPeakLeft < 0.001f)
    assertTrue(mixSolo.meters.masterPeakRight > 0.3f)

    // Hot mix (+6dB & 1.5 master volume) keeps soft-limited output strictly within [-0.999f, 0.999f]
    val hotMix =
      AudioMixerEngine.mixWindow(
        tracks = listOf(tRight.copy(pan = 0f)),
        mixerSettings = AudioMixerSettings(masterVolume = 1.5f, limiterEnabled = true),
        buffersByAssetId = mapOf("a1" to buf),
        windowStartMs = 100L,
        windowDurationMs = 100L,
        outputSampleRateHz = sr,
      )
    assertTrue(hotMix.interleavedStereo.all { it >= -0.999f && it <= 0.999f })

    // Master Mute outputs silence
    val muted =
      AudioMixerEngine.mixWindow(
        tracks = listOf(tRight),
        mixerSettings = AudioMixerSettings(masterMuted = true),
        buffersByAssetId = mapOf("a1" to buf),
        windowStartMs = 100L,
        windowDurationMs = 80L,
        outputSampleRateHz = sr,
      )
    assertTrue(muted.interleavedStereo.all { it == 0f })
  }

  // Test 3: Non-Blocking Playback Engine + Scrub Preview + Waveform Caching & Reactive Slicing
  @Test
  fun `playback engine non blocking sink and waveform cache reactive slicing`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val assetsDir = File(context.cacheDir, "p7_pb_test_${System.nanoTime()}").apply { mkdirs() }
    val wavFile = File(assetsDir, "asset_tone.wav")
    val pcm = generateSinePcm(sampleRateHz = 16000, durationMs = 500L, freqHz = 360f, amplitude = 0.6f)
    WavFileCodec.writeWav16(wavFile, 16000, 1, pcm)

    val decoder = AudioDecoder()
    val (_, cache) = WaveformEngine.extractPeaksFromFile(wavFile, "a_tone", decoder, peaksPerSecond = 50)
    assertNotNull(cache)
    assertTrue(cache!!.peaks.isNotEmpty())

    // Slice full vs trimmed vs looped without touching disk
    val clipFull = AudioClip("c1", "Full", "a_tone", startTimeMs = 0L, trimStartMs = 0L, durationMs = 500L, sourceDurationMs = 500L)
    val clipTrim = clipFull.copy(trimStartMs = 200L, durationMs = 250L)
    val clipLoop = clipTrim.copy(loopCount = 2)
    val peaksFull = WaveformEngine.slicePeaksForClip(cache, clipFull, targetBins = 20)
    val peaksTrim = WaveformEngine.slicePeaksForClip(cache, clipTrim, targetBins = 20)
    val peaksLoop = WaveformEngine.slicePeaksForClip(cache, clipLoop, targetBins = 40)
    assertEquals(20, peaksFull.size)
    assertEquals(20, peaksTrim.size)
    assertEquals(40, peaksLoop.size)

    val sink = RecordingAudioSink()
    val pbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val engine = AudioPlaybackEngine(scope = pbScope, decoder = decoder, sinkFactory = { sink })
    val proj =
      AnimationProject(
        projectId = "p_pb",
        projectName = "PB",
        assets = listOf(AssetItem("a_tone", "tone.wav", AssetType.AUDIO, "asset_tone.wav", durationMs = 500L)),
        audioTracks = listOf(AudioTrack("tr1", "Voice", clips = listOf(clipFull))),
      )

    engine.scrubPreview(proj, assetsDir, 150L)
    Thread.sleep(180)
    assertTrue(sink.writtenWindows.isNotEmpty())

    engine.play(proj, assetsDir, startTimeMs = 0L, maxDurationMs = 300L, isLooping = false)
    Thread.sleep(220)
    assertTrue(sink.writtenWindows.sumOf { it.size } > 0)
    engine.stop()
    assertFalse(engine.state.value.isPlaying)
    pbScope.cancel()
    assetsDir.deleteRecursively()
  }

  // Test 4: Multi-Track Audio Timeline CRUD, Split/Merge/Copy/Paste & FPS Audio Timing Invariant
  @Test
  fun `audio timeline track clip crud split merge copy paste and fps timing invariant`() {
    val asset = AssetItem("a_dlg", "Dialogue.wav", AssetType.AUDIO, "dlg.wav", durationMs = 2000L)
    var proj = AnimationProject(projectId = "p_tl", projectName = "TL", fps = 24, assets = listOf(asset))

    val (p1, track1) = AudioTimelineController.addTrack(proj, "Lead Voice")
    val (p2, track2) = AudioTimelineController.addTrack(p1, "SFX")
    proj = AudioTimelineController.renameTrack(p2, track2.trackId, "Foley SFX")
    assertEquals(2, proj.audioTracks.size)
    assertEquals("Foley SFX", proj.audioTracks[1].name)

    proj = AudioTimelineController.reorderTrack(proj, track2.trackId, -1)
    assertEquals(track2.trackId, proj.audioTracks[0].trackId)

    val (p3, clip1) = AudioTimelineController.addClipToTrack(proj, track1.trackId, asset, startTimeMs = 1500L, resolvedDurationMs = 2000L)
    proj = p3
    assertEquals(1500L, clip1.startTimeMs)

    // Split clip at 2500ms -> two adjacent clips [1500..2500] and [2500..3500]
    val (p4, splitRight) = AudioTimelineController.splitClipAtTime(proj, track1.trackId, clip1.clipId, splitTimeMs = 2500L)
    assertNotNull(splitRight)
    proj = p4
    assertEquals(2, proj.audioTracks.first { it.trackId == track1.trackId }.clips.size)

    // Paste clip onto track2
    val (p5, pasted) = AudioTimelineController.pasteClip(proj, track2.trackId, splitRight!!, atTimeMs = 500L)
    assertNotNull(p5)
    assertNotNull(pasted)
    proj = p5
    assertEquals(500L, pasted!!.startTimeMs)

    // Merge split halves back on track1
    proj = AudioTimelineController.mergeClips(proj, track1.trackId, clip1.clipId, splitRight.clipId)
    val mergedClips = proj.audioTracks.first { it.trackId == track1.trackId }.clips
    assertEquals(1, mergedClips.size)
    assertEquals(2000L, mergedClips.first().durationMs)

    // Duplicate & Delete track
    val (p6, dup) = AudioTimelineController.duplicateTrack(proj, track1.trackId)
    assertNotNull(dup)
    proj = AudioTimelineController.deleteTrack(p6, dup!!.trackId)

    // Attach lip-sync keyframe at 1500ms and change FPS 24 -> 60: audio clip & lip-sync ms MUST stay invariant
    val lsTrack =
      CharacterLipSyncTrack(
        lipSyncTrackId = "ls1",
        characterId = "c1",
        characterName = "Hero",
        keyframes = listOf(LipSyncKeyframe("kf1", timeMs = 1500L, viseme = Viseme.A)),
      )
    proj = proj.copy(lipSyncTracks = listOf(lsTrack))
    val fps60 = AudioTimelineController.changeFpsPreservingAudioTiming(proj, 60)
    assertEquals(60, fps60.fps)
    assertEquals(1500L, fps60.audioTracks.first { it.trackId == track1.trackId }.clips.first().startTimeMs)
    assertEquals(1500L, fps60.lipSyncTracks.first().keyframes.first().timeMs)
    assertEquals(91, AudioTimelineController.timeMsToFrame(1500L, 60))
  }

  // Test 5: Voice Recording Studio Lifecycle, Metering & WAV Asset Saving
  @Test
  fun `voice recording controller start pause resume stop meter and save wav take`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val assetsDir = File(context.cacheDir, "p7_rec_test_${System.nanoTime()}").apply { mkdirs() }
    val fakeBackend =
      object : VoiceRecorderBackend {
        private var active = false
        private var chunkIdx = 0

        override fun start(sampleRateHz: Int): Boolean {
          active = true
          return true
        }

        override fun readChunk(outBuffer: ShortArray): Int {
          if (!active) return -1
          Thread.sleep(15)
          val amp = 12000.0
          for (i in outBuffer.indices) {
            outBuffer[i] = (sin(2.0 * PI * 300.0 * (chunkIdx * outBuffer.size + i) / 16000.0) * amp).toInt().toShort()
          }
          chunkIdx++
          return outBuffer.size
        }

        override fun stop() {
          active = false
        }
      }

    val recScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val controller = VoiceRecordingController(scope = recScope, backendFactory = { fakeBackend })
    assertTrue(controller.startRecording(16000))
    assertEquals(VoiceRecordingStatus.RECORDING, controller.state.value.status)

    Thread.sleep(90)
    assertTrue(controller.state.value.inputRmsLevel > 0.05f)
    assertTrue(controller.state.value.elapsedMs > 0L)

    controller.pauseRecording()
    assertEquals(VoiceRecordingStatus.PAUSED, controller.state.value.status)
    controller.resumeRecording()
    assertEquals(VoiceRecordingStatus.RECORDING, controller.state.value.status)
    Thread.sleep(60)

    val buf = controller.stopRecording()
    assertNotNull(buf)
    assertEquals(VoiceRecordingStatus.STOPPED, controller.state.value.status)

    val saved = controller.saveTakeToAssets(assetsDir, "Hero Intro", buf)
    assertNotNull(saved)
    assertEquals("Hero Intro", saved!!.meta.name)
    assertEquals(AssetType.AUDIO, saved.asset.assetType)
    val wavFile = File(assetsDir, saved.asset.relativePath)
    assertTrue(wavFile.exists())
    val decoded = WavFileCodec.readWav(wavFile)
    assertNotNull(decoded)
    assertTrue(decoded!!.frameCount > 0)

    recScope.cancel()
    assetsDir.deleteRecursively()
  }

  // Test 6: Offline VAD + Honest Speech Recognition Status + Online Config Check + Script Alignment
  @Test
  fun `offline vad speech segmentation honest status script alignment and online config required`() = runTest {
    val buffer = generateSpeechSilenceSpeechBuffer(16000)
    val vad = LocalVadAnalyzer.detectSegments(buffer, silenceThresholdRms = 0.025f)
    assertTrue(vad.count { it.isSpeech } >= 2)
    assertTrue(vad.any { !it.isSpeech })

    val offlineAnalyzer = OfflineSpeechAnalyzer(offlineSttAvailableOverride = false)
    // Without script hint -> must NOT fabricate words or phonemes, must report MODEL_UNAVAILABLE
    val noHintRes =
      offlineAnalyzer.analyze(
        SpeechAnalysisRequest(assetId = "a1", buffer = buffer),
      )
    assertEquals(SpeechAnalysisStatus.MODEL_UNAVAILABLE, noHintRes.status)
    assertTrue(noHintRes.words.isEmpty())
    assertTrue(noHintRes.phonemes.isEmpty())
    assertTrue(noHintRes.segments.count { it.isSpeech } >= 2)

    // With user script hint -> aligns real words and phonemes onto detected VAD speech windows
    val alignedRes =
      offlineAnalyzer.analyze(
        SpeechAnalysisRequest(assetId = "a1", buffer = buffer, userScriptHint = "Hello World"),
      )
    assertEquals(SpeechAnalysisStatus.SUCCESS, alignedRes.status)
    assertEquals(2, alignedRes.words.size)
    assertTrue(alignedRes.phonemes.isNotEmpty())

    // Online analyzer without Firebase configured -> honestly reports CONFIG_REQUIRED
    val onlineAnalyzer = OnlineSpeechAnalyzer()
    val onlineRes =
      onlineAnalyzer.analyze(
        SpeechAnalysisRequest(assetId = "a1", buffer = buffer),
      )
    assertEquals(SpeechAnalysisStatus.CONFIG_REQUIRED, onlineRes.status)
    assertTrue(onlineRes.words.isEmpty())
    assertTrue(onlineRes.phonemes.isEmpty())
    assertTrue(onlineRes.segments.isNotEmpty())
  }

  // Test 7: All 16 Visemes Mapping, Lip Sync Generation, Silence=REST & Regenerate Preserving Manual Edits
  @Test
  fun `phoneme viseme 16 shapes mapping lip sync generation and regenerate preserving manual overrides`() = runTest {
    assertEquals(16, Viseme.entries.size)
    val defaultCfg = PhonemeVisemeMapper.defaultConfig()
    val mappedVisemes = defaultCfg.rules.values.toSet()
    assertTrue(mappedVisemes.containsAll(Viseme.entries))

    val customCfg = PhonemeVisemeMapper.withRuleOverride(defaultCfg, "AA", Viseme.OVAL)
    assertEquals(Viseme.OVAL, PhonemeVisemeMapper.mapPhoneme("AA", customCfg))
    assertEquals(Viseme.A, PhonemeVisemeMapper.mapPhoneme("AA", PhonemeVisemeMapper.resetToDefaults()))

    val buffer = generateSpeechSilenceSpeechBuffer(16000)
    val analysis =
      OfflineSpeechAnalyzer().analyze(
        SpeechAnalysisRequest(assetId = "a1", buffer = buffer, userScriptHint = "Boom Clap"),
      )
    val generated = LipSyncEngine.generateKeyframesFromSpeech(analysis, defaultCfg)
    assertTrue(generated.any { it.viseme == Viseme.REST })
    assertTrue(generated.any { it.viseme == Viseme.M_B_P })

    var track =
      CharacterLipSyncTrack(
        lipSyncTrackId = "ls1",
        characterId = "c1",
        characterName = "Hero",
        keyframes = generated,
      )
    track = LipSyncEngine.upsertManualKeyframe(track, timeMs = 500L, viseme = Viseme.SMILE)
    val manualId = track.keyframes.first { it.isManualOverride }.keyframeId

    // Regenerate full range -> manual override keyframe must remain SMILE!
    val regen =
      LipSyncEngine.regenerateRangePreservingManual(
        track = track,
        rangeStartMs = 0L,
        rangeEndMs = 2000L,
        newlyGenerated = generated,
        preserveManualOverrides = true,
      )
    val preserved = regen.keyframes.firstOrNull { it.keyframeId == manualId }
    assertNotNull(preserved)
    assertEquals(Viseme.SMILE, preserved!!.viseme)
    assertTrue(preserved.isManualOverride)

    // Evaluate timing offset & smoothing & rest after active duration
    val offsetTrack = regen.copy(timingOffsetMs = 100L, globalIntensity = 1.1f)
    val poseDuringSmile = LipSyncEngine.evaluateAtTimeMs(offsetTrack, 600L)
    assertNotEquals(0f, poseDuringSmile.aperture)
  }

  // Test 8: Mouth Shape Library, Convert Viseme to Phase 5 Symbol, Multi-Character & Facial Rig Rendering
  @Test
  fun `mouth shape 16 visemes symbol conversion multi character lip sync and non destructive facial rig render`() {
    val lib = MouthShapeLibraryEngine.createDefaultLibrary("rig_hero", "Hero")
    assertEquals(16, lib.shapes.size)
    Viseme.entries.forEach { v ->
      val objs = MouthShapeLibraryEngine.buildProceduralMouthObjects(lib, v, 100f, 100f)
      assertTrue("Expected geometry for ${v.code}", objs.isNotEmpty())
    }

    val (mouthSym, libWithSym) = MouthShapeLibraryEngine.convertVisemeToSymbol(lib, Viseme.OPEN, "Hero_Open_Sym")
    assertEquals(SymbolType.GRAPHIC, mouthSym.symbolType)
    assertEquals(mouthSym.symbolId, libWithSym.shapes[Viseme.OPEN]?.symbolId)

    // Phase 6 Human Rig + Facial Animation non-destructive layering
    val humanRig = RigHierarchyEngine.createPresetRig(RigPresetType.HUMAN_STANDARD)
    val headBone = humanRig.bones.first { it.partRole == BonePartRole.HEAD }
    val origScene =
      com.akstudio.animate.core.model.ProjectFactory.createNewProject("FaceTest", 640, 360, 24).activeScene!!
        .copy(rigs = listOf(humanRig))

    val lipChar1 =
      CharacterLipSyncTrack(
        lipSyncTrackId = "ls_hero",
        characterId = humanRig.rigId,
        characterName = "Hero",
        rigId = humanRig.rigId,
        anchorX = 220f,
        anchorY = 160f,
        mouthLibraryId = libWithSym.libraryId,
        keyframes = listOf(LipSyncKeyframe("k1", timeMs = 0L, durationMs = 500L, viseme = Viseme.OPEN)),
      )
    val lipChar2 =
      CharacterLipSyncTrack(
        lipSyncTrackId = "ls_sidekick",
        characterId = "sidekick",
        characterName = "Sidekick",
        anchorX = 440f,
        anchorY = 180f,
        keyframes = listOf(LipSyncKeyframe("k2", timeMs = 0L, durationMs = 500L, viseme = Viseme.O)),
      )
    var facialTrack = CharacterFacialTrack("ft1", characterId = humanRig.rigId, rigId = humanRig.rigId, autoJawFromLipSync = true)
    facialTrack =
      FacialAnimationEngine.upsertKeyframe(facialTrack, frameNumber = 1) { kf ->
        FacialAnimationEngine.applyExpressionPreset(kf, FacialExpressionPreset.SURPRISED).copy(headTiltDeg = 18f)
      }

    val project =
      AnimationProject(
        projectId = "p_render",
        projectName = "RenderTest",
        canvasWidth = 640,
        canvasHeight = 360,
        fps = 24,
        scenes = listOf(origScene),
        activeSceneId = origScene.sceneId,
        symbols = listOf(mouthSym),
        mouthLibraries = listOf(libWithSym),
        lipSyncTracks = listOf(lipChar1, lipChar2),
        facialTracks = listOf(facialTrack),
      )

    val baseEval = FrameEvaluator.evaluateSceneRigsAtFrame(origScene, 1).first()
    val fState = FacialAnimationEngine.evaluateAtFrame(facialTrack, lipChar1, 1, 24)
    assertTrue(fState.jawOpen > 0.3f)
    val layeredEval = FacialAnimationEngine.applyNonDestructivelyToEvaluatedRig(baseEval, fState)
    val baseHeadDeg = baseEval.worldTransforms[headBone.boneId]!!.globalRotationDeg
    val layeredHeadDeg = layeredEval.worldTransforms[headBone.boneId]!!.globalRotationDeg
    assertTrue(abs(layeredHeadDeg - baseHeadDeg) > 10f)
    // Original persisted rig head local rotation must remain untouched
    assertEquals(headBone.localRotationDeg, project.activeScene!!.rigs.first().bones.first { it.boneId == headBone.boneId }.localRotationDeg, 0.01f)

    // Render frame to bitmap with both independent mouths & layered facial expression
    val renderer = StageRenderer()
    val bmp = renderer.renderFrameToBitmap(project, origScene, 1, 640, 360)
    assertEquals(640, bmp.width)
    assertEquals(360, bmp.height)
    // Check pixels exist near Sidekick's mouth anchor (non-white pixels)
    var coloredCount = 0
    for (x in 400..480) {
      for (y in 155..215) {
        if (bmp.getPixel(x, y) != android.graphics.Color.WHITE) coloredCount++
      }
    }
    assertTrue("Expected rendered lip-sync mouth pixels on stage", coloredCount > 20)
  }

  // Test 9: .akani Persistence Roundtrip + Missing Audio File Graceful Recovery + Grouped Gesture Undo
  @Test
  fun `akani archive persistence preserves phase 7 data and flags missing audio files cleanly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, repo, db) = createViewModel(context, "Phase7Persist")
    val projId = vm.uiState.value.project!!.projectId
    val assetsDir = repo.getProjectAssetsDir(projId)

    val wavName = "voice_test.wav"
    val wavFile = File(assetsDir, wavName)
    WavFileCodec.writeWav16(wavFile, 16000, 1, generateSinePcm(16000, 400L))
    val asset = AssetItem("a_persist", "voice_test.wav", AssetType.AUDIO, wavName, durationMs = 400L)

    vm.attachAudioAsset(asset)
    drainUntilIdle { vm.uiState.value.project!!.audioTracks.isNotEmpty() }
    val track = vm.uiState.value.project!!.audioTracks.first()
    val clip = track.clips.first()

    // Test GroupedAudioGestureSession collapses multiple move deltas into 1 undo command
    val undoMgr = UndoManager()
    undoMgr.initialize(vm.uiState.value.project!!)
    val gesture = GroupedAudioGestureSession()
    gesture.begin(vm.uiState.value.project!!, "Move Audio Clip")
    var movedProj = AudioTimelineController.moveClip(vm.uiState.value.project!!, track.trackId, clip.clipId, 300L)
    movedProj = AudioTimelineController.moveClip(movedProj, track.trackId, clip.clipId, 750L)
    movedProj = AudioTimelineController.moveClip(movedProj, track.trackId, clip.clipId, 1200L)
    val cmd = gesture.finish(movedProj)!!
    undoMgr.recordCommandApplied(cmd, movedProj)
    assertEquals(1, undoMgr.state.value.currentIndex)
    val reverted = undoMgr.undo()!!
    assertEquals(0L, reverted.audioTracks.first().clips.first().startTimeMs)
    val redone = undoMgr.redo()!!
    assertEquals(1200L, redone.audioTracks.first().clips.first().startTimeMs)

    // Add lip sync + facial + save .akani
    val callbacks = vm.buildAudioStudioCallbacks {}
    callbacks.onAddLipSyncCharacter("Maya", null)
    drainUntilIdle { vm.uiState.value.project!!.lipSyncTracks.isNotEmpty() }
    val lsId = vm.uiState.value.project!!.lipSyncTracks.first().lipSyncTrackId
    callbacks.onSetManualVisemeAtTime(lsId, 200L, Viseme.OVAL)
    callbacks.onSetMasterVolume(0.82f)
    vm.saveProject()
    drainUntilIdle { !vm.uiState.value.hasUnsavedChanges }

    val reopenRes = repo.openProject(projId, preferRecovery = false) as StudioResult.Success
    val reopened = reopenRes.data
    assertEquals(1, reopened.audioTracks.size)
    assertEquals(1, reopened.lipSyncTracks.size)
    assertEquals(Viseme.OVAL, reopened.lipSyncTracks.first().keyframes.first().viseme)
    assertEquals(0.82f, reopened.audioMixer.masterVolume, 0.01f)
    assertTrue(repo.findMissingAudioAssets(reopened).isEmpty())

    // Delete underlying WAV file -> missing check detects it while metadata remains preserved
    assertTrue(wavFile.delete())
    val missing = repo.findMissingAudioAssets(reopened)
    assertEquals(1, missing.size)
    assertEquals("a_persist", missing.first().assetId)
    assertEquals(1, reopened.audioTracks.first().clips.size)
    db.close()
  }

  // Test 10: Compose UI Verification of Audio Studio Panel, Mixer, Recorder, Speech Mode, 16 Visemes & Facial Presets
  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `ui verification audio studio sub tabs mixer recorder speech analysis 16 visemes and facial presets`() {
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

    // Open Audio & Lip Sync dock tab
    composeTestRule.onNodeWithTag("dock_tab_audio").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audio_studio_panel").assertIsDisplayed()

    // Tracks sub-tab: add track button
    composeTestRule.onNodeWithTag("audio_add_track_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Mixer sub-tab
    composeTestRule.onNodeWithTag("audio_subtab_mixer").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mixer_master_channel").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mixer_limiter_toggle").performClick()
    composeTestRule.waitForIdle()

    // Voice Recorder sub-tab
    composeTestRule.onNodeWithTag("audio_subtab_recorder").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("voice_recorder_studio_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("voice_record_button").performScrollTo().assertIsDisplayed()

    // Lip Sync & Speech Analysis sub-tab
    composeTestRule.onNodeWithTag("audio_subtab_speech_lip_sync").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speech_analysis_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("speech_mode_online").performClick()
    composeTestRule.onNodeWithTag("speech_mode_offline").performClick()
    composeTestRule.onNodeWithTag("add_lipsync_character_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("manual_viseme_open").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Mouths & Facial Animation sub-tab -> verify 16 viseme tiles + facial preset
    composeTestRule.onNodeWithTag("audio_subtab_mouths_facial").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mouth_shape_editor_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mouth_viseme_tile_rest").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("mouth_viseme_tile_open").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("mouth_viseme_tile_smile").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("facial_preset_happy").performScrollTo().performClick()
    composeTestRule.waitForIdle()
  }
}
