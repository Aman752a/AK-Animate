package com.example

import android.app.Application
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.rendering.BitmapAssetCache
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.audio.speech.SpeechBackendConfig
import com.akstudio.animate.feature.export.FrameExportService

class AppContainer(application: Application) {
  val dispatchers = AppDispatchers()
  val database: StudioDatabase by lazy { StudioDatabase.create(application) }
  val projectIndexRepository: ProjectIndexRepository by lazy {
    ProjectIndexRepository(database.projectIndexDao())
  }
  val storageRepository: ProjectStorageRepository by lazy {
    ProjectStorageRepository(application, projectIndexRepository, dispatchers)
  }
  val bitmapCache: BitmapAssetCache by lazy { BitmapAssetCache() }
  val stageRenderer: StageRenderer by lazy { StageRenderer(bitmapCache) }
  val frameExportService: FrameExportService by lazy {
    FrameExportService(application, stageRenderer, dispatchers)
  }
  val speechBackendConfig: SpeechBackendConfig by lazy {
    val rawUrl = BuildConfig.SPEECH_BACKEND_URL.trim()
    val rawKey = BuildConfig.SPEECH_BACKEND_API_KEY.trim()
    SpeechBackendConfig(
      baseUrl = if (rawUrl == "YOUR_SPEECH_BACKEND_URL") "" else rawUrl,
      apiKey = if (rawKey == "YOUR_SPEECH_BACKEND_API_KEY") "" else rawKey,
    )
  }
}

class AKAnimateApplication : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}
