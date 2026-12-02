package com.akstudio.animate.feature.audio.recording

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.VoiceRecordingMeta
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.engine.WavFileCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

interface VoiceRecorderBackend {
  fun start(sampleRateHz: Int): Boolean
  fun readChunk(outBuffer: ShortArray): Int
  fun stop()
}

class AndroidAudioRecordBackend : VoiceRecorderBackend {
  private var recorder: AudioRecord? = null

  @SuppressLint("MissingPermission")
  override fun start(sampleRateHz: Int): Boolean =
    try {
      stop()
      val minBuf =
        AudioRecord.getMinBufferSize(
          sampleRateHz,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRateHz / 4 * 2)
      val rec =
        AudioRecord(
          MediaRecorder.AudioSource.MIC,
          sampleRateHz,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          minBuf,
        )
      if (rec.state != AudioRecord.STATE_INITIALIZED) {
        rec.release()
        false
      } else {
        rec.startRecording()
        recorder = rec
        true
      }
    } catch (_: SecurityException) {
      false
    } catch (_: Exception) {
      false
    }

  override fun readChunk(outBuffer: ShortArray): Int =
    try {
      recorder?.read(outBuffer, 0, outBuffer.size) ?: -1
    } catch (_: Exception) {
      -1
    }

  override fun stop() {
    runCatching {
      recorder?.stop()
      recorder?.release()
    }
    recorder = null
  }
}

enum class VoiceRecordingStatus {
  IDLE,
  RECORDING,
  PAUSED,
  STOPPED,
  ERROR,
}

data class VoiceRecordingUiState(
  val status: VoiceRecordingStatus = VoiceRecordingStatus.IDLE,
  val elapsedMs: Long = 0L,
  val inputRmsLevel: Float = 0f,
  val inputPeakLevel: Float = 0f,
  val sampleRateHz: Int = 16000,
  val lastSavedBuffer: AudioPcmBuffer? = null,
  val lastErrorMessage: String? = null,
)

data class SavedVoiceTake(
  val meta: VoiceRecordingMeta,
  val asset: AssetItem,
  val buffer: AudioPcmBuffer,
)

class VoiceRecordingController(
  private val scope: CoroutineScope,
  private val dispatchers: AppDispatchers = AppDispatchers(),
  private val backendFactory: () -> VoiceRecorderBackend = { AndroidAudioRecordBackend() },
) {
  private val _state = MutableStateFlow(VoiceRecordingUiState())
  val state: StateFlow<VoiceRecordingUiState> = _state.asStateFlow()

  private var backend: VoiceRecorderBackend? = null
  private var captureJob: Job? = null
  private val recordedSamples = ArrayList<Float>(16000 * 10)
  @Volatile private var isPaused = false

  fun startRecording(sampleRateHz: Int = 16000): Boolean {
    stopCaptureJobOnly()
    synchronized(recordedSamples) { recordedSamples.clear() }
    isPaused = false
    val rec = backendFactory()
    if (!rec.start(sampleRateHz)) {
      _state.value =
        VoiceRecordingUiState(
          status = VoiceRecordingStatus.ERROR,
          sampleRateHz = sampleRateHz,
          lastErrorMessage = "Microphone unavailable or RECORD_AUDIO permission not granted.",
        )
      return false
    }
    backend = rec
    _state.value =
      VoiceRecordingUiState(
        status = VoiceRecordingStatus.RECORDING,
        elapsedMs = 0L,
        sampleRateHz = sampleRateHz,
      )
    launchCaptureLoop(rec, sampleRateHz)
    return true
  }

  fun pauseRecording() {
    if (_state.value.status != VoiceRecordingStatus.RECORDING) return
    isPaused = true
    _state.update { it.copy(status = VoiceRecordingStatus.PAUSED, inputRmsLevel = 0f) }
  }

  fun resumeRecording() {
    if (_state.value.status != VoiceRecordingStatus.PAUSED) return
    isPaused = false
    _state.update { it.copy(status = VoiceRecordingStatus.RECORDING) }
  }

  fun stopRecording(): AudioPcmBuffer? {
    captureJob?.cancel()
    captureJob = null
    backend?.stop()
    backend = null

    val floats = synchronized(recordedSamples) { recordedSamples.toFloatArray() }
    val sr = _state.value.sampleRateHz.coerceAtLeast(8000)
    val durMs = ((floats.size.toLong() * 1000L) / sr.toLong()).coerceAtLeast(0L)
    val buffer = AudioPcmBuffer(sampleRateHz = sr, channels = 1, samplesFloat = floats, durationMs = durMs)
    _state.update {
      it.copy(
        status = if (floats.isNotEmpty()) VoiceRecordingStatus.STOPPED else VoiceRecordingStatus.IDLE,
        elapsedMs = durMs,
        inputRmsLevel = 0f,
        lastSavedBuffer = if (floats.isNotEmpty()) buffer else null,
      )
    }
    return if (floats.isNotEmpty()) buffer else null
  }

  suspend fun saveTakeToAssets(
    assetsDir: File,
    takeName: String,
    buffer: AudioPcmBuffer? = _state.value.lastSavedBuffer,
  ): SavedVoiceTake? =
    withContext(dispatchers.io) {
      val pcm = buffer ?: return@withContext null
      if (pcm.samplesFloat.isEmpty()) return@withContext null
      assetsDir.mkdirs()
      val recordingId = IdGenerator.newId("vrec")
      val assetId = IdGenerator.newId("asset")
      val cleanName = takeName.trim().ifBlank { "Voice_${System.currentTimeMillis() % 10000}" }
      val safeBase = cleanName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val fileName = "${assetId}_$safeBase.wav"
      val wavFile = File(assetsDir, fileName)
      WavFileCodec.writeWav16(wavFile, pcm.sampleRateHz, 1, pcm.samplesFloat)
      val now = System.currentTimeMillis()
      val asset =
        AssetItem(
          assetId = assetId,
          name = "$cleanName.wav",
          assetType = AssetType.AUDIO,
          relativePath = fileName,
          mimeType = "audio/wav",
          durationMs = pcm.durationMs,
          fileSizeBytes = wavFile.length(),
          addedAtMillis = now,
        )
      val meta =
        VoiceRecordingMeta(
          recordingId = recordingId,
          name = cleanName,
          assetId = assetId,
          durationMs = pcm.durationMs,
          sampleRateHz = pcm.sampleRateHz,
          recordedAtMillis = now,
        )
      SavedVoiceTake(meta = meta, asset = asset, buffer = pcm)
    }

  private fun launchCaptureLoop(rec: VoiceRecorderBackend, sampleRateHz: Int) {
    captureJob =
      scope.launch(dispatchers.io) {
        val chunk = ShortArray((sampleRateHz / 25).coerceAtLeast(320))
        while (isActive && _state.value.status in setOf(VoiceRecordingStatus.RECORDING, VoiceRecordingStatus.PAUSED)) {
          val read = rec.readChunk(chunk)
          if (read <= 0) {
            kotlinx.coroutines.delay(10L)
            continue
          }
          if (isPaused) continue

          var sumSq = 0.0
          var peak = 0f
          synchronized(recordedSamples) {
            for (i in 0 until read) {
              val f = (chunk[i] / 32768f).coerceIn(-1f, 1f)
              recordedSamples.add(f)
              sumSq += (f * f).toDouble()
              val a = abs(f)
              if (a > peak) peak = a
            }
          }
          val totalSize = synchronized(recordedSamples) { recordedSamples.size }
          val rms = sqrt(sumSq / read.toDouble()).toFloat().coerceIn(0f, 1f)
          val elapsed = ((totalSize.toLong() * 1000L) / sampleRateHz.toLong()).coerceAtLeast(0L)
          _state.update {
            it.copy(
              elapsedMs = elapsed,
              inputRmsLevel = rms,
              inputPeakLevel = peak,
            )
          }
        }
      }
  }

  private fun stopCaptureJobOnly() {
    captureJob?.cancel()
    captureJob = null
    backend?.stop()
    backend = null
  }

  fun dispose() {
    stopCaptureJobOnly()
  }
}
