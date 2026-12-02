package com.akstudio.animate.core.common

import java.util.UUID

object IdGenerator {
  fun newId(prefix: String): String = "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
}

object TimecodeFormatter {
  fun formatFrameTime(frameNumber: Int, fps: Int): String {
    val safeFps = fps.coerceAtLeast(1)
    val zeroBased = (frameNumber - 1).coerceAtLeast(0)
    val totalSeconds = zeroBased / safeFps
    val remainingFrames = zeroBased % safeFps
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d.%02d", minutes, seconds, remainingFrames)
  }

  fun formatRelativeDate(epochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (epochMillis <= 0L) return "Just now"
    val diffSec = ((nowMillis - epochMillis) / 1000L).coerceAtLeast(0L)
    return when {
      diffSec < 60 -> "Just now"
      diffSec < 3600 -> "${diffSec / 60}m ago"
      diffSec < 86400 -> "${diffSec / 3600}h ago"
      else -> "${diffSec / 86400}d ago"
    }
  }
}

sealed interface StudioResult<out T> {
  data class Success<T>(val data: T) : StudioResult<T>
  data class Error(val message: String, val cause: Throwable? = null) : StudioResult<Nothing>
}
