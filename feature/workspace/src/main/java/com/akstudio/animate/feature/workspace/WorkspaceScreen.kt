package com.akstudio.animate.feature.workspace

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartButton
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akstudio.animate.core.input.InputNormalizer
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigTool
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.model.WorkspacePanel
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.feature.audio.AudioStudioPanel
import com.akstudio.animate.feature.drawing.ToolsPanel
import com.akstudio.animate.feature.drawing.colors.ColorPanel
import com.akstudio.animate.feature.drawing.models.BrushPreset
import com.akstudio.animate.feature.drawing.models.ShapeVariant
import com.akstudio.animate.feature.export.ExportDialog
import com.akstudio.animate.feature.layers.LayersPanel
import com.akstudio.animate.feature.library.LibraryController
import com.akstudio.animate.feature.library.LibraryDragPayload
import com.akstudio.animate.feature.library.LibraryPanel
import com.akstudio.animate.feature.motion.MotionEditorPanel
import com.akstudio.animate.feature.motion.TweenController
import com.akstudio.animate.feature.properties.PropertiesPanel
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.RiggingWorkspacePanel
import com.akstudio.animate.feature.rigging.WeightOverlayPoint
import com.akstudio.animate.feature.rigging.WeightPaintEngine
import com.akstudio.animate.feature.scenes.ScenesPanel
import com.akstudio.animate.feature.symbols.SymbolEngine
import com.akstudio.animate.feature.symbols.SymbolFactory
import com.akstudio.animate.feature.timeline.TimelinePanel
import kotlin.math.roundToInt

@Composable
fun WorkspaceScreen(
  viewModel: WorkspaceViewModel,
  onNavigateHome: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val focusRequester = remember { FocusRequester() }

  var showSaveAsDialog by remember { mutableStateOf(false) }
  var showExportDialog by remember { mutableStateOf(false) }
  var showShortcutsDialog by remember { mutableStateOf(false) }
  var showAboutDialog by remember { mutableStateOf(false) }
  var assetPendingReplacement by remember { mutableStateOf<AssetItem?>(null) }
  var stageCanvasOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  var stageCanvasSize by remember { mutableStateOf(IntSize.Zero) }
  var activeDragPayload by remember { mutableStateOf<LibraryDragPayload?>(null) }
  var activeDragOffset by remember { mutableStateOf(Offset.Zero) }

  val importAssetLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        viewModel.importDeviceAssetUri(uri, "Asset_${System.currentTimeMillis() % 10000}")
      }
    }

  val importAudioLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        viewModel.importDeviceAssetUri(uri, "Audio_${System.currentTimeMillis() % 10000}.wav", "audio/*")
      }
    }

  val replaceAssetLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      val target = assetPendingReplacement
      assetPendingReplacement = null
      if (uri != null && target != null) {
        viewModel.replaceAssetUri(target, uri, target.name)
      }
    }

  BackHandler {
    if (state.isPortraitDrawerOpen) {
      viewModel.closePortraitDrawer()
    } else if (state.symbolEditStack.isNotEmpty()) {
      viewModel.exitSymbolEditMode()
    } else {
      onNavigateHome()
    }
  }

  LaunchedEffect(state.statusBanner) {
    val msg = state.statusBanner
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusBanner()
    }
  }

  val project = state.project
  val activeScene = state.activeScene

  val handleDropPayload: (Offset) -> Unit = { dropOffset ->
    val payload = activeDragPayload
    activeDragPayload = null
    if (payload != null &&
      project != null &&
      stageCanvasSize.width > 0 &&
      stageCanvasSize.height > 0 &&
      dropOffset.x >= stageCanvasOriginInRoot.x &&
      dropOffset.x <= stageCanvasOriginInRoot.x + stageCanvasSize.width &&
      dropOffset.y >= stageCanvasOriginInRoot.y &&
      dropOffset.y <= stageCanvasOriginInRoot.y + stageCanvasSize.height
    ) {
      val localX = dropOffset.x - stageCanvasOriginInRoot.x
      val localY = dropOffset.y - stageCanvasOriginInRoot.y
      val vw = stageCanvasSize.width.toFloat().coerceAtLeast(1f)
      val vh = stageCanvasSize.height.toFloat().coerceAtLeast(1f)
      val vt = state.viewportTransform
      val originX = (vw - project.canvasWidth * vt.zoom) / 2f + vt.panX
      val originY = (vh - project.canvasHeight * vt.zoom) / 2f + vt.panY
      val stageX = (localX - originX) / vt.zoom.coerceAtLeast(0.05f)
      val stageY = (localY - originY) / vt.zoom.coerceAtLeast(0.05f)
      when (payload) {
        is LibraryDragPayload.SymbolPayload -> viewModel.placeSymbolOnStage(payload.symbol, stageX, stageY)
        is LibraryDragPayload.AssetPayload ->
          if (payload.asset.assetType == AssetType.AUDIO) viewModel.attachAudioAsset(payload.asset)
          else viewModel.placeImageAssetOnStage(payload.asset, stageX, stageY)
      }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
      modifier =
        Modifier
          .fillMaxSize()
          .focusRequester(focusRequester)
        .onPreviewKeyEvent { keyEvent ->
          val cmd = InputNormalizer.mapKeyShortcut(keyEvent)
          if (cmd != null) {
            viewModel.handleKeyboardCommand(cmd)
            true
          } else {
            false
          }
        },
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    if (state.isLoading || project == null || activeScene == null) {
      var showDelayedSpinner by remember { mutableStateOf(false) }
      LaunchedEffect(state.isLoading) {
        kotlinx.coroutines.delay(250)
        showDelayedSpinner = true
      }
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        if (showDelayedSpinner) {
          CircularProgressIndicator()
        } else {
          Text(
            text = "Opening workspace...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      return@Scaffold
    }

    val activeLayer = activeScene.layers.firstOrNull { it.layerId == state.activeLayerId }
    val activeFrame = activeLayer?.let { FrameEvaluator.resolveFrameForLayer(it, state.currentFrame) }
    val selectedObject = activeFrame?.objects?.lastOrNull { it.objectId in state.selectedObjectIds }
    val activeTweenMatch = activeLayer?.let { TweenController.findActiveTween(it, state.currentFrame) }
    val activeTween = activeTweenMatch?.tweenData
    val activeMotionPath = if (activeTween?.tweenType == TweenType.MOTION) activeTween.motionPath else null
    val motionPathFrameCount = activeTween?.let { (it.endFrame - it.startFrame).coerceAtLeast(1) } ?: 0
    val selectedIsSymbolInstance = selectedObject?.objectType == ObjectType.SYMBOL_INSTANCE
    val evaluatedSceneRigs: List<EvaluatedRig> =
      remember(activeScene, state.currentFrame) {
        FrameEvaluator.evaluateSceneRigsAtFrame(activeScene, state.currentFrame)
      }
    val activeEvaluatedRig: EvaluatedRig? =
      remember(evaluatedSceneRigs, state.activeRigId) {
        state.activeRigId?.let { id -> evaluatedSceneRigs.firstOrNull { it.rig.rigId == id } }
          ?: evaluatedSceneRigs.firstOrNull()
      }
    val showRigOverlay =
      state.isRigWorkspaceActive ||
        state.activeRightPanel == WorkspacePanel.RIGGING ||
        (state.isPortraitDrawerOpen && state.activePortraitPanel == WorkspacePanel.RIGGING)
    val weightOverlayPoints: List<WeightOverlayPoint> =
      remember(showRigOverlay, state.showWeightsOverlay, state.rigTool, activeEvaluatedRig, state.selectedBoneId, activeFrame) {
        if (showRigOverlay && (state.showWeightsOverlay || state.rigTool == RigTool.WEIGHT_PAINT) && activeEvaluatedRig != null) {
          WeightPaintEngine.collectWeightOverlayPoints(
            rig = activeEvaluatedRig.rig,
            selectedBoneId = state.selectedBoneId,
            evaluatedRig = activeEvaluatedRig,
            currentObjects = activeFrame?.objects.orEmpty(),
          )
        } else {
          emptyList()
        }
      }
    val editingSymbol = state.activeEditingSymbol
    val regMarker: Pair<Float, Float>? =
      when {
        editingSymbol != null -> {
          val symObjs = editingSymbol.layers.flatMap { it.frames.flatMap { f -> f.objects } }
          val bounds =
            if (symObjs.isNotEmpty()) SymbolFactory.computeGroupBounds(symObjs)
            else floatArrayOf(0f, 0f, 160f, 160f)
          val rx = bounds[0] + (bounds[2] - bounds[0]) * editingSymbol.registrationX
          val ry = bounds[1] + (bounds[3] - bounds[1]) * editingSymbol.registrationY
          rx to ry
        }
        selectedObject != null && selectedObject.objectType == ObjectType.SYMBOL_INSTANCE -> {
          (selectedObject.x + selectedObject.width * selectedObject.pivotOffsetX) to
            (selectedObject.y + selectedObject.height * selectedObject.pivotOffsetY)
        }
        else -> null
      }

    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      // A. Top Menu Bar
      StudioMenuBar(
        projectName = project.projectName,
        hasUnsavedChanges = state.hasUnsavedChanges,
        canUndo = state.undoState.canUndo,
        canRedo = state.undoState.canRedo,
        isPlaying = state.isPlaying,
        hasSelection = state.selectedObjectIds.isNotEmpty(),
        showRulers = state.showRulers,
        showGrid = state.showGrid,
        onionSkinEnabled = state.onionSkinConfig.enabled,
        onNavigateHome = onNavigateHome,
        onSave = viewModel::saveProject,
        onOpenSaveAs = { showSaveAsDialog = true },
        onBackup = viewModel::backupProject,
        onOpenExport = { showExportDialog = true },
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
        onCut = viewModel::cutSelection,
        onCopy = viewModel::copySelection,
        onPaste = viewModel::pasteClipboard,
        onDuplicate = viewModel::duplicateSelection,
        onDelete = viewModel::deleteSelectedObjects,
        onSelectAll = viewModel::selectAllOnActiveLayer,
        onOpenSettings = onOpenSettings,
        onZoomIn = { viewModel.zoomBy(1.25f) },
        onZoomOut = { viewModel.zoomBy(0.8f) },
        onZoomFit = { viewModel.resetZoom100() },
        onZoom100 = viewModel::resetZoom100,
        onToggleRulers = viewModel::toggleRulers,
        onToggleGrid = viewModel::toggleGrid,
        onToggleOnionSkin = viewModel::toggleOnionSkin,
        onInsertKeyframe = viewModel::insertKeyframe,
        onInsertBlankKeyframe = viewModel::insertBlankKeyframe,
        onAddLayer = viewModel::addLayer,
        onAddScene = viewModel::addScene,
        onConvertSelectionToSymbol = viewModel::openConvertToSymbolDialog,
        onBringToFront = viewModel::bringSelectionToFront,
        onSendToBack = viewModel::sendSelectionToBack,
        onFlipHorizontal = viewModel::flipSelectedHorizontal,
        onFlipVertical = viewModel::flipSelectedVertical,
        onApplyTween = viewModel::enableClassicTween,
        onSelectTextTool = { viewModel.selectTool(StudioTool.TEXT) },
        onResizeText = viewModel::adjustSelectedTextSize,
        onResetWorkspace = viewModel::resetWorkspaceLayout,
        onClearOutput = viewModel::clearOutputLog,
        onTogglePlay = viewModel::togglePlayback,
        onRewind = viewModel::firstFrame,
        onStepForward = { viewModel.stepFrame(1) },
        onStepBackward = { viewModel.stepFrame(-1) },
        onToggleLoop = viewModel::toggleLoop,
        onOpenWindowPanel = { panel ->
          if (panel == WorkspacePanel.EXPORT) {
            showExportDialog = true
          } else {
            viewModel.openRightPanel(panel)
          }
        },
        onToggleToolsPanel = viewModel::toggleToolsExpanded,
        onToggleTimelinePanel = viewModel::toggleTimelineExpanded,
        onShowShortcuts = { showShortcutsDialog = true },
        onShowAbout = { showAboutDialog = true },
        onStopPlayback = viewModel::stopPlayback,
        onLastFrame = viewModel::lastFrame,
        onInsertFrame = viewModel::insertFrame,
        onDuplicateFrame = viewModel::duplicateFrame,
        onClearFrame = viewModel::clearSelectedFrames,
        onDeleteFrame = viewModel::deleteSelectedFrames,
        onCreateMotionTween = viewModel::createMotionTween,
        onCreateShapeTween = viewModel::createShapeTween,
        onRemoveTween = viewModel::removeTween,
      )

      // Document & Scene Tab Strip
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "${project.projectName}.akani${if (state.hasUnsavedChanges) "*" else ""}  •  ${activeScene.sceneName}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = state.isRigWorkspaceActive,
              onClick = viewModel::toggleRigWorkspace,
              label = {
                Text(
                  text = if (state.isRigWorkspaceActive) "Rig: ${state.rigMode.label}" else "Rig Mode",
                  style = MaterialTheme.typography.labelSmall,
                )
              },
              leadingIcon = { Icon(Icons.Default.AccessibilityNew, contentDescription = null, modifier = Modifier.size(14.dp)) },
              modifier = Modifier.testTag("toggle_rig_workspace_chip"),
            )
            val hasButtonSymbols = project.symbols.any { it.symbolType == SymbolType.BUTTON }
            if (state.symbolEditStack.isEmpty() && (hasButtonSymbols || state.isInteractiveButtonPreview)) {
              FilterChip(
                selected = state.isInteractiveButtonPreview,
                onClick = viewModel::toggleInteractiveButtonPreview,
                label = {
                  Text(
                    if (state.isInteractiveButtonPreview) "Btn Preview ON" else "Preview Buttons",
                    style = MaterialTheme.typography.labelSmall,
                  )
                },
                leadingIcon = { Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(14.dp)) },
                modifier = Modifier.testTag("toggle_button_preview_chip"),
              )
            }
            Text(
              text = "${project.canvasWidth}×${project.canvasHeight} • ${project.fps}fps • ${state.toolOptions.activeTool.label}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
      if (state.symbolEditStack.isNotEmpty() && editingSymbol != null) {
        SymbolEditBreadcrumbBar(
          breadcrumbs = state.symbolBreadcrumbs,
          activeSymbolType = editingSymbol.symbolType,
          currentFrame = state.currentFrame,
          onSelectBreadcrumb = viewModel::jumpToSymbolBreadcrumb,
          onSelectButtonStateFrame = { frameNum -> viewModel.selectFrame(frameNum, null) },
          onExitSymbolMode = { viewModel.exitSymbolEditMode() },
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      ActiveToolOptionsStrip(
        state = state,
        viewModel = viewModel,
      )

      // Adaptive Desktop / Mobile Layout
      BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
        val isLandscapeDesktop = maxWidth >= 720.dp

        if (isLandscapeDesktop) {
          // LANDSCAPE DESKTOP WORKSPACE:
          // Left: Tools Panel | Center: Stage | Right: Properties & Library Dock | Bottom: Timeline
          Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
              ToolsPanel(
                toolOptions = state.toolOptions,
                isExpanded = state.isToolsExpanded,
                onSelectTool = viewModel::selectTool,
                onSwapFillStroke = viewModel::swapFillAndStroke,
                onOpenColorPanel = { viewModel.openRightPanel(WorkspacePanel.COLOR_SWATCHES) },
                onToggleExpand = viewModel::toggleToolsExpanded,
              )

              StageViewport(
                project = project,
                scene = activeScene,
                currentFrame = state.currentFrame,
                isPlaying = state.isPlaying,
                showRulers = state.showRulers,
                viewportOptions = state.renderViewportOptions,
                viewportTransform = state.viewportTransform,
                activeTool = state.toolOptions.activeTool,
                selectedObjectIds = state.selectedObjectIds,
                selectedNodeIndex = state.selectedNodeIndex,
                previewObject = state.previewObject,
                previewObjects = state.previewObjects,
                marqueeRect = state.marqueeRect,
                lassoPoints = state.lassoPoints,
                penRubberBandTo = state.penRubberBandTo,
                eraserCursor = state.eraserCursor,
                eraserRadius = state.toolOptions.eraserRadius,
                telemetry = state.inputTelemetry,
                assetsDirectory = state.assetsDirectory,
                stageRenderer = viewModel.stageRenderer,
                onViewportMeasured = viewModel::onViewportMeasured,
                onPointerEvent = viewModel::handlePointerEvent,
                onPinchZoomAndPan = { zoom, dx, dy ->
                  viewModel.zoomBy(zoom)
                  viewModel.panStage(dx, dy)
                },
                onCut = viewModel::cutSelection,
                onCopy = viewModel::copySelection,
                onPaste = viewModel::pasteClipboard,
                onDuplicate = viewModel::duplicateSelection,
                onBringToFront = viewModel::bringSelectionToFront,
                onSendToBack = viewModel::sendSelectionToBack,
                onConvertToSymbol = viewModel::openConvertToSymbolDialog,
                onDeleteSelection = viewModel::deleteSelectedObjects,
                onFitToScreen = viewModel::fitStageToViewport,
                activeMotionPath = activeMotionPath,
                motionPathFrameCount = motionPathFrameCount,
                isTweenEditingMode = state.isTweenEditingMode,
                movieClipTick = state.movieClipTick,
                registrationMarkerX = regMarker?.first,
                registrationMarkerY = regMarker?.second,
                selectedIsSymbolInstance = selectedIsSymbolInstance,
                onEditSelectedSymbol = { selectedObject?.symbolId?.let(viewModel::enterSymbolEditMode) },
                onBreakApartSelectedSymbol = { selectedObject?.let(viewModel::breakApartSymbolInstance) },
                onCanvasBoundsInRootChanged = { origin, sz ->
                  stageCanvasOriginInRoot = origin
                  stageCanvasSize = sz
                },
                evaluatedRigs = evaluatedSceneRigs,
                showRigOverlay = showRigOverlay,
                selectedBoneId = state.selectedBoneId,
                selectedIkTargetId = state.selectedIkTargetId,
                weightOverlayPoints = weightOverlayPoints,
                weightPaintBrushCenter = if (showRigOverlay && state.rigTool == RigTool.WEIGHT_PAINT) state.weightBrushCursor else null,
                weightPaintBrushRadius = state.weightBrushRadius,
                modifier = Modifier.weight(1f).fillMaxHeight(),
              )

              if (state.isRightDockVisible) {
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                RightInspectorDock(
                  activePanel = state.activeRightPanel,
                  onSelectPanel = viewModel::openRightPanel,
                  onCollapse = viewModel::toggleRightDock,
                  panelContent = { panel ->
                    StudioInspectorContent(
                      panel = panel,
                      state = state,
                      viewModel = viewModel,
                      onImportImage = {
                        importAssetLauncher.launch(arrayOf("image/*", "audio/*"))
                      },
                      onImportAudio = {
                        importAudioLauncher.launch(arrayOf("audio/*"))
                      },
                      onReplaceAsset = { asset ->
                        assetPendingReplacement = asset
                        replaceAssetLauncher.launch(arrayOf("image/*", "audio/*"))
                      },
                      onDragPayloadStart = { payload, pos ->
                        activeDragPayload = payload
                        activeDragOffset = pos
                      },
                      onDragPayloadMove = { pos -> activeDragOffset = pos },
                      onDragPayloadEnd = handleDropPayload,
                      onCollapse = viewModel::toggleRightDock,
                    )
                  },
                  modifier =
                    Modifier
                      .width(if (state.activeRightPanel == WorkspacePanel.AUDIO) 340.dp else 300.dp)
                      .fillMaxHeight(),
                )
              }
            }

            TimelinePanel(
              scene = activeScene,
              fps = project.fps,
              currentFrame = state.currentFrame,
              activeLayerId = state.activeLayerId,
              isPlaying = state.isPlaying,
              isLooping = state.isLooping,
              onionSkinEnabled = state.onionSkinConfig.enabled,
              isExpanded = state.isTimelineExpanded,
              onToggleExpand = viewModel::toggleTimelineExpanded,
              onSelectFrame = viewModel::selectFrame,
              onTogglePlay = viewModel::togglePlayback,
              onStepBackward = { viewModel.stepFrame(-1) },
              onStepForward = { viewModel.stepFrame(1) },
              onRewindToStart = viewModel::firstFrame,
              onToggleLoop = viewModel::toggleLoop,
              onToggleOnionSkin = viewModel::toggleOnionSkin,
              onInsertKeyframe = viewModel::insertKeyframe,
              onInsertBlankKeyframe = viewModel::insertBlankKeyframe,
              onAddLayer = { viewModel.addLayer() },
              onToggleLayerVisibility = viewModel::toggleLayerVisibility,
              onToggleLayerLock = viewModel::toggleLayerLock,
              onionSkinSettings = state.onionSkinConfig.toProjectSettings(),
              selectedFrameRange = state.selectedFrameRange,
              isRangeSelectionMode = state.isRangeSelectionMode,
              hasCopiedFrames = state.copiedFrames != null && !state.copiedFrames!!.isEmpty,
              timelineZoom = state.timelineZoom,
              panelHeightDp = state.timelinePanelHeightDp,
              onStopPlayback = viewModel::stopPlayback,
              onJumpToLastFrame = viewModel::lastFrame,
              onChangeFps = viewModel::setProjectFps,
              onUpdateOnionSkinSettings = viewModel::updateOnionSkinSettings,
              onToggleRangeSelectionMode = viewModel::toggleRangeSelectionMode,
              onInsertFrame = viewModel::insertFrame,
              onExtendFrameToPlayhead = viewModel::extendFrameToPlayhead,
              onDuplicateFrame = viewModel::duplicateFrame,
              onCopyFrames = viewModel::copySelectedFrames,
              onPasteFrames = viewModel::pasteCopiedFrames,
              onClearFrame = viewModel::clearSelectedFrames,
              onDeleteFrame = viewModel::deleteSelectedFrames,
              onZoomTimeline = viewModel::setTimelineZoom,
              onResizeHeightDelta = viewModel::resizeTimelineHeight,
              onAddFolderLayer = { viewModel.addLayer(com.akstudio.animate.core.model.LayerType.FOLDER) },
              onDuplicateLayer = viewModel::duplicateLayer,
              onToggleFolderExpanded = viewModel::toggleFolderExpanded,
              selectedLayerIds = state.selectedLayerIds,
              isTweenEditingMode = state.isTweenEditingMode,
              onToggleLayerMultiSelect = viewModel::toggleLayerMultiSelect,
              onCreateMotionTween = viewModel::createMotionTween,
              onCreateClassicTween = { viewModel.createClassicTween() },
              onCreateShapeTween = viewModel::createShapeTween,
              onRemoveTween = viewModel::removeTween,
              onToggleTweenEditingMode = viewModel::toggleTweenEditingMode,
              audioTracks = project.audioTracks,
              lipSyncTracks = project.lipSyncTracks,
            )
          }
        } else {
          // PORTRAIT MOBILE WORKSPACE:
          // Stage as primary hero canvas + collapsible left Tools rail + expandable Bottom Timeline/Panel switcher
          Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
              ToolsPanel(
                toolOptions = state.toolOptions,
                isExpanded = false,
                onSelectTool = viewModel::selectTool,
                onSwapFillStroke = viewModel::swapFillAndStroke,
                onOpenColorPanel = { viewModel.togglePortraitDrawer(WorkspacePanel.COLOR_SWATCHES) },
                onToggleExpand = viewModel::toggleToolsExpanded,
              )

              StageViewport(
                project = project,
                scene = activeScene,
                currentFrame = state.currentFrame,
                isPlaying = state.isPlaying,
                showRulers = state.showRulers,
                viewportOptions = state.renderViewportOptions,
                viewportTransform = state.viewportTransform,
                activeTool = state.toolOptions.activeTool,
                selectedObjectIds = state.selectedObjectIds,
                selectedNodeIndex = state.selectedNodeIndex,
                previewObject = state.previewObject,
                previewObjects = state.previewObjects,
                marqueeRect = state.marqueeRect,
                lassoPoints = state.lassoPoints,
                penRubberBandTo = state.penRubberBandTo,
                eraserCursor = state.eraserCursor,
                eraserRadius = state.toolOptions.eraserRadius,
                telemetry = state.inputTelemetry,
                assetsDirectory = state.assetsDirectory,
                stageRenderer = viewModel.stageRenderer,
                onViewportMeasured = viewModel::onViewportMeasured,
                onPointerEvent = viewModel::handlePointerEvent,
                onPinchZoomAndPan = { zoom, dx, dy ->
                  viewModel.zoomBy(zoom)
                  viewModel.panStage(dx, dy)
                },
                onCut = viewModel::cutSelection,
                onCopy = viewModel::copySelection,
                onPaste = viewModel::pasteClipboard,
                onDuplicate = viewModel::duplicateSelection,
                onBringToFront = viewModel::bringSelectionToFront,
                onSendToBack = viewModel::sendSelectionToBack,
                onConvertToSymbol = viewModel::openConvertToSymbolDialog,
                onDeleteSelection = viewModel::deleteSelectedObjects,
                onFitToScreen = viewModel::fitStageToViewport,
                activeMotionPath = activeMotionPath,
                motionPathFrameCount = motionPathFrameCount,
                isTweenEditingMode = state.isTweenEditingMode,
                movieClipTick = state.movieClipTick,
                registrationMarkerX = regMarker?.first,
                registrationMarkerY = regMarker?.second,
                selectedIsSymbolInstance = selectedIsSymbolInstance,
                onEditSelectedSymbol = { selectedObject?.symbolId?.let(viewModel::enterSymbolEditMode) },
                onBreakApartSelectedSymbol = { selectedObject?.let(viewModel::breakApartSymbolInstance) },
                onCanvasBoundsInRootChanged = { origin, sz ->
                  stageCanvasOriginInRoot = origin
                  stageCanvasSize = sz
                },
                evaluatedRigs = evaluatedSceneRigs,
                showRigOverlay = showRigOverlay,
                selectedBoneId = state.selectedBoneId,
                selectedIkTargetId = state.selectedIkTargetId,
                weightOverlayPoints = weightOverlayPoints,
                weightPaintBrushCenter = if (showRigOverlay && state.rigTool == RigTool.WEIGHT_PAINT) state.weightBrushCursor else null,
                weightPaintBrushRadius = state.weightBrushRadius,
                modifier = Modifier.weight(1f).fillMaxHeight(),
              )
            }

            if (state.isPortraitDrawerOpen) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(if (state.activePortraitPanel == WorkspacePanel.AUDIO) 320.dp else 275.dp),
              ) {
                if (state.activePortraitPanel == WorkspacePanel.TIMELINE) {
                  TimelinePanel(
                    scene = activeScene,
                    fps = project.fps,
                    currentFrame = state.currentFrame,
                    activeLayerId = state.activeLayerId,
                    isPlaying = state.isPlaying,
                    isLooping = state.isLooping,
                    onionSkinEnabled = state.onionSkinConfig.enabled,
                    isExpanded = true,
                    onToggleExpand = viewModel::closePortraitDrawer,
                    onSelectFrame = viewModel::selectFrame,
                    onTogglePlay = viewModel::togglePlayback,
                    onStepBackward = { viewModel.stepFrame(-1) },
                    onStepForward = { viewModel.stepFrame(1) },
                    onRewindToStart = viewModel::firstFrame,
                    onToggleLoop = viewModel::toggleLoop,
                    onToggleOnionSkin = viewModel::toggleOnionSkin,
                    onInsertKeyframe = viewModel::insertKeyframe,
                    onInsertBlankKeyframe = viewModel::insertBlankKeyframe,
                    onAddLayer = { viewModel.addLayer() },
                    onToggleLayerVisibility = viewModel::toggleLayerVisibility,
                    onToggleLayerLock = viewModel::toggleLayerLock,
                    onionSkinSettings = state.onionSkinConfig.toProjectSettings(),
                    selectedFrameRange = state.selectedFrameRange,
                    isRangeSelectionMode = state.isRangeSelectionMode,
                    hasCopiedFrames = state.copiedFrames != null && !state.copiedFrames!!.isEmpty,
                    timelineZoom = state.timelineZoom,
                    onStopPlayback = viewModel::stopPlayback,
                    onJumpToLastFrame = viewModel::lastFrame,
                    onChangeFps = viewModel::setProjectFps,
                    onUpdateOnionSkinSettings = viewModel::updateOnionSkinSettings,
                    onToggleRangeSelectionMode = viewModel::toggleRangeSelectionMode,
                    onInsertFrame = viewModel::insertFrame,
                    onExtendFrameToPlayhead = viewModel::extendFrameToPlayhead,
                    onDuplicateFrame = viewModel::duplicateFrame,
                    onCopyFrames = viewModel::copySelectedFrames,
                    onPasteFrames = viewModel::pasteCopiedFrames,
                    onClearFrame = viewModel::clearSelectedFrames,
                    onDeleteFrame = viewModel::deleteSelectedFrames,
                    onZoomTimeline = viewModel::setTimelineZoom,
                    onAddFolderLayer = { viewModel.addLayer(com.akstudio.animate.core.model.LayerType.FOLDER) },
                    onDuplicateLayer = viewModel::duplicateLayer,
                    onToggleFolderExpanded = viewModel::toggleFolderExpanded,
                    selectedLayerIds = state.selectedLayerIds,
                    isTweenEditingMode = state.isTweenEditingMode,
                    onToggleLayerMultiSelect = viewModel::toggleLayerMultiSelect,
                    onCreateMotionTween = viewModel::createMotionTween,
                    onCreateClassicTween = { viewModel.createClassicTween() },
                    onCreateShapeTween = viewModel::createShapeTween,
                    onRemoveTween = viewModel::removeTween,
                    onToggleTweenEditingMode = viewModel::toggleTweenEditingMode,
                    audioTracks = project.audioTracks,
                    lipSyncTracks = project.lipSyncTracks,
                    modifier = Modifier.fillMaxSize(),
                  )
                } else {
                  StudioInspectorContent(
                    panel = state.activePortraitPanel,
                    state = state,
                    viewModel = viewModel,
                    onImportImage = {
                      importAssetLauncher.launch(arrayOf("image/*", "audio/*"))
                    },
                    onImportAudio = {
                      importAudioLauncher.launch(arrayOf("audio/*"))
                    },
                    onReplaceAsset = { asset ->
                      assetPendingReplacement = asset
                      replaceAssetLauncher.launch(arrayOf("image/*", "audio/*"))
                    },
                    onDragPayloadStart = { payload, pos ->
                      activeDragPayload = payload
                      activeDragOffset = pos
                    },
                    onDragPayloadMove = { pos -> activeDragOffset = pos },
                    onDragPayloadEnd = handleDropPayload,
                    onCollapse = viewModel::closePortraitDrawer,
                    modifier = Modifier.fillMaxSize(),
                  )
                }
              }
            }

            // Portrait Contextual Dock Switcher Bar
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
              tonalElevation = 4.dp,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = viewModel::togglePlayback, modifier = Modifier.size(36.dp)) {
                  Icon(
                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play or Pause",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
                listOf(
                  WorkspacePanel.TIMELINE to Icons.Default.Timeline,
                  WorkspacePanel.AUDIO to Icons.Default.Audiotrack,
                  WorkspacePanel.RIGGING to Icons.Default.AccessibilityNew,
                  WorkspacePanel.MOTION to Icons.Default.Timeline,
                  WorkspacePanel.PROPERTIES to Icons.Default.Tune,
                  WorkspacePanel.LIBRARY to Icons.Default.Collections,
                  WorkspacePanel.LAYERS to Icons.Default.Layers,
                  WorkspacePanel.COLOR_SWATCHES to Icons.Default.Palette,
                  WorkspacePanel.SCENES to Icons.Default.Movie,
                  WorkspacePanel.HISTORY to Icons.Default.History,
                ).forEach { (panel, icon) ->
                  val active = state.isPortraitDrawerOpen && state.activePortraitPanel == panel
                  FilterChip(
                    selected = active,
                    onClick = { viewModel.togglePortraitDrawer(panel) },
                    label = { Text(panel.title, style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("portrait_panel_${panel.name.lowercase()}"),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

    activeDragPayload?.let { payload ->
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier =
          Modifier.offset {
            IntOffset(
              (activeDragOffset.x - 48f).roundToInt(),
              (activeDragOffset.y - 36f).roundToInt(),
            )
          },
      ) {
        Text(
          text = "Drop to Stage: ${payload.displayLabel}",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }

  state.pendingTextStagePos?.let { (sx, sy) ->
    TextPlacementDialog(
      onDismiss = viewModel::dismissTextDialog,
      onConfirm = { text -> viewModel.confirmPlaceText(text, sx, sy) },
    )
  }

  if (state.showConvertToSymbolDialog && project != null) {
    val activeFrameObjs =
      state.activeScene
        ?.layers
        ?.firstOrNull { it.layerId == state.activeLayerId }
        ?.let { FrameEvaluator.resolveFrameForLayer(it, state.currentFrame)?.objects }
        .orEmpty()
    val leadSel = activeFrameObjs.lastOrNull { it.objectId in state.selectedObjectIds }
    val defaultName =
      if (state.selectedObjectIds.size > 1) "Symbol ${project.symbols.size + 1}"
      else "${leadSel?.name ?: "Symbol"} Sym"
    ConvertToSymbolDialog(
      initialName = defaultName,
      selectedCount = state.selectedObjectIds.size.coerceAtLeast(1),
      onDismiss = viewModel::dismissConvertToSymbolDialog,
      onConfirm = { name, type, regX, regY, enterEdit ->
        viewModel.confirmConvertSelectionToSymbol(name, type, regX, regY, enterEdit)
      },
    )
  }

  if (showSaveAsDialog && project != null) {
    SaveAsDialog(
      currentName = project.projectName,
      onDismiss = { showSaveAsDialog = false },
      onConfirm = { newName ->
        showSaveAsDialog = false
        viewModel.saveProjectAs(newName)
      },
    )
  }

  if (showExportDialog && project != null) {
    ExportDialog(
      currentSettings = project.exportSettings,
      currentFrame = state.currentFrame,
      capabilities = state.exportCapabilities,
      onDismiss = { showExportDialog = false },
      onSaveSettings = viewModel::updateExportSettings,
      onExportPngFrame = viewModel::exportCurrentFramePng,
      projectName = project.projectName,
      projectWidthPx = project.canvasWidth,
      projectHeightPx = project.canvasHeight,
      projectFps = project.fps,
      totalFrames = state.activeScene?.totalFrames ?: 120,
      audioTrackCount = project.audioTracks.size,
      progressState = state.exportProgress,
      exportHistory = state.exportHistory,
      onStartExport = viewModel::startProjectExport,
      onPauseExport = viewModel::pauseExport,
      onResumeExport = viewModel::resumeExport,
      onCancelExport = viewModel::cancelExport,
      onDismissCompletedStatus = viewModel::dismissExportStatus,
      onDeleteHistoryEntry = viewModel::deleteExportHistoryItem,
      onCleanupHistoryAndTemp = viewModel::cleanupExportsAndTemp,
    )
  }

  if (showShortcutsDialog) {
    ShortcutsDialog(onDismiss = { showShortcutsDialog = false })
  }

  if (showAboutDialog) {
    AboutStudioDialog(onDismiss = { showAboutDialog = false })
  }
}

@Composable
private fun SymbolEditBreadcrumbBar(
  breadcrumbs: List<Pair<String, String?>>,
  activeSymbolType: SymbolType,
  currentFrame: Int,
  onSelectBreadcrumb: (String?) -> Unit,
  onSelectButtonStateFrame: (Int) -> Unit,
  onExitSymbolMode: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
    modifier = Modifier.fillMaxWidth().testTag("symbol_breadcrumb_bar"),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector =
          when (activeSymbolType) {
            SymbolType.GRAPHIC -> Icons.Default.Extension
            SymbolType.MOVIE_CLIP -> Icons.Default.Movie
            SymbolType.BUTTON -> Icons.Default.SmartButton
          },
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )

      breadcrumbs.forEachIndexed { idx, (label, symId) ->
        if (idx > 0) {
          Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
          )
        }
        val isLast = idx == breadcrumbs.lastIndex
        FilterChip(
          selected = isLast,
          onClick = { if (!isLast) onSelectBreadcrumb(symId) },
          label = { Text(label, style = MaterialTheme.typography.labelSmall) },
          modifier = Modifier.testTag("breadcrumb_item_$idx"),
        )
      }

      if (activeSymbolType == SymbolType.BUTTON) {
        VerticalDivider(modifier = Modifier.height(20.dp))
        Text("State:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        ButtonState.entries.forEach { st ->
          FilterChip(
            selected = currentFrame == st.frameNumber,
            onClick = { onSelectButtonStateFrame(st.frameNumber) },
            label = { Text("${st.label} (F${st.frameNumber})", style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("button_edit_state_${st.name.lowercase()}"),
          )
        }
      }

      Spacer(Modifier.width(6.dp))
      OutlinedButton(
        onClick = onExitSymbolMode,
        modifier = Modifier.testTag("exit_symbol_mode_btn"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("Exit Symbol", style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
private fun RightInspectorDock(
  activePanel: WorkspacePanel,
  onSelectPanel: (WorkspacePanel) -> Unit,
  onCollapse: () -> Unit,
  panelContent: @Composable (WorkspacePanel) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = modifier,
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf(
          WorkspacePanel.PROPERTIES,
          WorkspacePanel.RIGGING,
          WorkspacePanel.LIBRARY,
          WorkspacePanel.LAYERS,
          WorkspacePanel.COLOR_SWATCHES,
          WorkspacePanel.MOTION,
          WorkspacePanel.SCENES,
          WorkspacePanel.HISTORY,
          WorkspacePanel.AUDIO,
          WorkspacePanel.EXPORT,
        ).forEach { panel ->
          FilterChip(
            selected = activePanel == panel,
            onClick = { onSelectPanel(panel) },
            label = { Text(panel.title, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("dock_tab_${panel.name.lowercase()}"),
          )
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onCollapse, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Collapse Inspector", modifier = Modifier.size(16.dp))
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        panelContent(activePanel)
      }
    }
  }
}

@Composable
private fun StudioInspectorContent(
  panel: WorkspacePanel,
  state: WorkspaceUiState,
  viewModel: WorkspaceViewModel,
  onImportImage: () -> Unit,
  onImportAudio: () -> Unit,
  onReplaceAsset: (AssetItem) -> Unit,
  onDragPayloadStart: (LibraryDragPayload, Offset) -> Unit,
  onDragPayloadMove: (Offset) -> Unit,
  onDragPayloadEnd: (Offset) -> Unit,
  onCollapse: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val project = state.project ?: return
  val activeScene = state.activeScene ?: return
  val activeLayer = activeScene.layers.firstOrNull { it.layerId == state.activeLayerId }
  val activeFrame = activeLayer?.let { FrameEvaluator.resolveFrameForLayer(it, state.currentFrame) }
  val selectedObject = activeFrame?.objects?.lastOrNull { it.objectId in state.selectedObjectIds }
  val activeTween = activeLayer?.let { TweenController.findActiveTween(it, state.currentFrame)?.tweenData }

  when (panel) {
    WorkspacePanel.PROPERTIES -> {
      PropertiesPanel(
        project = project,
        activeFrameNumber = state.currentFrame,
        activeFrame = activeFrame,
        selectedObject = selectedObject,
        activeTool = state.toolOptions.activeTool,
        activeStrokeWidth = state.toolOptions.strokeWidth,
        activeBrushSize = state.toolOptions.brushSize,
        onUpdateDocument = viewModel::updateDocumentProperties,
        onUpdateFrameLabel = viewModel::setFrameLabel,
        onUpdateObject = viewModel::updateSelectedObject,
        onConvertToSymbol = { viewModel.openConvertToSymbolDialog() },
        onDeleteSelectedObject = viewModel::deleteSelectedObjects,
        onUpdateToolStrokeWidth = viewModel::setStrokeWidth,
        onUpdateToolBrushSize = viewModel::setBrushSize,
        onCollapse = onCollapse,
        activeTween = activeTween,
        onUpdateTween = viewModel::updateActiveTween,
        onAdjustTweenDuration = viewModel::adjustActiveTweenDuration,
        onSetMotionPathMode = viewModel::setMotionPathMode,
        onRemoveTween = viewModel::removeTween,
        onEnterSymbolEditMode = viewModel::enterSymbolEditMode,
        onSwapSymbolInstance = viewModel::swapSymbolInstance,
        onBreakApartSymbolInstance = viewModel::breakApartSymbolInstance,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.LIBRARY -> {
      LibraryPanel(
        symbols = project.symbols,
        assets = project.assets,
        onCreateSymbol = viewModel::createSymbol,
        onPlaceSymbol = { sym -> viewModel.placeSymbolOnStage(sym) },
        onImportImage = onImportImage,
        onPlaceImageAsset = { asset -> viewModel.placeImageAssetOnStage(asset) },
        onCollapse = onCollapse,
        folders = project.libraryFolders,
        assetsDirectory = state.assetsDirectory,
        onCreateSymbolWithReg = viewModel::createSymbolWithRegistration,
        onEditSymbol = { sym -> viewModel.enterSymbolEditMode(sym.symbolId) },
        onRenameSymbol = viewModel::renameSymbol,
        onDuplicateSymbol = viewModel::duplicateSymbol,
        onDeleteSymbol = viewModel::deleteSymbol,
        onMoveSymbolToFolder = viewModel::moveSymbolToFolder,
        onRenameAsset = viewModel::renameAsset,
        onDuplicateAsset = viewModel::duplicateAsset,
        onDeleteAsset = viewModel::deleteAsset,
        onMoveAssetToFolder = viewModel::moveAssetToFolder,
        onReplaceAsset = onReplaceAsset,
        onAttachAudioAsset = viewModel::attachAudioAsset,
        onCreateFolder = viewModel::createLibraryFolder,
        onRenameFolder = viewModel::renameLibraryFolder,
        onDeleteFolder = viewModel::deleteLibraryFolder,
        onDragPayloadStart = onDragPayloadStart,
        onDragPayloadMove = onDragPayloadMove,
        onDragPayloadEnd = onDragPayloadEnd,
        symbolUsageCount = { symId -> SymbolEngine.countInstancesInProject(project, symId) },
        assetUsageCount = { assetId -> LibraryController.countAssetUsages(project, assetId) },
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.LAYERS -> {
      LayersPanel(
        layers = activeScene.layers,
        activeLayerId = state.activeLayerId,
        onSelectLayer = { layerId -> viewModel.selectFrame(state.currentFrame, layerId) },
        onAddLayer = { layerType -> viewModel.addLayer(layerType) },
        onToggleVisibility = viewModel::toggleLayerVisibility,
        onToggleLock = viewModel::toggleLayerLock,
        onMoveLayer = viewModel::moveLayer,
        onDeleteLayer = viewModel::deleteLayer,
        onRenameLayer = viewModel::renameLayer,
        onDuplicateLayer = viewModel::duplicateLayer,
        onSetLayerColor = viewModel::setLayerColor,
        onToggleFolderExpanded = viewModel::toggleFolderExpanded,
        onAssignLayerToFolder = viewModel::assignLayerToFolder,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.COLOR_SWATCHES -> {
      ColorPanel(
        toolOptions = state.toolOptions,
        onSelectTarget = viewModel::selectColorTarget,
        onApplyColorToTarget = viewModel::applyColorToActiveTarget,
        onSwapFillStroke = viewModel::swapFillAndStroke,
        onSwapForegroundBackground = viewModel::swapForegroundBackground,
        onFillTypeChange = viewModel::setFillType,
        onSecondaryGradientColorChange = viewModel::setSecondaryGradientColor,
        onGradientAngleChange = viewModel::setGradientAngle,
        onFillOpacityChange = viewModel::setFillOpacity,
        onStrokeOpacityChange = viewModel::setStrokeOpacity,
        onBrushSizeChange = viewModel::setBrushSize,
        onStrokeWidthChange = viewModel::setStrokeWidth,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.MOTION -> {
      MotionEditorPanel(
        activeTween = activeTween,
        currentFrameNumber = state.currentFrame,
        shapeTweenWarning = state.activeShapeTweenWarning,
        isTweenEditingMode = state.isTweenEditingMode,
        onCreateMotionTween = viewModel::createMotionTween,
        onCreateClassicTween = viewModel::createClassicTween,
        onCreateShapeTween = viewModel::createShapeTween,
        onUpdateTween = viewModel::updateActiveTween,
        onAdjustDuration = viewModel::adjustActiveTweenDuration,
        onSetMotionPathMode = viewModel::setMotionPathMode,
        onToggleOrientToPath = viewModel::toggleOrientToPath,
        onToggleTweenEditingMode = viewModel::toggleTweenEditingMode,
        onRemoveTween = viewModel::removeTween,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.SCENES -> {
      ScenesPanel(
        scenes = project.scenes,
        activeSceneId = project.activeSceneId,
        onSelectScene = viewModel::selectScene,
        onAddScene = viewModel::addScene,
        onDeleteScene = viewModel::deleteScene,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.AUDIO -> {
      val callbacks =
        remember(viewModel, onImportAudio) {
          viewModel.buildAudioStudioCallbacks(onImportAudioFile = onImportAudio)
        }
      AudioStudioPanel(
        project = project,
        currentFrame = state.currentFrame,
        playbackState = state.audioPlaybackState,
        recorderState = state.voiceRecorderState,
        selectedTrackId = state.selectedAudioTrackId,
        selectedClipId = state.selectedAudioClipId,
        selectedLipSyncTrackId = state.selectedLipSyncTrackId,
        hasCopiedClip = state.copiedAudioClip != null,
        hasCopiedLipSync = state.copiedLipSyncTrack != null,
        isAnalyzingSpeech = state.isAnalyzingSpeech,
        missingAudioAssets = state.missingAudioAssets,
        callbacks = callbacks,
        speechModels = state.speechModels,
        onlineBackendUrl = state.onlineBackendUrl,
        onlineBackendHasKey = state.onlineBackendHasKey,
        modifier = modifier.fillMaxSize(),
        onCollapse = onCollapse,
      )
    }
    WorkspacePanel.RIGGING -> {
      val evaluatedRigs =
        remember(activeScene, state.currentFrame) {
          FrameEvaluator.evaluateSceneRigsAtFrame(activeScene, state.currentFrame)
        }
      val activeEvalRig =
        state.activeRigId?.let { id -> evaluatedRigs.firstOrNull { it.rig.rigId == id } }
          ?: evaluatedRigs.firstOrNull()
      val selectedObjectsList = activeFrame?.objects?.filter { it.objectId in state.selectedObjectIds }.orEmpty()
      RiggingWorkspacePanel(
        rigs = evaluatedRigs.map { it.rig }.ifEmpty { activeScene.rigs },
        activeRig = activeEvalRig?.rig,
        evaluatedActiveRig = activeEvalRig,
        rigMode = state.rigMode,
        rigTool = state.rigTool,
        selectedBoneId = state.selectedBoneId,
        selectedIkTargetId = state.selectedIkTargetId,
        selectedStageObjects = selectedObjectsList,
        weightPaintMode = state.weightPaintMode,
        weightBrushRadius = state.weightBrushRadius,
        weightBrushStrength = state.weightBrushStrength,
        showWeightsOverlay = state.showWeightsOverlay,
        hasCopiedPose = state.copiedPose != null,
        currentFrame = state.currentFrame,
        onSetRigMode = viewModel::setRigMode,
        onSetRigTool = viewModel::setRigTool,
        onCreatePresetRig = viewModel::createPresetRig,
        onCreateBlankRig = viewModel::createBlankRig,
        onSelectRig = viewModel::selectRig,
        onToggleRigVisibility = viewModel::toggleRigVisibility,
        onDeleteRig = viewModel::deleteRig,
        onSelectBone = viewModel::selectBone,
        onToggleBoneVisibility = viewModel::toggleBoneVisibility,
        onToggleBoneLock = viewModel::toggleBoneLock,
        onAddChildBone = viewModel::addChildBone,
        onDuplicateBoneSubtree = viewModel::duplicateBoneSubtree,
        onReparentBone = viewModel::reparentBone,
        onDeleteBone = viewModel::deleteBone,
        onRenameBone = viewModel::renameBone,
        onSetBoneColor = viewModel::setBoneColor,
        onUpdateBoneGeometry = viewModel::updateBoneGeometry,
        onUpdateBoneConstraint = viewModel::updateBoneConstraint,
        onCaptureBindPose = viewModel::captureBindPose,
        onResetToBindPose = viewModel::resetRigToBindPose,
        onToggleIkForBone = viewModel::toggleIkForBone,
        onUpdateIkTarget = viewModel::updateIkTarget,
        onDeleteIkTarget = viewModel::deleteIkTarget,
        onBindSelectedAuto = viewModel::bindSelectedObjectsAuto,
        onBindSelectedToBone = viewModel::bindSelectedObjectsToBone,
        onUnbindSelected = viewModel::unbindSelectedObjects,
        onSetWeightPaintMode = viewModel::setWeightPaintMode,
        onSetWeightBrushRadius = viewModel::setWeightBrushRadius,
        onSetWeightBrushStrength = viewModel::setWeightBrushStrength,
        onToggleWeightsOverlay = viewModel::toggleWeightsOverlay,
        onSmoothAllWeights = viewModel::smoothAllRigWeights,
        onNormalizeAllWeights = viewModel::normalizeAllRigWeights,
        onToggleControlHandles = viewModel::toggleRigControlHandles,
        onToggleMirrorControls = viewModel::toggleRigMirrorControls,
        onInsertRigKeyframe = viewModel::insertRigKeyframe,
        onCreateRigTween = viewModel::createRigClassicTween,
        onSavePose = viewModel::saveRigPose,
        onApplyPose = viewModel::applyRigPose,
        onDuplicatePose = viewModel::duplicateRigPose,
        onDeletePose = viewModel::deleteRigPose,
        onMirrorPose = viewModel::mirrorRigPose,
        onCopyPose = viewModel::copyRigPose,
        onPastePose = viewModel::pasteRigPose,
        modifier = modifier.fillMaxSize(),
      )
    }
    WorkspacePanel.HISTORY -> {
      HistoryPanel(
        undoState = state.undoState,
        onJumpToIndex = viewModel::jumpToHistory,
        modifier = modifier.fillMaxSize(),
      )
    }
    else -> {
      OutputPanel(
        logs = state.outputLogs,
        onClearLogs = viewModel::clearOutputLog,
        modifier = modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
private fun ActiveToolOptionsStrip(
  state: WorkspaceUiState,
  viewModel: WorkspaceViewModel,
) {
  val opts = state.toolOptions
  val showStrip =
    state.isRigWorkspaceActive ||
      opts.activeTool in setOf(
        StudioTool.BRUSH,
        StudioTool.PENCIL,
        StudioTool.ERASER,
        StudioTool.PEN,
        StudioTool.RECTANGLE,
        StudioTool.POLYGON,
        StudioTool.OVAL,
        StudioTool.FREE_TRANSFORM,
        StudioTool.SELECTION,
      )
  if (!showStrip) return

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().testTag("active_tool_options_strip"),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (state.isRigWorkspaceActive) {
        RigMode.entries.forEach { mode ->
          FilterChip(
            selected = state.rigMode == mode,
            onClick = { viewModel.setRigMode(mode) },
            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("strip_rig_mode_${mode.name.lowercase()}"),
          )
        }
        VerticalDivider(modifier = Modifier.height(20.dp))
        RigTool.entries.forEach { rTool ->
          FilterChip(
            selected = state.rigTool == rTool,
            onClick = { viewModel.setRigTool(rTool) },
            label = { Text(rTool.label, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("strip_rig_tool_${rTool.name.lowercase()}"),
          )
        }
        VerticalDivider(modifier = Modifier.height(20.dp))
      }
      when (opts.activeTool) {
        StudioTool.BRUSH -> {
          BrushPreset.entries.forEach { preset ->
            FilterChip(
              selected = opts.brushPreset == preset,
              onClick = { viewModel.setBrushPreset(preset) },
              label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("brush_preset_${preset.id}"),
            )
          }
          FilterChip(
            selected = opts.useStylusPressure,
            onClick = { viewModel.setUseStylusPressure(!opts.useStylusPressure) },
            label = { Text("Pressure", style = MaterialTheme.typography.labelSmall) },
          )
          Text(
            text = "Size ${opts.brushSize.toInt()}px • ${(opts.brushOpacity * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StudioTool.PENCIL -> {
          Text(
            text = "Stroke ${opts.strokeWidth.toInt()}px • Smoothing ${(opts.pencilSmoothing * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          listOf(0.15f to "Raw", 0.55f to "Smooth", 0.9f to "Ultra").forEach { (level, label) ->
            FilterChip(
              selected = kotlin.math.abs(opts.pencilSmoothing - level) < 0.15f,
              onClick = { viewModel.setPencilSmoothing(level) },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        StudioTool.ERASER -> {
          Text(
            text = "Eraser ${opts.eraserRadius.toInt()}px",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          listOf(12f to "Small", 22f to "Med", 40f to "Large").forEach { (r, label) ->
            FilterChip(
              selected = kotlin.math.abs(opts.eraserRadius - r) < 4f,
              onClick = { viewModel.setEraserRadius(r) },
              label = { Text(label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        StudioTool.PEN -> {
          Text(
            text =
              if (state.pendingPenPointCount == 0) "Tap to place anchor • Drag for curve"
              else "Nodes: ${state.pendingPenPointCount}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (state.pendingPenPointCount >= 2) {
            FilterChip(
              selected = false,
              onClick = { viewModel.finishPenPath(closePath = false) },
              label = { Text("Finish Path", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("pen_finish_button"),
            )
          }
          if (state.pendingPenPointCount >= 3) {
            FilterChip(
              selected = false,
              onClick = { viewModel.finishPenPath(closePath = true) },
              label = { Text("Close Path", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("pen_close_button"),
            )
          }
          if (state.pendingPenPointCount > 0) {
            FilterChip(
              selected = false,
              onClick = viewModel::cancelPenPath,
              label = { Text("Cancel", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("pen_cancel_button"),
            )
          }
        }
        StudioTool.RECTANGLE -> {
          FilterChip(
            selected = opts.shapeVariant != ShapeVariant.ROUNDED_RECTANGLE,
            onClick = { viewModel.setShapeVariant(ShapeVariant.RECTANGLE) },
            label = { Text("Sharp Rect", style = MaterialTheme.typography.labelSmall) },
          )
          FilterChip(
            selected = opts.shapeVariant == ShapeVariant.ROUNDED_RECTANGLE,
            onClick = { viewModel.setShapeVariant(ShapeVariant.ROUNDED_RECTANGLE) },
            label = { Text("Rounded", style = MaterialTheme.typography.labelSmall) },
          )
          FilterChip(
            selected = opts.maintainAspectRatio,
            onClick = { viewModel.setMaintainAspectRatio(!opts.maintainAspectRatio) },
            label = { Text("1:1 Square", style = MaterialTheme.typography.labelSmall) },
          )
        }
        StudioTool.POLYGON -> {
          FilterChip(
            selected = opts.shapeVariant != ShapeVariant.STAR,
            onClick = { viewModel.setShapeVariant(ShapeVariant.POLYGON) },
            label = { Text("Polygon (${opts.polygonSides})", style = MaterialTheme.typography.labelSmall) },
          )
          FilterChip(
            selected = opts.shapeVariant == ShapeVariant.STAR,
            onClick = { viewModel.setShapeVariant(ShapeVariant.STAR) },
            label = { Text("Star (${opts.polygonSides})", style = MaterialTheme.typography.labelSmall) },
          )
          FilterChip(
            selected = false,
            onClick = { viewModel.setPolygonSides((opts.polygonSides - 1).coerceAtLeast(3)) },
            label = { Text("-Sides", style = MaterialTheme.typography.labelSmall) },
          )
          FilterChip(
            selected = false,
            onClick = { viewModel.setPolygonSides((opts.polygonSides + 1).coerceAtMost(16)) },
            label = { Text("+Sides", style = MaterialTheme.typography.labelSmall) },
          )
        }
        StudioTool.OVAL -> {
          FilterChip(
            selected = opts.maintainAspectRatio,
            onClick = { viewModel.setMaintainAspectRatio(!opts.maintainAspectRatio) },
            label = { Text("1:1 Circle", style = MaterialTheme.typography.labelSmall) },
          )
        }
        StudioTool.FREE_TRANSFORM, StudioTool.SELECTION -> {
          val hasSel = state.selectedObjectIds.isNotEmpty()
          FilterChip(
            selected = opts.maintainAspectRatio,
            onClick = { viewModel.setMaintainAspectRatio(!opts.maintainAspectRatio) },
            label = { Text("Lock Aspect", style = MaterialTheme.typography.labelSmall) },
          )
          if (hasSel) {
            FilterChip(
              selected = false,
              onClick = viewModel::flipSelectedHorizontal,
              label = { Text("Flip H", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("transform_flip_h"),
            )
            FilterChip(
              selected = false,
              onClick = viewModel::flipSelectedVertical,
              label = { Text("Flip V", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.testTag("transform_flip_v"),
            )
          }
        }
        else -> Unit
      }
    }
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
