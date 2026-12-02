package com.akstudio.animate.feature.timeline

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI-independent playback clock controller that steps frames accurately using a monotonic
 * nanosecond accumulator based on project FPS (12, 15, 24, 25, 30, 60, etc.) without blocking
 * the main thread or accumulating fixed-delay drift.
 */
class PlaybackController(
  private val scope: CoroutineScope,
  private val nanoTimeProvider: () -> Long = System::nanoTime,
  private val onFrameChanged: (frameNumber: Int, isPlaying: Boolean) -> Unit = { _, _ -> },
) {
  private val _state = MutableStateFlow(PlaybackState())
  val state: StateFlow<PlaybackState> = _state.asStateFlow()

  private var playbackJob: Job? = null

  fun syncDocument(
    currentFrame: Int,
    totalFrames: Int,
    fps: Int,
    isLooping: Boolean,
  ) {
    val safeTotal = totalFrames.coerceAtLeast(1)
    val safeFrame = currentFrame.coerceIn(1, safeTotal)
    val safeFps = SupportedFpsPresets.normalizeFps(fps)
    _state.update {
      it.copy(
        currentFrame = safeFrame,
        totalFrames = safeTotal,
        fps = safeFps,
        isLooping = isLooping,
      )
    }
  }

  fun play(
    totalFrames: Int,
    fps: Int,
    startFromFrame: Int = _state.value.currentFrame,
    isLooping: Boolean = _state.value.isLooping,
  ) {
    val safeTotal = totalFrames.coerceAtLeast(1)
    val safeFps = SupportedFpsPresets.normalizeFps(fps)
    val initialFrame =
      if (startFromFrame >= safeTotal && !isLooping) 1 else startFromFrame.coerceIn(1, safeTotal)

    playbackJob?.cancel()
    _state.value =
      PlaybackState(
        isPlaying = true,
        isLooping = isLooping,
        currentFrame = initialFrame,
        startFrame = initialFrame,
        totalFrames = safeTotal,
        fps = safeFps,
      )
    onFrameChanged(initialFrame, true)

    playbackJob =
      scope.launch {
        var lastTickNs = nanoTimeProvider()
        var accumulatorNs = 0L
        while (_state.value.isPlaying) {
          val cur = _state.value
          val frameDurationNs = (1_000_000_000L / cur.fps.coerceIn(1, 120)).coerceAtLeast(1_000_000L)
          val sleepMs = (frameDurationNs / 2_000_000L).coerceIn(4L, 16L)
          delay(sleepMs)

          val nowNs = nanoTimeProvider()
          val elapsedNs = (nowNs - lastTickNs).coerceIn(0L, frameDurationNs * 4L)
          lastTickNs = nowNs
          accumulatorNs += elapsedNs

          if (accumulatorNs >= frameDurationNs) {
            val steps = (accumulatorNs / frameDurationNs).toInt().coerceAtLeast(1)
            accumulatorNs %= frameDurationNs
            advanceBySteps(steps)
          }
        }
      }
  }

  fun advanceBySteps(steps: Int = 1) {
    val cur = _state.value
    if (!cur.isPlaying || steps <= 0) return
    val total = cur.totalFrames.coerceAtLeast(1)
    val rawNext = cur.currentFrame + steps
    if (rawNext > total) {
      if (cur.isLooping) {
        val wrapped = ((rawNext - 1) % total) + 1
        _state.update { it.copy(currentFrame = wrapped) }
        onFrameChanged(wrapped, true)
      } else {
        _state.update { it.copy(isPlaying = false, currentFrame = total) }
        playbackJob?.cancel()
        onFrameChanged(total, false)
      }
    } else {
      _state.update { it.copy(currentFrame = rawNext) }
      onFrameChanged(rawNext, true)
    }
  }

  fun pause(): Int {
    playbackJob?.cancel()
    val frame = _state.value.currentFrame
    if (_state.value.isPlaying) {
      _state.update { it.copy(isPlaying = false) }
      onFrameChanged(frame, false)
    }
    return frame
  }

  fun stop(): Int {
    playbackJob?.cancel()
    _state.update { it.copy(isPlaying = false, currentFrame = 1) }
    onFrameChanged(1, false)
    return 1
  }

  fun setLooping(isLooping: Boolean) {
    _state.update { it.copy(isLooping = isLooping) }
  }

  fun setFps(fps: Int) {
    _state.update { it.copy(fps = SupportedFpsPresets.normalizeFps(fps)) }
  }

  fun seek(frameNumber: Int) {
    val safeTotal = _state.value.totalFrames.coerceAtLeast(1)
    val clamped = frameNumber.coerceIn(1, safeTotal)
    _state.update { it.copy(currentFrame = clamped) }
  }

  fun dispose() {
    playbackJob?.cancel()
    playbackJob = null
  }
}
