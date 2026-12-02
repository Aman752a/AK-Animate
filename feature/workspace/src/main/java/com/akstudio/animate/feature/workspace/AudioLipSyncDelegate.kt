package com.akstudio.animate.feature.workspace

import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.BonePartRole
import com.akstudio.animate.core.model.CharacterFacialTrack
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.CharacterMouthLibrary
import com.akstudio.animate.core.model.FacialExpressionPreset
import com.akstudio.animate.core.model.FacialKeyframe
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.SpeechAnalysisResult
import com.akstudio.animate.core.model.SpeechAnalysisStatus
import com.akstudio.animate.core.model.OfflineSpeechEngineMode
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.core.undo.StudioUndoCommand
import com.akstudio.animate.feature.audio.engine.AudioDecodeStatus
import com.akstudio.animate.feature.audio.engine.AudioDecoder
import com.akstudio.animate.feature.audio.engine.AudioPlaybackEngine
import com.akstudio.animate.feature.audio.facial.FacialAnimationEngine
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.lipsync.PhonemeVisemeMapper
import com.akstudio.animate.feature.audio.mouth.MouthShapeLibraryEngine
import com.akstudio.animate.feature.audio.recording.VoiceRecordingController
import com.akstudio.animate.feature.audio.speech.ConfigurableCloudSpeechService
import com.akstudio.animate.feature.audio.speech.OfflineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.OnlineSpeechAnalyzer
import com.akstudio.animate.feature.audio.speech.SpeechAnalysisRequest
import com.akstudio.animate.feature.audio.speech.SpeechBackendConfig
import com.akstudio.animate.feature.audio.speech.SpeechModelManager
import com.akstudio.animate.feature.audio.timeline.AudioTimelineController
import com.akstudio.animate.feature.audio.ui.AudioStudioCallbacks
import com.akstudio.animate.feature.audio.undo.GroupedAudioGestureSession
import com.akstudio.animate.feature.audio.waveform.WaveformEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class AudioLipSyncDelegate(
  private val scope: CoroutineScope,
  private val storageRepository: ProjectStorageRepository,
  private val uiState: MutableStateFlow<WorkspaceUiState>,
  val audioDecoder: AudioDecoder,
  val audioPlaybackEngine: AudioPlaybackEngine,
  val voiceRecordingController: VoiceRecordingController,
  private val dispatchers: AppDispatchers = AppDispatchers(),
  private val defaultSpeechBackendConfig: SpeechBackendConfig = SpeechBackendConfig(),
  private val commitProjectChange: (AnimationProject, String) -> Unit,
  private val executeUndoableCommand: (StudioUndoCommand) -> Unit,
  private val appendLog: (String) -> Unit,
  private val onToggleFullPlayback: () -> Unit,
  private val onPauseFullPlayback: () -> Unit,
  private val onStopFullPlayback: () -> Unit,
  private val onSeekToTimeMs: (Long) -> Unit,
) {
  private val groupedAudioGesture = GroupedAudioGestureSession()
  val speechModelManager =
    SpeechModelManager(
      modelsRootDir = File(storageRepository.appContext.filesDir, "speech_models"),
      dispatchers = dispatchers,
    )
  private var speechBackendConfig: SpeechBackendConfig = defaultSpeechBackendConfig
  private val offlineSpeechAnalyzer =
    OfflineSpeechAnalyzer(
      context = storageRepository.appContext,
      dispatchers = dispatchers,
      modelManager = speechModelManager,
    )
  private val onlineSpeechAnalyzer =
    OnlineSpeechAnalyzer(
      cloudSpeechService = ConfigurableCloudSpeechService(configProvider = { speechBackendConfig }, dispatchers = dispatchers),
      dispatchers = dispatchers,
    )
  private var speechAnalysisJob: Job? = null

  fun buildCallbacks(onImportAudioFile: () -> Unit): AudioStudioCallbacks =
    AudioStudioCallbacks(
      onPlayAudio = {
        val st = uiState.value
        val proj = st.project
        if (proj != null) {
          onToggleFullPlayback()
        }
      },
      onPauseAudio = { onPauseFullPlayback() },
      onStopAudio = { onStopFullPlayback() },
      onScrubAudioMs = { ms -> onSeekToTimeMs(ms) },
      onImportAudioFile = onImportAudioFile,
      onAddTrack = ::addTrack,
      onDeleteTrack = ::deleteTrack,
      onRenameTrack = ::renameTrack,
      onDuplicateTrack = ::duplicateTrack,
      onReorderTrack = ::reorderTrack,
      onToggleTrackMute = ::toggleTrackMute,
      onToggleTrackSolo = ::toggleTrackSolo,
      onToggleTrackLock = ::toggleTrackLock,
      onToggleTrackVisibility = ::toggleTrackVisibility,
      onSetTrackVolume = ::setTrackVolume,
      onSetTrackPan = ::setTrackPan,
      onAddAssetToTrack = ::addAssetToTrack,
      onSelectClip = ::selectClip,
      onBeginClipDrag = ::beginClipDrag,
      onMoveClipPreview = ::moveClipPreview,
      onTrimClipPreview = ::trimClipPreview,
      onCommitClipDrag = ::commitClipDrag,
      onSplitClipAtPlayhead = ::splitClipAtPlayhead,
      onMergeWithNextClip = ::mergeWithNextClip,
      onCopyClip = ::copyClip,
      onPasteClip = ::pasteClip,
      onDeleteClip = ::deleteClip,
      onUpdateClipProperties = ::updateClipProperties,
      onSetMasterVolume = ::setMasterVolume,
      onToggleMasterMute = ::toggleMasterMute,
      onToggleLimiter = ::toggleLimiter,
      onStartRecording = ::startRecording,
      onPauseRecording = { voiceRecordingController.pauseRecording() },
      onResumeRecording = { voiceRecordingController.resumeRecording() },
      onStopRecording = ::stopRecording,
      onPreviewRecordedAudio = ::previewRecordedAudio,
      onSaveRecordedTake = ::saveRecordedTake,
      onRenameVoiceRecording = ::renameVoiceRecording,
      onDeleteVoiceRecording = ::deleteVoiceRecording,
      onAddVoiceRecordingToTimeline = ::addVoiceRecordingToTimeline,
      onRunSpeechAnalysis = ::runSpeechAnalysis,
      onDownloadSpeechModel = ::downloadSpeechModel,
      onDeleteSpeechModel = ::deleteSpeechModel,
      onVerifySpeechModel = ::verifySpeechModel,
      onSetOnlineSpeechBackendUrl = ::setOnlineSpeechBackendUrl,
      onAlignUserTranscript = ::alignUserTranscript,
      onUpdatePhonemeToken = ::updatePhonemeToken,
      onAddLipSyncCharacter = ::addLipSyncCharacter,
      onSelectLipSyncTrack = ::selectLipSyncTrack,
      onDeleteLipSyncCharacter = ::deleteLipSyncCharacter,
      onUpdateLipSyncTrackMeta = ::updateLipSyncTrackMeta,
      onGenerateLipSyncFromAnalysis = ::generateLipSyncFromAnalysis,
      onGenerateAcousticVadLipSync = ::generateAcousticVadLipSync,
      onRegenerateLipSyncRange = ::regenerateLipSyncRange,
      onSetManualVisemeAtTime = ::setManualVisemeAtTime,
      onDeleteLipSyncKeyframe = ::deleteLipSyncKeyframe,
      onCopyLipSyncTrack = ::copyLipSyncTrack,
      onPasteLipSyncTrack = ::pasteLipSyncTrack,
      onResetLipSyncTrack = ::resetLipSyncTrack,
      onUpdatePhonemeVisemeRule = ::updatePhonemeVisemeRule,
      onResetPhonemeVisemeRules = ::resetPhonemeVisemeRules,
      onAssignSymbolToViseme = ::assignSymbolToViseme,
      onResetVisemeToDefault = ::resetVisemeToDefault,
      onConvertVisemeToSymbol = ::convertVisemeToSymbol,
      onUpdateMouthLibraryStyle = ::updateMouthLibraryStyle,
      onUpsertFacialKeyframe = ::upsertFacialKeyframe,
      onDeleteFacialKeyframe = ::deleteFacialKeyframe,
      onSetFacialAutoJaw = ::setFacialAutoJaw,
      onApplyFacialExpressionPreset = ::applyFacialExpressionPreset,
    )

  fun refreshMissingAssetsAndWaveforms(project: AnimationProject) {
    val missing = storageRepository.findMissingAudioAssets(project)
    uiState.update { it.copy(missingAudioAssets = missing) }
    val assetsDir = storageRepository.getProjectAssetsDir(project.projectId)
    audioPlaybackEngine.preloadProjectAudio(project, assetsDir)

    val existingCachedIds = project.waveformCaches.mapTo(HashSet()) { it.assetId }
    val uncachedAudio =
      project.assets.filter {
        it.assetType == AssetType.AUDIO &&
          it.assetId !in existingCachedIds &&
          storageRepository.resolveAssetFile(project.projectId, it).exists()
      }
    if (uncachedAudio.isNotEmpty()) {
      scope.launch(dispatchers.io) {
        val newCaches =
          uncachedAudio.mapNotNull { asset ->
            val file = storageRepository.resolveAssetFile(project.projectId, asset)
            WaveformEngine.extractPeaksFromFile(file, asset.assetId, audioDecoder).second
          }
        if (newCaches.isNotEmpty()) {
          uiState.update { st ->
            val cur = st.project ?: return@update st
            val merged = (cur.waveformCaches + newCaches).distinctBy { it.assetId }
            val updated = cur.copy(waveformCaches = merged)
            audioPlaybackEngine.updateProjectSnapshot(updated, assetsDir)
            st.copy(project = updated)
          }
        }
      }
    }
  }

  suspend fun importAudioAssetSuspending(asset: AssetItem) {
    val proj = uiState.value.project ?: return
    val file = storageRepository.resolveAssetFile(proj.projectId, asset)
    val (decodeRes, cache) =
      withContext(dispatchers.io) {
        WaveformEngine.extractPeaksFromFile(file, asset.assetId, audioDecoder)
      }
    val cur = uiState.value.project ?: return
    val resolvedDur =
      if (decodeRes.status == AudioDecodeStatus.OK) {
        (decodeRes.buffer?.durationMs ?: asset.durationMs).coerceAtLeast(100L)
      } else {
        asset.durationMs
      }
    if (decodeRes.status != AudioDecodeStatus.OK && resolvedDur <= 0L) {
      uiState.update { it.copy(statusBanner = decodeRes.message) }
      return
    }
    val enrichedAsset = asset.copy(durationMs = resolvedDur)
    val existingAsset = cur.assets.any { it.assetId == enrichedAsset.assetId }
    val nextAssets =
      if (existingAsset) cur.assets.map { if (it.assetId == enrichedAsset.assetId) enrichedAsset else it }
      else cur.assets + enrichedAsset
    val withAssets =
      cur.copy(
        assets = nextAssets,
        waveformCaches =
          if (cache != null) (cur.waveformCaches.filterNot { it.assetId == enrichedAsset.assetId } + cache)
          else cur.waveformCaches,
      )
    val startMs = AudioTimelineController.frameToTimeMs(uiState.value.currentFrame, withAssets.fps)
    val (withClip, clip) =
      AudioTimelineController.addClipToTrack(
        project = withAssets,
        trackId = uiState.value.selectedAudioTrackId,
        asset = enrichedAsset,
        startTimeMs = startMs,
        resolvedDurationMs = resolvedDur,
      )
    commitProjectChange(withClip, "Import Audio '${enrichedAsset.name}'")
    val trackId = withClip.audioTracks.firstOrNull { tr -> tr.clips.any { it.clipId == clip.clipId } }?.trackId
    uiState.update {
      it.copy(
        selectedAudioTrackId = trackId,
        selectedAudioClipId = clip.clipId,
        missingAudioAssets = storageRepository.findMissingAudioAssets(withClip),
      )
    }
    audioPlaybackEngine.preloadProjectAudio(withClip, storageRepository.getProjectAssetsDir(withClip.projectId))
  }

  fun onAudioAssetImported(asset: AssetItem) {
    scope.launch {
      importAudioAssetSuspending(asset)
    }
  }

  fun attachAudioAsset(asset: AssetItem) {
    val proj = uiState.value.project ?: return
    if (asset.assetType != AssetType.AUDIO) return
    val startMs = AudioTimelineController.frameToTimeMs(uiState.value.currentFrame, proj.fps)
    val file = storageRepository.resolveAssetFile(proj.projectId, asset)
    val dur =
      if (asset.durationMs > 0L) asset.durationMs
      else audioDecoder.probeDurationMs(file).coerceAtLeast(1000L)
    val projWithAsset =
      if (proj.assets.any { it.assetId == asset.assetId }) proj
      else proj.copy(assets = proj.assets + asset.copy(durationMs = dur))
    val (updated, clip) =
      AudioTimelineController.addClipToTrack(
        project = projWithAsset,
        trackId = uiState.value.selectedAudioTrackId,
        asset = asset,
        startTimeMs = startMs,
        resolvedDurationMs = dur,
      )
    commitProjectChange(updated, "Attach Audio '${asset.name}'")
    val trackId = updated.audioTracks.firstOrNull { tr -> tr.clips.any { it.clipId == clip.clipId } }?.trackId
    uiState.update {
      it.copy(
        selectedAudioTrackId = trackId,
        selectedAudioClipId = clip.clipId,
        missingAudioAssets = storageRepository.findMissingAudioAssets(updated),
      )
    }
    refreshMissingAssetsAndWaveforms(updated)
  }

  private fun addTrack(name: String?) {
    val proj = uiState.value.project ?: return
    val (updated, track) = AudioTimelineController.addTrack(proj, name)
    commitProjectChange(updated, "Add Audio Track '${track.name}'")
    uiState.update { it.copy(selectedAudioTrackId = track.trackId) }
  }

  private fun deleteTrack(trackId: String) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.deleteTrack(proj, trackId)
    commitProjectChange(updated, "Delete Audio Track")
    uiState.update {
      it.copy(
        selectedAudioTrackId = if (it.selectedAudioTrackId == trackId) updated.audioTracks.firstOrNull()?.trackId else it.selectedAudioTrackId,
        selectedAudioClipId = null,
      )
    }
  }

  private fun renameTrack(trackId: String, newName: String) {
    val proj = uiState.value.project ?: return
    commitProjectChange(AudioTimelineController.renameTrack(proj, trackId, newName), "Rename Audio Track")
  }

  private fun duplicateTrack(trackId: String) {
    val proj = uiState.value.project ?: return
    val (updated, copy) = AudioTimelineController.duplicateTrack(proj, trackId)
    if (copy != null) {
      commitProjectChange(updated, "Duplicate Audio Track '${copy.name}'")
      uiState.update { it.copy(selectedAudioTrackId = copy.trackId) }
    }
  }

  private fun reorderTrack(trackId: String, delta: Int) {
    val proj = uiState.value.project ?: return
    commitProjectChange(AudioTimelineController.reorderTrack(proj, trackId, delta), "Reorder Audio Track")
  }

  fun toggleTrackMute(trackId: String) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.toggleTrackMute(proj, trackId)
    commitProjectChange(updated, "Toggle Audio Mute")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun toggleTrackSolo(trackId: String) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.toggleTrackSolo(proj, trackId)
    commitProjectChange(updated, "Toggle Audio Solo")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun toggleTrackLock(trackId: String) {
    val proj = uiState.value.project ?: return
    commitProjectChange(AudioTimelineController.toggleTrackLock(proj, trackId), "Toggle Audio Track Lock")
  }

  private fun toggleTrackVisibility(trackId: String) {
    val proj = uiState.value.project ?: return
    commitProjectChange(AudioTimelineController.toggleTrackVisibility(proj, trackId), "Toggle Audio Track Visibility")
  }

  fun setTrackVolume(trackId: String, volume: Float) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.setTrackVolume(proj, trackId, volume)
    commitProjectChange(updated, "Adjust Audio Track Volume")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun setTrackPan(trackId: String, pan: Float) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.setTrackPan(proj, trackId, pan)
    commitProjectChange(updated, "Adjust Audio Pan")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun addAssetToTrack(asset: AssetItem, trackId: String?) {
    val proj = uiState.value.project ?: return
    val file = storageRepository.resolveAssetFile(proj.projectId, asset)
    val dur =
      if (asset.durationMs > 0L) asset.durationMs
      else audioDecoder.probeDurationMs(file).coerceAtLeast(1000L)
    val startMs = AudioTimelineController.frameToTimeMs(uiState.value.currentFrame, proj.fps)
    val (updated, clip) = AudioTimelineController.addClipToTrack(proj, trackId, asset, startMs, dur)
    commitProjectChange(updated, "Add Clip '${clip.name}'")
    val resolvedTrackId = updated.audioTracks.firstOrNull { tr -> tr.clips.any { it.clipId == clip.clipId } }?.trackId
    uiState.update { it.copy(selectedAudioTrackId = resolvedTrackId, selectedAudioClipId = clip.clipId) }
    audioPlaybackEngine.preloadProjectAudio(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun selectClip(trackId: String?, clipId: String?) {
    uiState.update {
      it.copy(
        selectedAudioTrackId = trackId ?: it.selectedAudioTrackId,
        selectedAudioClipId = clipId,
      )
    }
  }

  private fun beginClipDrag(label: String) {
    val proj = uiState.value.project ?: return
    groupedAudioGesture.begin(proj, label)
  }

  private fun moveClipPreview(trackId: String, clipId: String, newStartMs: Long) {
    val proj = uiState.value.project ?: return
    if (!groupedAudioGesture.isActive) groupedAudioGesture.begin(proj, "Move Audio Clip")
    val updated = AudioTimelineController.moveClip(proj, trackId, clipId, newStartMs)
    uiState.update { it.copy(project = updated, hasUnsavedChanges = true) }
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun trimClipPreview(
    trackId: String,
    clipId: String,
    newTrimStartMs: Long,
    newDurationMs: Long,
    adjustStartTime: Boolean,
  ) {
    val proj = uiState.value.project ?: return
    if (!groupedAudioGesture.isActive) groupedAudioGesture.begin(proj, "Trim Audio Clip")
    val updated = AudioTimelineController.trimClip(proj, trackId, clipId, newTrimStartMs, newDurationMs, adjustStartTime)
    uiState.update { it.copy(project = updated, hasUnsavedChanges = true) }
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun commitClipDrag() {
    val proj = uiState.value.project ?: return
    val cmd = groupedAudioGesture.finish(proj) ?: return
    executeUndoableCommand(cmd)
    audioPlaybackEngine.updateProjectSnapshot(proj, storageRepository.getProjectAssetsDir(proj.projectId))
  }

  private fun splitClipAtPlayhead(trackId: String, clipId: String) {
    val st = uiState.value
    val proj = st.project ?: return
    val splitMs =
      audioPlaybackEngine.state.value.positionMs.takeIf { it > 0L }
        ?: AudioTimelineController.frameToTimeMs(st.currentFrame, proj.fps)
    val (updated, newClip) = AudioTimelineController.splitClipAtTime(proj, trackId, clipId, splitMs)
    if (newClip != null) {
      commitProjectChange(updated, "Split Audio Clip")
      uiState.update { it.copy(selectedAudioClipId = newClip.clipId) }
    } else {
      uiState.update { it.copy(statusBanner = "Move playhead inside the clip to split it.") }
    }
  }

  private fun mergeWithNextClip(trackId: String, clipId: String) {
    val proj = uiState.value.project ?: return
    val track = proj.audioTracks.firstOrNull { it.trackId == trackId } ?: return
    val ordered = track.clips.sortedBy { it.startTimeMs }
    val idx = ordered.indexOfFirst { it.clipId == clipId }
    val next = ordered.getOrNull(idx + 1)
    if (next == null) {
      uiState.update { it.copy(statusBanner = "No adjacent clip from the same audio asset to merge.") }
      return
    }
    if (ordered[idx].assetId != next.assetId) {
      uiState.update { it.copy(statusBanner = "Merge requires adjacent clips from the same audio asset.") }
      return
    }
    val updated = AudioTimelineController.mergeClips(proj, trackId, clipId, next.clipId)
    commitProjectChange(updated, "Merge Audio Clips")
  }

  private fun copyClip(clip: AudioClip) {
    uiState.update { it.copy(copiedAudioClip = clip, statusBanner = "Copied clip '${clip.name}'") }
  }

  private fun pasteClip(targetTrackId: String) {
    val st = uiState.value
    val proj = st.project ?: return
    val copied = st.copiedAudioClip ?: return
    val atMs = AudioTimelineController.frameToTimeMs(st.currentFrame, proj.fps)
    val (updated, pasted) = AudioTimelineController.pasteClip(proj, targetTrackId, copied, atMs)
    if (pasted != null) {
      commitProjectChange(updated, "Paste Audio Clip '${pasted.name}'")
      uiState.update { it.copy(selectedAudioTrackId = targetTrackId, selectedAudioClipId = pasted.clipId) }
    }
  }

  private fun deleteClip(trackId: String, clipId: String) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.deleteClip(proj, trackId, clipId)
    commitProjectChange(updated, "Delete Audio Clip")
    uiState.update {
      it.copy(selectedAudioClipId = if (it.selectedAudioClipId == clipId) null else it.selectedAudioClipId)
    }
  }

  private fun updateClipProperties(trackId: String, clipId: String, transform: (AudioClip) -> AudioClip) {
    val proj = uiState.value.project ?: return
    val updated = AudioTimelineController.updateClipProperties(proj, trackId, clipId, transform)
    commitProjectChange(updated, "Update Audio Clip")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun setMasterVolume(volume: Float) {
    val proj = uiState.value.project ?: return
    val updated = proj.copy(audioMixer = proj.audioMixer.copy(masterVolume = volume.coerceIn(0f, 1.5f)))
    commitProjectChange(updated, "Master Volume")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun toggleMasterMute() {
    val proj = uiState.value.project ?: return
    val updated = proj.copy(audioMixer = proj.audioMixer.copy(masterMuted = !proj.audioMixer.masterMuted))
    commitProjectChange(updated, "Master Mute")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun toggleLimiter() {
    val proj = uiState.value.project ?: return
    val updated = proj.copy(audioMixer = proj.audioMixer.copy(limiterEnabled = !proj.audioMixer.limiterEnabled))
    commitProjectChange(updated, "Toggle Anti-Clip Limiter")
    audioPlaybackEngine.updateProjectSnapshot(updated, storageRepository.getProjectAssetsDir(updated.projectId))
  }

  private fun startRecording() {
    voiceRecordingController.startRecording()
  }

  private fun stopRecording() {
    voiceRecordingController.stopRecording()
  }

  private fun previewRecordedAudio() {
    val buf = voiceRecordingController.state.value.lastSavedBuffer ?: return
    scope.launch {
      audioPlaybackEngine.previewBuffer(buf)
    }
  }

  private fun saveRecordedTake(name: String) {
    val proj = uiState.value.project ?: return
    val assetsDir = storageRepository.getProjectAssetsDir(proj.projectId)
    scope.launch {
      val saved = voiceRecordingController.saveTakeToAssets(assetsDir, name)
      if (saved == null) {
        uiState.update { it.copy(statusBanner = "No recorded audio buffer to save.") }
        return@launch
      }
      val cache = WaveformEngine.extractPeaks(saved.buffer, saved.asset.assetId)
      val cur = uiState.value.project ?: return@launch
      val updated =
        cur.copy(
          assets = cur.assets + saved.asset,
          voiceRecordings = cur.voiceRecordings + saved.meta,
          waveformCaches = cur.waveformCaches + cache,
        )
      commitProjectChange(updated, "Save Voice Take '${saved.meta.name}'")
      uiState.update { it.copy(statusBanner = "Saved '${saved.meta.name}' (${saved.meta.durationMs}ms WAV)") }
      audioPlaybackEngine.preloadProjectAudio(updated, assetsDir)
    }
  }

  private fun renameVoiceRecording(recordingId: String, newName: String) {
    val proj = uiState.value.project ?: return
    val clean = newName.trim()
    if (clean.isEmpty()) return
    val target = proj.voiceRecordings.firstOrNull { it.recordingId == recordingId } ?: return
    val updated =
      proj.copy(
        voiceRecordings = proj.voiceRecordings.map { if (it.recordingId == recordingId) it.copy(name = clean) else it },
        assets = proj.assets.map { if (it.assetId == target.assetId) it.copy(name = "$clean.wav") else it },
      )
    commitProjectChange(updated, "Rename Voice Take '$clean'")
  }

  private fun deleteVoiceRecording(recordingId: String) {
    val proj = uiState.value.project ?: return
    val target = proj.voiceRecordings.firstOrNull { it.recordingId == recordingId } ?: return
    val updated =
      proj.copy(
        voiceRecordings = proj.voiceRecordings.filterNot { it.recordingId == recordingId },
      )
    commitProjectChange(updated, "Delete Voice Take '${target.name}'")
  }

  private fun addVoiceRecordingToTimeline(recordingId: String) {
    val proj = uiState.value.project ?: return
    val rec = proj.voiceRecordings.firstOrNull { it.recordingId == recordingId } ?: return
    val asset = proj.assets.firstOrNull { it.assetId == rec.assetId } ?: return
    addAssetToTrack(asset, uiState.value.selectedAudioTrackId)
  }

  private fun downloadSpeechModel(modelId: String) {
    scope.launch {
      val result = speechModelManager.downloadAndInstallModel(modelId)
      uiState.update { it.copy(statusBanner = result.statusMessage) }
    }
  }

  private fun deleteSpeechModel(modelId: String) {
    val result = speechModelManager.deleteModel(modelId)
    if (result != null) {
      uiState.update { it.copy(statusBanner = "Removed offline model '${result.spec.displayName}'.") }
    }
  }

  private fun verifySpeechModel(modelId: String) {
    val states = speechModelManager.refreshStates()
    val target = states.firstOrNull { it.spec.modelId == modelId }
    if (target != null) {
      uiState.update { it.copy(statusBanner = target.statusMessage) }
    }
  }

  private fun setOnlineSpeechBackendUrl(url: String) {
    val trimmed = url.trim()
    speechBackendConfig = speechBackendConfig.copy(baseUrl = trimmed)
    uiState.update {
      it.copy(
        onlineBackendUrl = trimmed,
        statusBanner =
          if (trimmed.isEmpty()) "Cleared custom online speech URL."
          else "Configured online speech endpoint.",
      )
    }
  }

  private fun runSpeechAnalysis(
    assetId: String,
    clipId: String?,
    mode: SpeechAnalysisMode,
    languageCode: String,
    offlineEngineMode: OfflineSpeechEngineMode,
    scriptHint: String,
    autoGenerateLipSync: Boolean,
  ) {
    val proj = uiState.value.project ?: return
    val asset = proj.assets.firstOrNull { it.assetId == assetId }
    if (asset == null) {
      uiState.update { it.copy(statusBanner = "Select an audio asset to analyze.") }
      return
    }
    speechAnalysisJob?.cancel()
    uiState.update { it.copy(isAnalyzingSpeech = true) }
    speechAnalysisJob =
      scope.launch {
        val file = storageRepository.resolveAssetFile(proj.projectId, asset)
        val decoded = audioDecoder.decodeFile(file)
        val request =
          SpeechAnalysisRequest(
            assetId = assetId,
            clipId = clipId,
            buffer = decoded.buffer,
            languageCode = languageCode,
            userScriptHint = scriptHint,
            offlineEngineMode = offlineEngineMode,
          )
        val result =
          if (mode == SpeechAnalysisMode.ONLINE) onlineSpeechAnalyzer.analyze(request)
          else offlineSpeechAnalyzer.analyze(request)

        val cur = uiState.value.project
        if (cur != null) {
          val filtered =
            cur.speechAnalyses.filterNot {
              it.assetId == assetId && it.clipId == clipId && it.mode == mode
            }
          val updated = cur.copy(speechAnalyses = filtered + result)
          commitProjectChange(updated, "Analyze Speech (${mode.label} • $languageCode)")

          if (autoGenerateLipSync && (result.phonemes.isNotEmpty() || result.words.isNotEmpty())) {
            val targetTrackId =
              uiState.value.selectedLipSyncTrackId
                ?: updated.lipSyncTracks.firstOrNull()?.lipSyncTrackId
                ?: run {
                  addLipSyncCharacter("Character 1", updated.activeScene?.rigs?.firstOrNull()?.rigId)
                  uiState.value.selectedLipSyncTrackId ?: uiState.value.project?.lipSyncTracks?.firstOrNull()?.lipSyncTrackId
                }
            if (targetTrackId != null) {
              generateLipSyncFromAnalysis(targetTrackId, result.analysisId)
            }
          }
        }
        uiState.update {
          it.copy(
            isAnalyzingSpeech = false,
            statusBanner = result.statusMessage,
          )
        }
      }
  }

  private fun alignUserTranscript(analysisId: String, script: String) {
    val proj = uiState.value.project ?: return
    val existing = proj.speechAnalyses.firstOrNull { it.analysisId == analysisId } ?: return
    val cleanScript = script.trim()
    if (cleanScript.isEmpty()) return
    val durationMs =
      proj.assets.firstOrNull { it.assetId == existing.assetId }?.durationMs?.coerceAtLeast(300L)
        ?: existing.segments.maxOfOrNull { it.endMs }
        ?: 1500L
    val (words, phonemes) =
      PhonemeVisemeMapper.alignTranscriptToSegments(
        transcript = cleanScript,
        segments = existing.segments,
        fallbackDurationMs = durationMs,
      )
    val updatedResult =
      existing.copy(
        status = SpeechAnalysisStatus.SUCCESS,
        statusMessage = "Aligned ${words.size} words & ${phonemes.size} phonemes to detected audio segments.",
        transcript = cleanScript,
        words = words,
        phonemes = phonemes,
        analyzedAtMillis = System.currentTimeMillis(),
      )
    val updated =
      proj.copy(
        speechAnalyses = proj.speechAnalyses.map { if (it.analysisId == analysisId) updatedResult else it },
      )
    commitProjectChange(updated, "Align Script to Speech")
  }

  private fun updatePhonemeToken(analysisId: String, phonemeId: String, newPhoneme: String) {
    val proj = uiState.value.project ?: return
    val norm = PhonemeVisemeMapper.normalizePhonemeToken(newPhoneme)
    if (norm.isEmpty()) return
    val updated =
      proj.copy(
        speechAnalyses =
          proj.speechAnalyses.map { res ->
            if (res.analysisId != analysisId) res
            else res.copy(phonemes = res.phonemes.map { if (it.phonemeId == phonemeId) it.copy(phoneme = norm) else it })
          },
      )
    commitProjectChange(updated, "Edit Phoneme '$norm'")
  }

  private fun addLipSyncCharacter(name: String, rigId: String?) {
    val proj = uiState.value.project ?: return
    val cleanName = name.trim().ifBlank { "Character ${proj.lipSyncTracks.size + 1}" }
    val rig = rigId?.let { id -> proj.activeScene?.rigs?.firstOrNull { it.rigId == id } }
    val charId = rig?.rigId ?: IdGenerator.newId("char")
    val existingLib = proj.mouthLibraries.firstOrNull { it.characterId == charId }
    val library = existingLib ?: MouthShapeLibraryEngine.createDefaultLibrary(charId, cleanName)
    val updatedLibraries =
      if (existingLib == null) proj.mouthLibraries + library else proj.mouthLibraries

    // Anchor mouth near head bone if bound to a Phase 6 rig, otherwise near stage center
    val evalRig =
      if (rig != null && proj.activeScene != null) {
        FrameEvaluator.evaluateSceneRigsAtFrame(proj.activeScene!!, uiState.value.currentFrame)
          .firstOrNull { it.rig.rigId == rig.rigId }
      } else null
    val headWt =
      evalRig?.rig?.bones?.firstOrNull {
        it.partRole == BonePartRole.HEAD || it.name.contains("head", ignoreCase = true)
      }?.let { evalRig.worldTransforms[it.boneId] }
    val anchorX = headWt?.let { (it.headX + it.tailX) * 0.5f } ?: (proj.canvasWidth * 0.5f)
    val anchorY = headWt?.let { (it.headY + it.tailY) * 0.5f + it.length * 0.12f } ?: (proj.canvasHeight * 0.45f)

    val linkedClip =
      uiState.value.selectedAudioClipId?.let { cid -> AudioTimelineController.findClip(proj, cid) }
        ?: proj.audioTracks.firstOrNull()?.let { tr -> tr.clips.firstOrNull()?.let { tr to it } }
    val track =
      CharacterLipSyncTrack(
        lipSyncTrackId = IdGenerator.newId("lsync"),
        characterId = charId,
        characterName = cleanName,
        rigId = rig?.rigId,
        targetLayerId = uiState.value.activeLayerId,
        anchorX = anchorX,
        anchorY = anchorY,
        audioTrackId = linkedClip?.first?.trackId,
        audioClipId = linkedClip?.second?.clipId,
        mouthLibraryId = library.libraryId,
      )
    val existingFacial =
      proj.facialTracks.firstOrNull {
        it.characterId == charId || (rig != null && it.rigId == rig.rigId)
      }
    val updatedFacialTracks =
      if (existingFacial == null && rig != null) {
        proj.facialTracks +
          CharacterFacialTrack(
            facialTrackId = IdGenerator.newId("ftrk"),
            characterId = charId,
            rigId = rig.rigId,
          )
      } else {
        proj.facialTracks
      }

    val updated =
      proj.copy(
        mouthLibraries = updatedLibraries,
        lipSyncTracks = proj.lipSyncTracks + track,
        facialTracks = updatedFacialTracks,
      )
    commitProjectChange(updated, "Add Lip Sync Character '$cleanName'")
    uiState.update { it.copy(selectedLipSyncTrackId = track.lipSyncTrackId) }
  }

  private fun selectLipSyncTrack(trackId: String) {
    uiState.update { it.copy(selectedLipSyncTrackId = trackId) }
  }

  private fun deleteLipSyncCharacter(trackId: String) {
    val proj = uiState.value.project ?: return
    val updated = proj.copy(lipSyncTracks = proj.lipSyncTracks.filterNot { it.lipSyncTrackId == trackId })
    commitProjectChange(updated, "Remove Lip Sync Track")
    uiState.update {
      it.copy(
        selectedLipSyncTrackId =
          if (it.selectedLipSyncTrackId == trackId) updated.lipSyncTracks.firstOrNull()?.lipSyncTrackId
          else it.selectedLipSyncTrackId,
      )
    }
  }

  private fun updateLipSyncTrackMeta(
    trackId: String,
    transform: (CharacterLipSyncTrack) -> CharacterLipSyncTrack,
  ) {
    val proj = uiState.value.project ?: return
    val updated =
      proj.copy(
        lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) transform(it) else it },
      )
    commitProjectChange(updated, "Update Lip Sync Settings")
  }

  private fun generateLipSyncFromAnalysis(trackId: String, analysisId: String) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    val analysis = proj.speechAnalyses.firstOrNull { it.analysisId == analysisId } ?: return
    val linkedClip = track.audioClipId?.let { AudioTimelineController.findClip(proj, it)?.second }
    val keys =
      LipSyncEngine.generateKeyframesFromSpeech(
        analysis = analysis,
        mappingConfig = proj.phonemeVisemeConfig,
        clipStartTimeMs = linkedClip?.startTimeMs ?: 0L,
        clipTrimStartMs = linkedClip?.trimStartMs ?: 0L,
        clipDurationMs = linkedClip?.durationMs ?: Long.MAX_VALUE,
        defaultSmoothing = track.transitionSmoothing,
      )
    if (keys.isEmpty()) {
      uiState.update {
        it.copy(statusBanner = "No words/phonemes found in analysis yet. Align a dialogue script or use VAD Energy Sync.")
      }
      return
    }
    val startMs = linkedClip?.startTimeMs ?: 0L
    val endMs = linkedClip?.endTimeMs ?: Long.MAX_VALUE
    val nextTrack =
      LipSyncEngine.regenerateRangePreservingManual(
        track = track.copy(lastSpeechAnalysisId = analysisId, isAutoSync = true),
        rangeStartMs = startMs,
        rangeEndMs = endMs,
        newlyGenerated = keys,
        preserveManualOverrides = true,
      )
    val updated =
      proj.copy(lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) nextTrack else it })
    commitProjectChange(updated, "Generate Lip Sync (${keys.size} keys)")
  }

  private fun generateAcousticVadLipSync(trackId: String, analysisId: String) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    val analysis = proj.speechAnalyses.firstOrNull { it.analysisId == analysisId } ?: return
    val linkedClip = track.audioClipId?.let { AudioTimelineController.findClip(proj, it)?.second }
    val keys =
      LipSyncEngine.generateAcousticCadenceFromVad(
        segments = analysis.segments,
        clipStartTimeMs = linkedClip?.startTimeMs ?: 0L,
        clipTrimStartMs = linkedClip?.trimStartMs ?: 0L,
        clipDurationMs = linkedClip?.durationMs ?: Long.MAX_VALUE,
        defaultSmoothing = track.transitionSmoothing,
      )
    val startMs = linkedClip?.startTimeMs ?: 0L
    val endMs = linkedClip?.endTimeMs ?: Long.MAX_VALUE
    val nextTrack =
      LipSyncEngine.regenerateRangePreservingManual(
        track = track.copy(lastSpeechAnalysisId = analysisId),
        rangeStartMs = startMs,
        rangeEndMs = endMs,
        newlyGenerated = keys,
        preserveManualOverrides = true,
      )
    val updated =
      proj.copy(lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) nextTrack else it })
    commitProjectChange(updated, "Generate Acoustic VAD Lip Sync (${keys.size} keys)")
  }

  private fun regenerateLipSyncRange(trackId: String, analysisId: String, startMs: Long, endMs: Long) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    val analysis = proj.speechAnalyses.firstOrNull { it.analysisId == analysisId } ?: return
    val linkedClip = track.audioClipId?.let { AudioTimelineController.findClip(proj, it)?.second }
    val keys =
      if (analysis.phonemes.isNotEmpty() || analysis.words.isNotEmpty()) {
        LipSyncEngine.generateKeyframesFromSpeech(
          analysis = analysis,
          mappingConfig = proj.phonemeVisemeConfig,
          clipStartTimeMs = linkedClip?.startTimeMs ?: 0L,
          clipTrimStartMs = linkedClip?.trimStartMs ?: 0L,
          clipDurationMs = linkedClip?.durationMs ?: Long.MAX_VALUE,
          defaultSmoothing = track.transitionSmoothing,
        )
      } else {
        LipSyncEngine.generateAcousticCadenceFromVad(
          segments = analysis.segments,
          clipStartTimeMs = linkedClip?.startTimeMs ?: 0L,
          clipTrimStartMs = linkedClip?.trimStartMs ?: 0L,
          clipDurationMs = linkedClip?.durationMs ?: Long.MAX_VALUE,
          defaultSmoothing = track.transitionSmoothing,
        )
      }
    val nextTrack =
      LipSyncEngine.regenerateRangePreservingManual(
        track = track,
        rangeStartMs = startMs,
        rangeEndMs = endMs,
        newlyGenerated = keys,
        preserveManualOverrides = true,
      )
    val updated =
      proj.copy(lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) nextTrack else it })
    commitProjectChange(updated, "Regenerate Lip Sync Range")
  }

  private fun setManualVisemeAtTime(trackId: String, timeMs: Long, viseme: Viseme) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    val nextTrack = LipSyncEngine.upsertManualKeyframe(track, timeMs, viseme)
    val updated =
      proj.copy(lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) nextTrack else it })
    commitProjectChange(updated, "Set Viseme ${viseme.code}")
  }

  private fun deleteLipSyncKeyframe(trackId: String, keyframeId: String) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    val nextTrack = LipSyncEngine.deleteKeyframe(track, keyframeId)
    val updated =
      proj.copy(lipSyncTracks = proj.lipSyncTracks.map { if (it.lipSyncTrackId == trackId) nextTrack else it })
    commitProjectChange(updated, "Delete Lip Sync Keyframe")
  }

  private fun copyLipSyncTrack(trackId: String) {
    val proj = uiState.value.project ?: return
    val track = proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == trackId } ?: return
    uiState.update { it.copy(copiedLipSyncTrack = track, statusBanner = "Copied lip sync keys from '${track.characterName}'") }
  }

  private fun pasteLipSyncTrack(targetTrackId: String) {
    val st = uiState.value
    val proj = st.project ?: return
    val copied = st.copiedLipSyncTrack ?: return
    val updated =
      proj.copy(
        lipSyncTracks =
          proj.lipSyncTracks.map { tr ->
            if (tr.lipSyncTrackId != targetTrackId) tr
            else {
              tr.copy(
                keyframes = copied.keyframes.map { it.copy(keyframeId = IdGenerator.newId("lskf")) },
                timingOffsetMs = copied.timingOffsetMs,
                transitionSmoothing = copied.transitionSmoothing,
                globalIntensity = copied.globalIntensity,
              )
            }
          },
      )
    commitProjectChange(updated, "Paste Lip Sync Track")
  }

  private fun resetLipSyncTrack(trackId: String) {
    val proj = uiState.value.project ?: return
    val updated =
      proj.copy(
        lipSyncTracks =
          proj.lipSyncTracks.map {
            if (it.lipSyncTrackId == trackId) {
              it.copy(keyframes = emptyList(), timingOffsetMs = 0L, transitionSmoothing = 0.3f, globalIntensity = 1f)
            } else it
          },
      )
    commitProjectChange(updated, "Reset Lip Sync Track")
  }

  private fun updatePhonemeVisemeRule(phoneme: String, viseme: Viseme) {
    val proj = uiState.value.project ?: return
    val updated =
      proj.copy(
        phonemeVisemeConfig = PhonemeVisemeMapper.withRuleOverride(proj.phonemeVisemeConfig, phoneme, viseme),
      )
    commitProjectChange(updated, "Map Phoneme $phoneme -> ${viseme.code}")
  }

  private fun resetPhonemeVisemeRules() {
    val proj = uiState.value.project ?: return
    commitProjectChange(
      proj.copy(phonemeVisemeConfig = PhonemeVisemeMapper.resetToDefaults()),
      "Reset Phoneme-Viseme Mapping",
    )
  }

  private fun ensureMouthLibrary(proj: AnimationProject, libraryId: String): Pair<AnimationProject, CharacterMouthLibrary> {
    val existing = proj.mouthLibraries.firstOrNull { it.libraryId == libraryId }
    if (existing != null) return proj to existing
    val charId =
      uiState.value.selectedLipSyncTrackId?.let { id ->
        proj.lipSyncTracks.firstOrNull { it.lipSyncTrackId == id }?.characterId
      } ?: "char_default"
    val charName =
      proj.lipSyncTracks.firstOrNull { it.characterId == charId }?.characterName ?: "Character 1"
    val created = MouthShapeLibraryEngine.createDefaultLibrary(charId, charName).copy(libraryId = libraryId)
    return proj.copy(mouthLibraries = proj.mouthLibraries + created) to created
  }

  private fun assignSymbolToViseme(libraryId: String, viseme: Viseme, symbolId: String) {
    val proj = uiState.value.project ?: return
    val (withLib, lib) = ensureMouthLibrary(proj, libraryId)
    val symbolName = withLib.symbols.firstOrNull { it.symbolId == symbolId }?.symbolName
    val nextLib = MouthShapeLibraryEngine.assignSymbolToViseme(lib, viseme, symbolId, symbolName)
    val updated =
      withLib.copy(mouthLibraries = withLib.mouthLibraries.map { if (it.libraryId == libraryId) nextLib else it })
    commitProjectChange(updated, "Assign Symbol to ${viseme.code}")
  }

  private fun resetVisemeToDefault(libraryId: String, viseme: Viseme) {
    val proj = uiState.value.project ?: return
    val (withLib, lib) = ensureMouthLibrary(proj, libraryId)
    val nextLib = MouthShapeLibraryEngine.resetVisemeToDefault(lib, viseme)
    val updated =
      withLib.copy(mouthLibraries = withLib.mouthLibraries.map { if (it.libraryId == libraryId) nextLib else it })
    commitProjectChange(updated, "Reset ${viseme.code} Mouth Shape")
  }

  private fun convertVisemeToSymbol(libraryId: String, viseme: Viseme) {
    val proj = uiState.value.project ?: return
    val (withLib, lib) = ensureMouthLibrary(proj, libraryId)
    val (symbol, nextLib) = MouthShapeLibraryEngine.convertVisemeToSymbol(lib, viseme)
    val updated =
      withLib.copy(
        symbols = withLib.symbols + symbol,
        mouthLibraries = withLib.mouthLibraries.map { if (it.libraryId == libraryId) nextLib else it },
      )
    commitProjectChange(updated, "Convert ${viseme.code} to Symbol '${symbol.symbolName}'")
  }

  private fun updateMouthLibraryStyle(libraryId: String, transform: (CharacterMouthLibrary) -> CharacterMouthLibrary) {
    val proj = uiState.value.project ?: return
    val (withLib, lib) = ensureMouthLibrary(proj, libraryId)
    val nextLib = transform(lib)
    val updated =
      withLib.copy(mouthLibraries = withLib.mouthLibraries.map { if (it.libraryId == libraryId) nextLib else it })
    commitProjectChange(updated, "Update Mouth Style")
  }

  private fun ensureFacialTrack(
    proj: AnimationProject,
    characterId: String,
    rigId: String?,
  ): Pair<AnimationProject, CharacterFacialTrack> {
    val existing =
      proj.facialTracks.firstOrNull {
        it.characterId == characterId || (rigId != null && it.rigId == rigId)
      }
    if (existing != null) return proj to existing
    val created =
      CharacterFacialTrack(
        facialTrackId = IdGenerator.newId("ftrk"),
        characterId = characterId,
        rigId = rigId,
      )
    return proj.copy(facialTracks = proj.facialTracks + created) to created
  }

  private fun upsertFacialKeyframe(
    characterId: String,
    rigId: String?,
    frameNumber: Int,
    transform: (FacialKeyframe) -> FacialKeyframe,
  ) {
    val proj = uiState.value.project ?: return
    val (withTrack, track) = ensureFacialTrack(proj, characterId, rigId)
    val nextTrack = FacialAnimationEngine.upsertKeyframe(track, frameNumber, transform)
    val updated =
      withTrack.copy(
        facialTracks = withTrack.facialTracks.map { if (it.facialTrackId == nextTrack.facialTrackId) nextTrack else it },
      )
    commitProjectChange(updated, "Update Facial Keyframe F$frameNumber")
  }

  private fun deleteFacialKeyframe(characterId: String, frameNumber: Int) {
    val proj = uiState.value.project ?: return
    val updated =
      proj.copy(
        facialTracks =
          proj.facialTracks.map { tr ->
            if (tr.characterId == characterId) FacialAnimationEngine.deleteKeyframe(tr, frameNumber) else tr
          },
      )
    commitProjectChange(updated, "Delete Facial Keyframe F$frameNumber")
  }

  private fun setFacialAutoJaw(characterId: String, rigId: String?, enabled: Boolean, sensitivity: Float) {
    val proj = uiState.value.project ?: return
    val (withTrack, track) = ensureFacialTrack(proj, characterId, rigId)
    val nextTrack = track.copy(autoJawFromLipSync = enabled, jawSensitivity = sensitivity.coerceIn(0f, 1.5f))
    val updated =
      withTrack.copy(
        facialTracks = withTrack.facialTracks.map { if (it.facialTrackId == nextTrack.facialTrackId) nextTrack else it },
      )
    commitProjectChange(updated, "Update Facial Auto-Jaw")
  }

  private fun applyFacialExpressionPreset(
    characterId: String,
    rigId: String?,
    frameNumber: Int,
    preset: FacialExpressionPreset,
  ) {
    upsertFacialKeyframe(characterId, rigId, frameNumber) { kf ->
      FacialAnimationEngine.applyExpressionPreset(kf, preset)
    }
  }

  fun dispose() {
    speechAnalysisJob?.cancel()
    audioPlaybackEngine.dispose()
    voiceRecordingController.dispose()
  }
}
