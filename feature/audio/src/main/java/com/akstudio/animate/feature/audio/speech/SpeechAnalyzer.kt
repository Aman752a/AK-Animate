package com.akstudio.animate.feature.audio.speech

import android.content.Context
import android.speech.SpeechRecognizer
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.OfflineSpeechEngineMode
import com.akstudio.animate.core.model.PhonemeTimestamp
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.SpeechAnalysisResult
import com.akstudio.animate.core.model.SpeechAnalysisStatus
import com.akstudio.animate.core.model.SpeechSegment
import com.akstudio.animate.core.model.WordTimestamp
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.engine.WavFileCodec
import com.akstudio.animate.feature.audio.lipsync.PhonemeVisemeMapper
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

data class SpeechAnalysisRequest(
  val assetId: String,
  val clipId: String? = null,
  val buffer: AudioPcmBuffer?,
  val languageCode: String = "en-US",
  val userScriptHint: String = "",
  val silenceThresholdRms: Float = 0.012f,
  val offlineEngineMode: OfflineSpeechEngineMode = OfflineSpeechEngineMode.VOSK_ASR,
)

data class SpeechBackendConfig(
  val baseUrl: String = "",
  val apiKey: String = "",
  val modelName: String = "whisper-1",
  val maxUploadBytes: Int = 24 * 1024 * 1024,
)

interface SpeechAnalyzer {
  val mode: SpeechAnalysisMode
  suspend fun analyze(request: SpeechAnalysisRequest): SpeechAnalysisResult
}

/**
 * Deterministic acoustic Voice Activity Detection (RMS energy + Zero-Crossing Rate) that splits an
 * audio buffer into true speech vs silence intervals. Never fabricates words or phonemes.
 */
object LocalVadAnalyzer {

  fun detectSegments(
    buffer: AudioPcmBuffer,
    silenceThresholdRms: Float = 0.012f,
    windowMs: Long = 30L,
  ): List<SpeechSegment> {
    val mono = buffer.toMonoSamples()
    if (mono.isEmpty() || buffer.sampleRateHz <= 0) return emptyList()

    val windowSamples = ((buffer.sampleRateHz * windowMs) / 1000L).toInt().coerceAtLeast(64)
    val totalWindows = (mono.size + windowSamples - 1) / windowSamples
    if (totalWindows == 0) return emptyList()

    val activeFlags = BooleanArray(totalWindows)
    val windowRms = FloatArray(totalWindows)

    for (w in 0 until totalWindows) {
      val s = w * windowSamples
      val e = min(mono.size, s + windowSamples)
      val len = (e - s).coerceAtLeast(1)
      var sumSq = 0.0
      var zeroCrossings = 0
      var prev = mono[s]
      for (i in s until e) {
        val sample = mono[i]
        sumSq += (sample * sample).toDouble()
        if ((sample >= 0f && prev < 0f) || (sample < 0f && prev >= 0f)) {
          zeroCrossings++
        }
        prev = sample
      }
      val rms = sqrt(sumSq / len.toDouble()).toFloat()
      val zcr = zeroCrossings.toFloat() / len.toFloat()
      windowRms[w] = rms
      // Speech carries energy above floor with plausible vocal ZCR range
      activeFlags[w] = rms >= silenceThresholdRms && zcr <= 0.48f
    }

    // Smooth single-window dips inside speech
    for (w in 1 until totalWindows - 1) {
      if (!activeFlags[w] && activeFlags[w - 1] && activeFlags[w + 1]) {
        activeFlags[w] = true
      }
    }

    val segments = ArrayList<SpeechSegment>()
    var segStartW = 0
    var curSpeech = activeFlags[0]

    for (w in 1..totalWindows) {
      val boundary = w == totalWindows || activeFlags[w] != curSpeech
      if (boundary) {
        val startMs = ((segStartW.toLong() * windowSamples) * 1000L) / buffer.sampleRateHz
        val endSample = min(mono.size, w * windowSamples)
        val endMs = max(startMs + 10L, (endSample.toLong() * 1000L) / buffer.sampleRateHz)
        var rmsAcc = 0f
        for (k in segStartW until w) rmsAcc += windowRms[k]
        val avgRms = rmsAcc / (w - segStartW).coerceAtLeast(1)
        segments.add(
          SpeechSegment(
            segmentId = IdGenerator.newId("seg"),
            startMs = startMs,
            endMs = endMs,
            isSpeech = curSpeech,
            averageRms = avgRms,
            label = if (curSpeech) "Speech" else "Silence",
          ),
        )
        if (w < totalWindows) {
          segStartW = w
          curSpeech = activeFlags[w]
        }
      }
    }
    return segments
  }
}

interface CloudSpeechService {
  val isConfigured: Boolean
  suspend fun transcribeAndAlign(request: SpeechAnalysisRequest, vadSegments: List<SpeechSegment>): SpeechAnalysisResult
}

@Serializable
internal data class CloudWordPayload(
  val word: String = "",
  val startMs: Long? = null,
  val endMs: Long? = null,
  val start: Double? = null,
  val end: Double? = null,
  val confidence: Float = 1f,
)

@Serializable
internal data class CloudPhonemePayload(
  val phoneme: String = "",
  val word: String = "",
  val startMs: Long? = null,
  val endMs: Long? = null,
  val start: Double? = null,
  val end: Double? = null,
  val confidence: Float = 1f,
)

@Serializable
internal data class CloudSpeechResponsePayload(
  val transcript: String = "",
  val text: String = "",
  val languageCode: String = "",
  val engine: String = "",
  val words: List<CloudWordPayload> = emptyList(),
  val phonemes: List<CloudPhonemePayload> = emptyList(),
)

/**
 * Optional, configurable HTTPS backend integration for cloud speech-to-phoneme analysis.
 * Credentials are injected strictly through BuildConfig/Secrets (never hardcoded in Android source).
 */
class ConfigurableCloudSpeechService(
  private val configProvider: () -> SpeechBackendConfig = { SpeechBackendConfig() },
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(60, TimeUnit.SECONDS)
      .build(),
  private val dispatchers: AppDispatchers = AppDispatchers(),
) : CloudSpeechService {
  private val json = Json { ignoreUnknownKeys = true }

  override val isConfigured: Boolean
    get() = configProvider().baseUrl.trim().isNotEmpty()

  override suspend fun transcribeAndAlign(
    request: SpeechAnalysisRequest,
    vadSegments: List<SpeechSegment>,
  ): SpeechAnalysisResult =
    withContext(dispatchers.io) {
      val cfg = configProvider()
      val endpoint = cfg.baseUrl.trim()
      if (endpoint.isEmpty()) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.CONFIG_REQUIRED,
          statusMessage =
            "Online Speech backend URL not configured. Set SPEECH_BACKEND_URL & SPEECH_BACKEND_API_KEY in AI Studio Secrets, or use Offline Acoustic Formant / Vosk ASR.",
          languageCode = request.languageCode,
          segments = vadSegments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      if (!isAllowedEndpoint(endpoint)) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.AUTH_ERROR,
          statusMessage = "Rejected insecure speech backend URL. HTTPS is required for remote hosts.",
          languageCode = request.languageCode,
          segments = vadSegments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      val buffer = request.buffer
        ?: return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.INVALID_AUDIO,
          statusMessage = "Audio buffer missing for online upload.",
          languageCode = request.languageCode,
          segments = vadSegments,
          analyzedAtMillis = System.currentTimeMillis(),
        )

      val resampled = PcmResampler.resampleTo16kMono(buffer)
      val wavBytes = WavFileCodec.encodeWav16Bytes(PcmResampler.TARGET_SAMPLE_RATE_HZ, 1, resampled)
      if (wavBytes.size > cfg.maxUploadBytes) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.INVALID_AUDIO,
          statusMessage = "Audio WAV (${wavBytes.size / (1024 * 1024)} MB) exceeds upload limit.",
          languageCode = request.languageCode,
          segments = vadSegments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      val multipartBuilder =
        MultipartBody.Builder()
          .setType(MultipartBody.FORM)
          .addFormDataPart("language", request.languageCode)
          .addFormDataPart("model", cfg.modelName)
          .addFormDataPart("timestamps", "word,phoneme")
          .addFormDataPart(
            name = "file",
            filename = "speech.wav",
            body = wavBytes.toRequestBody("audio/wav".toMediaType()),
          )
      if (request.userScriptHint.isNotBlank()) {
        multipartBuilder.addFormDataPart("prompt", request.userScriptHint.trim())
      }

      val reqBuilder =
        Request.Builder()
          .url(endpoint)
          .header("Accept", "application/json")
          .post(multipartBuilder.build())
      if (cfg.apiKey.isNotBlank()) {
        reqBuilder.header("Authorization", "Bearer ${cfg.apiKey.trim()}")
      }

      try {
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
          when (resp.code) {
            401, 403 ->
              return@withContext SpeechAnalysisResult(
                analysisId = IdGenerator.newId("speech"),
                assetId = request.assetId,
                clipId = request.clipId,
                mode = SpeechAnalysisMode.ONLINE,
                status = SpeechAnalysisStatus.AUTH_ERROR,
                statusMessage =
                  "Online speech authentication failed (HTTP ${resp.code}). Verify SPEECH_BACKEND_API_KEY in AI Studio Secrets.",
                languageCode = request.languageCode,
                segments = vadSegments,
                analyzedAtMillis = System.currentTimeMillis(),
              )
            429 -> {
              val retryAfter = resp.header("Retry-After")?.let { " Retry after ${it}s." }.orEmpty()
              return@withContext SpeechAnalysisResult(
                analysisId = IdGenerator.newId("speech"),
                assetId = request.assetId,
                clipId = request.clipId,
                mode = SpeechAnalysisMode.ONLINE,
                status = SpeechAnalysisStatus.RATE_LIMITED,
                statusMessage = "Online speech rate limit reached (HTTP 429).$retryAfter Switch to Offline mode or wait before retrying.",
                languageCode = request.languageCode,
                segments = vadSegments,
                analyzedAtMillis = System.currentTimeMillis(),
              )
            }
            413 ->
              return@withContext SpeechAnalysisResult(
                analysisId = IdGenerator.newId("speech"),
                assetId = request.assetId,
                clipId = request.clipId,
                mode = SpeechAnalysisMode.ONLINE,
                status = SpeechAnalysisStatus.INVALID_AUDIO,
                statusMessage = "Audio payload rejected by speech server (HTTP 413 Payload Too Large).",
                languageCode = request.languageCode,
                segments = vadSegments,
                analyzedAtMillis = System.currentTimeMillis(),
              )
          }

          if (!resp.isSuccessful) {
            return@withContext SpeechAnalysisResult(
              analysisId = IdGenerator.newId("speech"),
              assetId = request.assetId,
              clipId = request.clipId,
              mode = SpeechAnalysisMode.ONLINE,
              status = SpeechAnalysisStatus.NETWORK_ERROR,
              statusMessage = "Online speech server error (HTTP ${resp.code}).",
              languageCode = request.languageCode,
              segments = vadSegments,
              analyzedAtMillis = System.currentTimeMillis(),
            )
          }

          val rawBody = resp.body?.string().orEmpty()
          val parsed = runCatching { json.decodeFromString<CloudSpeechResponsePayload>(rawBody) }.getOrNull()
          if (parsed == null) {
            return@withContext SpeechAnalysisResult(
              analysisId = IdGenerator.newId("speech"),
              assetId = request.assetId,
              clipId = request.clipId,
              mode = SpeechAnalysisMode.ONLINE,
              status = SpeechAnalysisStatus.NETWORK_ERROR,
              statusMessage = "Invalid JSON payload from online speech backend.",
              languageCode = request.languageCode,
              segments = vadSegments,
              analyzedAtMillis = System.currentTimeMillis(),
            )
          }

          val resolvedTranscript = parsed.transcript.ifBlank { parsed.text }.trim()
          val words =
            parsed.words.mapNotNull { w ->
              val clean = w.word.trim()
              if (clean.isEmpty()) return@mapNotNull null
              val sMs = w.startMs ?: ((w.start ?: 0.0) * 1000.0).roundToLong()
              val eMs = w.endMs ?: ((w.end ?: (sMs / 1000.0 + 0.15)) * 1000.0).roundToLong()
              WordTimestamp(
                wordId = IdGenerator.newId("word"),
                word = clean,
                startMs = sMs.coerceAtLeast(0L),
                endMs = max(sMs.coerceAtLeast(0L) + 20L, eMs),
                confidence = w.confidence.coerceIn(0f, 1f),
              )
            }
          val explicitPhonemes =
            parsed.phonemes.mapNotNull { p ->
              val cleanPh = PhonemeVisemeMapper.normalizePhonemeToken(p.phoneme)
              if (cleanPh.isEmpty()) return@mapNotNull null
              val sMs = p.startMs ?: ((p.start ?: 0.0) * 1000.0).roundToLong()
              val eMs = p.endMs ?: ((p.end ?: (sMs / 1000.0 + 0.06)) * 1000.0).roundToLong()
              PhonemeTimestamp(
                phonemeId = IdGenerator.newId("ph"),
                phoneme = cleanPh,
                word = p.word,
                startMs = sMs.coerceAtLeast(0L),
                endMs = max(sMs.coerceAtLeast(0L) + 15L, eMs),
                confidence = p.confidence.coerceIn(0f, 1f),
              )
            }

          val finalWords: List<WordTimestamp>
          val finalPhonemes: List<PhonemeTimestamp>
          when {
            explicitPhonemes.isNotEmpty() -> {
              finalWords = words
              finalPhonemes = explicitPhonemes
            }
            words.isNotEmpty() -> {
              finalWords = words
              finalPhonemes = VoskJsonResultParser.expandWordsToPhonemes(words)
            }
            resolvedTranscript.isNotEmpty() -> {
              val aligned =
                PhonemeVisemeMapper.alignTranscriptToSegments(
                  transcript = resolvedTranscript,
                  segments = vadSegments,
                  fallbackDurationMs = buffer.durationMs,
                )
              finalWords = aligned.first
              finalPhonemes = aligned.second
            }
            else -> {
              finalWords = emptyList()
              finalPhonemes = emptyList()
            }
          }

          val resolvedLang = parsed.languageCode.ifBlank { request.languageCode }
          val resolvedEngine = parsed.engine.ifBlank { "Cloud Speech (${cfg.modelName})" }
          SpeechAnalysisResult(
            analysisId = IdGenerator.newId("speech"),
            assetId = request.assetId,
            clipId = request.clipId,
            mode = SpeechAnalysisMode.ONLINE,
            status = SpeechAnalysisStatus.SUCCESS,
            statusMessage =
              if (finalPhonemes.isEmpty()) "Online analysis completed with no recognized speech words."
              else "Online speech recognized ${finalWords.size} words & ${finalPhonemes.size} phonemes ($resolvedLang).",
            languageCode = resolvedLang,
            transcript = resolvedTranscript,
            words = finalWords,
            phonemes = finalPhonemes,
            segments = vadSegments,
            analyzedAtMillis = System.currentTimeMillis(),
            engineUsed = resolvedEngine,
            isAcousticOnly = false,
          )
        }
      } catch (e: IOException) {
        SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.NETWORK_ERROR,
          statusMessage = "Network error reaching speech backend: ${e.message ?: "Timeout / Unreachable"}",
          languageCode = request.languageCode,
          segments = vadSegments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }
    }

  private fun isAllowedEndpoint(url: String): Boolean {
    val lower = url.lowercase()
    return lower.startsWith("https://") ||
      lower.startsWith("http://127.0.0.1") ||
      lower.startsWith("http://localhost")
  }
}

class OfflineSpeechAnalyzer(
  private val context: Context? = null,
  private val dispatchers: AppDispatchers = AppDispatchers(),
  private val offlineSttAvailableOverride: Boolean? = null,
  private val modelManager: SpeechModelManager? = null,
  private val voskEngine: VoskSpeechEngine = AndroidVoskSpeechEngine(),
) : SpeechAnalyzer {
  override val mode: SpeechAnalysisMode = SpeechAnalysisMode.OFFLINE

  fun isDeviceSpeechRecognitionAvailable(): Boolean {
    offlineSttAvailableOverride?.let { return it }
    val ctx = context ?: return false
    return runCatching { SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)
  }

  override suspend fun analyze(request: SpeechAnalysisRequest): SpeechAnalysisResult =
    withContext(dispatchers.default) {
      val buffer = request.buffer
      if (buffer == null || buffer.frameCount == 0) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.OFFLINE,
          status = SpeechAnalysisStatus.INVALID_AUDIO,
          statusMessage = "Audio file is missing or contains no readable PCM audio.",
          languageCode = request.languageCode,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      val segments = LocalVadAnalyzer.detectSegments(buffer, request.silenceThresholdRms)
      val speechCount = segments.count { it.isSpeech }

      // 1. If user supplied a dialogue script, align their real words & phonemes onto the detected VAD segments.
      val cleanHint = request.userScriptHint.trim()
      if (cleanHint.isNotEmpty()) {
        val (words, phonemes) =
          PhonemeVisemeMapper.alignTranscriptToSegments(
            transcript = cleanHint,
            segments = segments,
            fallbackDurationMs = buffer.durationMs,
          )
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.OFFLINE,
          status = SpeechAnalysisStatus.SUCCESS,
          statusMessage =
            "Aligned ${words.size} script words and ${phonemes.size} phonemes across $speechCount detected speech segments (${request.languageCode}).",
          languageCode = request.languageCode,
          transcript = cleanHint,
          words = words,
          phonemes = phonemes,
          segments = segments,
          analyzedAtMillis = System.currentTimeMillis(),
          engineUsed = "Script Alignment (${request.languageCode})",
          isAcousticOnly = false,
        )
      }

      // 2. Bundled offline Acoustic Formant DSP phoneme-viseme model (works 100% offline with zero downloads)
      if (request.offlineEngineMode == OfflineSpeechEngineMode.ACOUSTIC_FORMANT) {
        val acousticPhonemes = AcousticFormantModel.analyzeFormantPhonemes(buffer, segments, request.silenceThresholdRms)
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.OFFLINE,
          status = SpeechAnalysisStatus.SUCCESS,
          statusMessage =
            if (acousticPhonemes.isEmpty()) {
              "Acoustic Formant DSP (${AcousticFormantModel.MODEL_ID}) found $speechCount speech segments; audio is silent or below threshold."
            } else {
              "Extracted ${acousticPhonemes.size} timestamped acoustic phoneme/viseme events via ${AcousticFormantModel.MODEL_ID} across $speechCount speech segments."
            },
          languageCode = request.languageCode,
          transcript = "",
          words = emptyList(),
          phonemes = acousticPhonemes,
          segments = segments,
          analyzedAtMillis = System.currentTimeMillis(),
          engineUsed = AcousticFormantModel.MODEL_ID,
          isAcousticOnly = true,
        )
      }

      // 3. Offline Vosk Kaldi ASR model execution (word + phoneme timestamps)
      if (offlineSttAvailableOverride == false) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.OFFLINE,
          status = SpeechAnalysisStatus.MODEL_UNAVAILABLE,
          statusMessage =
            "Offline Vosk ASR model disabled or unavailable. Detected $speechCount active speech segments via local VAD. " +
              "Switch to Acoustic Formant DSP or enter a dialogue script.",
          languageCode = request.languageCode,
          segments = segments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      val spec = SpeechModelCatalog.findByLanguage(request.languageCode)
      val modelDir = modelManager?.resolveInstalledModelDir(request.languageCode)
      if (modelDir == null) {
        val modelHint = spec?.let { "${it.modelId} (v${it.version})" } ?: request.languageCode
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.OFFLINE,
          status = SpeechAnalysisStatus.MODEL_UNAVAILABLE,
          statusMessage =
            "Offline Vosk model $modelHint is not installed. Install it in Offline Model Manager, or switch to Acoustic Formant DSP.",
          languageCode = request.languageCode,
          segments = segments,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }

      when (val outcome = voskEngine.recognizeAudio(modelDir, buffer, request.languageCode)) {
        is VoskRecognitionOutcome.Success ->
          SpeechAnalysisResult(
            analysisId = IdGenerator.newId("speech"),
            assetId = request.assetId,
            clipId = request.clipId,
            mode = SpeechAnalysisMode.OFFLINE,
            status = SpeechAnalysisStatus.SUCCESS,
            statusMessage =
              if (outcome.words.isEmpty()) {
                "Vosk ASR (${spec?.modelId ?: request.languageCode}) processed audio ($speechCount speech segments), no words recognized."
              } else {
                "Vosk ASR (${spec?.modelId ?: request.languageCode}) recognized ${outcome.words.size} words & ${outcome.phonemes.size} phonemes."
              },
            languageCode = request.languageCode,
            transcript = outcome.transcript,
            words = outcome.words,
            phonemes = outcome.phonemes,
            segments = segments,
            analyzedAtMillis = System.currentTimeMillis(),
            engineUsed = "Vosk ASR (${spec?.modelId ?: request.languageCode})",
            isAcousticOnly = false,
          )
        is VoskRecognitionOutcome.ModelUnavailable ->
          SpeechAnalysisResult(
            analysisId = IdGenerator.newId("speech"),
            assetId = request.assetId,
            clipId = request.clipId,
            mode = SpeechAnalysisMode.OFFLINE,
            status = SpeechAnalysisStatus.MODEL_UNAVAILABLE,
            statusMessage = "${outcome.reason} Detected $speechCount speech segments via VAD; switch to Acoustic Formant DSP or check model.",
            languageCode = request.languageCode,
            segments = segments,
            analyzedAtMillis = System.currentTimeMillis(),
          )
        is VoskRecognitionOutcome.Error ->
          SpeechAnalysisResult(
            analysisId = IdGenerator.newId("speech"),
            assetId = request.assetId,
            clipId = request.clipId,
            mode = SpeechAnalysisMode.OFFLINE,
            status = SpeechAnalysisStatus.MODEL_UNAVAILABLE,
            statusMessage = outcome.reason,
            languageCode = request.languageCode,
            segments = segments,
            analyzedAtMillis = System.currentTimeMillis(),
          )
      }
    }
}

class OnlineSpeechAnalyzer(
  private val cloudSpeechService: CloudSpeechService = ConfigurableCloudSpeechService(),
  private val dispatchers: AppDispatchers = AppDispatchers(),
) : SpeechAnalyzer {
  override val mode: SpeechAnalysisMode = SpeechAnalysisMode.ONLINE

  override suspend fun analyze(request: SpeechAnalysisRequest): SpeechAnalysisResult =
    withContext(dispatchers.io) {
      val buffer = request.buffer
      if (buffer == null || buffer.frameCount == 0) {
        return@withContext SpeechAnalysisResult(
          analysisId = IdGenerator.newId("speech"),
          assetId = request.assetId,
          clipId = request.clipId,
          mode = SpeechAnalysisMode.ONLINE,
          status = SpeechAnalysisStatus.INVALID_AUDIO,
          statusMessage = "Audio file is missing or contains no readable PCM audio.",
          languageCode = request.languageCode,
          analyzedAtMillis = System.currentTimeMillis(),
        )
      }
      val vadSegments = LocalVadAnalyzer.detectSegments(buffer, request.silenceThresholdRms)
      cloudSpeechService.transcribeAndAlign(request, vadSegments)
    }
}
