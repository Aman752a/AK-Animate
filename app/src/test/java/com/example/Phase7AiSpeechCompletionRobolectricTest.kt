package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.OfflineSpeechEngineMode
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.SpeechAnalysisStatus
import com.akstudio.animate.core.model.SpeechModelInstallStatus
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.engine.WavFileCodec
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.speech.AcousticFormantModel
import com.akstudio.animate.feature.audio.speech.AndroidVoskSpeechEngine
import com.akstudio.animate.feature.audio.speech.ConfigurableCloudSpeechService
import com.akstudio.animate.feature.audio.speech.OfflineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.OnlineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.SpeechAnalysisRequest
import com.akstudio.animate.feature.audio.speech.SpeechBackendConfig
import com.akstudio.animate.feature.audio.speech.SpeechModelCatalog
import com.akstudio.animate.feature.audio.speech.SpeechModelManager
import com.akstudio.animate.feature.audio.speech.VoskJsonResultParser
import com.akstudio.animate.feature.audio.speech.VoskRecognitionOutcome
import com.akstudio.animate.feature.audio.speech.VoskSpeechEngine
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase7AiSpeechCompletionRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private val mainTestDispatchers =
    AppDispatchers(main = Dispatchers.Main, io = Dispatchers.IO, default = Dispatchers.Default)

  private enum class SynthSegmentType {
    SILENCE,
    M_NASAL,
    AA_VOWEL,
    IY_VOWEL,
    UW_VOWEL,
    S_FRICATIVE,
  }

  /**
   * Generates real speech-like acoustic PCM waveforms using a glottal pulse source passed through
   * cascaded 2nd-order IIR formant bandpass filters (F1/F2) or high-frequency fricative shaping.
   */
  private fun synthesizeFormantUtterance(
    segments: List<Pair<SynthSegmentType, Long>>,
    sampleRateHz: Int = 16000,
    f0Hz: Float = 135f,
  ): AudioPcmBuffer {
    val chunks = ArrayList<FloatArray>()
    var totalMs = 0L
    val rng = Random(42)

    for ((type, durMs) in segments) {
      totalMs += durMs
      val count = ((durMs * sampleRateHz) / 1000L).toInt().coerceAtLeast(1)
      val seg = FloatArray(count)
      when (type) {
        SynthSegmentType.SILENCE -> {
          // zeros
        }
        SynthSegmentType.M_NASAL -> {
          // Nasal bilabial murmur: dominant low-frequency <300 Hz fundamental resonance
          val twoPi = 2.0 * PI * 210.0 / sampleRateHz
          for (i in 0 until count) {
            seg[i] = (0.18 * sin(twoPi * i) + 0.05 * sin(2.0 * twoPi * i)).toFloat()
          }
        }
        SynthSegmentType.AA_VOWEL -> synthesizeTwoFormantVowel(seg, sampleRateHz, f0Hz, 740f, 1220f, 0.55f)
        SynthSegmentType.IY_VOWEL -> synthesizeTwoFormantVowel(seg, sampleRateHz, f0Hz, 300f, 2240f, 0.55f)
        SynthSegmentType.UW_VOWEL -> synthesizeTwoFormantVowel(seg, sampleRateHz, f0Hz, 310f, 870f, 0.55f)
        SynthSegmentType.S_FRICATIVE -> {
          // High-pass differentiated noise centered above 3.5 kHz
          var prev = 0f
          var prev2 = 0f
          for (i in 0 until count) {
            val white = (rng.nextFloat() * 2f - 1f) * 0.45f
            val hp = white - 1.4f * prev + 0.45f * prev2
            prev2 = prev
            prev = white
            seg[i] = hp.coerceIn(-0.6f, 0.6f)
          }
        }
      }
      chunks.add(seg)
    }

    val totalSamples = chunks.sumOf { it.size }
    val out = FloatArray(totalSamples)
    var offset = 0
    for (c in chunks) {
      System.arraycopy(c, 0, out, offset, c.size)
      offset += c.size
    }
    return AudioPcmBuffer(sampleRateHz = sampleRateHz, channels = 1, samplesFloat = out, durationMs = totalMs)
  }

  private fun synthesizeTwoFormantVowel(
    out: FloatArray,
    sampleRateHz: Int,
    f0Hz: Float,
    f1Hz: Float,
    f2Hz: Float,
    amplitude: Float,
  ) {
    fun coeffs(freqHz: Float, bwHz: Float): Triple<Float, Float, Float> {
      val r = exp(-PI * bwHz / sampleRateHz).toFloat()
      val theta = (2.0 * PI * freqHz / sampleRateHz).toFloat()
      val a1 = 2f * r * cos(theta)
      val a2 = -(r * r)
      val gain = 1f - r
      return Triple(a1, a2, gain)
    }

    val (a11, a12, g1) = coeffs(f1Hz, 85f)
    val (a21, a22, g2) = coeffs(f2Hz, 120f)
    var y1_1 = 0f
    var y1_2 = 0f
    var y2_1 = 0f
    var y2_2 = 0f
    val period = (sampleRateHz / f0Hz).toInt().coerceAtLeast(16)
    for (i in out.indices) {
      val exc = if (i % period == 0) 1f else if (i % period == 1) -0.45f else 0f
      val r1 = g1 * exc + a11 * y1_1 + a12 * y1_2
      y1_2 = y1_1
      y1_1 = r1
      val r2 = g2 * exc + a21 * y2_1 + a22 * y2_2
      y2_2 = y2_1
      y2_1 = r2
      out[i] = ((r1 * 0.72f + r2 * 0.52f) * amplitude * 3.5f).coerceIn(-0.92f, 0.92f)
    }
  }

  private fun createValidVoskZipBytes(rootFolderName: String, includeMainModel: Boolean = true): ByteArray {
    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { zos ->
      if (includeMainModel) {
        zos.putNextEntry(ZipEntry("$rootFolderName/am/final.mdl"))
        zos.write("KALDI_AM_BINARY_STUB_VOSK".toByteArray())
        zos.closeEntry()
      }
      zos.putNextEntry(ZipEntry("$rootFolderName/conf/mfcc.conf"))
      zos.write("--sample-frequency=16000\n--num-ceps=13\n".toByteArray())
      zos.closeEntry()
      zos.putNextEntry(ZipEntry("$rootFolderName/graph/Gr.fst"))
      zos.write("FST_GRAPH_DATA".toByteArray())
      zos.closeEntry()
    }
    return bos.toByteArray()
  }

  private fun createViewModel(
    context: Context,
    name: String = "Phase7SpeechTest",
    backendConfig: SpeechBackendConfig = SpeechBackendConfig(),
  ): Triple<WorkspaceViewModel, ProjectStorageRepository, StudioDatabase> {
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()), mainTestDispatchers)
    var createdId = ""
    kotlinx.coroutines.runBlocking {
      val res = repo.createProject(name, 1280, 720, 24) as StudioResult.Success
      createdId = res.data.projectId
    }
    val renderer = StageRenderer()
    val vm =
      WorkspaceViewModel(
        projectId = createdId,
        preferRecovery = false,
        storageRepository = repo,
        stageRenderer = renderer,
        frameExportService = FrameExportService(context, renderer, mainTestDispatchers),
        defaultSpeechBackendConfig = backendConfig,
      )
    drainUntilIdle { !vm.uiState.value.isLoading }
    assertFalse(vm.uiState.value.isLoading)
    return Triple(vm, repo, db)
  }

  private fun drainUntilIdle(maxMs: Long = 5000L, predicate: () -> Boolean = { true }) {
    val deadline = System.currentTimeMillis() + maxMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (predicate()) return
      Thread.sleep(20)
    }
  }

  // 1. Offline Acoustic Formant Model on real formant-synthesized English & Hindi WAV speech samples
  @Test
  fun `offline acoustic formant model analyzes real speech audio for english and hindi without fabricating words`() = runTest {
    val enAudio =
      synthesizeFormantUtterance(
        listOf(
          SynthSegmentType.M_NASAL to 260L,
          SynthSegmentType.AA_VOWEL to 320L,
          SynthSegmentType.SILENCE to 220L,
          SynthSegmentType.IY_VOWEL to 300L,
          SynthSegmentType.S_FRICATIVE to 260L,
          SynthSegmentType.UW_VOWEL to 300L,
        ),
        sampleRateHz = 44100, // Exercises 44.1kHz -> 16kHz PCM resampling
      )

    val analyzer = OfflineSpeechAnalyzer(dispatchers = mainTestDispatchers)
    val enResult =
      analyzer.analyze(
        SpeechAnalysisRequest(
          assetId = "en_sample",
          buffer = enAudio,
          languageCode = "en-US",
          offlineEngineMode = OfflineSpeechEngineMode.ACOUSTIC_FORMANT,
        ),
      )

    assertEquals(SpeechAnalysisStatus.SUCCESS, enResult.status)
    assertEquals(AcousticFormantModel.MODEL_ID, enResult.engineUsed)
    assertTrue(enResult.isAcousticOnly)
    assertTrue("Must NEVER fabricate transcript words", enResult.transcript.isEmpty())
    assertTrue("Must NEVER fabricate word tokens", enResult.words.isEmpty())
    assertTrue(enResult.phonemes.isNotEmpty())

    // Verify expected real acoustic phoneme detections and timestamps
    val detectedPhonemes = enResult.phonemes.map { it.phoneme }.toSet()
    assertTrue("Expected bilabial nasal M in $detectedPhonemes", "M" in detectedPhonemes)
    assertTrue("Expected open vowel AA in $detectedPhonemes", "AA" in detectedPhonemes)
    assertTrue("Expected front vowel IY in $detectedPhonemes", "IY" in detectedPhonemes)
    assertTrue("Expected sibilant S in $detectedPhonemes", "S" in detectedPhonemes)
    assertTrue("Expected rounded vowel UW in $detectedPhonemes", "UW" in detectedPhonemes)
    // Verify silence gap [580..800ms] has NO fabricated speech phonemes
    assertFalse(enResult.phonemes.any { it.startMs >= 610L && it.endMs <= 770L })

    // Lip sync keyframes generated from real acoustic events preserve REST in pause + distinct visemes
    val enKeyframes = LipSyncEngine.generateKeyframesFromSpeech(enResult)
    val enVisemes = enKeyframes.map { it.viseme }.toSet()
    assertTrue(Viseme.M_B_P in enVisemes)
    assertTrue(Viseme.A in enVisemes)
    assertTrue(Viseme.SMILE in enVisemes)
    assertTrue(Viseme.U in enVisemes)
    assertTrue(Viseme.REST in enVisemes)

    // Hindi audio sample (e.g., "माँ सुनो" acoustics: /m/ -> /a:/ -> silence -> /s/ -> /u:/)
    val hiAudio =
      synthesizeFormantUtterance(
        listOf(
          SynthSegmentType.M_NASAL to 240L,
          SynthSegmentType.AA_VOWEL to 340L,
          SynthSegmentType.SILENCE to 200L,
          SynthSegmentType.S_FRICATIVE to 240L,
          SynthSegmentType.UW_VOWEL to 320L,
        ),
        sampleRateHz = 16000,
        f0Hz = 150f,
      )
    val hiResult =
      analyzer.analyze(
        SpeechAnalysisRequest(
          assetId = "hi_sample",
          buffer = hiAudio,
          languageCode = "hi-IN",
          offlineEngineMode = OfflineSpeechEngineMode.ACOUSTIC_FORMANT,
        ),
      )
    assertEquals(SpeechAnalysisStatus.SUCCESS, hiResult.status)
    assertEquals("hi-IN", hiResult.languageCode)
    assertTrue(hiResult.words.isEmpty())
    val hiPhonemes = hiResult.phonemes.map { it.phoneme }.toSet()
    assertTrue("AA" in hiPhonemes)
    assertTrue("S" in hiPhonemes)
    assertTrue("UW" in hiPhonemes)
  }

  // 2. Offline Vosk Model Manager: Download via HTTP, ZIP Install, Version Manifest, Zip-Slip Security, Corrupt Detection & Delete
  @Test
  fun `speech model manager installs verifies blocks zip slip handles corrupt archives and deletes english and hindi models`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val modelsRoot = File(context.cacheDir, "vosk_mgr_test_${System.nanoTime()}").apply { mkdirs() }
    val enZip = createValidVoskZipBytes("vosk-model-small-en-us-0.15", includeMainModel = true)
    val hiZip = createValidVoskZipBytes("vosk-model-small-hi-0.22", includeMainModel = true)
    val corruptZip = createValidVoskZipBytes("vosk-model-small-en-us-0.15", includeMainModel = false)

    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/en.zip") { ex ->
      ex.sendResponseHeaders(200, enZip.size.toLong())
      ex.responseBody.use { it.write(enZip) }
    }
    server.createContext("/hi.zip") { ex ->
      ex.sendResponseHeaders(200, hiZip.size.toLong())
      ex.responseBody.use { it.write(hiZip) }
    }
    server.start()

    try {
      val baseUrl = "http://127.0.0.1:${server.address.port}"
      val manager = SpeechModelManager(modelsRootDir = modelsRoot, dispatchers = mainTestDispatchers)

      val initial = manager.refreshStates()
      assertEquals(2, initial.size)
      assertTrue(initial.all { it.status == SpeechModelInstallStatus.NOT_INSTALLED })

      // Download & install English Vosk model v0.15
      val enInstalled = manager.downloadAndInstallModel(SpeechModelCatalog.englishSmall.modelId, "$baseUrl/en.zip")
      assertEquals(SpeechModelInstallStatus.INSTALLED, enInstalled.status)
      assertEquals("0.15", enInstalled.installedVersion)
      assertNotNull(manager.resolveInstalledModelDir("en-US"))

      // Download & install Hindi Vosk model v0.22
      val hiInstalled = manager.downloadAndInstallModel(SpeechModelCatalog.hindiSmall.modelId, "$baseUrl/hi.zip")
      assertEquals(SpeechModelInstallStatus.INSTALLED, hiInstalled.status)
      assertEquals("0.22", hiInstalled.installedVersion)
      assertNotNull(manager.resolveInstalledModelDir("hi-IN"))

      // Reject Zip-Slip path traversal archive
      val zipSlipBos = ByteArrayOutputStream()
      ZipOutputStream(zipSlipBos).use { zos ->
        zos.putNextEntry(ZipEntry("../../outside_escape.txt"))
        zos.write("malicious".toByteArray())
        zos.closeEntry()
      }
      val slipState =
        manager.installModelFromZipStream(
          SpeechModelCatalog.englishSmall.modelId,
          ByteArrayInputStream(zipSlipBos.toByteArray()),
        )
      assertEquals(SpeechModelInstallStatus.CORRUPT, slipState.status)
      assertFalse(File(modelsRoot.parentFile, "outside_escape.txt").exists())

      // Corrupt archive missing am/final.mdl -> CORRUPT
      val corruptState =
        manager.installModelFromZipStream(
          SpeechModelCatalog.englishSmall.modelId,
          ByteArrayInputStream(corruptZip),
        )
      assertEquals(SpeechModelInstallStatus.CORRUPT, corruptState.status)

      // Delete Hindi model -> NOT_INSTALLED
      val deletedHi = manager.deleteModel(SpeechModelCatalog.hindiSmall.modelId)!!
      assertEquals(SpeechModelInstallStatus.NOT_INSTALLED, deletedHi.status)
      assertEquals(null, manager.resolveInstalledModelDir("hi-IN"))
    } finally {
      server.stop(0)
      modelsRoot.deleteRecursively()
    }
  }

  // 3. Vosk ASR Execution + Hindi Devanagari & English Word Timestamp Parsing + Graceful Missing/Native Handling
  @Test
  fun `offline vosk speech analyzer handles missing models jvm native fallback and real word timestamp parsing for english and hindi`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val modelsRoot = File(context.cacheDir, "vosk_exec_test_${System.nanoTime()}").apply { mkdirs() }
    val wavBuffer =
      synthesizeFormantUtterance(
        listOf(
          SynthSegmentType.M_NASAL to 200L,
          SynthSegmentType.AA_VOWEL to 400L,
          SynthSegmentType.SILENCE to 200L,
          SynthSegmentType.IY_VOWEL to 400L,
        ),
      )

    try {
      val manager = SpeechModelManager(modelsRootDir = modelsRoot, dispatchers = mainTestDispatchers)

      // Missing model -> gracefully returns MODEL_UNAVAILABLE without fabricating timestamps
      val noModelAnalyzer = OfflineSpeechAnalyzer(dispatchers = mainTestDispatchers, modelManager = manager)
      val missingRes =
        noModelAnalyzer.analyze(
          SpeechAnalysisRequest(
            assetId = "a1",
            buffer = wavBuffer,
            languageCode = "hi-IN",
            offlineEngineMode = OfflineSpeechEngineMode.VOSK_ASR,
          ),
        )
      assertEquals(SpeechAnalysisStatus.MODEL_UNAVAILABLE, missingRes.status)
      assertTrue(missingRes.words.isEmpty())
      assertTrue(missingRes.phonemes.isEmpty())

      // Install models locally
      manager.installModelFromZipStream(
        SpeechModelCatalog.englishSmall.modelId,
        ByteArrayInputStream(createValidVoskZipBytes("vosk-model-small-en-us-0.15")),
      )
      manager.installModelFromZipStream(
        SpeechModelCatalog.hindiSmall.modelId,
        ByteArrayInputStream(createValidVoskZipBytes("vosk-model-small-hi-0.22")),
      )

      // Real AndroidVoskSpeechEngine on JVM safely catches UnsatisfiedLinkError -> ModelUnavailable
      val nativeOutcome =
        AndroidVoskSpeechEngine().recognizeAudio(
          modelDir = manager.resolveInstalledModelDir("en-US")!!,
          buffer = wavBuffer,
          languageCode = "en-US",
        )
      assertTrue(nativeOutcome is VoskRecognitionOutcome.ModelUnavailable)

      // Verify full Vosk ASR pipeline using real Vosk JSON word output + bilingual English & Hindi G2P
      val jsonDrivenVoskEngine =
        object : VoskSpeechEngine {
          override fun recognizeAudio(modelDir: File, buffer: AudioPcmBuffer, languageCode: String): VoskRecognitionOutcome {
            val chunkJson =
              if (languageCode.startsWith("hi", ignoreCase = true)) {
                """{"result":[{"conf":0.95,"end":0.60,"start":0.05,"word":"नमस्ते"},{"conf":0.92,"end":1.15,"start":0.78,"word":"भारत"}],"text":"नमस्ते भारत"}"""
              } else {
                """{"result":[{"conf":0.98,"end":0.55,"start":0.04,"word":"hello"},{"conf":0.94,"end":1.15,"start":0.78,"word":"mom"}],"text":"hello mom"}"""
              }
            return VoskJsonResultParser.parseChunks(listOf(chunkJson))
          }
        }
      val voskAnalyzer =
        OfflineSpeechAnalyzer(
          dispatchers = mainTestDispatchers,
          modelManager = manager,
          voskEngine = jsonDrivenVoskEngine,
        )

      val enRes =
        voskAnalyzer.analyze(
          SpeechAnalysisRequest(
            assetId = "en_vosk",
            buffer = wavBuffer,
            languageCode = "en-US",
            offlineEngineMode = OfflineSpeechEngineMode.VOSK_ASR,
          ),
        )
      assertEquals(SpeechAnalysisStatus.SUCCESS, enRes.status)
      assertEquals("hello mom", enRes.transcript)
      assertEquals(2, enRes.words.size)
      assertEquals(40L, enRes.words[0].startMs)
      assertTrue(enRes.phonemes.any { it.phoneme == "M" })
      val enVisemes = LipSyncEngine.generateKeyframesFromSpeech(enRes).map { it.viseme }
      assertTrue(Viseme.M_B_P in enVisemes)

      val hiRes =
        voskAnalyzer.analyze(
          SpeechAnalysisRequest(
            assetId = "hi_vosk",
            buffer = wavBuffer,
            languageCode = "hi-IN",
            offlineEngineMode = OfflineSpeechEngineMode.VOSK_ASR,
          ),
        )
      assertEquals(SpeechAnalysisStatus.SUCCESS, hiRes.status)
      assertEquals("नमस्ते भारत", hiRes.transcript)
      assertEquals(2, hiRes.words.size)
      assertTrue("Hindi Devanagari G2P should emit M & EY", hiRes.phonemes.any { it.phoneme == "M" } && hiRes.phonemes.any { it.phoneme == "EY" })
      val hiKeys = LipSyncEngine.generateKeyframesFromSpeech(hiRes)
      assertTrue(hiKeys.any { it.viseme == Viseme.M_B_P })
      assertTrue(hiKeys.any { it.viseme == Viseme.REST })
    } finally {
      modelsRoot.deleteRecursively()
    }
  }

  // 4. Online ConfigurableCloudSpeechService: Real Multipart WAV HTTP Upload (English & Hindi), Auth, Rate Limit, Network Errors & Timeline Sync
  @Test
  fun `online speech service uploads wav handles english and hindi responses plus auth rate limit and network errors`() = runTest {
    val speechWav =
      synthesizeFormantUtterance(
        listOf(
          SynthSegmentType.AA_VOWEL to 350L,
          SynthSegmentType.SILENCE to 250L,
          SynthSegmentType.M_NASAL to 250L,
          SynthSegmentType.IY_VOWEL to 300L,
        ),
      )

    var lastAuthHeader: String? = null
    var lastBodyText = ""
    var nextStatusCode = 200
    var nextLanguage = "en-US"

    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/v1/analyze") { ex ->
      lastAuthHeader = ex.requestHeaders.getFirst("Authorization")
      val reqBytes = ex.requestBody.readBytes()
      lastBodyText = String(reqBytes, Charsets.ISO_8859_1)

      when (nextStatusCode) {
        401 -> {
          val msg = """{"error":"unauthorized"}""".toByteArray()
          ex.sendResponseHeaders(401, msg.size.toLong())
          ex.responseBody.use { it.write(msg) }
        }
        429 -> {
          ex.responseHeaders.add("Retry-After", "45")
          val msg = """{"error":"rate_limited"}""".toByteArray()
          ex.sendResponseHeaders(429, msg.size.toLong())
          ex.responseBody.use { it.write(msg) }
        }
        else -> {
          val jsonPayload =
            if (nextLanguage == "hi-IN") {
              """{"transcript":"नमस्ते दोस्त","languageCode":"hi-IN","engine":"cloud-whisper","words":[{"word":"नमस्ते","startMs":20,"endMs":420,"confidence":0.95},{"word":"दोस्त","startMs":620,"endMs":1080,"confidence":0.93}]}"""
            } else {
              """{"transcript":"open mouth","languageCode":"en-US","engine":"cloud-whisper","words":[{"word":"open","start":0.02,"end":0.38,"confidence":0.97},{"word":"mouth","start":0.62,"end":1.08,"confidence":0.96}]}"""
            }
          val bytes = jsonPayload.toByteArray(Charsets.UTF_8)
          ex.sendResponseHeaders(200, bytes.size.toLong())
          ex.responseBody.use { it.write(bytes) }
        }
      }
    }
    server.start()

    try {
      val endpoint = "http://127.0.0.1:${server.address.port}/v1/analyze"
      val config = SpeechBackendConfig(baseUrl = endpoint, apiKey = "test-secret-token-xyz", modelName = "whisper-large-v3")
      val onlineAnalyzer =
        OnlineSpeechAnalyzer(
          cloudSpeechService = ConfigurableCloudSpeechService(configProvider = { config }, dispatchers = mainTestDispatchers),
          dispatchers = mainTestDispatchers,
        )

      // English online speech upload & verification
      nextStatusCode = 200
      nextLanguage = "en-US"
      val enOnline =
        onlineAnalyzer.analyze(
          SpeechAnalysisRequest(assetId = "en_cloud", buffer = speechWav, languageCode = "en-US"),
        )
      assertEquals(SpeechAnalysisStatus.SUCCESS, enOnline.status)
      assertEquals("Bearer test-secret-token-xyz", lastAuthHeader)
      assertTrue("Multipart upload must contain RIFF WAV header", lastBodyText.contains("RIFF") && lastBodyText.contains("WAVE"))
      assertEquals("open mouth", enOnline.transcript)
      assertEquals(2, enOnline.words.size)
      assertTrue(enOnline.phonemes.isNotEmpty())

      // Hindi online speech upload & timeline synchronization verification
      nextLanguage = "hi-IN"
      val hiOnline =
        onlineAnalyzer.analyze(
          SpeechAnalysisRequest(assetId = "hi_cloud", buffer = speechWav, languageCode = "hi-IN"),
        )
      assertEquals(SpeechAnalysisStatus.SUCCESS, hiOnline.status)
      assertEquals("hi-IN", hiOnline.languageCode)
      assertEquals("नमस्ते दोस्त", hiOnline.transcript)
      assertTrue(hiOnline.phonemes.any { it.phoneme == "M" } && hiOnline.phonemes.any { it.phoneme == "OW" })

      // Verify generated mouth keyframes synchronize accurately with audio timeline frames (24 fps)
      val hiKeys = LipSyncEngine.generateKeyframesFromSpeech(hiOnline, clipStartTimeMs = 1000L)
      val track = CharacterLipSyncTrack("ls_sync", "c1", "Kiran", keyframes = hiKeys)
      // At 1041ms (Frame 26 @ 24fps, inside "नमस्ते"), mouth must not be REST
      val poseDuringSpeech = LipSyncEngine.evaluateAtTimeMs(track, AudioTimelineController.frameToTimeMs(26, 24))
      assertTrue(poseDuringSpeech.viseme != Viseme.REST)
      // At 1500ms (inside silence pause [420..620] shifted by +1000ms -> [1420..1620]), mouth relaxes to REST
      val poseDuringSilence = LipSyncEngine.evaluateAtTimeMs(track, 1500L)
      assertEquals(Viseme.REST, poseDuringSilence.viseme)

      // 401 -> AUTH_ERROR
      nextStatusCode = 401
      val authErr = onlineAnalyzer.analyze(SpeechAnalysisRequest(assetId = "a_auth", buffer = speechWav))
      assertEquals(SpeechAnalysisStatus.AUTH_ERROR, authErr.status)

      // 429 -> RATE_LIMITED with Retry-After hint
      nextStatusCode = 429
      val rateErr = onlineAnalyzer.analyze(SpeechAnalysisRequest(assetId = "a_rate", buffer = speechWav))
      assertEquals(SpeechAnalysisStatus.RATE_LIMITED, rateErr.status)
      assertTrue(rateErr.statusMessage.contains("45s"))

      // Non-HTTPS remote URL -> rejected safely as AUTH_ERROR
      val insecureAnalyzer =
        OnlineSpeechAnalyzer(
          cloudSpeechService = ConfigurableCloudSpeechService(
            configProvider = { SpeechBackendConfig(baseUrl = "http://remote-host.example.com/v1/analyze") },
            dispatchers = mainTestDispatchers,
          ),
          dispatchers = mainTestDispatchers,
        )
      val insecureRes = insecureAnalyzer.analyze(SpeechAnalysisRequest(assetId = "a_insec", buffer = speechWav))
      assertEquals(SpeechAnalysisStatus.AUTH_ERROR, insecureRes.status)

      // Blank URL -> CONFIG_REQUIRED
      val unconfigured = OnlineSpeechAnalyzer(dispatchers = mainTestDispatchers)
      assertEquals(SpeechAnalysisStatus.CONFIG_REQUIRED, unconfigured.analyze(SpeechAnalysisRequest("a0", buffer = speechWav)).status)
    } finally {
      server.stop(0)
    }

    // Network failure against closed port -> NETWORK_ERROR
    val deadAnalyzer =
      OnlineSpeechAnalyzer(
        cloudSpeechService = ConfigurableCloudSpeechService(
          configProvider = { SpeechBackendConfig(baseUrl = "http://127.0.0.1:1/v1/analyze") },
          dispatchers = mainTestDispatchers,
        ),
        dispatchers = mainTestDispatchers,
      )
    val netErr = deadAnalyzer.analyze(SpeechAnalysisRequest(assetId = "a_net", buffer = speechWav))
    assertEquals(SpeechAnalysisStatus.NETWORK_ERROR, netErr.status)
  }

  // 5. End-to-End ViewModel Auto Lip Sync + Preserving Manual Keyframes + UI Controls Verification
  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `viewmodel auto syncs real wav speech preserves manual keyframes and exposes bilingual model ui`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, repo, db) = createViewModel(context, "Phase7AutoSync")
    val projId = vm.uiState.value.project!!.projectId
    val assetsDir = repo.getProjectAssetsDir(projId)

    val wavBuf =
      synthesizeFormantUtterance(
        listOf(
          SynthSegmentType.AA_VOWEL to 350L,
          SynthSegmentType.SILENCE to 200L,
          SynthSegmentType.IY_VOWEL to 350L,
        ),
      )
    val wavFile = File(assetsDir, "real_dialogue.wav")
    WavFileCodec.writeWav16(wavFile, wavBuf.sampleRateHz, 1, wavBuf.samplesFloat)
    val asset = AssetItem("a_real", "real_dialogue.wav", AssetType.AUDIO, "real_dialogue.wav", durationMs = wavBuf.durationMs)
    vm.attachAudioAsset(asset)
    drainUntilIdle { vm.uiState.value.project!!.audioTracks.isNotEmpty() }

    val callbacks = vm.buildAudioStudioCallbacks {}
    val clipId = vm.uiState.value.project!!.audioTracks.first().clips.first().clipId

    // Run offline Acoustic Formant analysis with autoGenerateLipSync = true
    callbacks.onRunSpeechAnalysis(
      asset.assetId,
      clipId,
      SpeechAnalysisMode.OFFLINE,
      "en-US",
      OfflineSpeechEngineMode.ACOUSTIC_FORMANT,
      "",
      true,
    )
    drainUntilIdle {
      val proj = vm.uiState.value.project!!
      !vm.uiState.value.isAnalyzingSpeech &&
        proj.speechAnalyses.isNotEmpty() &&
        proj.lipSyncTracks.firstOrNull()?.keyframes?.isNotEmpty() == true
    }

    val track1 = vm.uiState.value.project!!.lipSyncTracks.first()
    assertTrue("Auto sync must generate keyframes on timeline", track1.keyframes.isNotEmpty())

    // Add manual override keyframe at 450ms -> Viseme.TH
    callbacks.onSetManualVisemeAtTime(track1.lipSyncTrackId, 450L, Viseme.TH)
    drainUntilIdle {
      vm.uiState.value.project!!.lipSyncTracks.first().keyframes.any { it.isManualOverride && it.viseme == Viseme.TH }
    }

    // Re-run analysis & auto-sync -> manual Viseme.TH override MUST remain intact!
    callbacks.onRunSpeechAnalysis(
      asset.assetId,
      clipId,
      SpeechAnalysisMode.OFFLINE,
      "hi-IN",
      OfflineSpeechEngineMode.ACOUSTIC_FORMANT,
      "",
      true,
    )
    drainUntilIdle {
      val proj = vm.uiState.value.project!!
      !vm.uiState.value.isAnalyzingSpeech && proj.speechAnalyses.any { it.languageCode == "hi-IN" }
    }
    val trackAfterRegen = vm.uiState.value.project!!.lipSyncTracks.first()
    assertTrue(trackAfterRegen.keyframes.any { it.isManualOverride && it.viseme == Viseme.TH })
    db.close()

    // Compose UI Verification of bilingual chips, offline engines, Vosk Model Manager, and Online Config UI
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
    composeTestRule.onNodeWithTag("dock_tab_audio").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audio_subtab_speech_lip_sync").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("speech_lang_en_us").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("speech_lang_hi_in").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("offline_engine_vosk_asr").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("offline_engine_acoustic_formant").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("toggle_model_manager_chip").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("offline_model_manager_card").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("speech_model_install_vosk-model-small-en-us-0.15").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("speech_model_install_vosk-model-small-hi-0.22").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("speech_mode_online").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("online_backend_config_card").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("online_backend_url_input").performScrollTo().assertIsDisplayed()
  }
}
