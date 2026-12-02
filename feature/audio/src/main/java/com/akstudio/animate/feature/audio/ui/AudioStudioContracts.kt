package com.akstudio.animate.feature.audio.ui

import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AudioClip
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.FacialExpressionPreset
import com.akstudio.animate.core.model.FacialKeyframe
import com.akstudio.animate.core.model.OfflineSpeechEngineMode
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.Viseme

enum class AudioStudioSubTab(val label: String) {
  TIMELINE("Tracks"),
  MIXER("Mixer"),
  RECORDER("Record"),
  SPEECH_LIP_SYNC("Lip Sync"),
  MOUTHS_FACIAL("Mouths & Face"),
}

data class AudioStudioCallbacks(
  val onPlayAudio: () -> Unit = {},
  val onPauseAudio: () -> Unit = {},
  val onStopAudio: () -> Unit = {},
  val onScrubAudioMs: (Long) -> Unit = {},
  val onImportAudioFile: () -> Unit = {},
  // Track operations
  val onAddTrack: (String?) -> Unit = {},
  val onDeleteTrack: (String) -> Unit = {},
  val onRenameTrack: (String, String) -> Unit = { _, _ -> },
  val onDuplicateTrack: (String) -> Unit = {},
  val onReorderTrack: (String, Int) -> Unit = { _, _ -> },
  val onToggleTrackMute: (String) -> Unit = {},
  val onToggleTrackSolo: (String) -> Unit = {},
  val onToggleTrackLock: (String) -> Unit = {},
  val onToggleTrackVisibility: (String) -> Unit = {},
  val onSetTrackVolume: (String, Float) -> Unit = { _, _ -> },
  val onSetTrackPan: (String, Float) -> Unit = { _, _ -> },
  // Clip operations
  val onAddAssetToTrack: (AssetItem, String?) -> Unit = { _, _ -> },
  val onSelectClip: (String?, String?) -> Unit = { _, _ -> },
  val onBeginClipDrag: (String) -> Unit = {},
  val onMoveClipPreview: (String, String, Long) -> Unit = { _, _, _ -> },
  val onTrimClipPreview: (String, String, Long, Long, Boolean) -> Unit = { _, _, _, _, _ -> },
  val onCommitClipDrag: () -> Unit = {},
  val onSplitClipAtPlayhead: (String, String) -> Unit = { _, _ -> },
  val onMergeWithNextClip: (String, String) -> Unit = { _, _ -> },
  val onCopyClip: (AudioClip) -> Unit = {},
  val onPasteClip: (String) -> Unit = {},
  val onDeleteClip: (String, String) -> Unit = { _, _ -> },
  val onUpdateClipProperties: (String, String, (AudioClip) -> AudioClip) -> Unit = { _, _, _ -> },
  // Mixer operations
  val onSetMasterVolume: (Float) -> Unit = {},
  val onToggleMasterMute: () -> Unit = {},
  val onToggleLimiter: () -> Unit = {},
  // Voice recorder
  val onStartRecording: () -> Unit = {},
  val onPauseRecording: () -> Unit = {},
  val onResumeRecording: () -> Unit = {},
  val onStopRecording: () -> Unit = {},
  val onPreviewRecordedAudio: () -> Unit = {},
  val onSaveRecordedTake: (String) -> Unit = {},
  val onRenameVoiceRecording: (String, String) -> Unit = { _, _ -> },
  val onDeleteVoiceRecording: (String) -> Unit = {},
  val onAddVoiceRecordingToTimeline: (String) -> Unit = {},
  // Speech & Lip sync
  val onRunSpeechAnalysis: (
    assetId: String,
    clipId: String?,
    mode: SpeechAnalysisMode,
    languageCode: String,
    offlineEngineMode: OfflineSpeechEngineMode,
    scriptHint: String,
    autoGenerateLipSync: Boolean,
  ) -> Unit = { _, _, _, _, _, _, _ -> },
  val onDownloadSpeechModel: (modelId: String) -> Unit = {},
  val onDeleteSpeechModel: (modelId: String) -> Unit = {},
  val onVerifySpeechModel: (modelId: String) -> Unit = {},
  val onSetOnlineSpeechBackendUrl: (url: String) -> Unit = {},
  val onAlignUserTranscript: (analysisId: String, script: String) -> Unit = { _, _ -> },
  val onUpdatePhonemeToken: (analysisId: String, phonemeId: String, newPhoneme: String) -> Unit = { _, _, _ -> },
  val onAddLipSyncCharacter: (name: String, rigId: String?) -> Unit = { _, _ -> },
  val onSelectLipSyncTrack: (String) -> Unit = {},
  val onDeleteLipSyncCharacter: (String) -> Unit = {},
  val onUpdateLipSyncTrackMeta: (String, (com.akstudio.animate.core.model.CharacterLipSyncTrack) -> com.akstudio.animate.core.model.CharacterLipSyncTrack) -> Unit = { _, _ -> },
  val onGenerateLipSyncFromAnalysis: (trackId: String, analysisId: String) -> Unit = { _, _ -> },
  val onGenerateAcousticVadLipSync: (trackId: String, analysisId: String) -> Unit = { _, _ -> },
  val onRegenerateLipSyncRange: (trackId: String, analysisId: String, startMs: Long, endMs: Long) -> Unit = { _, _, _, _ -> },
  val onSetManualVisemeAtTime: (trackId: String, timeMs: Long, viseme: Viseme) -> Unit = { _, _, _ -> },
  val onDeleteLipSyncKeyframe: (trackId: String, keyframeId: String) -> Unit = { _, _ -> },
  val onCopyLipSyncTrack: (String) -> Unit = {},
  val onPasteLipSyncTrack: (String) -> Unit = {},
  val onResetLipSyncTrack: (String) -> Unit = {},
  val onUpdatePhonemeVisemeRule: (phoneme: String, viseme: Viseme) -> Unit = { _, _ -> },
  val onResetPhonemeVisemeRules: () -> Unit = {},
  // Mouth Library & Facial Rigging
  val onAssignSymbolToViseme: (libraryId: String, viseme: Viseme, symbolId: String) -> Unit = { _, _, _ -> },
  val onResetVisemeToDefault: (libraryId: String, viseme: Viseme) -> Unit = { _, _ -> },
  val onConvertVisemeToSymbol: (libraryId: String, viseme: Viseme) -> Unit = { _, _ -> },
  val onUpdateMouthLibraryStyle: (libraryId: String, (com.akstudio.animate.core.model.CharacterMouthLibrary) -> com.akstudio.animate.core.model.CharacterMouthLibrary) -> Unit = { _, _ -> },
  val onUpsertFacialKeyframe: (characterId: String, rigId: String?, frameNumber: Int, (FacialKeyframe) -> FacialKeyframe) -> Unit = { _, _, _, _ -> },
  val onDeleteFacialKeyframe: (characterId: String, frameNumber: Int) -> Unit = { _, _ -> },
  val onSetFacialAutoJaw: (characterId: String, rigId: String?, enabled: Boolean, sensitivity: Float) -> Unit = { _, _, _, _ -> },
  val onApplyFacialExpressionPreset: (characterId: String, rigId: String?, frameNumber: Int, preset: FacialExpressionPreset) -> Unit = { _, _, _, _ -> },
)

internal fun formatMsShort(ms: Long): String {
  val safe = ms.coerceAtLeast(0L)
  val totalSec = safe / 1000L
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  val tenths = (safe % 1000L) / 100L
  return String.format("%02d:%02d.%d", mins, secs, tenths)
}

internal fun resolveDisplayTrackClips(track: AudioTrack, fps: Int): List<AudioClip> {
  if (track.clips.isNotEmpty()) return track.clips
  if (track.assetId.isBlank()) return emptyList()
  val startMs = (((track.startFrame - 1).coerceAtLeast(0)) * 1000L) / fps.coerceAtLeast(1)
  return listOf(
    AudioClip(
      clipId = "${track.trackId}_legacy",
      name = track.name,
      assetId = track.assetId,
      startTimeMs = startMs,
      durationMs = 2000L,
      sourceDurationMs = 2000L,
    ),
  )
}
