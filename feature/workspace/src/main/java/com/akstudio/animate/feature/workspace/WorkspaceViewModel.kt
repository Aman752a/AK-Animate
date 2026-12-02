package com.akstudio.animate.feature.workspace

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.input.InputDeviceTelemetry
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.StageViewportTransform
import com.akstudio.animate.core.input.StudioCommand
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.BackgroundMode
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.ExportHistoryEntry
import com.akstudio.animate.core.model.ExportJobStatus
import com.akstudio.animate.core.model.ExportProgressState
import com.akstudio.animate.core.model.ExportResolution
import com.akstudio.animate.core.model.ExportSettings
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.IkSolverMode
import com.akstudio.animate.core.model.IkTarget
import com.akstudio.animate.core.model.JointConstraint
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.MotionPathMode
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.ProjectOnionSkinSettings
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigPose
import com.akstudio.animate.core.model.RigPresetType
import com.akstudio.animate.core.model.RigTool
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.SpeechModelInstallState
import com.akstudio.animate.core.model.StageBackground
import com.akstudio.animate.core.model.StrokeType
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TimelinePlaybackSettings
import com.akstudio.animate.core.model.TweenData
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.model.WeightPaintMode
import com.akstudio.animate.core.model.WorkspacePanel
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.OnionSkinConfig
import com.akstudio.animate.core.rendering.RenderViewportOptions
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.core.storage.StudioSettingsData
import com.akstudio.animate.core.undo.AddObjectsCommand
import com.akstudio.animate.core.undo.StudioUndoCommand
import com.akstudio.animate.core.undo.UndoManager
import com.akstudio.animate.core.undo.UndoUiState
import com.akstudio.animate.feature.audio.engine.AudioDecoder
import com.akstudio.animate.feature.audio.engine.AudioPlaybackEngine
import com.akstudio.animate.feature.audio.engine.AudioPlaybackState
import com.akstudio.animate.feature.audio.recording.VoiceRecordingController
import com.akstudio.animate.feature.audio.recording.VoiceRecordingUiState
import com.akstudio.animate.feature.audio.speech.SpeechBackendConfig
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.audio.ui.AudioStudioCallbacks
import com.akstudio.animate.feature.camera.CameraViewportController
import com.akstudio.animate.feature.drawing.colors.VectorColorSystem
import com.akstudio.animate.feature.drawing.history.VectorCommandHistory
import com.akstudio.animate.feature.drawing.models.BrushPreset
import com.akstudio.animate.feature.drawing.models.ColorSlotTarget
import com.akstudio.animate.feature.drawing.models.DrawingActionResult
import com.akstudio.animate.feature.drawing.models.ShapeVariant
import com.akstudio.animate.feature.drawing.models.ToolOptionsState
import com.akstudio.animate.feature.drawing.tools.VectorDrawingSession
import com.akstudio.animate.feature.drawing.transforms.VectorTransformEngine
import com.akstudio.animate.feature.export.DeviceExportCapabilities
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.export.HardwareCodecInspector
import com.akstudio.animate.feature.layers.LayerController
import com.akstudio.animate.feature.library.LibraryController
import com.akstudio.animate.feature.motion.MotionPathHandleHit
import com.akstudio.animate.feature.motion.TweenController
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.KinematicsEngine
import com.akstudio.animate.feature.rigging.PoseController
import com.akstudio.animate.feature.rigging.RigHierarchyEngine
import com.akstudio.animate.feature.rigging.RigTimelineEvaluator
import com.akstudio.animate.feature.rigging.SkinningEngine
import com.akstudio.animate.feature.rigging.WeightOverlayPoint
import com.akstudio.animate.feature.rigging.WeightPaintEngine
import com.akstudio.animate.feature.symbols.SymbolEngine
import com.akstudio.animate.feature.symbols.SymbolFactory
import com.akstudio.animate.feature.timeline.FrameClipboardData
import com.akstudio.animate.feature.timeline.PlaybackController
import com.akstudio.animate.feature.timeline.PlayheadController
import com.akstudio.animate.feature.timeline.SupportedFpsPresets
import com.akstudio.animate.feature.timeline.TimelineController
import com.akstudio.animate.feature.timeline.TimelineFrameRange
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class SymbolEditEntry(
  val symbolId: String,
  val previousFrame: Int,
  val previousLayerId: String,
  val previousSelectedObjectIds: Set<String> = emptySet(),
)

data class WorkspaceUiState(
  val isLoading: Boolean = true,
  val project: AnimationProject? = null,
  val activeLayerId: String = "",
  val selectedLayerIds: Set<String> = emptySet(),
  val currentFrame: Int = 1,
  val selectedFrameRange: TimelineFrameRange = TimelineFrameRange(1, 1),
  val isRangeSelectionMode: Boolean = false,
  val copiedFrames: FrameClipboardData? = null,
  val timelineZoom: Float = 1f,
  val timelinePanelHeightDp: Float = 112f,
  val isTweenEditingMode: Boolean = false,
  val activeShapeTweenWarning: String? = null,
  val symbolEditStack: List<SymbolEditEntry> = emptyList(),
  val movieClipTick: Int = 1,
  val showConvertToSymbolDialog: Boolean = false,
  val isInteractiveButtonPreview: Boolean = false,
  val selectedObjectIds: Set<String> = emptySet(),
  val clipboardObjects: List<AnimationObject> = emptyList(),
  val toolOptions: ToolOptionsState = ToolOptionsState(),
  val viewportTransform: StageViewportTransform = StageViewportTransform(zoom = 0.5f),
  val showRulers: Boolean = true,
  val showGrid: Boolean = false,
  val onionSkinConfig: OnionSkinConfig = OnionSkinConfig(),
  val isPlaying: Boolean = false,
  val isLooping: Boolean = true,
  val isToolsExpanded: Boolean = true,
  val isTimelineExpanded: Boolean = true,
  val isRightDockVisible: Boolean = true,
  val activeRightPanel: WorkspacePanel = WorkspacePanel.PROPERTIES,
  val isPortraitDrawerOpen: Boolean = false,
  val activePortraitPanel: WorkspacePanel = WorkspacePanel.TIMELINE,
  val previewObject: AnimationObject? = null,
  val previewObjects: List<AnimationObject> = emptyList(),
  val marqueeRect: FloatArray? = null,
  val selectedNodeIndex: Int? = null,
  val lassoPoints: List<PathPoint> = emptyList(),
  val penRubberBandTo: PathPoint? = null,
  val eraserCursor: PathPoint? = null,
  val pendingPenPointCount: Int = 0,
  val inputTelemetry: InputDeviceTelemetry = InputDeviceTelemetry(),
  val undoState: UndoUiState = UndoUiState(),
  val outputLogs: List<String> = listOf("AK Animate Studio ready."),
  val hasUnsavedChanges: Boolean = false,
  val pendingTextStagePos: Pair<Float, Float>? = null,
  val statusBanner: String? = null,
  val assetsDirectory: File? = null,
  val exportCapabilities: DeviceExportCapabilities = DeviceExportCapabilities(false, false, 1280, 720),
  val exportProgress: ExportProgressState = ExportProgressState(),
  val exportHistory: List<ExportHistoryEntry> = emptyList(),
  val settings: StudioSettingsData = StudioSettingsData(),
  val isRigWorkspaceActive: Boolean = false,
  val rigMode: RigMode = RigMode.RIGGING,
  val rigTool: RigTool = RigTool.SELECT,
  val activeRigId: String? = null,
  val selectedBoneId: String? = null,
  val selectedIkTargetId: String? = null,
  val weightPaintMode: WeightPaintMode = WeightPaintMode.ADD,
  val weightBrushRadius: Float = 60f,
  val weightBrushStrength: Float = 0.55f,
  val copiedPose: RigPose? = null,
  val weightBrushCursor: PathPoint? = null,
  val showWeightsOverlay: Boolean = false,
  val audioPlaybackState: AudioPlaybackState = AudioPlaybackState(),
  val voiceRecorderState: VoiceRecordingUiState = VoiceRecordingUiState(),
  val selectedAudioTrackId: String? = null,
  val selectedAudioClipId: String? = null,
  val copiedAudioClip: AudioClip? = null,
  val selectedLipSyncTrackId: String? = null,
  val copiedLipSyncTrack: CharacterLipSyncTrack? = null,
  val isAnalyzingSpeech: Boolean = false,
  val speechModels: List<SpeechModelInstallState> = emptyList(),
  val onlineBackendUrl: String = "",
  val onlineBackendHasKey: Boolean = false,
  val missingAudioAssets: List<AssetItem> = emptyList(),
) {
  val activeEditingSymbol: Symbol?
    get() =
      symbolEditStack.lastOrNull()?.let { entry ->
        project?.symbols?.firstOrNull { it.symbolId == entry.symbolId }
      }

  val activeScene: Scene?
    get() =
      activeEditingSymbol?.let { SymbolEngine.toEditableScene(it, currentFrame) }
        ?: project?.activeScene

  val symbolBreadcrumbs: List<Pair<String, String?>>
    get() {
      val rootName = project?.activeScene?.sceneName ?: "Scene 1"
      val items = mutableListOf<Pair<String, String?>>(rootName to null)
      val symMap = project?.symbols?.associateBy { it.symbolId }.orEmpty()
      for (entry in symbolEditStack) {
        val symName = symMap[entry.symbolId]?.symbolName ?: "Symbol"
        items.add(symName to entry.symbolId)
      }
      return items
    }

  val renderViewportOptions: RenderViewportOptions
    get() =
      RenderViewportOptions(
        showGrid = showGrid,
        gridSpacingPx = settings.gridSpacingPx,
        showCanvasBorder = true,
        showGuideLayers = true,
        onionSkin = onionSkinConfig,
      )
}

class WorkspaceViewModel(
  private val projectId: String,
  private val preferRecovery: Boolean,
  private val storageRepository: ProjectStorageRepository,
  val stageRenderer: StageRenderer,
  private val frameExportService: FrameExportService,
  private val defaultSpeechBackendConfig: SpeechBackendConfig = SpeechBackendConfig(),
) : ViewModel() {

  private val undoManager = UndoManager()
  private val drawingSession = VectorDrawingSession()
  private val riggingPointerSession = RiggingPointerSession()
  private val _uiState =
    MutableStateFlow(
      WorkspaceUiState(
        onlineBackendUrl = defaultSpeechBackendConfig.baseUrl.trim(),
        onlineBackendHasKey = defaultSpeechBackendConfig.apiKey.isNotBlank(),
      ),
    )
  val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

  private val playbackController =
    PlaybackController(
      scope = viewModelScope,
      onFrameChanged = { frameNumber, playing ->
        _uiState.update { st ->
          val updatedProj =
            if (st.symbolEditStack.isEmpty()) {
              st.project?.let { updateSceneFrameInProject(it, frameNumber) }
            } else {
              st.project
            }
          st.copy(
            currentFrame = frameNumber,
            selectedFrameRange = TimelineFrameRange(frameNumber, frameNumber),
            movieClipTick = if (playing) st.movieClipTick + 1 else frameNumber,
            isPlaying = playing,
            project = updatedProj,
          )
        }
      },
    )
  private var autoSaveJob: Job? = null
  private var hasInitialViewportFit = false
  private var lastViewportWidth = 0f
  private var lastViewportHeight = 0f
  private var activeEraserInitialObjects: List<AnimationObject>? = null
  private var activeEraserModified = false
  private var activeMotionPathHit: MotionPathHandleHit? = null
  private var activeMotionPathTweenStart: Int? = null
  private var activeMotionPathLeadObj: AnimationObject? = null
  private var activeMotionPathMoved = false

  private val audioDecoder = AudioDecoder()
  private val audioPlaybackEngine = AudioPlaybackEngine(scope = viewModelScope, decoder = audioDecoder)
  private val voiceRecordingController = VoiceRecordingController(scope = viewModelScope)
  private val audioDelegate =
    AudioLipSyncDelegate(
      scope = viewModelScope,
      storageRepository = storageRepository,
      uiState = _uiState,
      audioDecoder = audioDecoder,
      audioPlaybackEngine = audioPlaybackEngine,
      voiceRecordingController = voiceRecordingController,
      defaultSpeechBackendConfig = defaultSpeechBackendConfig,
      commitProjectChange = ::commitProjectChange,
      executeUndoableCommand = ::executeUndoableCommand,
      appendLog = ::appendLog,
      onToggleFullPlayback = ::togglePlayback,
      onPauseFullPlayback = ::pausePlayback,
      onStopFullPlayback = ::stopPlayback,
      onSeekToTimeMs = ::seekToAudioTimeMs,
    )

  init {
    loadProject()
    observeUndo()
    observeAudio()
    observeExport()
  }

  private fun observeExport() {
    viewModelScope.launch {
      var lastTerminalJobId: String? = null
      frameExportService.progressState.collect { progress ->
        val shouldEmitTerminalFeedback =
          !progress.isActive &&
            progress.status != ExportJobStatus.IDLE &&
            progress.jobId.isNotBlank() &&
            progress.jobId != lastTerminalJobId
        if (shouldEmitTerminalFeedback) {
          lastTerminalJobId = progress.jobId
        }
        _uiState.update { st ->
          val banner =
            if (shouldEmitTerminalFeedback) {
              when (progress.status) {
                ExportJobStatus.COMPLETED -> "Exported ${progress.historyEntry?.fileName ?: progress.format.displayLabel}"
                ExportJobStatus.FAILED -> progress.errorMessage ?: "Export failed"
                ExportJobStatus.CANCELLED -> "Export cancelled"
                else -> st.statusBanner
              }
            } else {
              st.statusBanner
            }
          st.copy(exportProgress = progress, statusBanner = banner)
        }
        if (shouldEmitTerminalFeedback && progress.stageMessage.isNotBlank()) {
          appendLog(progress.stageMessage)
        }
      }
    }
    viewModelScope.launch {
      frameExportService.history.collect { entries ->
        _uiState.update { it.copy(exportHistory = entries) }
      }
    }
  }

  private fun observeUndo() {
    viewModelScope.launch {
      undoManager.state.collect { undo ->
        _uiState.update { it.copy(undoState = undo) }
      }
    }
  }

  private fun observeAudio() {
    viewModelScope.launch {
      audioPlaybackEngine.state.collect { audioState ->
        _uiState.update { it.copy(audioPlaybackState = audioState) }
      }
    }
    viewModelScope.launch {
      voiceRecordingController.state.collect { recState ->
        _uiState.update { it.copy(voiceRecorderState = recState) }
      }
    }
    viewModelScope.launch {
      audioDelegate.speechModelManager.states.collect { models ->
        _uiState.update { it.copy(speechModels = models) }
      }
    }
  }

  fun buildAudioStudioCallbacks(onImportAudioFile: () -> Unit): AudioStudioCallbacks =
    audioDelegate.buildCallbacks(onImportAudioFile)

  fun seekToAudioTimeMs(timeMs: Long) {
    val proj = _uiState.value.project ?: return
    val frame = AudioTimelineController.timeMsToFrame(timeMs, proj.fps)
    selectFrame(frame, null)
  }

  private fun loadProject() {
    viewModelScope.launch {
      val loadedSettings = storageRepository.loadSettings()
      val capabilities = HardwareCodecInspector.inspect()
      when (val res = storageRepository.openProject(projectId, preferRecovery)) {
        is StudioResult.Success -> {
          val rawProj = res.data
          val proj =
            rawProj.copy(
              scenes = rawProj.scenes.map { sc -> sc.copy(rigs = sc.rigs.map { RigHierarchyEngine.sanitizeRig(it) }) },
              symbols = rawProj.symbols.map { sym -> sym.copy(rigs = sym.rigs.map { RigHierarchyEngine.sanitizeRig(it) }) },
            )
          val firstScene = proj.activeScene
          val firstLayerId = firstScene?.layers?.firstOrNull()?.layerId.orEmpty()
          val firstRig = firstScene?.rigs?.firstOrNull()
          val restoredFrame = (firstScene?.currentFrame ?: 1).coerceIn(1, (firstScene?.totalFrames ?: 120).coerceAtLeast(1))
          val restoredOnion = OnionSkinConfig.fromProjectSettings(proj.onionSkinSettings)
          val restoredLoop = proj.playbackSettings.isLooping
          playbackController.syncDocument(
            currentFrame = restoredFrame,
            totalFrames = firstScene?.totalFrames ?: 120,
            fps = proj.fps,
            isLooping = restoredLoop,
          )
          undoManager.initialize(proj)
          _uiState.update {
            it.copy(
              isLoading = false,
              project = proj,
              activeLayerId = firstLayerId,
              selectedLayerIds = if (firstLayerId.isNotEmpty()) setOf(firstLayerId) else emptySet(),
              currentFrame = restoredFrame,
              selectedFrameRange = TimelineFrameRange(restoredFrame, restoredFrame),
              showRulers = loadedSettings.showRulersByDefault,
              showGrid = loadedSettings.showGridByDefault,
              onionSkinConfig = restoredOnion,
              isLooping = restoredLoop,
              toolOptions = it.toolOptions.copy(useStylusPressure = loadedSettings.stylusPressureSensitivity),
              assetsDirectory = storageRepository.getProjectAssetsDir(proj.projectId),
              exportCapabilities = capabilities,
              settings = loadedSettings,
              activeRigId = firstRig?.rigId,
              selectedBoneId = firstRig?.bones?.firstOrNull()?.boneId,
              selectedAudioTrackId = proj.audioTracks.firstOrNull()?.trackId,
              selectedAudioClipId = proj.audioTracks.firstOrNull()?.clips?.firstOrNull()?.clipId,
              selectedLipSyncTrackId = proj.lipSyncTracks.firstOrNull()?.lipSyncTrackId,
              outputLogs = it.outputLogs + "Opened '${proj.projectName}' (${proj.canvasWidth}x${proj.canvasHeight} @ ${proj.fps}fps).",
            )
          }
          audioDelegate.refreshMissingAssetsAndWaveforms(proj)
          startAutoSaveLoop()
        }
        is StudioResult.Error -> {
          _uiState.update {
            it.copy(
              isLoading = false,
              statusBanner = res.message,
              outputLogs = it.outputLogs + "Error: ${res.message}",
            )
          }
        }
      }
    }
  }

  private fun startAutoSaveLoop() {
    autoSaveJob?.cancel()
    autoSaveJob =
      viewModelScope.launch {
        while (true) {
          val intervalMs = (_uiState.value.settings.autoSaveIntervalSeconds.coerceIn(15, 300)) * 1000L
          delay(intervalMs)
          val st = _uiState.value
          if (st.settings.autoSaveEnabled && st.hasUnsavedChanges && st.project != null) {
            storageRepository.autoSaveProject(st.project)
            appendLog("Auto-save snapshot updated.")
          }
        }
      }
  }

  fun onViewportMeasured(width: Float, height: Float) {
    if (width > 0f && height > 0f) {
      lastViewportWidth = width
      lastViewportHeight = height
    }
    val proj = _uiState.value.project ?: return
    if (!hasInitialViewportFit && width > 0f && height > 0f) {
      hasInitialViewportFit = true
      val fit = CameraViewportController.fitToViewport(proj.canvasWidth, proj.canvasHeight, width, height)
      _uiState.update { it.copy(viewportTransform = fit) }
    }
  }

  fun fitStageToViewport(width: Float, height: Float) {
    if (width > 0f && height > 0f) {
      lastViewportWidth = width
      lastViewportHeight = height
    }
    val proj = _uiState.value.project ?: return
    val fit = CameraViewportController.fitToViewport(proj.canvasWidth, proj.canvasHeight, width, height)
    _uiState.update { it.copy(viewportTransform = fit) }
  }

  fun zoomBy(factor: Float) {
    _uiState.update { it.copy(viewportTransform = CameraViewportController.zoomBy(it.viewportTransform, factor)) }
  }

  fun zoomAt(factor: Float, focusScreenX: Float, focusScreenY: Float) {
    _uiState.update {
      it.copy(
        viewportTransform =
          CameraViewportController.zoomAt(
            current = it.viewportTransform,
            factor = factor,
            focusScreenX = focusScreenX,
            focusScreenY = focusScreenY,
            viewportWidth = lastViewportWidth,
            viewportHeight = lastViewportHeight,
          ),
      )
    }
  }

  fun resetZoom100() {
    _uiState.update { it.copy(viewportTransform = it.viewportTransform.copy(zoom = 1f, panX = 0f, panY = 0f)) }
  }

  fun panStage(dx: Float, dy: Float) {
    _uiState.update { it.copy(viewportTransform = CameraViewportController.panBy(it.viewportTransform, dx, dy)) }
  }

  fun selectTool(tool: StudioTool) {
    commitPendingEraserUndo()
    if (tool != StudioTool.PEN && drawingSession.hasPendingPenPath) {
      val opts = _uiState.value.toolOptions
      val result =
        if (drawingSession.pendingPenPointCount >= 2) {
          drawingSession.finishPenPath(opts, closePath = false)
        } else {
          drawingSession.cancelPenPath()
        }
      applyDrawingResult(result)
    }
    _uiState.update {
      it.copy(
        toolOptions = it.toolOptions.copy(activeTool = tool),
        eraserCursor = null,
        penRubberBandTo = null,
        lassoPoints = emptyList(),
        pendingPenPointCount = drawingSession.pendingPenPointCount,
      )
    }
  }

  fun finishPenPath(closePath: Boolean = false) {
    val result = drawingSession.finishPenPath(_uiState.value.toolOptions, closePath = closePath)
    applyDrawingResult(result)
    _uiState.update { it.copy(pendingPenPointCount = drawingSession.pendingPenPointCount, penRubberBandTo = null) }
  }

  fun cancelPenPath() {
    val result = drawingSession.cancelPenPath()
    applyDrawingResult(result)
    _uiState.update { it.copy(pendingPenPointCount = 0, penRubberBandTo = null) }
  }

  fun swapFillAndStroke() {
    _uiState.update {
      val opts = it.toolOptions
      it.copy(
        toolOptions =
          opts.copy(
            fillColorArgb = opts.strokeColorArgb,
            strokeColorArgb = opts.fillColorArgb,
            foregroundColorArgb = opts.strokeColorArgb ?: opts.foregroundColorArgb,
            backgroundColorArgb = opts.fillColorArgb ?: opts.backgroundColorArgb,
          ),
      )
    }
  }

  fun selectColorTarget(target: ColorSlotTarget) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(activeColorTarget = target)) }
  }

  fun applyColorToActiveTarget(colorArgb: Long?) {
    val currentTarget = _uiState.value.toolOptions.activeColorTarget
    if (currentTarget == ColorSlotTarget.FILL) {
      setFillColor(colorArgb)
    } else {
      setStrokeColor(colorArgb)
    }
  }

  fun swapForegroundBackground() {
    _uiState.update { st ->
      val opts = st.toolOptions
      val nextFg = opts.backgroundColorArgb
      val nextBg = opts.foregroundColorArgb
      val updatedOpts =
        if (opts.activeColorTarget == ColorSlotTarget.FILL) {
          opts.copy(foregroundColorArgb = nextFg, backgroundColorArgb = nextBg, fillColorArgb = nextFg)
        } else {
          opts.copy(foregroundColorArgb = nextFg, backgroundColorArgb = nextBg, strokeColorArgb = nextFg)
        }
      st.copy(toolOptions = updatedOpts)
    }
  }

  fun setFillColor(colorArgb: Long?) {
    _uiState.update { st ->
      val opts = st.toolOptions
      val recent =
        if (colorArgb != null) VectorColorSystem.pushRecentColor(opts.recentColors, colorArgb)
        else opts.recentColors
      val nextType =
        when {
          colorArgb == null -> FillType.NONE
          opts.fillType == FillType.NONE -> FillType.SOLID
          else -> opts.fillType
        }
      st.copy(
        toolOptions =
          opts.copy(
            fillColorArgb = colorArgb,
            fillType = nextType,
            foregroundColorArgb = colorArgb ?: opts.foregroundColorArgb,
            recentColors = recent,
          ),
      )
    }
    applyStyleToSelectedObjects("Change Fill Color") { obj ->
      val style = _uiState.value.toolOptions.buildFillStyle()
      obj.copy(
        fillColorArgb = if (style.type == FillType.NONE) null else style.colorArgb,
        fillStyle = style,
      )
    }
  }

  fun setStrokeColor(colorArgb: Long?) {
    _uiState.update { st ->
      val opts = st.toolOptions
      val recent =
        if (colorArgb != null) VectorColorSystem.pushRecentColor(opts.recentColors, colorArgb)
        else opts.recentColors
      st.copy(
        toolOptions =
          opts.copy(
            strokeColorArgb = colorArgb,
            backgroundColorArgb = colorArgb ?: opts.backgroundColorArgb,
            recentColors = recent,
          ),
      )
    }
    applyStyleToSelectedObjects("Change Stroke Color") { obj ->
      val style = _uiState.value.toolOptions.buildStrokeStyle()
      obj.copy(
        strokeColorArgb = if (style.type == StrokeType.NONE) null else style.colorArgb,
        strokeWidth = style.width,
        strokeStyle = style,
      )
    }
  }

  fun setFillType(fillType: FillType) {
    _uiState.update { st ->
      val opts = st.toolOptions
      val ensuredFillColor =
        if (fillType != FillType.NONE && opts.fillColorArgb == null) opts.foregroundColorArgb else opts.fillColorArgb
      st.copy(toolOptions = opts.copy(fillType = fillType, fillColorArgb = ensuredFillColor))
    }
    applyStyleToSelectedObjects("Change Fill Style") { obj ->
      val style = _uiState.value.toolOptions.buildFillStyle()
      obj.copy(
        fillColorArgb = if (style.type == FillType.NONE) null else style.colorArgb,
        fillStyle = style,
      )
    }
  }

  fun setSecondaryGradientColor(colorArgb: Long) {
    _uiState.update { st ->
      val opts = st.toolOptions
      st.copy(
        toolOptions =
          opts.copy(
            fillSecondaryColorArgb = colorArgb,
            recentColors = VectorColorSystem.pushRecentColor(opts.recentColors, colorArgb),
          ),
      )
    }
    applyStyleToSelectedObjects("Change Gradient Color") { obj ->
      val style = _uiState.value.toolOptions.buildFillStyle()
      obj.copy(fillStyle = style)
    }
  }

  fun setGradientAngle(angleDegrees: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(gradientAngleDegrees = angleDegrees)) }
    applyStyleToSelectedObjects("Change Gradient Angle") { obj ->
      val style = _uiState.value.toolOptions.buildFillStyle()
      obj.copy(fillStyle = style)
    }
  }

  fun setFillOpacity(opacity: Float) {
    val clamped = opacity.coerceIn(0f, 1f)
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(fillOpacity = clamped)) }
    applyStyleToSelectedObjects("Change Fill Opacity") { obj ->
      val style = _uiState.value.toolOptions.buildFillStyle()
      obj.copy(fillStyle = style)
    }
  }

  fun setStrokeOpacity(opacity: Float) {
    val clamped = opacity.coerceIn(0f, 1f)
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(strokeOpacity = clamped)) }
    applyStyleToSelectedObjects("Change Stroke Opacity") { obj ->
      val style = _uiState.value.toolOptions.buildStrokeStyle()
      obj.copy(strokeStyle = style)
    }
  }

  fun setStrokeWidth(width: Float) {
    val clamped = width.coerceIn(0.5f, 64f)
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(strokeWidth = clamped)) }
    applyStyleToSelectedObjects("Change Stroke Width") { obj ->
      val style = _uiState.value.toolOptions.buildStrokeStyle(clamped)
      obj.copy(strokeWidth = clamped, strokeStyle = style)
    }
  }

  fun setBrushSize(size: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(brushSize = size.coerceIn(2f, 64f))) }
  }

  fun setBrushOpacity(opacity: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(brushOpacity = opacity.coerceIn(0.05f, 1f))) }
  }

  fun setBrushPreset(preset: BrushPreset) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(brushPreset = preset)) }
  }

  fun setPencilSmoothing(smoothing: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(pencilSmoothing = smoothing.coerceIn(0f, 1f))) }
  }

  fun setEraserRadius(radius: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(eraserRadius = radius.coerceIn(6f, 80f))) }
  }

  fun setShapeVariant(variant: ShapeVariant) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(shapeVariant = variant)) }
  }

  fun setCornerRadius(radius: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(cornerRadius = radius.coerceIn(0f, 120f))) }
  }

  fun setPolygonSides(sides: Int) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(polygonSides = sides.coerceIn(3, 24))) }
  }

  fun setStarInnerRatio(ratio: Float) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(starInnerRatio = ratio.coerceIn(0.15f, 0.9f))) }
  }

  fun setMaintainAspectRatio(lock: Boolean) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(maintainAspectRatio = lock)) }
  }

  fun setUseStylusPressure(use: Boolean) {
    _uiState.update { it.copy(toolOptions = it.toolOptions.copy(useStylusPressure = use)) }
  }

  fun flipSelectedHorizontal() {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    val current = getCurrentLayerObjects()
    val updated = current.filter { it.objectId in sel }.map { VectorTransformEngine.flipHorizontal(it) }
    if (updated.isNotEmpty()) {
      executeVectorUpdateCommand(updated, "Flip Horizontal")
    }
  }

  fun flipSelectedVertical() {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    val current = getCurrentLayerObjects()
    val updated = current.filter { it.objectId in sel }.map { VectorTransformEngine.flipVertical(it) }
    if (updated.isNotEmpty()) {
      executeVectorUpdateCommand(updated, "Flip Vertical")
    }
  }

  private fun applyStyleToSelectedObjects(
    historyLabel: String,
    mapper: (AnimationObject) -> AnimationObject,
  ) {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    val current = getCurrentLayerObjects()
    val updated = current.filter { it.objectId in sel }.map(mapper)
    if (updated.isNotEmpty()) {
      executeVectorUpdateCommand(updated, historyLabel)
    }
  }

  fun toggleToolsExpanded() {
    _uiState.update { it.copy(isToolsExpanded = !it.isToolsExpanded) }
  }

  fun toggleTimelineExpanded() {
    _uiState.update { it.copy(isTimelineExpanded = !it.isTimelineExpanded) }
  }

  fun toggleRightDock() {
    _uiState.update { it.copy(isRightDockVisible = !it.isRightDockVisible) }
  }

  fun openRightPanel(panel: WorkspacePanel) {
    _uiState.update {
      it.copy(
        isRightDockVisible = true,
        activeRightPanel = panel,
        isPortraitDrawerOpen = true,
        activePortraitPanel = panel,
        isRigWorkspaceActive = if (panel == WorkspacePanel.RIGGING) true else it.isRigWorkspaceActive,
      )
    }
  }

  fun togglePortraitDrawer(panel: WorkspacePanel) {
    _uiState.update { st ->
      if (st.isPortraitDrawerOpen && st.activePortraitPanel == panel) {
        st.copy(isPortraitDrawerOpen = false)
      } else {
        st.copy(
          isPortraitDrawerOpen = true,
          activePortraitPanel = panel,
          isRigWorkspaceActive = if (panel == WorkspacePanel.RIGGING) true else st.isRigWorkspaceActive,
        )
      }
    }
  }

  fun closePortraitDrawer() {
    _uiState.update { it.copy(isPortraitDrawerOpen = false) }
  }

  fun resetWorkspaceLayout() {
    _uiState.update {
      it.copy(
        isToolsExpanded = true,
        isTimelineExpanded = true,
        isRightDockVisible = true,
        activeRightPanel = WorkspacePanel.PROPERTIES,
        showRulers = true,
      )
    }
  }

  fun toggleRulers() {
    _uiState.update { it.copy(showRulers = !it.showRulers) }
  }

  fun toggleGrid() {
    _uiState.update { it.copy(showGrid = !it.showGrid) }
  }

  fun toggleOnionSkin() {
    val current = _uiState.value.onionSkinConfig.toProjectSettings()
    updateOnionSkinSettings(current.copy(enabled = !current.enabled))
  }

  fun updateOnionSkinSettings(settings: ProjectOnionSkinSettings) {
    val normalized =
      settings.copy(
        framesBefore = settings.framesBefore.coerceIn(0, 5),
        framesAfter = settings.framesAfter.coerceIn(0, 5),
        baseOpacity = settings.baseOpacity.coerceIn(0.05f, 0.9f),
      )
    _uiState.update { st ->
      val updatedProj = st.project?.copy(onionSkinSettings = normalized)
      st.copy(
        onionSkinConfig = OnionSkinConfig.fromProjectSettings(normalized),
        project = updatedProj,
        hasUnsavedChanges = updatedProj != null || st.hasUnsavedChanges,
      )
    }
  }

  fun toggleLoop() {
    val nextLoop = !_uiState.value.isLooping
    playbackController.setLooping(nextLoop)
    _uiState.update { st ->
      val updatedProj =
        st.project?.let { p ->
          p.copy(playbackSettings = p.playbackSettings.copy(isLooping = nextLoop))
        }
      st.copy(
        isLooping = nextLoop,
        project = updatedProj,
        hasUnsavedChanges = updatedProj != null || st.hasUnsavedChanges,
      )
    }
  }

  fun togglePlayback() {
    if (_uiState.value.isPlaying) {
      pausePlayback()
    } else {
      startPlayback()
    }
  }

  private fun startPlayback() {
    val st = _uiState.value
    val proj = st.project ?: return
    val scene = st.activeScene ?: return
    _uiState.update {
      it.copy(
        selectedObjectIds = emptySet(),
        previewObject = null,
        previewObjects = emptyList(),
      )
    }
    playbackController.play(
      totalFrames = scene.totalFrames,
      fps = proj.fps,
      startFromFrame = st.currentFrame,
      isLooping = st.isLooping,
    )
    val startMs = AudioTimelineController.frameToTimeMs(st.currentFrame, proj.fps)
    audioPlaybackEngine.play(
      project = proj,
      assetsDir = st.assetsDirectory,
      startTimeMs = startMs,
      isLooping = st.isLooping,
    )
  }

  fun pausePlayback() {
    val pausedAt = playbackController.pause()
    audioPlaybackEngine.pause()
    _uiState.update { st ->
      st.copy(
        isPlaying = false,
        currentFrame = pausedAt,
      )
    }
  }

  fun stopPlayback() {
    val stoppedAt = playbackController.stop()
    audioPlaybackEngine.stop()
    _uiState.update { st ->
      val updatedProj =
        if (st.symbolEditStack.isEmpty()) st.project?.let { updateSceneFrameInProject(it, stoppedAt) }
        else st.project
      st.copy(
        isPlaying = false,
        currentFrame = stoppedAt,
        selectedFrameRange = TimelineFrameRange(stoppedAt, stoppedAt),
        selectedObjectIds = emptySet(),
        project = updatedProj,
      )
    }
  }

  fun firstFrame() {
    selectFrame(PlayheadController.firstFrame(), null)
  }

  fun lastFrame() {
    val scene = _uiState.value.activeScene ?: return
    selectFrame(PlayheadController.lastFrame(scene), null)
  }

  fun selectFrame(frameNumber: Int, layerId: String?) {
    playbackController.pause()
    audioPlaybackEngine.pause()
    if (drawingSession.hasPendingPenPath) {
      drawingSession.cancelPenPath()
    }
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val clampedFrame = PlayheadController.goToFrame(scene, frameNumber)
    val nextRange =
      if (state.isRangeSelectionMode) {
        TimelineController.selectFrameRange(state.selectedFrameRange.startFrame, clampedFrame, scene.totalFrames)
      } else {
        TimelineFrameRange(clampedFrame, clampedFrame)
      }
    val fps = state.project?.fps ?: 24
    playbackController.syncDocument(
      currentFrame = clampedFrame,
      totalFrames = scene.totalFrames,
      fps = fps,
      isLooping = state.isLooping,
    )
    state.project?.let { proj ->
      audioPlaybackEngine.scrubPreview(
        project = proj,
        assetsDir = state.assetsDirectory,
        timeMs = AudioTimelineController.frameToTimeMs(clampedFrame, fps),
      )
    }
    _uiState.update {
      val updatedProj =
        if (it.symbolEditStack.isEmpty()) it.project?.let { proj -> updateSceneFrameInProject(proj, clampedFrame) }
        else it.project
      val nextLayerId = layerId ?: it.activeLayerId
      val nextSelectedLayers =
        if (layerId != null) setOf(nextLayerId)
        else it.selectedLayerIds.ifEmpty { if (nextLayerId.isNotEmpty()) setOf(nextLayerId) else emptySet() }
      it.copy(
        isPlaying = false,
        currentFrame = clampedFrame,
        selectedFrameRange = nextRange,
        activeLayerId = nextLayerId,
        selectedLayerIds = nextSelectedLayers,
        selectedObjectIds = emptySet(),
        selectedNodeIndex = null,
        previewObject = null,
        previewObjects = emptyList(),
        penRubberBandTo = null,
        pendingPenPointCount = 0,
        project = updatedProj,
      )
    }
  }

  fun stepFrame(delta: Int) {
    val st = _uiState.value
    val scene = st.activeScene ?: return
    val next =
      if (delta >= 0) PlayheadController.nextFrame(scene, st.currentFrame, loop = false)
      else PlayheadController.previousFrame(scene, st.currentFrame, loop = false)
    selectFrame(next, null)
  }

  fun jumpToKeyframe(delta: Int) {
    val st = _uiState.value
    val scene = st.activeScene ?: return
    val next =
      if (delta >= 0) PlayheadController.nextKeyframe(scene, st.activeLayerId, st.currentFrame)
      else PlayheadController.previousKeyframe(scene, st.activeLayerId, st.currentFrame)
    selectFrame(next, null)
  }

  fun toggleRangeSelectionMode() {
    _uiState.update { st ->
      val nextMode = !st.isRangeSelectionMode
      st.copy(
        isRangeSelectionMode = nextMode,
        selectedFrameRange =
          if (!nextMode) TimelineFrameRange(st.currentFrame, st.currentFrame)
          else st.selectedFrameRange,
      )
    }
  }

  fun selectFrameRange(startFrame: Int, endFrame: Int) {
    val scene = _uiState.value.activeScene ?: return
    val range = TimelineController.selectFrameRange(startFrame, endFrame, scene.totalFrames)
    _uiState.update { st ->
      val updatedProj =
        if (st.symbolEditStack.isEmpty()) st.project?.let { updateSceneFrameInProject(it, range.endFrame) }
        else st.project
      st.copy(
        currentFrame = range.endFrame,
        selectedFrameRange = range,
        selectedObjectIds = emptySet(),
        project = updatedProj,
      )
    }
  }

  fun setTimelineZoom(zoom: Float) {
    _uiState.update { it.copy(timelineZoom = zoom.coerceIn(0.55f, 2.2f)) }
  }

  fun resizeTimelineHeight(deltaDp: Float) {
    _uiState.update {
      it.copy(timelinePanelHeightDp = (it.timelinePanelHeightDp + deltaDp).coerceIn(96f, 380f))
    }
  }

  fun setProjectFps(fps: Int) {
    val proj = _uiState.value.project ?: return
    val safeFps = SupportedFpsPresets.normalizeFps(fps)
    playbackController.setFps(safeFps)
    val updated = AudioTimelineController.changeFpsPreservingAudioTiming(proj, safeFps)
    commitProjectChange(updated, "Set FPS to $safeFps")
    audioPlaybackEngine.updateProjectSnapshot(updated, _uiState.value.assetsDirectory)
  }

  fun handlePointerEvent(event: UnifiedPointerEvent) {
    val state = _uiState.value
    _uiState.update {
      it.copy(
        inputTelemetry =
          InputDeviceTelemetry(
            lastSource = event.source,
            lastPressure = event.pressure,
            lastTiltDegrees = Math.toDegrees(event.tiltRadians.toDouble()).toFloat(),
            stageX = event.stageX,
            stageY = event.stageY,
          ),
      )
    }

    if (event.action == PointerAction.SCROLL) {
      val factor = if (event.scrollDeltaY < 0f) 1.12f else 0.89f
      zoomAt(factor, event.screenX, event.screenY)
      return
    }
    if (state.isInteractiveButtonPreview && state.symbolEditStack.isEmpty()) {
      if (handleInteractiveButtonPreviewPointer(event)) {
        return
      }
    }
    if (event.action == PointerAction.HOVER) {
      if (state.isRigWorkspaceActive && state.rigTool == RigTool.WEIGHT_PAINT) {
        val hoverPt = riggingPointerSession.onHover(event, state)
        _uiState.update { it.copy(weightBrushCursor = hoverPt) }
        return
      }
      if (state.toolOptions.activeTool == StudioTool.PEN && drawingSession.hasPendingPenPath) {
        val currentObjects =
          state.activeScene
            ?.layers
            ?.firstOrNull { it.layerId == state.activeLayerId }
            ?.let { FrameEvaluator.resolveFrameForLayer(it, state.currentFrame)?.objects }
            .orEmpty()
        val hoverResult = drawingSession.onPointerMove(event, state.toolOptions, currentObjects)
        applyDrawingResult(hoverResult)
      }
      return
    }

    val scene = state.activeScene ?: return
    val activeLayer = scene.layers.firstOrNull { it.layerId == state.activeLayerId } ?: return
    val effectiveTool =
      if (event.source == PointerSource.ERASER_STYLUS) StudioTool.ERASER else state.toolOptions.activeTool
    val isNavOrSampleTool = effectiveTool in setOf(StudioTool.HAND, StudioTool.ZOOM, StudioTool.EYEDROPPER)
    if (!isNavOrSampleTool && activeLayer.layerType == LayerType.FOLDER) {
      if (event.action == PointerAction.DOWN) {
        _uiState.update { it.copy(statusBanner = "Select a drawing layer instead of folder '${activeLayer.layerName}'.") }
      }
      return
    }
    if (!isNavOrSampleTool && LayerController.isLayerEffectivelyLocked(activeLayer, scene.layers)) {
      if (event.action == PointerAction.DOWN) {
        _uiState.update { it.copy(statusBanner = "Layer '${activeLayer.layerName}' is locked.") }
      }
      return
    }

    // Motion Path Handle Dragging on Stage
    val canEditMotionPath =
      !state.isPlaying &&
        (state.isTweenEditingMode ||
          effectiveTool in setOf(StudioTool.SELECTION, StudioTool.SUBSELECTION, StudioTool.FREE_TRANSFORM))
    if (canEditMotionPath) {
      val activeTweenMatch = TweenController.findActiveTween(activeLayer, state.currentFrame)
      if (event.action == PointerAction.DOWN &&
        activeTweenMatch != null &&
        activeTweenMatch.tweenData.tweenType == TweenType.MOTION
      ) {
        val hit =
          TweenController.hitTestMotionPathHandle(
            motionPath = activeTweenMatch.tweenData.motionPath,
            stageX = event.stageX,
            stageY = event.stageY,
            zoom = state.viewportTransform.zoom,
          )
        if (hit != null) {
          activeMotionPathHit = hit
          activeMotionPathTweenStart = activeTweenMatch.startFrame.frameNumber
          activeMotionPathLeadObj = activeTweenMatch.startFrame.objects.firstOrNull()
          activeMotionPathMoved = false
          return
        }
      } else if (activeMotionPathHit != null) {
        val hit = activeMotionPathHit!!
        val startF = activeMotionPathTweenStart ?: state.currentFrame
        val leadObj = activeMotionPathLeadObj
        if (event.action == PointerAction.MOVE) {
          val nextScene =
            TweenController.updateTween(scene, activeLayer.layerId, startF) { tw ->
              TweenController.moveMotionPathHandle(tw, hit, event.stageX, event.stageY, leadObj)
            }
          val proj = state.project ?: return
          val updatedProj = replaceSceneOrSymbolInProject(proj, nextScene)
          activeMotionPathMoved = true
          _uiState.update { it.copy(project = updatedProj, hasUnsavedChanges = true) }
          return
        } else if (event.action == PointerAction.UP || event.action == PointerAction.CANCEL) {
          val nextScene =
            TweenController.updateTween(scene, activeLayer.layerId, startF) { tw ->
              TweenController.moveMotionPathHandle(tw, hit, event.stageX, event.stageY, leadObj)
            }
          val moved = activeMotionPathMoved
          activeMotionPathHit = null
          activeMotionPathTweenStart = null
          activeMotionPathLeadObj = null
          activeMotionPathMoved = false
          if (moved) {
            commitSceneChange(nextScene, "Edit Motion Path")
          }
          return
        }
      }
    }

    val currentObjects = FrameEvaluator.resolveFrameForLayer(activeLayer, state.currentFrame)?.objects.orEmpty()
    if (state.isRigWorkspaceActive && !isNavOrSampleTool && !state.isPlaying) {
      val rigRes = riggingPointerSession.handlePointer(event, state, scene, currentObjects)
      if (rigRes.consumed) {
        _uiState.update { st ->
          var next = st
          if (rigRes.selectedRigId != null) next = next.copy(activeRigId = rigRes.selectedRigId)
          if (rigRes.selectedBoneId != null) next = next.copy(selectedBoneId = rigRes.selectedBoneId)
          else if (rigRes.clearSelectedBone) next = next.copy(selectedBoneId = null)
          if (rigRes.selectedIkTargetId != null) next = next.copy(selectedIkTargetId = rigRes.selectedIkTargetId)
          else if (rigRes.clearSelectedIkTarget) next = next.copy(selectedIkTargetId = null)
          if (rigRes.weightBrushCursor != null || event.action == PointerAction.UP || event.action == PointerAction.CANCEL) {
            next = next.copy(weightBrushCursor = rigRes.weightBrushCursor)
          }
          if (rigRes.statusBanner != null) next = next.copy(statusBanner = rigRes.statusBanner)
          next
        }
        val nextScene = rigRes.updatedScene
        if (nextScene != null && rigRes.commitHistoryLabel != null) {
          commitSceneChange(nextScene, rigRes.commitHistoryLabel)
        } else if (nextScene != null) {
          val proj = state.project ?: return
          val updatedProj = replaceSceneOrSymbolInProject(proj, nextScene)
          _uiState.update { it.copy(project = updatedProj, hasUnsavedChanges = true) }
        } else if (rigRes.commitHistoryLabel != null) {
          commitSceneChange(scene, rigRes.commitHistoryLabel)
        }
        return
      } else {
        _uiState.update { st ->
          var next = st
          if (rigRes.clearSelectedBone) next = next.copy(selectedBoneId = null)
          if (rigRes.clearSelectedIkTarget) next = next.copy(selectedIkTargetId = null)
          next
        }
      }
    }
    if (effectiveTool == StudioTool.ERASER && event.action == PointerAction.DOWN) {
      activeEraserInitialObjects = currentObjects
      activeEraserModified = false
    }

    val result =
      when (event.action) {
        PointerAction.DOWN ->
          drawingSession.onPointerDown(
            event = event,
            options = state.toolOptions,
            frameObjects = currentObjects,
            selectedIds = state.selectedObjectIds,
            zoomScale = state.viewportTransform.zoom,
          )
        PointerAction.MOVE -> drawingSession.onPointerMove(event, state.toolOptions, currentObjects)
        PointerAction.UP, PointerAction.CANCEL -> drawingSession.onPointerUp(event, state.toolOptions, currentObjects)
        else -> DrawingActionResult.None
      }

    if (effectiveTool == StudioTool.ERASER &&
      (result is DrawingActionResult.EraseObjectIds || result is DrawingActionResult.ReplaceFrameObjects)
    ) {
      when (result) {
        is DrawingActionResult.EraseObjectIds ->
          applyLiveEraseToProject(result.removedIds, emptyList(), result.eraserCursor)
        is DrawingActionResult.ReplaceFrameObjects ->
          applyLiveEraseToProject(result.removedIds, result.replacementObjects, result.eraserCursor)
      }
    } else {
      applyDrawingResult(result, currentObjects)
    }

    if (effectiveTool == StudioTool.ERASER &&
      (event.action == PointerAction.UP || event.action == PointerAction.CANCEL)
    ) {
      commitPendingEraserUndo()
    }
    _uiState.update { it.copy(pendingPenPointCount = drawingSession.pendingPenPointCount) }
  }

  private fun applyDrawingResult(
    result: DrawingActionResult,
    frameObjectsSnapshot: List<AnimationObject> = getCurrentLayerObjects(),
  ) {
    when (result) {
      is DrawingActionResult.PreviewUpdated -> {
        _uiState.update {
          it.copy(
            previewObject = result.previewObject,
            previewObjects = result.previewObjects,
            marqueeRect = result.marquee,
            selectedNodeIndex = result.selectedNodeIndex ?: it.selectedNodeIndex,
            lassoPoints = result.lassoPoints,
            penRubberBandTo = result.penRubberBandTo,
            eraserCursor = result.eraserCursor,
          )
        }
      }
      is DrawingActionResult.CommitNewObject -> {
        val state = _uiState.value
        val scene = state.activeScene ?: return
        val cmd =
          VectorCommandHistory.addObject(
            sceneId = scene.sceneId,
            layerId = state.activeLayerId,
            frameNumber = state.currentFrame,
            obj = result.newObject,
            label = result.historyLabel,
          )
        executeUndoableCommand(cmd)
        _uiState.update {
          it.copy(
            previewObject = null,
            previewObjects = emptyList(),
            marqueeRect = null,
            lassoPoints = emptyList(),
            penRubberBandTo = null,
            eraserCursor = null,
            selectedObjectIds = if (result.selectCommitted) setOf(result.newObject.objectId) else it.selectedObjectIds,
          )
        }
      }
      is DrawingActionResult.SelectObjects -> {
        _uiState.update {
          it.copy(
            selectedObjectIds = result.selectedIds,
            selectedNodeIndex = result.selectedNodeIndex,
            previewObject = null,
            previewObjects = emptyList(),
            marqueeRect = null,
            lassoPoints = emptyList(),
          )
        }
      }
      is DrawingActionResult.UpdateObjects -> {
        executeVectorUpdateCommand(result.updatedObjects, result.historyLabel)
        _uiState.update {
          it.copy(
            previewObject = null,
            previewObjects = emptyList(),
            marqueeRect = null,
            selectedNodeIndex = result.selectedNodeIndex ?: it.selectedNodeIndex,
            selectedObjectIds =
              if (it.toolOptions.activeTool == StudioTool.SUBSELECTION && result.updatedObjects.size == 1) {
                setOf(result.updatedObjects.first().objectId)
              } else {
                it.selectedObjectIds
              },
          )
        }
      }
      is DrawingActionResult.ReplaceFrameObjects -> {
        val state = _uiState.value
        val scene = state.activeScene ?: return
        val cmd =
          VectorCommandHistory.replaceObjects(
            sceneId = scene.sceneId,
            layerId = state.activeLayerId,
            frameNumber = state.currentFrame,
            currentObjects = frameObjectsSnapshot,
            removedIds = result.removedIds,
            replacementObjects = result.replacementObjects,
            label = result.historyLabel,
          )
        executeUndoableCommand(cmd)
        _uiState.update {
          it.copy(
            previewObject = null,
            eraserCursor = result.eraserCursor,
            selectedObjectIds = it.selectedObjectIds - result.removedIds,
          )
        }
      }
      is DrawingActionResult.EraseObjectIds -> {
        val state = _uiState.value
        val scene = state.activeScene ?: return
        val cmd =
          VectorCommandHistory.deleteObjects(
            sceneId = scene.sceneId,
            layerId = state.activeLayerId,
            frameNumber = state.currentFrame,
            currentObjects = frameObjectsSnapshot,
            removeIds = result.removedIds,
            label = result.historyLabel,
          )
        executeUndoableCommand(cmd)
        _uiState.update {
          it.copy(
            previewObject = null,
            eraserCursor = result.eraserCursor,
            selectedObjectIds = it.selectedObjectIds - result.removedIds,
          )
        }
      }
      is DrawingActionResult.SampledColor -> {
        _uiState.update { st ->
          val opts = st.toolOptions
          val recent = VectorColorSystem.pushRecentColor(opts.recentColors, result.colorArgb)
          val updatedOpts =
            if (opts.activeColorTarget == ColorSlotTarget.STROKE) {
              opts.copy(strokeColorArgb = result.colorArgb, backgroundColorArgb = result.colorArgb, recentColors = recent)
            } else {
              opts.copy(
                fillColorArgb = result.colorArgb,
                fillType = if (opts.fillType == FillType.NONE) FillType.SOLID else opts.fillType,
                foregroundColorArgb = result.colorArgb,
                recentColors = recent,
              )
            }
          st.copy(
            toolOptions = updatedOpts,
            statusBanner = "Sampled color ${VectorColorSystem.formatHex(result.colorArgb, includeAlpha = false)}",
          )
        }
      }
      is DrawingActionResult.RequestTextPlacement -> {
        _uiState.update { it.copy(pendingTextStagePos = result.stageX to result.stageY) }
      }
      is DrawingActionResult.PanStage -> panStage(result.deltaScreenX, result.deltaScreenY)
      is DrawingActionResult.ZoomStageAt -> zoomAt(result.factor, result.focusScreenX, result.focusScreenY)
      DrawingActionResult.None -> Unit
    }
  }

  private fun applyLiveEraseToProject(
    removedIds: Set<String>,
    replacementObjects: List<AnimationObject>,
    eraserCursor: PathPoint?,
  ) {
    val state = _uiState.value
    val proj = state.project ?: return
    val sceneId = state.activeScene?.sceneId ?: proj.activeSceneId
    val layerId = state.activeLayerId
    val frameNum = state.currentFrame
    val updatedProj =
      VectorCommandHistory.replaceObjects(
        sceneId = sceneId,
        layerId = layerId,
        frameNumber = frameNum,
        currentObjects = getCurrentLayerObjects(),
        removedIds = removedIds,
        replacementObjects = replacementObjects,
        label = "Erase Stroke",
      ).apply(proj)
    activeEraserModified = true
    _uiState.update {
      it.copy(
        project = updatedProj,
        previewObject = null,
        previewObjects = emptyList(),
        eraserCursor = eraserCursor,
        selectedObjectIds = it.selectedObjectIds - removedIds,
        hasUnsavedChanges = true,
      )
    }
  }

  private fun commitPendingEraserUndo() {
    val initial = activeEraserInitialObjects
    val modified = activeEraserModified
    activeEraserInitialObjects = null
    activeEraserModified = false
    if (!modified || initial == null) return
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val finalObjects = getCurrentLayerObjects()
    if (finalObjects == initial) return
    val cmd =
      VectorCommandHistory.batchErase(
        sceneId = scene.sceneId,
        layerId = state.activeLayerId,
        frameNumber = state.currentFrame,
        beforeObjects = initial,
        afterObjects = finalObjects,
        label = "Erase Stroke",
      )
    undoManager.recordCommandApplied(cmd, proj)
    appendLog(cmd.label)
  }

  fun confirmPlaceText(text: String, stageX: Float, stageY: Float) {
    _uiState.update { it.copy(pendingTextStagePos = null) }
    val clean = text.trim()
    if (clean.isEmpty()) return
    val opts = _uiState.value.toolOptions
    val textObj =
      AnimationObject(
        objectId = IdGenerator.newId("txt"),
        name = clean.take(16),
        objectType = ObjectType.TEXT,
        x = stageX,
        y = stageY,
        width = (clean.length * 24f).coerceAtLeast(80f),
        height = 56f,
        fillColorArgb = opts.fillColorArgb ?: 0xFF141821,
        strokeColorArgb = null,
        textContent = clean,
        textSizeSp = 44f,
      )
    mutateActiveFrameObjects("Insert Text") { it + textObj }
  }

  fun dismissTextDialog() {
    _uiState.update { it.copy(pendingTextStagePos = null) }
  }

  fun handleKeyboardCommand(command: StudioCommand) {
    when (command) {
      is StudioCommand.SelectTool -> selectTool(command.tool)
      StudioCommand.Undo -> undo()
      StudioCommand.Redo -> redo()
      StudioCommand.Save -> saveProject()
      StudioCommand.TogglePlayback -> togglePlayback()
      StudioCommand.StepForward -> stepFrame(1)
      StudioCommand.StepBackward -> stepFrame(-1)
      StudioCommand.InsertKeyframe -> insertKeyframe()
      StudioCommand.InsertBlankKeyframe -> insertBlankKeyframe()
      StudioCommand.InsertFrame -> extendFrameSpan()
      StudioCommand.DeleteSelection -> deleteSelectedObjects()
      StudioCommand.SelectAll -> selectAllOnActiveLayer()
      StudioCommand.Copy -> copySelection()
      StudioCommand.Cut -> cutSelection()
      StudioCommand.Paste -> pasteClipboard()
      StudioCommand.Duplicate -> duplicateSelection()
      StudioCommand.ZoomIn -> zoomBy(1.25f)
      StudioCommand.ZoomOut -> zoomBy(0.8f)
      StudioCommand.ZoomFit -> resetZoom100()
      StudioCommand.CommitOrFinishTool -> {
        if (drawingSession.hasPendingPenPath) {
          finishPenPath(closePath = false)
        }
      }
      StudioCommand.CancelOrDeselect -> {
        if (drawingSession.hasPendingPenPath) {
          cancelPenPath()
        } else {
          _uiState.update { it.copy(selectedObjectIds = emptySet(), selectedNodeIndex = null) }
        }
      }
    }
  }

  fun undo() {
    activeEraserInitialObjects = null
    activeEraserModified = false
    activeMotionPathHit = null
    riggingPointerSession.reset()
    val prev = undoManager.undo() ?: return
    applyRestoredHistoryProject(prev, "Undo applied.")
  }

  fun redo() {
    activeEraserInitialObjects = null
    activeEraserModified = false
    activeMotionPathHit = null
    riggingPointerSession.reset()
    val next = undoManager.redo() ?: return
    applyRestoredHistoryProject(next, "Redo applied.")
  }

  fun jumpToHistory(index: Int) {
    activeEraserInitialObjects = null
    activeEraserModified = false
    activeMotionPathHit = null
    val snapshot = undoManager.jumpTo(index) ?: return
    applyRestoredHistoryProject(snapshot, null)
  }

  private fun applyRestoredHistoryProject(restored: AnimationProject, logMessage: String?) {
    val st = _uiState.value
    val validSymIds = restored.symbols.mapTo(HashSet()) { it.symbolId }
    val validStack = st.symbolEditStack.filter { it.symbolId in validSymIds }
    val editingSym = validStack.lastOrNull()?.let { e -> restored.symbols.firstOrNull { it.symbolId == e.symbolId } }
    val scene = editingSym?.let { SymbolEngine.toEditableScene(it, st.currentFrame) } ?: restored.activeScene
    val validIds = scene?.layers?.map { it.layerId }?.toSet().orEmpty()
    val safeLayerId =
      if (st.activeLayerId in validIds) st.activeLayerId
      else scene?.layers?.firstOrNull()?.layerId.orEmpty()
    val total = (scene?.totalFrames ?: 120).coerceAtLeast(1)
    val safeFrame = st.currentFrame.coerceIn(1, total)
    playbackController.syncDocument(
      currentFrame = safeFrame,
      totalFrames = total,
      fps = restored.fps,
      isLooping = st.isLooping,
    )
    _uiState.update {
      it.copy(
        project = restored,
        symbolEditStack = validStack,
        activeLayerId = safeLayerId,
        selectedLayerIds = if (safeLayerId.isNotEmpty()) setOf(safeLayerId) else emptySet(),
        currentFrame = safeFrame,
        selectedFrameRange = TimelineFrameRange(safeFrame, safeFrame),
        selectedObjectIds = emptySet(),
        selectedNodeIndex = null,
        previewObject = null,
        previewObjects = emptyList(),
        hasUnsavedChanges = true,
      )
    }
    audioDelegate.refreshMissingAssetsAndWaveforms(restored)
    if (logMessage != null) appendLog(logMessage)
  }

  fun insertFrame() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TimelineController.insertFrame(scene, state.activeLayerId, state.currentFrame)
    commitSceneChange(updatedScene, "Insert Frame F${state.currentFrame}")
  }

  fun extendFrameToPlayhead() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val start = state.selectedFrameRange.normalized().startFrame
    val updatedScene = TimelineController.extendFrameSpan(scene, state.activeLayerId, start, state.currentFrame)
    commitSceneChange(updatedScene, "Extend Frame to F${state.currentFrame}")
  }

  fun insertKeyframe() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TimelineController.insertKeyframe(scene, state.activeLayerId, state.currentFrame)
    commitSceneChange(updatedScene, "Insert Keyframe F${state.currentFrame}")
  }

  fun insertBlankKeyframe() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TimelineController.insertBlankKeyframe(scene, state.activeLayerId, state.currentFrame)
    _uiState.update { it.copy(selectedObjectIds = emptySet(), selectedNodeIndex = null) }
    commitSceneChange(updatedScene, "Insert Blank Keyframe F${state.currentFrame}")
  }

  fun duplicateFrame() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val targetFrame = state.currentFrame + 1
    val updatedScene = TimelineController.duplicateFrame(scene, state.activeLayerId, state.currentFrame, targetFrame)
    commitSceneChange(updatedScene, "Duplicate Frame F${state.currentFrame} -> F$targetFrame")
    selectFrame(targetFrame, null)
  }

  fun toggleLayerMultiSelect(layerId: String) {
    _uiState.update { st ->
      val current =
        st.selectedLayerIds.ifEmpty {
          if (st.activeLayerId.isNotEmpty()) setOf(st.activeLayerId) else emptySet()
        }
      val next =
        if (layerId in current && current.size > 1) current - layerId
        else current + layerId
      st.copy(selectedLayerIds = next)
    }
  }

  fun copySelectedFrames() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val targetLayers =
      state.selectedLayerIds.ifEmpty {
        if (state.activeLayerId.isNotEmpty()) setOf(state.activeLayerId) else emptySet()
      }
    val clip = TimelineController.copyFrames(scene, targetLayers, state.selectedFrameRange)
    val norm = clip.sourceRange
    _uiState.update {
      it.copy(
        copiedFrames = clip,
        statusBanner =
          "Copied F${norm.startFrame}${if (!norm.isSingleFrame) "-F${norm.endFrame}" else ""} (${targetLayers.size} layer${if (targetLayers.size == 1) "" else "s"})",
      )
    }
  }

  fun pasteCopiedFrames() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val clip = state.copiedFrames ?: return
    val updatedScene = TimelineController.pasteFrames(scene, state.activeLayerId, state.currentFrame, clip)
    _uiState.update { it.copy(selectedObjectIds = emptySet()) }
    commitSceneChange(updatedScene, "Paste Frame(s) at F${state.currentFrame}")
  }

  fun clearSelectedFrames() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val range = state.selectedFrameRange.normalized()
    val updatedScene = TimelineController.clearFrame(scene, state.activeLayerId, range.startFrame, range.endFrame)
    _uiState.update { it.copy(selectedObjectIds = emptySet(), selectedNodeIndex = null) }
    commitSceneChange(updatedScene, "Clear Frame F${range.startFrame}")
  }

  fun deleteSelectedFrames() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val range = state.selectedFrameRange.normalized()
    val updatedScene = TimelineController.deleteFrame(scene, state.activeLayerId, range.startFrame, range.endFrame)
    val clampedFrame = range.startFrame.coerceIn(1, updatedScene.totalFrames.coerceAtLeast(1))
    _uiState.update {
      it.copy(
        currentFrame = clampedFrame,
        selectedFrameRange = TimelineFrameRange(clampedFrame, clampedFrame),
        selectedObjectIds = emptySet(),
        selectedNodeIndex = null,
      )
    }
    commitSceneChange(updatedScene, "Delete Frame F${range.startFrame}")
  }

  fun extendFrameSpan() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TimelineController.insertFrame(scene, state.activeLayerId, state.currentFrame)
    commitSceneChange(updatedScene, "Extend Frames")
  }

  fun setFrameLabel(label: String) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TimelineController.setFrameLabel(scene, state.activeLayerId, state.currentFrame, label)
    commitSceneChange(updatedScene, "Set Frame Label")
  }

  fun addLayer(type: LayerType = LayerType.NORMAL, parentFolderId: String? = null) {
    val scene = _uiState.value.activeScene ?: return
    val (updatedScene, newLayer) = LayerController.addLayer(scene, type, parentFolderId = parentFolderId)
    _uiState.update { it.copy(activeLayerId = newLayer.layerId, selectedLayerIds = setOf(newLayer.layerId)) }
    commitSceneChange(updatedScene, "Add ${newLayer.layerName}")
  }

  fun renameLayer(layerId: String, newName: String) {
    val scene = _uiState.value.activeScene ?: return
    val updated = LayerController.renameLayer(scene, layerId, newName)
    commitSceneChange(updated, "Rename Layer '$newName'")
  }

  fun duplicateLayer(layerId: String) {
    val scene = _uiState.value.activeScene ?: return
    val (updatedScene, cloned) = LayerController.duplicateLayer(scene, layerId)
    if (cloned != null) {
      _uiState.update { it.copy(activeLayerId = cloned.layerId, selectedLayerIds = setOf(cloned.layerId)) }
      commitSceneChange(updatedScene, "Duplicate '${cloned.layerName}'")
    }
  }

  fun setLayerColor(layerId: String, colorArgb: Long) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.setLayerColor(scene, layerId, colorArgb), "Change Layer Color")
  }

  fun toggleFolderExpanded(folderId: String) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.toggleFolderExpanded(scene, folderId), "Toggle Folder")
  }

  fun assignLayerToFolder(layerId: String, folderId: String?) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.assignLayerToFolder(scene, layerId, folderId), "Move Layer to Folder")
  }

  fun toggleLayerVisibility(layerId: String) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.toggleVisibility(scene, layerId), "Toggle Layer Visibility")
  }

  fun toggleLayerLock(layerId: String) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.toggleLock(scene, layerId), "Toggle Layer Lock")
  }

  fun moveLayer(layerId: String, delta: Int) {
    val scene = _uiState.value.activeScene ?: return
    commitSceneChange(LayerController.moveLayer(scene, layerId, delta), "Reorder Layer")
  }

  fun deleteLayer(layerId: String) {
    val scene = _uiState.value.activeScene ?: return
    val updated = LayerController.deleteLayer(scene, layerId)
    if (updated.layers.none { it.layerId == _uiState.value.activeLayerId }) {
      val fallbackId = updated.layers.firstOrNull()?.layerId.orEmpty()
      _uiState.update {
        it.copy(
          activeLayerId = fallbackId,
          selectedLayerIds = if (fallbackId.isNotEmpty()) setOf(fallbackId) else emptySet(),
        )
      }
    }
    commitSceneChange(updated, "Delete Layer")
  }

  fun updateDocumentProperties(width: Int, height: Int, fps: Int, bgMode: BackgroundMode, bgColor: Long) {
    val proj = _uiState.value.project ?: return
    val safeFps = SupportedFpsPresets.normalizeFps(fps)
    playbackController.setFps(safeFps)
    val updated =
      proj.copy(
        canvasWidth = width.coerceIn(64, 7680),
        canvasHeight = height.coerceIn(64, 4320),
        fps = safeFps,
        background = StageBackground(mode = bgMode, colorArgb = bgColor),
      )
    commitProjectChange(updated, "Update Document Properties")
  }

  fun updateSelectedObject(updatedObj: AnimationObject) {
    executeVectorUpdateCommand(listOf(updatedObj), "Edit Object Properties")
  }

  fun deleteSelectedObjects() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val sel = state.selectedObjectIds
    if (sel.isEmpty()) return
    val currentObjects = getCurrentLayerObjects()
    val cmd =
      VectorCommandHistory.deleteObjects(
        sceneId = scene.sceneId,
        layerId = state.activeLayerId,
        frameNumber = state.currentFrame,
        currentObjects = currentObjects,
        removeIds = sel,
        label = "Delete Selection",
      )
    _uiState.update { it.copy(selectedObjectIds = emptySet(), selectedNodeIndex = null) }
    executeUndoableCommand(cmd)
  }

  fun selectAllOnActiveLayer() {
    val objs = getCurrentLayerObjects().map { it.objectId }.toSet()
    _uiState.update { it.copy(selectedObjectIds = objs) }
  }

  fun copySelection() {
    val sel = _uiState.value.selectedObjectIds
    val copied = getCurrentLayerObjects().filter { it.objectId in sel }
    if (copied.isNotEmpty()) {
      _uiState.update { it.copy(clipboardObjects = copied, statusBanner = "Copied ${copied.size} object(s)") }
    }
  }

  fun cutSelection() {
    copySelection()
    deleteSelectedObjects()
  }

  fun pasteClipboard() {
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val clip = state.clipboardObjects
    if (clip.isEmpty()) return
    val editingSymbolId = state.activeEditingSymbol?.symbolId
    if (SymbolEngine.wouldObjectsCreateCycle(proj.symbols, editingSymbolId, clip)) {
      _uiState.update { it.copy(statusBanner = "Circular reference blocked: cannot paste a symbol inside itself.") }
      return
    }
    val pasted =
      clip.map {
        VectorTransformEngine.translateObject(it.copy(objectId = IdGenerator.newId("obj")), 24f, 24f)
      }
    val cmd =
      AddObjectsCommand(
        sceneId = scene.sceneId,
        layerId = state.activeLayerId,
        frameNumber = state.currentFrame,
        addedObjects = pasted,
        label = "Paste Objects",
      )
    _uiState.update { it.copy(selectedObjectIds = pasted.map { p -> p.objectId }.toSet()) }
    executeUndoableCommand(cmd)
  }

  fun duplicateSelection() {
    copySelection()
    pasteClipboard()
  }

  fun bringSelectionToFront() {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    mutateActiveFrameObjects("Bring to Front") { list ->
      list.filterNot { it.objectId in sel } + list.filter { it.objectId in sel }
    }
  }

  fun sendSelectionToBack() {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    mutateActiveFrameObjects("Send to Back") { list ->
      list.filter { it.objectId in sel } + list.filterNot { it.objectId in sel }
    }
  }

  fun createSymbol(name: String, type: SymbolType) {
    createSymbolWithRegistration(name, type, 0.5f, 0.5f, null)
  }

  fun createSymbolWithRegistration(
    name: String,
    type: SymbolType,
    regX: Float,
    regY: Float,
    folderId: String?,
  ) {
    val proj = _uiState.value.project ?: return
    val symbol = SymbolFactory.createEmptySymbol(name, type, regX, regY, folderId)
    commitProjectChange(proj.copy(symbols = proj.symbols + symbol), "Create Symbol '${symbol.symbolName}'")
  }

  fun openConvertToSymbolDialog() {
    if (_uiState.value.selectedObjectIds.isEmpty()) {
      _uiState.update { it.copy(statusBanner = "Select one or more objects to convert to a symbol.") }
      return
    }
    _uiState.update { it.copy(showConvertToSymbolDialog = true) }
  }

  fun dismissConvertToSymbolDialog() {
    _uiState.update { it.copy(showConvertToSymbolDialog = false) }
  }

  fun confirmConvertSelectionToSymbol(
    symbolName: String,
    symbolType: SymbolType,
    regX: Float,
    regY: Float,
    enterEditMode: Boolean,
  ) {
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val currentObjects = getCurrentLayerObjects()
    val selected = currentObjects.filter { it.objectId in state.selectedObjectIds }
    if (selected.isEmpty()) {
      _uiState.update { it.copy(showConvertToSymbolDialog = false) }
      return
    }
    val (symbol, instance) =
      SymbolFactory.createFromObjects(
        sources = selected,
        symbolName = symbolName,
        type = symbolType,
        registrationX = regX,
        registrationY = regY,
      )
    val selectedSet = selected.mapTo(HashSet()) { it.objectId }
    val firstIdx = currentObjects.indexOfFirst { it.objectId in selectedSet }.coerceAtLeast(0)
    val nextFrameObjs = currentObjects.toMutableList()
    nextFrameObjs.removeAll { it.objectId in selectedSet }
    nextFrameObjs.add(firstIdx.coerceAtMost(nextFrameObjs.size), instance)

    val updatedProjWithSymbol = proj.copy(symbols = proj.symbols + symbol)
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != state.activeLayerId) layer
        else {
          val baseFrame =
            layer.frames.firstOrNull { it.frameNumber == state.currentFrame }
              ?: FrameEvaluator.resolveFrameForLayer(layer, state.currentFrame)?.copy(frameNumber = state.currentFrame)
              ?: AnimationFrame(frameNumber = state.currentFrame, frameType = FrameType.KEYFRAME)
          val updatedFrame = baseFrame.copy(frameType = FrameType.KEYFRAME, objects = nextFrameObjs)
          val merged = (layer.frames.filterNot { it.frameNumber == state.currentFrame } + updatedFrame).sortedBy { it.frameNumber }
          layer.copy(frames = merged)
        }
      }
    val updatedScene = TweenController.syncKeyframeEditIntoTweens(scene.copy(layers = updatedLayers), state.activeLayerId, state.currentFrame)
    val finalProj = replaceSceneOrSymbolInProject(updatedProjWithSymbol, updatedScene)

    _uiState.update {
      it.copy(
        showConvertToSymbolDialog = false,
        selectedObjectIds = setOf(instance.objectId),
      )
    }
    commitProjectChange(finalProj, "Convert to Symbol '${symbol.symbolName}'")
    if (enterEditMode) {
      enterSymbolEditMode(symbol.symbolId)
    }
  }

  fun convertObjectToSymbol(obj: AnimationObject) {
    val state = _uiState.value
    val proj = state.project ?: return
    val currentObjects = getCurrentLayerObjects()
    val selected = currentObjects.filter { it.objectId in state.selectedObjectIds }.ifEmpty { listOf(obj) }
    val (symbol, instance) = SymbolFactory.createFromObjects(selected, "${obj.name} Symbol")
    val updatedProj = proj.copy(symbols = proj.symbols + symbol)
    commitProjectChange(updatedProj, "Create Symbol '${symbol.symbolName}'")
    val selectedSet = selected.mapTo(HashSet()) { it.objectId }
    _uiState.update { it.copy(selectedObjectIds = setOf(instance.objectId)) }
    mutateActiveFrameObjects("Convert to Symbol") { list ->
      val firstIdx = list.indexOfFirst { it.objectId in selectedSet }.coerceAtLeast(0)
      val filtered = list.filterNot { it.objectId in selectedSet }.toMutableList()
      filtered.add(firstIdx.coerceAtMost(filtered.size), instance)
      filtered
    }
  }

  fun placeSymbolOnStage(
    symbol: Symbol,
    stageX: Float? = null,
    stageY: Float? = null,
  ) {
    val state = _uiState.value
    val proj = state.project ?: return
    val editingParentId = state.activeEditingSymbol?.symbolId
    if (SymbolEngine.wouldCreateCycle(proj.symbols, editingParentId, symbol.symbolId)) {
      _uiState.update {
        it.copy(
          statusBanner = "Circular reference blocked: '${symbol.symbolName}' cannot be nested inside '${state.activeEditingSymbol?.symbolName}'.",
        )
      }
      return
    }
    val cx = stageX ?: (proj.canvasWidth / 2f)
    val cy = stageY ?: (proj.canvasHeight / 2f)
    val instance = SymbolEngine.createInstance(symbol, cx, cy)
    _uiState.update { it.copy(selectedObjectIds = setOf(instance.objectId)) }
    mutateActiveFrameObjects("Place Symbol '${symbol.symbolName}'") { it + instance }
  }

  fun enterSymbolEditMode(symbolId: String) {
    val state = _uiState.value
    val proj = state.project ?: return
    val sym = proj.symbols.firstOrNull { it.symbolId == symbolId } ?: return
    playbackController.pause()
    val entry =
      SymbolEditEntry(
        symbolId = symbolId,
        previousFrame = state.currentFrame,
        previousLayerId = state.activeLayerId,
        previousSelectedObjectIds = state.selectedObjectIds,
      )
    val firstLayerId = sym.layers.firstOrNull()?.layerId.orEmpty()
    val total = sym.totalFrames.coerceAtLeast(1)
    playbackController.syncDocument(
      currentFrame = 1,
      totalFrames = total,
      fps = proj.fps,
      isLooping = state.isLooping,
    )
    _uiState.update {
      it.copy(
        isPlaying = false,
        symbolEditStack = it.symbolEditStack + entry,
        currentFrame = 1,
        selectedFrameRange = TimelineFrameRange(1, 1),
        activeLayerId = firstLayerId,
        selectedLayerIds = if (firstLayerId.isNotEmpty()) setOf(firstLayerId) else emptySet(),
        selectedObjectIds = emptySet(),
        selectedNodeIndex = null,
        previewObject = null,
        previewObjects = emptyList(),
        isInteractiveButtonPreview = false,
      )
    }
    appendLog("Editing Symbol '${sym.symbolName}' (${sym.symbolType.name}).")
  }

  fun exitSymbolEditMode(levelsToPop: Int = 1) {
    val state = _uiState.value
    val proj = state.project ?: return
    if (state.symbolEditStack.isEmpty()) return
    playbackController.pause()
    val popCount = levelsToPop.coerceIn(1, state.symbolEditStack.size)
    val poppedEntry = state.symbolEditStack[state.symbolEditStack.size - popCount]
    val nextStack = state.symbolEditStack.dropLast(popCount)
    val targetSym = nextStack.lastOrNull()?.let { e -> proj.symbols.firstOrNull { it.symbolId == e.symbolId } }
    val targetScene = targetSym?.let { SymbolEngine.toEditableScene(it, poppedEntry.previousFrame) } ?: proj.activeScene
    val validLayerIds = targetScene?.layers?.map { it.layerId }?.toSet().orEmpty()
    val restoredLayer =
      if (poppedEntry.previousLayerId in validLayerIds) poppedEntry.previousLayerId
      else targetScene?.layers?.firstOrNull()?.layerId.orEmpty()
    val safeFrame = poppedEntry.previousFrame.coerceIn(1, (targetScene?.totalFrames ?: 120).coerceAtLeast(1))
    playbackController.syncDocument(
      currentFrame = safeFrame,
      totalFrames = (targetScene?.totalFrames ?: 120).coerceAtLeast(1),
      fps = proj.fps,
      isLooping = state.isLooping,
    )
    _uiState.update {
      it.copy(
        isPlaying = false,
        symbolEditStack = nextStack,
        currentFrame = safeFrame,
        selectedFrameRange = TimelineFrameRange(safeFrame, safeFrame),
        activeLayerId = restoredLayer,
        selectedLayerIds = if (restoredLayer.isNotEmpty()) setOf(restoredLayer) else emptySet(),
        selectedObjectIds = poppedEntry.previousSelectedObjectIds,
        selectedNodeIndex = null,
        previewObject = null,
        previewObjects = emptyList(),
      )
    }
  }

  fun jumpToSymbolBreadcrumb(symbolId: String?) {
    val state = _uiState.value
    if (state.symbolEditStack.isEmpty()) return
    if (symbolId == null) {
      exitSymbolEditMode(state.symbolEditStack.size)
      return
    }
    val idx = state.symbolEditStack.indexOfLast { it.symbolId == symbolId }
    if (idx >= 0 && idx < state.symbolEditStack.lastIndex) {
      exitSymbolEditMode(state.symbolEditStack.lastIndex - idx)
    }
  }

  fun swapSymbolInstance(instance: AnimationObject, targetSymbol: Symbol) {
    val state = _uiState.value
    val proj = state.project ?: return
    val editingParentId = state.activeEditingSymbol?.symbolId
    if (SymbolEngine.wouldCreateCycle(proj.symbols, editingParentId, targetSymbol.symbolId)) {
      _uiState.update {
        it.copy(statusBanner = "Circular reference blocked: cannot swap to '${targetSymbol.symbolName}'.")
      }
      return
    }
    val swapped = SymbolEngine.swapSymbolInstance(instance, targetSymbol)
    executeVectorUpdateCommand(listOf(swapped), "Swap Symbol '${targetSymbol.symbolName}'")
  }

  fun breakApartSymbolInstance(instance: AnimationObject) {
    val state = _uiState.value
    val proj = state.project ?: return
    val sym = proj.symbols.firstOrNull { it.symbolId == instance.symbolId } ?: return
    val resolvedFrame = FrameEvaluator.resolveSymbolFrameNumber(sym, instance, state.currentFrame, state.movieClipTick)
    val expanded = SymbolEngine.breakApartInstance(instance, sym, resolvedFrame)
    if (expanded.isEmpty()) return
    _uiState.update { it.copy(selectedObjectIds = expanded.map { obj -> obj.objectId }.toSet()) }
    mutateActiveFrameObjects("Break Apart '${sym.symbolName}'") { list ->
      val idx = list.indexOfFirst { it.objectId == instance.objectId }.coerceAtLeast(0)
      val remaining = list.filterNot { it.objectId == instance.objectId }.toMutableList()
      remaining.addAll(idx.coerceAtMost(remaining.size), expanded)
      remaining
    }
  }

  fun renameSymbol(symbolId: String, newName: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(SymbolEngine.renameSymbol(proj, symbolId, newName), "Rename Symbol '$newName'")
  }

  fun duplicateSymbol(symbol: Symbol) {
    val proj = _uiState.value.project ?: return
    val cloned = SymbolEngine.duplicateSymbol(symbol, proj.symbols)
    commitProjectChange(proj.copy(symbols = proj.symbols + cloned), "Duplicate Symbol '${cloned.symbolName}'")
  }

  fun deleteSymbol(symbolId: String) {
    val proj = _uiState.value.project ?: return
    if (_uiState.value.symbolEditStack.any { it.symbolId == symbolId }) {
      exitSymbolEditMode(_uiState.value.symbolEditStack.size)
    }
    commitProjectChange(proj.copy(symbols = proj.symbols.filterNot { it.symbolId == symbolId }), "Delete Symbol")
  }

  fun moveSymbolToFolder(symbolId: String, folderId: String?) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.moveSymbolToFolder(proj, symbolId, folderId), "Move Symbol to Folder")
  }

  fun createLibraryFolder(name: String, parentFolderId: String?) {
    val proj = _uiState.value.project ?: return
    val (updated, folder) = LibraryController.createFolder(proj, name, parentFolderId)
    commitProjectChange(updated, "Create Folder '${folder.name}'")
  }

  fun renameLibraryFolder(folderId: String, newName: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.renameFolder(proj, folderId, newName), "Rename Folder '$newName'")
  }

  fun deleteLibraryFolder(folderId: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.deleteFolder(proj, folderId), "Delete Library Folder")
  }

  fun renameAsset(assetId: String, newName: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.renameAsset(proj, assetId, newName), "Rename Asset '$newName'")
  }

  fun duplicateAsset(assetId: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.duplicateAsset(proj, assetId), "Duplicate Asset")
  }

  fun deleteAsset(assetId: String) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.deleteAsset(proj, assetId), "Delete Asset")
  }

  fun moveAssetToFolder(assetId: String, folderId: String?) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(LibraryController.moveAssetToFolder(proj, assetId, folderId), "Move Asset to Folder")
  }

  fun importDeviceAssetUri(uri: Uri, fallbackName: String, mimeHint: String? = null) {
    val proj = _uiState.value.project ?: return
    viewModelScope.launch {
      when (val res = storageRepository.importDeviceAsset(proj.projectId, uri, fallbackName, mimeHint)) {
        is StudioResult.Success -> {
          val asset = res.data
          if (asset.assetType == AssetType.AUDIO) {
            audioDelegate.importAudioAssetSuspending(asset)
          } else {
            val currentProj = _uiState.value.project ?: return@launch
            val updated = currentProj.copy(assets = currentProj.assets + asset)
            commitProjectChange(updated, "Import ${asset.assetType.name}: '${asset.name}'")
            placeImageAssetOnStage(asset)
          }
        }
        is StudioResult.Error -> _uiState.update { it.copy(statusBanner = res.message) }
      }
    }
  }

  fun replaceAssetUri(existingAsset: AssetItem, newUri: Uri, fallbackName: String) {
    val proj = _uiState.value.project ?: return
    viewModelScope.launch {
      when (val res = storageRepository.replaceAssetFile(proj.projectId, existingAsset, newUri, fallbackName)) {
        is StudioResult.Success -> {
          val updatedAsset = res.data
          val currentProj = _uiState.value.project ?: return@launch
          val updated =
            currentProj.copy(
              assets = currentProj.assets.map { if (it.assetId == updatedAsset.assetId) updatedAsset else it },
            )
          commitProjectChange(updated, "Replace Asset '${updatedAsset.name}'")
          if (updatedAsset.assetType == AssetType.AUDIO) {
            audioDelegate.refreshMissingAssetsAndWaveforms(updated)
          }
        }
        is StudioResult.Error -> _uiState.update { it.copy(statusBanner = res.message) }
      }
    }
  }

  fun attachAudioAsset(asset: AssetItem) {
    audioDelegate.attachAudioAsset(asset)
  }

  fun toggleAudioTrackMute(trackId: String) {
    audioDelegate.toggleTrackMute(trackId)
  }

  fun setAudioTrackVolume(trackId: String, volume: Float) {
    audioDelegate.setTrackVolume(trackId, volume)
  }

  fun toggleInteractiveButtonPreview() {
    _uiState.update {
      val next = !it.isInteractiveButtonPreview
      it.copy(
        isInteractiveButtonPreview = next,
        statusBanner = if (next) "Interactive Button Preview ON — hover or press buttons on Stage." else "Button Preview OFF",
      )
    }
  }

  private fun handleInteractiveButtonPreviewPointer(event: UnifiedPointerEvent): Boolean {
    val state = _uiState.value
    val proj = state.project ?: return false
    val scene = state.activeScene ?: return false
    val symbolsById = proj.symbols.associateBy { it.symbolId }

    val activeObjects =
      scene.layers.flatMap { FrameEvaluator.resolveFrameForLayer(it, state.currentFrame)?.objects.orEmpty() }
    val hitButtonInstance =
      activeObjects.lastOrNull { obj ->
        if (obj.objectType != ObjectType.SYMBOL_INSTANCE) return@lastOrNull false
        val sym = symbolsById[obj.symbolId] ?: return@lastOrNull false
        if (sym.symbolType != SymbolType.BUTTON) return@lastOrNull false
        event.stageX in obj.x..(obj.x + obj.width) && event.stageY in obj.y..(obj.y + obj.height)
      }

    var changed = false
    val updatedLayers =
      scene.layers.map { layer ->
        var layerModified = false
        val nextFrames =
          layer.frames.map { frame ->
            var frameModified = false
            val nextObjs =
              frame.objects.map { obj ->
                if (obj.objectType != ObjectType.SYMBOL_INSTANCE) return@map obj
                val sym = symbolsById[obj.symbolId] ?: return@map obj
                if (sym.symbolType != SymbolType.BUTTON) return@map obj
                val nextState =
                  if (hitButtonInstance != null && obj.objectId == hitButtonInstance.objectId) {
                    when (event.action) {
                      PointerAction.DOWN -> ButtonState.DOWN
                      PointerAction.HOVER, PointerAction.MOVE ->
                        if (obj.buttonState == ButtonState.DOWN && event.action == PointerAction.MOVE) ButtonState.DOWN
                        else ButtonState.OVER
                      PointerAction.UP -> {
                        appendLog("Button '${obj.name}' pressed!")
                        _uiState.update { it.copy(statusBanner = "Button '${obj.name}' clicked") }
                        ButtonState.OVER
                      }
                      else -> ButtonState.UP
                    }
                  } else {
                    ButtonState.UP
                  }
                if (nextState != obj.buttonState) {
                  frameModified = true
                  layerModified = true
                  changed = true
                  obj.copy(buttonState = nextState)
                } else {
                  obj
                }
              }
            if (frameModified) frame.copy(objects = nextObjs) else frame
          }
        if (layerModified) layer.copy(frames = nextFrames) else layer
      }

    if (changed) {
      val updatedScene = scene.copy(layers = updatedLayers)
      val nextProj = replaceSceneOrSymbolInProject(proj, updatedScene)
      _uiState.update { it.copy(project = nextProj) }
    }
    return hitButtonInstance != null || event.action == PointerAction.HOVER
  }

  fun importImageUri(uri: Uri, displayName: String) {
    importDeviceAssetUri(uri, displayName)
  }

  fun placeImageAssetOnStage(
    asset: AssetItem,
    stageX: Float? = null,
    stageY: Float? = null,
  ) {
    val proj = _uiState.value.project ?: return
    val maxW = (proj.canvasWidth * 0.6f).coerceAtLeast(120f)
    val baseW = asset.widthPx.coerceAtLeast(80)
    val baseH = asset.heightPx.coerceAtLeast(80)
    val scale = if (baseW > maxW) maxW / baseW.toFloat() else 1f
    val w = (baseW * scale).coerceAtLeast(80f)
    val h = (baseH * scale).coerceAtLeast(80f)
    val x = if (stageX != null) stageX - w / 2f else (proj.canvasWidth - w) / 2f
    val y = if (stageY != null) stageY - h / 2f else (proj.canvasHeight - h) / 2f
    val imgObj =
      AnimationObject(
        objectId = IdGenerator.newId("img"),
        name = asset.name,
        objectType = ObjectType.RASTER_IMAGE,
        x = x,
        y = y,
        width = w,
        height = h,
        fillColorArgb = null,
        strokeColorArgb = null,
        assetId = asset.assetId,
      )
    _uiState.update { it.copy(selectedObjectIds = setOf(imgObj.objectId)) }
    mutateActiveFrameObjects("Place Asset '${asset.name}'") { it + imgObj }
  }

  fun addScene() {
    val proj = _uiState.value.project ?: return
    val newSceneId = IdGenerator.newId("scene")
    val newLayerId = IdGenerator.newId("layer")
    val newScene =
      Scene(
        sceneId = newSceneId,
        sceneName = "Scene ${proj.scenes.size + 1}",
        layers =
          listOf(
            AnimationLayer(
              layerId = newLayerId,
              layerName = "Layer 1",
              frames = listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.BLANK_KEYFRAME)),
            ),
          ),
      )
    _uiState.update { it.copy(activeLayerId = newLayerId, currentFrame = 1, selectedObjectIds = emptySet()) }
    commitProjectChange(proj.copy(scenes = proj.scenes + newScene, activeSceneId = newSceneId), "Add ${newScene.sceneName}")
  }

  fun selectScene(sceneId: String) {
    val proj = _uiState.value.project ?: return
    val target = proj.scenes.firstOrNull { it.sceneId == sceneId } ?: return
    _uiState.update {
      it.copy(
        project = proj.copy(activeSceneId = sceneId),
        activeLayerId = target.layers.firstOrNull()?.layerId.orEmpty(),
        currentFrame = target.currentFrame,
        selectedObjectIds = emptySet(),
      )
    }
  }

  fun deleteScene(sceneId: String) {
    val proj = _uiState.value.project ?: return
    if (proj.scenes.size <= 1) return
    val remaining = proj.scenes.filterNot { it.sceneId == sceneId }
    val nextActive = remaining.first()
    _uiState.update {
      it.copy(
        activeLayerId = nextActive.layers.firstOrNull()?.layerId.orEmpty(),
        currentFrame = nextActive.currentFrame,
      )
    }
    commitProjectChange(proj.copy(scenes = remaining, activeSceneId = nextActive.sceneId), "Delete Scene")
  }

  fun createMotionTween() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val result =
      TweenController.createMotionTween(
        scene = scene,
        layerId = state.activeLayerId,
        startFrame = state.currentFrame,
        selectedObjectIds = state.selectedObjectIds,
      )
    _uiState.update { it.copy(activeShapeTweenWarning = null) }
    commitSceneChange(result.scene, "Create Motion Tween (F${result.startFrame}–F${result.endFrame})")
  }

  fun createClassicTween(easingType: EasingType = EasingType.EASE_IN_OUT) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val result =
      TweenController.createClassicTween(
        scene = scene,
        layerId = state.activeLayerId,
        startFrame = state.currentFrame,
        easingType = easingType,
      )
    _uiState.update { it.copy(activeShapeTweenWarning = null) }
    commitSceneChange(result.scene, "Create Classic Tween (F${result.startFrame}–F${result.endFrame})")
  }

  fun enableClassicTween(easingType: EasingType) {
    createClassicTween(easingType)
  }

  fun createShapeTween() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val result =
      TweenController.createShapeTween(
        scene = scene,
        layerId = state.activeLayerId,
        startFrame = state.currentFrame,
      )
    val compat = result.compatibility
    val warning = if (compat != null && !compat.isCompatible) compat.reason else null
    _uiState.update {
      it.copy(
        activeShapeTweenWarning = warning,
        statusBanner = warning ?: "Shape Tween created (F${result.startFrame}–F${result.endFrame})",
      )
    }
    commitSceneChange(result.scene, "Create Shape Tween (F${result.startFrame}–F${result.endFrame})")
  }

  fun updateActiveTween(transform: (TweenData) -> TweenData) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val activeLayer = scene.layers.firstOrNull { it.layerId == state.activeLayerId } ?: return
    val match = TweenController.findActiveTween(activeLayer, state.currentFrame) ?: return
    val updatedScene = TweenController.updateTween(scene, activeLayer.layerId, match.startFrame.frameNumber, transform)
    commitSceneChange(updatedScene, "Update Tween Properties")
  }

  fun adjustActiveTweenDuration(deltaFrames: Int) {
    updateActiveTween { tw ->
      val nextEnd = (tw.endFrame + deltaFrames).coerceAtLeast(tw.startFrame + 1)
      tw.copy(endFrame = nextEnd)
    }
  }

  fun setMotionPathMode(mode: MotionPathMode) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val activeLayer = scene.layers.firstOrNull { it.layerId == state.activeLayerId } ?: return
    val match = TweenController.findActiveTween(activeLayer, state.currentFrame) ?: return
    val lead = match.startFrame.objects.firstOrNull()
    val updatedScene =
      TweenController.updateTween(scene, activeLayer.layerId, match.startFrame.frameNumber) { tw ->
        TweenController.setMotionPathMode(tw, mode, lead)
      }
    commitSceneChange(updatedScene, "Motion Path: ${mode.name}")
  }

  fun toggleOrientToPath(enabled: Boolean) {
    updateActiveTween { tw -> tw.copy(motionPath = tw.motionPath.copy(orientToPath = enabled)) }
  }

  fun toggleTweenEditingMode() {
    _uiState.update { it.copy(isTweenEditingMode = !it.isTweenEditingMode) }
  }

  fun removeTween() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val updatedScene = TweenController.removeTween(scene, state.activeLayerId, state.currentFrame)
    _uiState.update { it.copy(activeShapeTweenWarning = null) }
    commitSceneChange(updatedScene, "Remove Tween")
  }

  fun adjustSelectedTextSize(deltaSp: Float) {
    val sel = _uiState.value.selectedObjectIds
    if (sel.isEmpty()) return
    mutateActiveFrameObjects("Resize Text") { list ->
      list.map { obj ->
        if (obj.objectId in sel && obj.objectType == ObjectType.TEXT) {
          obj.copy(textSizeSp = (obj.textSizeSp + deltaSp).coerceIn(10f, 220f))
        } else {
          obj
        }
      }
    }
  }

  // ---- Phase 6: Character Rigging & Bone Animation Actions ----

  fun toggleRigWorkspace() {
    riggingPointerSession.reset()
    _uiState.update { st ->
      val nextActive = !st.isRigWorkspaceActive
      st.copy(
        isRigWorkspaceActive = nextActive,
        activeRightPanel = if (nextActive) WorkspacePanel.RIGGING else st.activeRightPanel,
        isRightDockVisible = if (nextActive) true else st.isRightDockVisible,
        weightBrushCursor = null,
      )
    }
  }

  fun setRigWorkspaceActive(active: Boolean) {
    riggingPointerSession.reset()
    _uiState.update {
      it.copy(
        isRigWorkspaceActive = active,
        activeRightPanel = if (active) WorkspacePanel.RIGGING else it.activeRightPanel,
        weightBrushCursor = null,
      )
    }
  }

  fun setRigMode(mode: RigMode) {
    riggingPointerSession.reset()
    _uiState.update { it.copy(rigMode = mode, isRigWorkspaceActive = true) }
  }

  fun setRigTool(tool: RigTool) {
    riggingPointerSession.reset()
    _uiState.update {
      it.copy(
        rigTool = tool,
        isRigWorkspaceActive = true,
        showWeightsOverlay = if (tool == RigTool.WEIGHT_PAINT) true else it.showWeightsOverlay,
        weightBrushCursor = null,
      )
    }
  }

  fun createPresetRig(preset: RigPresetType) {
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val cx = proj.canvasWidth / 2f
    val cy = proj.canvasHeight / 2f
    val newRig = RigHierarchyEngine.createPresetRig(preset, layerId = state.activeLayerId, centerX = cx, centerY = cy)
    val updatedScene = scene.copy(rigs = scene.rigs + newRig)
    _uiState.update {
      it.copy(
        isRigWorkspaceActive = true,
        activeRightPanel = WorkspacePanel.RIGGING,
        activeRigId = newRig.rigId,
        selectedBoneId = newRig.bones.firstOrNull()?.boneId,
        selectedIkTargetId = null,
        statusBanner = "Created ${preset.label}",
      )
    }
    commitSceneChange(updatedScene, "Add ${preset.label}")
  }

  fun createBlankRig() {
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val newRig =
      RigHierarchyEngine.createEmptyRig(
        name = "Rig ${scene.rigs.size + 1}",
        layerId = state.activeLayerId,
        rootX = proj.canvasWidth / 2f,
        rootY = proj.canvasHeight / 2f,
      )
    val updatedScene = scene.copy(rigs = scene.rigs + newRig)
    _uiState.update {
      it.copy(
        isRigWorkspaceActive = true,
        activeRightPanel = WorkspacePanel.RIGGING,
        activeRigId = newRig.rigId,
        selectedBoneId = newRig.bones.firstOrNull()?.boneId,
        selectedIkTargetId = null,
      )
    }
    commitSceneChange(updatedScene, "Create Blank Rig")
  }

  fun selectRig(rigId: String) {
    val rig = _uiState.value.activeScene?.rigs?.firstOrNull { it.rigId == rigId } ?: return
    _uiState.update {
      it.copy(
        activeRigId = rigId,
        selectedBoneId = rig.bones.firstOrNull()?.boneId,
        selectedIkTargetId = null,
      )
    }
  }

  fun toggleRigVisibility(rigId: String) {
    mutateRigById(rigId, "Toggle Rig Visibility", syncKeyframe = false) { rig ->
      rig.copy(isVisible = !rig.isVisible)
    }
  }

  fun deleteRig(rigId: String) {
    val scene = _uiState.value.activeScene ?: return
    val nextRigs = scene.rigs.filterNot { it.rigId == rigId }
    val nextLayers =
      scene.layers.map { layer ->
        layer.copy(
          frames =
            layer.frames.map { f ->
              f.copy(rigKeyframes = f.rigKeyframes.filterNot { it.rigId == rigId })
            },
        )
      }
    val nextActive = nextRigs.firstOrNull()
    _uiState.update {
      it.copy(
        activeRigId = nextActive?.rigId,
        selectedBoneId = nextActive?.bones?.firstOrNull()?.boneId,
        selectedIkTargetId = null,
      )
    }
    commitSceneChange(scene.copy(rigs = nextRigs, layers = nextLayers), "Delete Rig")
  }

  fun selectBone(boneId: String?) {
    _uiState.update { it.copy(selectedBoneId = boneId, selectedIkTargetId = null) }
  }

  fun toggleBoneVisibility(boneId: String) {
    mutateActiveRig("Toggle Bone Visibility", syncKeyframe = false) { rig ->
      RigHierarchyEngine.updateBone(rig, boneId) { it.copy(isVisible = !it.isVisible) }
    }
  }

  fun toggleBoneLock(boneId: String) {
    mutateActiveRig("Toggle Bone Lock", syncKeyframe = false) { rig ->
      RigHierarchyEngine.updateBone(rig, boneId) { it.copy(isLocked = !it.isLocked) }
    }
  }

  fun addChildBone(parentBoneId: String?) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val currentRig = resolveCurrentEvaluatedRig(scene, state)?.rig ?: return
    val (updated, created) =
      RigHierarchyEngine.addBone(
        rig = currentRig,
        name = "Bone ${currentRig.bones.size + 1}",
        parentBoneId = parentBoneId,
      )
    _uiState.update { it.copy(selectedBoneId = created.boneId) }
    commitRigMutation(scene, state, updated, "Add Bone '${created.name}'", syncKeyframe = false)
  }

  fun duplicateBoneSubtree(boneId: String) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val currentRig = resolveCurrentEvaluatedRig(scene, state)?.rig ?: return
    val (updated, newRootId) = RigHierarchyEngine.duplicateBoneSubtree(currentRig, boneId)
    _uiState.update { it.copy(selectedBoneId = newRootId ?: it.selectedBoneId) }
    commitRigMutation(scene, state, updated, "Duplicate Bone Subtree", syncKeyframe = false)
  }

  fun reparentBone(boneId: String, newParentId: String?) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val currentRig = resolveCurrentEvaluatedRig(scene, state)?.rig ?: return
    val updated = RigHierarchyEngine.reparentBone(currentRig, boneId, newParentId)
    if (updated == null) {
      _uiState.update { it.copy(statusBanner = "Invalid reparent: circular bone hierarchy blocked.") }
      return
    }
    commitRigMutation(scene, state, updated, "Reparent Bone", syncKeyframe = false)
  }

  fun deleteBone(boneId: String, deleteSubtree: Boolean = false) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val currentRig = resolveCurrentEvaluatedRig(scene, state)?.rig ?: return
    val updated = RigHierarchyEngine.deleteBone(currentRig, boneId, deleteSubtree = deleteSubtree)
    _uiState.update {
      it.copy(
        selectedBoneId = updated.bones.firstOrNull()?.boneId,
        selectedIkTargetId = null,
      )
    }
    commitRigMutation(scene, state, updated, "Delete Bone", syncKeyframe = false)
  }

  fun renameBone(boneId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    mutateActiveRig("Rename Bone '$clean'", syncKeyframe = false) { rig ->
      RigHierarchyEngine.updateBone(rig, boneId) { it.copy(name = clean) }
    }
  }

  fun setBoneColor(boneId: String, colorArgb: Long) {
    mutateActiveRig("Change Bone Color", syncKeyframe = false) { rig ->
      RigHierarchyEngine.updateBone(rig, boneId) { it.copy(colorArgb = colorArgb) }
    }
  }

  fun updateBoneGeometry(boneId: String, length: Float, localRotationDeg: Float) {
    val state = _uiState.value
    val isBindEdit = state.rigMode == RigMode.RIGGING
    mutateActiveRig("Transform Bone", syncKeyframe = !isBindEdit) { rig ->
      val rotated = KinematicsEngine.rotateBoneFk(rig, boneId, localRotationDeg, respectLocks = true)
      val safeLen = length.coerceIn(12f, 1500f)
      RigHierarchyEngine.updateBone(rotated, boneId) { b ->
        if (isBindEdit) {
          b.copy(length = safeLen, bindLength = safeLen, bindRotationDeg = b.localRotationDeg)
        } else {
          b.copy(length = safeLen)
        }
      }
    }
  }

  fun updateBoneConstraint(boneId: String, constraint: JointConstraint) {
    mutateActiveRig("Update Joint Constraint", syncKeyframe = false) { rig ->
      val updated = RigHierarchyEngine.updateBone(rig, boneId) { it.copy(constraint = constraint) }
      val bone = updated.bones.firstOrNull { it.boneId == boneId } ?: return@mutateActiveRig updated
      val clamped = KinematicsEngine.clampBoneLocalRotation(bone, bone.localRotationDeg, respectLocks = false)
      RigHierarchyEngine.updateBone(updated, boneId) { it.copy(localRotationDeg = clamped) }
    }
  }

  fun captureBindPose() {
    mutateActiveRig("Capture Bind Pose", syncKeyframe = false) { rig ->
      RigHierarchyEngine.captureBindPose(rig)
    }
  }

  fun resetRigToBindPose() {
    mutateActiveRig("Reset to Bind Pose", syncKeyframe = true) { rig ->
      RigHierarchyEngine.resetToBindPose(rig)
    }
  }

  fun toggleIkForBone(boneId: String) {
    mutateActiveRig("Toggle IK Target", syncKeyframe = false) { rig ->
      val existing = rig.ikTargets.firstOrNull { it.endBoneId == boneId }
      if (existing != null) {
        rig.copy(ikTargets = rig.ikTargets.map { if (it.targetId == existing.targetId) it.copy(enabled = !it.enabled) else it })
      } else {
        val wt = KinematicsEngine.computeWorldTransforms(rig)[boneId]
        val bone = rig.bones.firstOrNull { it.boneId == boneId }
        val newTarget =
          IkTarget(
            targetId = IdGenerator.newId("ik"),
            name = "${bone?.name ?: "Bone"} IK",
            endBoneId = boneId,
            chainLength = 2,
            x = wt?.tailX ?: rig.rootX,
            y = wt?.tailY ?: rig.rootY,
            solverMode = IkSolverMode.TWO_BONE,
          )
        rig.copy(ikTargets = rig.ikTargets + newTarget)
      }
    }
  }

  fun updateIkTarget(targetId: String, transform: (IkTarget) -> IkTarget) {
    mutateActiveRig("Update IK Target", syncKeyframe = true) { rig ->
      val updated = rig.copy(ikTargets = rig.ikTargets.map { if (it.targetId == targetId) transform(it) else it })
      KinematicsEngine.evaluateRig(updated, applyIk = true).rig
    }
  }

  fun deleteIkTarget(targetId: String) {
    mutateActiveRig("Remove IK Target", syncKeyframe = false) { rig ->
      rig.copy(ikTargets = rig.ikTargets.filterNot { it.targetId == targetId })
    }
    _uiState.update { it.copy(selectedIkTargetId = null) }
  }

  fun bindSelectedObjectsAuto() {
    val state = _uiState.value
    val selectedIds = state.selectedObjectIds
    if (selectedIds.isEmpty()) return
    val currentObjects = getCurrentLayerObjects().filter { it.objectId in selectedIds }
    if (currentObjects.isEmpty()) return
    mutateActiveRig("Bind Skin (Auto Weights)", syncKeyframe = false) { rig ->
      var next = rig
      for (obj in currentObjects) {
        next = SkinningEngine.bindObjectAutomatic(next, obj)
      }
      next
    }
  }

  fun bindSelectedObjectsToBone(boneId: String) {
    val state = _uiState.value
    val selectedIds = state.selectedObjectIds
    if (selectedIds.isEmpty()) return
    val currentObjects = getCurrentLayerObjects().filter { it.objectId in selectedIds }
    if (currentObjects.isEmpty()) return
    mutateActiveRig("Bind Skin to Bone", syncKeyframe = false) { rig ->
      var next = rig
      for (obj in currentObjects) {
        next = SkinningEngine.bindObjectToBone(next, obj, boneId)
      }
      next
    }
  }

  fun unbindSelectedObjects() {
    val selectedIds = _uiState.value.selectedObjectIds
    if (selectedIds.isEmpty()) return
    mutateActiveRig("Unbind Skin Objects", syncKeyframe = false) { rig ->
      var next = rig
      for (id in selectedIds) {
        next = SkinningEngine.unbindObject(next, id)
      }
      next
    }
  }

  fun setWeightPaintMode(mode: WeightPaintMode) {
    _uiState.update { it.copy(weightPaintMode = mode) }
  }

  fun setWeightBrushRadius(radius: Float) {
    _uiState.update { it.copy(weightBrushRadius = radius.coerceIn(10f, 250f)) }
  }

  fun setWeightBrushStrength(strength: Float) {
    _uiState.update { it.copy(weightBrushStrength = strength.coerceIn(0.05f, 1f)) }
  }

  fun toggleWeightsOverlay() {
    _uiState.update { it.copy(showWeightsOverlay = !it.showWeightsOverlay) }
  }

  fun smoothAllRigWeights() {
    mutateActiveRig("Smooth Skin Weights", syncKeyframe = false) { rig ->
      WeightPaintEngine.smoothAllWeights(rig)
    }
  }

  fun normalizeAllRigWeights() {
    mutateActiveRig("Normalize Skin Weights", syncKeyframe = false) { rig ->
      WeightPaintEngine.normalizeAllWeights(rig)
    }
  }

  fun toggleRigControlHandles() {
    mutateActiveRig("Toggle Control Handles", syncKeyframe = false) { rig ->
      rig.copy(showControlHandles = !rig.showControlHandles)
    }
  }

  fun toggleRigMirrorControls() {
    mutateActiveRig("Toggle Mirror Controls", syncKeyframe = false) { rig ->
      rig.copy(mirrorControls = !rig.mirrorControls)
    }
  }

  fun insertRigKeyframe() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val eval = resolveCurrentEvaluatedRig(scene, state) ?: return
    val targetLayerId = eval.rig.layerId ?: state.activeLayerId
    val updatedScene = RigTimelineEvaluator.upsertRigKeyframe(scene, targetLayerId, state.currentFrame, eval.rig)
    commitSceneChange(updatedScene, "Insert Rig Keyframe (F${state.currentFrame})")
  }

  fun createRigClassicTween() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val eval = resolveCurrentEvaluatedRig(scene, state) ?: return
    val targetLayerId = eval.rig.layerId ?: state.activeLayerId
    val startFrame = state.currentFrame
    val endFrame = startFrame + 10
    var updatedScene = RigTimelineEvaluator.upsertRigKeyframe(scene, targetLayerId, startFrame, eval.rig)
    val targetLayer = updatedScene.layers.firstOrNull { it.layerId == targetLayerId }
    val hasEndRig = targetLayer?.frames?.firstOrNull { it.frameNumber == endFrame }?.rigKeyframes?.any { it.rigId == eval.rig.rigId } == true
    if (!hasEndRig) {
      updatedScene = RigTimelineEvaluator.upsertRigKeyframe(updatedScene, targetLayerId, endFrame, eval.rig)
    }
    updatedScene = RigTimelineEvaluator.ensureRigTweenSpan(updatedScene, targetLayerId, startFrame, endFrame)
    commitSceneChange(updatedScene, "Create Rig Tween (F$startFrame–F$endFrame)")
  }

  fun saveRigPose(name: String) {
    mutateActiveRig("Save Pose '$name'", syncKeyframe = false) { rig ->
      PoseController.saveNewPose(rig, name).first
    }
  }

  fun applyRigPose(pose: RigPose) {
    mutateActiveRig("Apply Pose '${pose.name}'", syncKeyframe = true) { rig ->
      PoseController.applyPose(rig, pose)
    }
  }

  fun duplicateRigPose(poseId: String) {
    mutateActiveRig("Duplicate Pose", syncKeyframe = false) { rig ->
      PoseController.duplicatePose(rig, poseId)
    }
  }

  fun deleteRigPose(poseId: String) {
    mutateActiveRig("Delete Pose", syncKeyframe = false) { rig ->
      PoseController.deletePose(rig, poseId)
    }
  }

  fun mirrorRigPose() {
    mutateActiveRig("Mirror Pose L↔R", syncKeyframe = true) { rig ->
      PoseController.mirrorPose(rig)
    }
  }

  fun copyRigPose() {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val eval = resolveCurrentEvaluatedRig(scene, state) ?: return
    val pose = PoseController.captureCurrentAsPose(eval.rig, "Copied Pose")
    _uiState.update { it.copy(copiedPose = pose, statusBanner = "Pose copied from '${eval.rig.name}'") }
  }

  fun pasteRigPose() {
    val state = _uiState.value
    val copied = state.copiedPose ?: return
    mutateActiveRig("Paste Pose", syncKeyframe = true) { rig ->
      PoseController.applyPose(rig, copied)
    }
  }

  private fun resolveCurrentEvaluatedRig(scene: Scene, state: WorkspaceUiState): EvaluatedRig? {
    val evaluated = FrameEvaluator.evaluateSceneRigsAtFrame(scene, state.currentFrame)
    return RiggingPointerSession.resolveActiveRig(scene, evaluated, state.activeRigId)
  }

  private fun mutateActiveRig(
    historyLabel: String,
    syncKeyframe: Boolean,
    transform: (CharacterRig) -> CharacterRig,
  ) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val eval = resolveCurrentEvaluatedRig(scene, state) ?: return
    val updated = transform(eval.rig)
    commitRigMutation(scene, state, updated, historyLabel, syncKeyframe = syncKeyframe)
  }

  private fun mutateRigById(
    rigId: String,
    historyLabel: String,
    syncKeyframe: Boolean,
    transform: (CharacterRig) -> CharacterRig,
  ) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val evaluated = FrameEvaluator.evaluateSceneRigsAtFrame(scene, state.currentFrame)
    val rig =
      evaluated.firstOrNull { it.rig.rigId == rigId }?.rig
        ?: scene.rigs.firstOrNull { it.rigId == rigId }
        ?: return
    val updated = transform(rig)
    commitRigMutation(scene, state, updated, historyLabel, syncKeyframe = syncKeyframe)
  }

  private fun commitRigMutation(
    scene: Scene,
    state: WorkspaceUiState,
    updatedRig: CharacterRig,
    historyLabel: String,
    syncKeyframe: Boolean,
  ) {
    val updatedScene =
      RiggingPointerSession.replaceRigInScene(
        scene = scene,
        updatedRig = updatedRig,
        activeLayerId = state.activeLayerId,
        currentFrame = state.currentFrame,
        rigMode = state.rigMode,
        syncKeyframe = syncKeyframe,
      )
    commitSceneChange(updatedScene, historyLabel)
  }

  fun saveProject() {
    val proj = _uiState.value.project ?: return
    viewModelScope.launch {
      when (val res = storageRepository.saveProject(proj)) {
        is StudioResult.Success -> {
          _uiState.update {
            it.copy(
              project = res.data,
              hasUnsavedChanges = false,
              statusBanner = "Saved '${res.data.projectName}.akani'",
            )
          }
          appendLog("Saved .akani archive.")
        }
        is StudioResult.Error -> _uiState.update { it.copy(statusBanner = res.message) }
      }
    }
  }

  fun saveProjectAs(newName: String) {
    val proj = _uiState.value.project ?: return
    viewModelScope.launch {
      when (val res = storageRepository.saveProjectAs(proj, newName)) {
        is StudioResult.Success -> {
          _uiState.update {
            it.copy(
              project = res.data,
              hasUnsavedChanges = false,
              statusBanner = "Saved copy '${res.data.projectName}'",
            )
          }
          appendLog("Saved As '${res.data.projectName}'.")
        }
        is StudioResult.Error -> _uiState.update { it.copy(statusBanner = res.message) }
      }
    }
  }

  fun backupProject() {
    val proj = _uiState.value.project ?: return
    viewModelScope.launch {
      when (val res = storageRepository.createBackup(proj.projectId)) {
        is StudioResult.Success -> {
          _uiState.update { it.copy(statusBanner = "Backup created: ${res.data.name}") }
          appendLog("Backup created: ${res.data.name}")
        }
        is StudioResult.Error -> _uiState.update { it.copy(statusBanner = res.message) }
      }
    }
  }

  fun updateExportSettings(settings: ExportSettings) {
    val proj = _uiState.value.project ?: return
    commitProjectChange(proj.copy(exportSettings = settings), "Update Export Settings")
  }

  fun startProjectExport(settings: ExportSettings) {
    val state = _uiState.value
    val proj = state.project ?: return
    val updatedProj =
      if (proj.exportSettings != settings) {
        proj.copy(exportSettings = settings).also {
          commitProjectChange(it, "Update Export Settings")
        }
      } else {
        proj
      }
    appendLog("Starting ${settings.format.displayLabel} export (${settings.resolution.displayLabel})...")
    frameExportService.startProjectExport(
      project = updatedProj,
      assetsDirectory = state.assetsDirectory,
      settings = settings,
      currentFrame = state.currentFrame,
    )
  }

  fun pauseExport() {
    frameExportService.pauseExport()
  }

  fun resumeExport() {
    frameExportService.resumeExport()
  }

  fun cancelExport() {
    frameExportService.cancelExport()
  }

  fun dismissExportStatus() {
    frameExportService.dismissProgressState()
  }

  fun deleteExportHistoryItem(exportId: String) {
    viewModelScope.launch {
      val removed = frameExportService.deleteHistoryEntry(exportId, deleteFileAndGallery = true)
      if (removed) {
        _uiState.update { it.copy(statusBanner = "Deleted export from history and vault") }
        appendLog("Deleted export $exportId")
      }
    }
  }

  fun cleanupExportsAndTemp() {
    viewModelScope.launch {
      val tmpCleared = frameExportService.cleanupTempFiles()
      val pruned = frameExportService.pruneMissingHistory()
      _uiState.update { it.copy(statusBanner = "Cleaned $tmpCleared temp file(s), $pruned missing entry(s)") }
      appendLog("Export cleanup: $tmpCleared temp file(s), $pruned missing history entry(s) removed.")
    }
  }

  fun exportCurrentFramePng(resolution: ExportResolution) {
    val state = _uiState.value
    val proj = state.project ?: return
    viewModelScope.launch {
      when (val res = frameExportService.exportCurrentFramePng(proj, state.currentFrame, resolution, state.assetsDirectory)) {
        is StudioResult.Success -> {
          _uiState.update { it.copy(statusBanner = "Exported PNG: ${res.data.name}") }
          appendLog("Exported PNG to ${res.data.absolutePath}")
        }
        is StudioResult.Error -> {
          _uiState.update { it.copy(statusBanner = res.message) }
          appendLog("Export failed: ${res.message}")
        }
      }
    }
  }

  fun clearOutputLog() {
    _uiState.update { it.copy(outputLogs = listOf("Output log cleared.")) }
  }

  fun clearStatusBanner() {
    _uiState.update { it.copy(statusBanner = null) }
  }

  private fun getCurrentLayerObjects(): List<AnimationObject> {
    val st = _uiState.value
    val layer = st.activeScene?.layers?.firstOrNull { it.layerId == st.activeLayerId } ?: return emptyList()
    return FrameEvaluator.resolveFrameForLayer(layer, st.currentFrame)?.objects.orEmpty()
  }

  private fun executeVectorUpdateCommand(updatedObjects: List<AnimationObject>, historyLabel: String) {
    val state = _uiState.value
    val proj = state.project ?: return
    val scene = state.activeScene ?: return
    val activeLayer = scene.layers.firstOrNull { it.layerId == state.activeLayerId }
    val activeTweenMatch = activeLayer?.let { TweenController.findActiveTween(it, state.currentFrame) }
    val tw = activeTweenMatch?.tweenData

    // If Tween Editing Mode is active on an intermediate frame of a Motion/Classic Tween,
    // reflect edits directly into the tween's target end properties without splitting the tween span.
    if (state.isTweenEditingMode &&
      tw != null &&
      tw.tweenType != TweenType.SHAPE &&
      state.currentFrame > tw.startFrame &&
      state.currentFrame < tw.endFrame
    ) {
      val currentObjects = getCurrentLayerObjects()
      val leadBefore = currentObjects.firstOrNull()
      val leadAfter = updatedObjects.firstOrNull { it.objectId == leadBefore?.objectId } ?: updatedObjects.firstOrNull()
      if (leadBefore != null && leadAfter != null) {
        val dx = leadAfter.x - leadBefore.x
        val dy = leadAfter.y - leadBefore.y
        val dRot = leadAfter.rotationDegrees - leadBefore.rotationDegrees
        val dScaleX = leadAfter.scaleX - leadBefore.scaleX
        val dScaleY = leadAfter.scaleY - leadBefore.scaleY
        val dOpacity = leadAfter.opacity - leadBefore.opacity
        val syncedScene =
          TweenController.updateTween(scene, state.activeLayerId, activeTweenMatch.startFrame.frameNumber) { existing ->
            existing.copy(
              endX = existing.endX + dx,
              endY = existing.endY + dy,
              endRotation = existing.endRotation + dRot,
              endScaleX = (existing.endScaleX + dScaleX).coerceIn(0.05f, 10f),
              endScaleY = (existing.endScaleY + dScaleY).coerceIn(0.05f, 10f),
              endOpacity = (existing.endOpacity + dOpacity).coerceIn(0f, 1f),
            )
          }
        commitSceneChange(syncedScene, historyLabel)
        return
      }
    }

    val currentObjects = getCurrentLayerObjects()
    val cmd =
      VectorCommandHistory.updateObjects(
        sceneId = scene.sceneId,
        layerId = state.activeLayerId,
        frameNumber = state.currentFrame,
        currentObjects = currentObjects,
        updatedObjects = updatedObjects,
        label = historyLabel,
      )
    val isTweenBoundaryKeyframe =
      tw != null && (state.currentFrame == tw.startFrame || state.currentFrame == tw.endFrame)
    if (!isTweenBoundaryKeyframe) {
      executeUndoableCommand(cmd)
    } else {
      val appliedProj = cmd.apply(proj)
      val editingSymId = state.activeEditingSymbol?.symbolId
      val appliedScene =
        if (editingSymId != null) {
          appliedProj.symbols.firstOrNull { it.symbolId == editingSymId }?.let { SymbolEngine.toEditableScene(it, state.currentFrame) }
        } else {
          appliedProj.activeScene
        } ?: return
      val syncedScene = TweenController.syncKeyframeEditIntoTweens(appliedScene, state.activeLayerId, state.currentFrame)
      commitSceneChange(syncedScene, historyLabel)
    }
  }

  private fun executeUndoableCommand(command: StudioUndoCommand) {
    val nextProj = undoManager.execute(command) ?: return
    _uiState.update {
      it.copy(
        project = nextProj,
        hasUnsavedChanges = true,
      )
    }
    appendLog(command.label)
  }

  private fun mutateActiveFrameObjects(
    historyLabel: String,
    transform: (List<AnimationObject>) -> List<AnimationObject>,
  ) {
    val state = _uiState.value
    val scene = state.activeScene ?: return
    val frameNum = state.currentFrame
    val updatedLayers =
      scene.layers.map { layer ->
        if (layer.layerId != state.activeLayerId) return@map layer
        val exact = layer.frames.firstOrNull { it.frameNumber == frameNum }
        val baseFrame =
          exact
            ?: FrameEvaluator.resolveFrameForLayer(layer, frameNum)?.copy(
              frameNumber = frameNum,
              frameType = FrameType.KEYFRAME,
              objects = FrameEvaluator.resolveFrameForLayer(layer, frameNum)?.objects?.map { it.copy() }.orEmpty(),
            )
            ?: AnimationFrame(frameNumber = frameNum, frameType = FrameType.KEYFRAME)
        val newObjects = transform(baseFrame.objects)
        val updatedFrame =
          baseFrame.copy(
            frameType = if (newObjects.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
            objects = newObjects,
          )
        val mergedFrames = (layer.frames.filterNot { it.frameNumber == frameNum } + updatedFrame).sortedBy { it.frameNumber }
        layer.copy(frames = mergedFrames)
      }
    val syncedScene = TweenController.syncKeyframeEditIntoTweens(scene.copy(layers = updatedLayers), state.activeLayerId, frameNum)
    commitSceneChange(syncedScene, historyLabel)
  }

  private fun replaceSceneOrSymbolInProject(
    proj: AnimationProject,
    updatedScene: Scene,
  ): AnimationProject {
    if (proj.scenes.any { it.sceneId == updatedScene.sceneId }) {
      return proj.copy(
        scenes = proj.scenes.map { if (it.sceneId == updatedScene.sceneId) updatedScene else it },
      )
    }
    return proj.copy(
      symbols =
        proj.symbols.map { sym ->
          if (sym.symbolId == updatedScene.sceneId) SymbolEngine.applyEditedScene(sym, updatedScene) else sym
        },
    )
  }

  private fun commitSceneChange(updatedScene: Scene, historyLabel: String) {
    val proj = _uiState.value.project ?: return
    val updatedProj = replaceSceneOrSymbolInProject(proj, updatedScene)
    commitProjectChange(updatedProj, historyLabel)
  }

  private fun commitProjectChange(updatedProj: AnimationProject, historyLabel: String) {
    undoManager.record(historyLabel, updatedProj)
    _uiState.update {
      it.copy(
        project = updatedProj,
        hasUnsavedChanges = true,
      )
    }
    appendLog(historyLabel)
  }

  private fun updateSceneFrameInProject(proj: AnimationProject, frameNumber: Int): AnimationProject =
    proj.copy(
      scenes =
        proj.scenes.map { sc ->
          if (sc.sceneId == proj.activeSceneId) sc.copy(currentFrame = frameNumber) else sc
        },
    )

  private fun appendLog(msg: String) {
    _uiState.update { it.copy(outputLogs = (it.outputLogs + msg).takeLast(120)) }
  }

  override fun onCleared() {
    super.onCleared()
    playbackController.dispose()
    audioDelegate.dispose()
    autoSaveJob?.cancel()
  }

  class Factory(
    private val projectId: String,
    private val preferRecovery: Boolean,
    private val storageRepository: ProjectStorageRepository,
    private val stageRenderer: StageRenderer,
    private val frameExportService: FrameExportService,
    private val defaultSpeechBackendConfig: SpeechBackendConfig = SpeechBackendConfig(),
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      WorkspaceViewModel(
        projectId = projectId,
        preferRecovery = preferRecovery,
        storageRepository = storageRepository,
        stageRenderer = stageRenderer,
        frameExportService = frameExportService,
        defaultSpeechBackendConfig = defaultSpeechBackendConfig,
      ) as T
  }
}
