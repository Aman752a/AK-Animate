package com.akstudio.animate.feature.audio.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack as AndroidMediaAudioTrack
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.feature.audio.mixer.AudioMixerEngine
import com.akstudio.animate.feature.audio.mixer.MixerMeterSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

interface AudioSink {
  fun open(sampleRateHz: Int, channels: Int): Boolean
  fun write(pcm16: ShortArray, count: Int)
  fun flush()
  fun close()
}

class NoOpAudioSink : AudioSink {
  override fun open(sampleRateHz: Int, channels: Int): Boolean = true
  override fun write(pcm16: ShortArray, count: Int) = Unit
  override fun flush() = Unit
  override fun close() = Unit
}

class RecordingAudioSink : AudioSink {
  val writtenWindows = ArrayList<ShortArray>()
  var sampleRateHz: Int = 44100
  var channels: Int = 2

  override fun open(sampleRateHz: Int, channels: Int): Boolean {
    this.sampleRateHz = sampleRateHz
    this.channels = channels
    return true
  }

  override fun write(pcm16: ShortArray, count: Int) {
    writtenWindows.add(pcm16.copyOf(count))
  }

  override fun flush() = Unit
  override fun close() = Unit
}

class AndroidAudioSink : AudioSink {
  private var track: AndroidMediaAudioTrack? = null

  override fun open(sampleRateHz: Int, channels: Int): Boolean =
    runCatching {
      close()
      val chMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
      val minBuf =
        AndroidMediaAudioTrack.getMinBufferSize(
          sampleRateHz,
          chMask,
          AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRateHz / 5 * channels * 2)

      val built =
        AndroidMediaAudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build(),
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setSampleRate(sampleRateHz)
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setChannelMask(chMask)
              .build(),
          )
          .setBufferSizeInBytes(minBuf)
          .setTransferMode(AndroidMediaAudioTrack.MODE_STREAM)
          .build()
      built.play()
      track = built
      true
    }.getOrDefault(false)

  override fun write(pcm16: ShortArray, count: Int) {
    runCatching {
      track?.write(pcm16, 0, count)
    }
  }

  override fun flush() {
    runCatching {
      track?.pause()
      track?.flush()
      track?.play()
    }
  }

  override fun close() {
    runCatching {
      track?.pause()
      track?.flush()
      track?.stop()
      track?.release()
    }
    track = null
  }
}

data class AudioPlaybackState(
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val isLooping: Boolean = false,
  val meters: MixerMeterSnapshot = MixerMeterSnapshot(),
  val lastError: String? = null,
)

class AudioPlaybackEngine(
  private val scope: CoroutineScope,
  private val decoder: AudioDecoder = AudioDecoder(),
  private val dispatchers: AppDispatchers = AppDispatchers(),
  private val sinkFactory: () -> AudioSink = { AndroidAudioSink() },
) {
  private val _state = MutableStateFlow(AudioPlaybackState())
  val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

  @Volatile private var currentProject: AnimationProject? = null
  @Volatile private var currentAssetsDir: File? = null
  @Volatile private var decodedBuffers: Map<String, AudioPcmBuffer> = emptyMap()
  private var playbackJob: Job? = null
  private var scrubJob: Job? = null
  private var activeSink: AudioSink? = null

  fun updateProjectSnapshot(project: AnimationProject, assetsDir: File?) {
    currentProject = project
    currentAssetsDir = assetsDir
  }

  fun preloadProjectAudio(project: AnimationProject, assetsDir: File?) {
    currentProject = project
    currentAssetsDir = assetsDir
    if (assetsDir == null) return
    scope.launch(dispatchers.io) {
      loadReferencedBuffers(project, assetsDir)
    }
  }

  fun play(
    project: AnimationProject,
    assetsDir: File?,
    startTimeMs: Long = _state.value.positionMs,
    maxDurationMs: Long = computeTimelineAudioEndMs(project),
    isLooping: Boolean = false,
  ) {
    currentProject = project
    currentAssetsDir = assetsDir
    playbackJob?.cancel()
    val safeEnd = maxDurationMs.coerceAtLeast(1000L)
    val startPos = startTimeMs.coerceIn(0L, safeEnd)
    _state.update { it.copy(isPlaying = true, positionMs = startPos, isLooping = isLooping, lastError = null) }

    playbackJob =
      scope.launch(dispatchers.io) {
        val buffers = if (assetsDir != null) loadReferencedBuffers(project, assetsDir) else decodedBuffers
        val sink = sinkFactory()
        activeSink = sink
        sink.open(OUTPUT_SAMPLE_RATE, 2)
        val chunkMs = 30L
        var cursorMs = startPos
        val startWallMs = System.currentTimeMillis()
        var renderedAudioMs = 0L

        try {
          while (_state.value.isPlaying) {
            val proj = currentProject ?: break
            val totalSpanMs = computeTimelineAudioEndMs(proj).coerceAtLeast(safeEnd)
            if (cursorMs >= totalSpanMs) {
              if (_state.value.isLooping) {
                cursorMs = 0L
              } else {
                break
              }
            }
            val mixed =
              AudioMixerEngine.mixWindow(
                tracks = proj.audioTracks,
                mixerSettings = proj.audioMixer,
                buffersByAssetId = buffers,
                windowStartMs = cursorMs,
                windowDurationMs = chunkMs,
                outputSampleRateHz = OUTPUT_SAMPLE_RATE,
                fps = proj.fps,
              )
            val pcm16 =
              ShortArray(mixed.interleavedStereo.size) { i ->
                (mixed.interleavedStereo[i] * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
              }
            sink.write(pcm16, pcm16.size)
            cursorMs += chunkMs
            renderedAudioMs += chunkMs
            _state.update { it.copy(positionMs = cursorMs, meters = mixed.meters) }

            val elapsedWall = System.currentTimeMillis() - startWallMs
            val aheadMs = renderedAudioMs - elapsedWall
            if (aheadMs > 20L) {
              delay((aheadMs - 10L).coerceAtMost(chunkMs))
            }
          }
        } finally {
          sink.close()
          if (activeSink === sink) activeSink = null
          _state.update { it.copy(isPlaying = false, meters = MixerMeterSnapshot()) }
        }
      }
  }

  fun seekTo(timeMs: Long) {
    val clamped = timeMs.coerceAtLeast(0L)
    _state.update { it.copy(positionMs = clamped) }
    val proj = currentProject
    if (_state.value.isPlaying && proj != null) {
      play(proj, currentAssetsDir, startTimeMs = clamped, isLooping = _state.value.isLooping)
    }
  }

  fun scrubPreview(project: AnimationProject, assetsDir: File?, timeMs: Long) {
    currentProject = project
    currentAssetsDir = assetsDir
    val clamped = timeMs.coerceAtLeast(0L)
    _state.update { it.copy(positionMs = clamped) }
    if (_state.value.isPlaying || assetsDir == null) return
    scrubJob?.cancel()
    scrubJob =
      scope.launch(dispatchers.io) {
        val buffers = loadReferencedBuffers(project, assetsDir)
        val mixed =
          AudioMixerEngine.mixWindow(
            tracks = project.audioTracks,
            mixerSettings = project.audioMixer,
            buffersByAssetId = buffers,
            windowStartMs = clamped,
            windowDurationMs = 45L,
            outputSampleRateHz = OUTPUT_SAMPLE_RATE,
            fps = project.fps,
          )
        _state.update { it.copy(meters = mixed.meters) }
        if (mixed.meters.masterPeakLeft > 0.002f || mixed.meters.masterPeakRight > 0.002f) {
          val sink = sinkFactory()
          try {
            if (sink.open(OUTPUT_SAMPLE_RATE, 2)) {
              val pcm16 =
                ShortArray(mixed.interleavedStereo.size) { i ->
                  (mixed.interleavedStereo[i] * 32767f).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                }
              sink.write(pcm16, pcm16.size)
              delay(45L)
            }
          } finally {
            sink.close()
          }
        }
      }
  }

  suspend fun previewBuffer(buffer: AudioPcmBuffer) =
    withContext(dispatchers.io) {
      val sink = sinkFactory()
      try {
        if (!sink.open(buffer.sampleRateHz, buffer.channels.coerceIn(1, 2))) return@withContext
        val pcm16 =
          ShortArray(buffer.samplesFloat.size) { i ->
            (buffer.samplesFloat[i] * 32767f).roundToInt()
              .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
              .toShort()
          }
        sink.write(pcm16, pcm16.size)
        delay(buffer.durationMs.coerceIn(100L, 15_000L))
      } finally {
        sink.close()
      }
    }

  fun pause(): Long {
    playbackJob?.cancel()
    playbackJob = null
    activeSink?.close()
    activeSink = null
    _state.update { it.copy(isPlaying = false, meters = MixerMeterSnapshot()) }
    return _state.value.positionMs
  }

  fun stop(): Long {
    playbackJob?.cancel()
    playbackJob = null
    scrubJob?.cancel()
    activeSink?.close()
    activeSink = null
    _state.update { it.copy(isPlaying = false, positionMs = 0L, meters = MixerMeterSnapshot()) }
    return 0L
  }

  fun dispose() {
    stop()
  }

  private fun loadReferencedBuffers(project: AnimationProject, assetsDir: File): Map<String, AudioPcmBuffer> {
    val assetsById = project.assets.associateBy { it.assetId }
    val referencedAssetIds =
      buildSet {
        for (track in project.audioTracks) {
          if (track.assetId.isNotBlank()) add(track.assetId)
          for (clip in track.clips) add(clip.assetId)
        }
      }
    val map = HashMap<String, AudioPcmBuffer>()
    for (assetId in referencedAssetIds) {
      val asset = assetsById[assetId] ?: continue
      val file = File(assetsDir, asset.relativePath)
      val res = decoder.decodeFileBlocking(file)
      if (res.status == AudioDecodeStatus.OK && res.buffer != null) {
        map[assetId] = res.buffer
      }
    }
    decodedBuffers = map
    return map
  }

  companion object {
    const val OUTPUT_SAMPLE_RATE = 44100

    fun computeTimelineAudioEndMs(project: AnimationProject): Long {
      val fps = project.fps.coerceAtLeast(1)
      val sceneEndMs = ((project.activeScene?.totalFrames ?: 120).toLong() * 1000L) / fps
      var maxClipEnd = sceneEndMs
      for (track in project.audioTracks) {
        for (clip in track.clips) {
          if (clip.endTimeMs > maxClipEnd) maxClipEnd = clip.endTimeMs
        }
      }
      return maxClipEnd
    }
  }
}
