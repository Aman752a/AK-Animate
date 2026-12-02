package com.akstudio.animate.feature.timeline

import com.akstudio.animate.core.model.Scene

object PlayheadController {

  fun goToFrame(scene: Scene, frameNumber: Int): Int =
    frameNumber.coerceIn(1, scene.totalFrames.coerceAtLeast(1))

  fun firstFrame(): Int = 1

  fun lastFrame(scene: Scene): Int = scene.totalFrames.coerceAtLeast(1)

  fun lastContentFrame(scene: Scene): Int {
    val maxKey =
      scene.layers
        .flatMap { it.frames }
        .maxOfOrNull { it.frameNumber + (it.durationFrames - 1).coerceAtLeast(0) }
        ?: 1
    return maxKey.coerceIn(1, scene.totalFrames.coerceAtLeast(1))
  }

  fun nextFrame(scene: Scene, currentFrame: Int, loop: Boolean = false): Int {
    val total = scene.totalFrames.coerceAtLeast(1)
    return if (currentFrame >= total) {
      if (loop) 1 else total
    } else {
      currentFrame + 1
    }
  }

  fun previousFrame(scene: Scene, currentFrame: Int, loop: Boolean = false): Int {
    val total = scene.totalFrames.coerceAtLeast(1)
    return if (currentFrame <= 1) {
      if (loop) total else 1
    } else {
      currentFrame - 1
    }
  }

  fun nextKeyframe(scene: Scene, layerId: String, currentFrame: Int): Int {
    val layer = scene.layers.firstOrNull { it.layerId == layerId } ?: return nextFrame(scene, currentFrame)
    val next = layer.frames.map { it.frameNumber }.sorted().firstOrNull { it > currentFrame }
    return next ?: currentFrame
  }

  fun previousKeyframe(scene: Scene, layerId: String, currentFrame: Int): Int {
    val layer = scene.layers.firstOrNull { it.layerId == layerId } ?: return previousFrame(scene, currentFrame)
    val prev = layer.frames.map { it.frameNumber }.sorted().lastOrNull { it < currentFrame }
    return prev ?: currentFrame
  }
}
