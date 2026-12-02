package com.akstudio.animate.core.model

import java.util.UUID

object ProjectFactory {
  fun createNewProject(
    projectName: String,
    canvasWidth: Int = 1920,
    canvasHeight: Int = 1080,
    fps: Int = 24,
    background: StageBackground = StageBackground(),
    nowMillis: Long = System.currentTimeMillis(),
  ): AnimationProject {
    val projectId = UUID.randomUUID().toString()
    val sceneId = "scene_${UUID.randomUUID().toString().take(8)}"
    val layerId = "layer_${UUID.randomUUID().toString().take(8)}"
    val initialFrame =
      AnimationFrame(
        frameNumber = 1,
        frameType = FrameType.BLANK_KEYFRAME,
        durationFrames = 1,
        label = "start",
      )
    val defaultLayer =
      AnimationLayer(
        layerId = layerId,
        layerName = "Layer 1",
        layerType = LayerType.NORMAL,
        frames = listOf(initialFrame),
      )
    val defaultScene =
      Scene(
        sceneId = sceneId,
        sceneName = "Scene 1",
        layers = listOf(defaultLayer),
        totalFrames = 120,
        currentFrame = 1,
      )
    return AnimationProject(
      schemaVersion = AKANI_SCHEMA_VERSION,
      projectId = projectId,
      projectName = projectName.trim().ifBlank { "Untitled Animation" },
      canvasWidth = canvasWidth.coerceIn(64, 7680),
      canvasHeight = canvasHeight.coerceIn(64, 4320),
      fps = fps.coerceIn(1, 120),
      background = background,
      scenes = listOf(defaultScene),
      activeSceneId = sceneId,
      createdAtMillis = nowMillis,
      updatedAtMillis = nowMillis,
    )
  }
}
