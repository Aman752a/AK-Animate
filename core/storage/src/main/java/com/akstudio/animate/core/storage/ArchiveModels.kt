package com.akstudio.animate.core.storage

import com.akstudio.animate.core.model.AKANI_SCHEMA_VERSION
import kotlinx.serialization.Serializable

@Serializable
data class AkaniArchiveManifest(
  val format: String = "ak-animate-studio",
  val schemaVersion: Int = AKANI_SCHEMA_VERSION,
  val projectId: String,
  val projectName: String,
  val canvasWidth: Int,
  val canvasHeight: Int,
  val fps: Int,
  val sceneCount: Int,
  val savedAtMillis: Long,
)

@Serializable
data class StudioSettingsData(
  val autoSaveEnabled: Boolean = true,
  val autoSaveIntervalSeconds: Int = 45,
  val showRulersByDefault: Boolean = true,
  val showGridByDefault: Boolean = false,
  val gridSpacingPx: Float = 64f,
  val onionSkinBeforeFrames: Int = 2,
  val onionSkinAfterFrames: Int = 2,
  val stylusPressureSensitivity: Boolean = true,
  val darkTheme: Boolean = true,
)
