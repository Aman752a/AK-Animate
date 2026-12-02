package com.akstudio.animate.feature.audio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.OfflineSpeechEngineMode
import com.akstudio.animate.core.model.SpeechAnalysisMode
import com.akstudio.animate.core.model.SpeechAnalysisStatus
import com.akstudio.animate.core.model.SpeechModelInstallState
import com.akstudio.animate.core.model.SpeechModelInstallStatus
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.feature.audio.lipsync.LipSyncEngine
import com.akstudio.animate.feature.audio.lipsync.PhonemeVisemeMapper
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeechAndLipSyncPanel(
  project: AnimationProject,
  playheadMs: Long,
  selectedClipId: String?,
  selectedLipSyncTrackId: String?,
  hasCopiedLipSync: Boolean,
  isAnalyzingSpeech: Boolean,
  callbacks: AudioStudioCallbacks,
  modifier: Modifier = Modifier,
  speechModels: List<SpeechModelInstallState> = emptyList(),
  onlineBackendUrl: String = "",
  onlineBackendHasKey: Boolean = false,
) {
  var speechMode by remember { mutableStateOf(SpeechAnalysisMode.OFFLINE) }
  var languageCode by remember { mutableStateOf("en-US") }
  var offlineEngineMode by remember { mutableStateOf(OfflineSpeechEngineMode.ACOUSTIC_FORMANT) }
  var scriptInput by remember { mutableStateOf("") }
  var endpointUrlInput by remember(onlineBackendUrl) { mutableStateOf(onlineBackendUrl) }
  var showModelManager by remember { mutableStateOf(false) }
  var selectedAssetId by remember(project.assets) {
    mutableStateOf(
      project.assets.firstOrNull { it.assetType == AssetType.AUDIO }?.assetId.orEmpty(),
    )
  }
  var showMappingEditor by remember { mutableStateOf(false) }
  var customRulePhoneme by remember { mutableStateOf("AA") }
  var showRigBindMenu by remember { mutableStateOf(false) }
  var showClipBindMenu by remember { mutableStateOf(false) }

  val audioAssets = remember(project.assets) { project.assets.filter { it.assetType == AssetType.AUDIO } }
  val activeAnalysis =
    remember(project.speechAnalyses, selectedAssetId, selectedClipId) {
      project.speechAnalyses.lastOrNull {
        (selectedClipId != null && it.clipId == selectedClipId) || it.assetId == selectedAssetId
      } ?: project.speechAnalyses.lastOrNull()
    }

  val activeLipTrack =
    remember(project.lipSyncTracks, selectedLipSyncTrackId) {
      project.lipSyncTracks.firstOrNull { it.lipSyncTrackId == selectedLipSyncTrackId }
        ?: project.lipSyncTracks.firstOrNull()
    }
  val activeRigList = project.activeScene?.rigs.orEmpty()

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Speech Analysis Section
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().testTag("speech_analysis_card"),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Speech & Phoneme Analysis", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SpeechAnalysisMode.entries.forEach { mode ->
              FilterChip(
                selected = speechMode == mode,
                onClick = { speechMode = mode },
                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("speech_mode_${mode.name.lowercase()}"),
              )
            }
          }
        }

        // Language selection (English & Hindi)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Language:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
          FilterChip(
            selected = languageCode == "en-US",
            onClick = { languageCode = "en-US" },
            label = { Text("English (en-US)", style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("speech_lang_en_us"),
          )
          FilterChip(
            selected = languageCode == "hi-IN",
            onClick = { languageCode = "hi-IN" },
            label = { Text("Hindi (hi-IN)", style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("speech_lang_hi_in"),
          )
        }

        if (speechMode == SpeechAnalysisMode.OFFLINE) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OfflineSpeechEngineMode.entries.forEach { eng ->
              FilterChip(
                selected = offlineEngineMode == eng,
                onClick = { offlineEngineMode = eng },
                label = { Text(eng.label, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("offline_engine_${eng.name.lowercase()}"),
              )
            }
            if (speechModels.isNotEmpty()) {
              FilterChip(
                selected = showModelManager,
                onClick = { showModelManager = !showModelManager },
                label = { Text(if (showModelManager) "Hide Models" else "Models (${speechModels.count { it.status == SpeechModelInstallStatus.INSTALLED }})", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("toggle_model_manager_chip"),
              )
            }
          }

          if (showModelManager && speechModels.isNotEmpty()) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceContainer,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth().testTag("offline_model_manager_card"),
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Offline Vosk Models (Apache 2.0)",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                )
                speechModels.forEach { modelState ->
                  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "${modelState.spec.displayName} • v${modelState.spec.version}",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                          text = modelState.statusMessage.ifBlank { modelState.status.label },
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val isBusy =
                          modelState.status == SpeechModelInstallStatus.DOWNLOADING ||
                            modelState.status == SpeechModelInstallStatus.VERIFYING
                        if (modelState.status != SpeechModelInstallStatus.INSTALLED && !isBusy) {
                          OutlinedButton(
                            onClick = { callbacks.onDownloadSpeechModel(modelState.spec.modelId) },
                            modifier =
                              Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speech_model_install_${modelState.spec.modelId}"),
                          ) {
                            Text(
                              if (modelState.status == SpeechModelInstallStatus.UPDATE_AVAILABLE) "Update" else "Install",
                              style = MaterialTheme.typography.labelSmall,
                            )
                          }
                        }
                        if (modelState.status == SpeechModelInstallStatus.INSTALLED ||
                          modelState.status == SpeechModelInstallStatus.UPDATE_AVAILABLE ||
                          modelState.status == SpeechModelInstallStatus.CORRUPT
                        ) {
                          IconButton(
                            onClick = { callbacks.onDeleteSpeechModel(modelState.spec.modelId) },
                            modifier =
                              Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("speech_model_delete_${modelState.spec.modelId}"),
                          ) {
                            Icon(
                              Icons.Default.Delete,
                              contentDescription = "Delete ${modelState.spec.displayName}",
                              tint = MaterialTheme.colorScheme.error,
                            )
                          }
                        }
                      }
                    }
                    if (modelState.status == SpeechModelInstallStatus.DOWNLOADING ||
                      modelState.status == SpeechModelInstallStatus.VERIFYING
                    ) {
                      LinearProgressIndicator(
                        progress = { modelState.progress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                      )
                    }
                  }
                }
              }
            }
          }
        } else {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().testTag("online_backend_config_card"),
          ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text =
                  if (onlineBackendHasKey) "API Key: Configured via BuildConfig / Secrets"
                  else "API Key: Not configured (optional for custom gateway; set SPEECH_BACKEND_API_KEY in Secrets)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                  value = endpointUrlInput,
                  onValueChange = { endpointUrlInput = it },
                  label = { Text("HTTPS Speech Endpoint URL") },
                  placeholder = { Text("https://speech.example.com/v1/analyze") },
                  singleLine = true,
                  modifier = Modifier.weight(1f).testTag("online_backend_url_input"),
                )
                OutlinedButton(
                  onClick = { callbacks.onSetOnlineSpeechBackendUrl(endpointUrlInput.trim()) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("save_online_backend_url_btn"),
                ) {
                  Text("Set", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
          }
        }

        if (audioAssets.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            audioAssets.forEach { asset ->
              FilterChip(
                selected = selectedAssetId == asset.assetId,
                onClick = { selectedAssetId = asset.assetId },
                label = { Text(asset.name, style = MaterialTheme.typography.labelSmall) },
              )
            }
          }
        }

        OutlinedTextField(
          value = scriptInput,
          onValueChange = { scriptInput = it },
          label = { Text("Dialogue Script (English / Hindi optional)") },
          placeholder = { Text("Type English or हिंदी dialogue text for alignment") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth().testTag("speech_script_input"),
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilledTonalButton(
            onClick = {
              if (selectedAssetId.isNotBlank()) {
                callbacks.onRunSpeechAnalysis(
                  selectedAssetId,
                  selectedClipId,
                  speechMode,
                  languageCode,
                  offlineEngineMode,
                  scriptInput,
                  false,
                )
              }
            },
            enabled = selectedAssetId.isNotBlank() && !isAnalyzingSpeech,
            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("run_speech_analysis_button"),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = "Analyze Speech", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (isAnalyzingSpeech) "Analyzing..." else "Analyze Audio", style = MaterialTheme.typography.labelSmall)
          }
          OutlinedButton(
            onClick = {
              if (selectedAssetId.isNotBlank()) {
                callbacks.onRunSpeechAnalysis(
                  selectedAssetId,
                  selectedClipId,
                  speechMode,
                  languageCode,
                  offlineEngineMode,
                  scriptInput,
                  true,
                )
              }
            },
            enabled = selectedAssetId.isNotBlank() && !isAnalyzingSpeech,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("analyze_and_sync_button"),
          ) {
            Text("Analyze & Sync", style = MaterialTheme.typography.labelSmall)
          }
          if (activeAnalysis != null && scriptInput.isNotBlank()) {
            OutlinedButton(
              onClick = { callbacks.onAlignUserTranscript(activeAnalysis.analysisId, scriptInput) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("align_script_button"),
            ) {
              Text("Align Script", style = MaterialTheme.typography.labelSmall)
            }
          }
        }

        if (activeAnalysis != null) {
          val isWarning = activeAnalysis.status != SpeechAnalysisStatus.SUCCESS
          Surface(
            shape = RoundedCornerShape(6.dp),
            color =
              if (isWarning) MaterialTheme.colorScheme.secondaryContainer
              else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth().testTag("speech_status_banner"),
          ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              val engineNote = activeAnalysis.engineUsed.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
              Text(
                text = "[${activeAnalysis.mode.label} • ${activeAnalysis.languageCode} • ${activeAnalysis.status.name}$engineNote] ${activeAnalysis.statusMessage}",
                style = MaterialTheme.typography.labelSmall,
              )
              if (activeAnalysis.transcript.isNotBlank()) {
                Text(
                  text = "Transcript: \"${activeAnalysis.transcript}\"",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Medium,
                )
              }
            }
          }

          if (activeAnalysis.segments.isNotEmpty()) {
            Text(
              text = "VAD Segments: ${activeAnalysis.segments.count { it.isSpeech }} Speech / ${activeAnalysis.segments.count { !it.isSpeech }} Silence",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Row(
              modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)),
              horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
              activeAnalysis.segments.take(32).forEach { seg ->
                val durWeight = (seg.endMs - seg.startMs).coerceAtLeast(30L).toFloat()
                Box(
                  modifier =
                    Modifier
                      .weight(durWeight)
                      .height(12.dp)
                      .background(if (seg.isSpeech) Color(0xFF10B981) else Color(0xFF334155)),
                )
              }
            }
          }

          if (activeAnalysis.phonemes.isNotEmpty()) {
            Text(
              text = "Phonemes (${activeAnalysis.phonemes.size}): ${activeAnalysis.phonemes.take(12).joinToString(" ") { "${it.phoneme}@${it.startMs}ms" }}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 2. Character Lip Sync Controller
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().testTag("lip_sync_controller_card"),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Character Lip Sync (${project.lipSyncTracks.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          FilledTonalButton(
            onClick = {
              val defaultRigId = activeRigList.firstOrNull()?.rigId
              callbacks.onAddLipSyncCharacter("Character ${project.lipSyncTracks.size + 1}", defaultRigId)
            },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("add_lipsync_character_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = "Add Lip Sync Character", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add Character", style = MaterialTheme.typography.labelSmall)
          }
        }

        if (project.lipSyncTracks.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            project.lipSyncTracks.forEach { tr ->
              FilterChip(
                selected = tr.lipSyncTrackId == activeLipTrack?.lipSyncTrackId,
                onClick = { callbacks.onSelectLipSyncTrack(tr.lipSyncTrackId) },
                label = { Text(tr.characterName, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("lipsync_char_chip_${tr.lipSyncTrackId}"),
              )
            }
          }
        }

        if (activeLipTrack != null) {
          val livePose = remember(activeLipTrack, playheadMs) { LipSyncEngine.evaluateAtTimeMs(activeLipTrack, playheadMs) }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Active Viseme @ ${formatMsShort(playheadMs)}: ${livePose.viseme.label}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = activeLipTrack.isEnabled,
                onCheckedChange = { enabled ->
                  callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(isEnabled = enabled) }
                },
              )
              IconButton(
                onClick = { callbacks.onCopyLipSyncTrack(activeLipTrack.lipSyncTrackId) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Lip Sync Track")
              }
              if (hasCopiedLipSync) {
                IconButton(
                  onClick = { callbacks.onPasteLipSyncTrack(activeLipTrack.lipSyncTrackId) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Default.ContentPaste, contentDescription = "Paste Lip Sync Track")
                }
              }
              IconButton(
                onClick = { callbacks.onResetLipSyncTrack(activeLipTrack.lipSyncTrackId) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset Lip Sync Keyframes")
              }
              IconButton(
                onClick = { callbacks.onDeleteLipSyncCharacter(activeLipTrack.lipSyncTrackId) },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Lip Sync Character", tint = MaterialTheme.colorScheme.error)
              }
            }
          }

          // Character Bindings (Rig & Audio Clip)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box {
              val boundRigName = activeRigList.firstOrNull { it.rigId == activeLipTrack.rigId }?.name ?: "Stage Anchor"
              OutlinedButton(onClick = { showRigBindMenu = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Rig: $boundRigName", style = MaterialTheme.typography.labelSmall)
              }
              DropdownMenu(expanded = showRigBindMenu, onDismissRequest = { showRigBindMenu = false }) {
                DropdownMenuItem(
                  text = { Text("Stage Center / Manual Anchor") },
                  onClick = {
                    showRigBindMenu = false
                    callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(rigId = null) }
                  },
                )
                activeRigList.forEach { rig ->
                  DropdownMenuItem(
                    text = { Text("Rig: ${rig.name}") },
                    onClick = {
                      showRigBindMenu = false
                      callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(rigId = rig.rigId) }
                    },
                  )
                }
              }
            }

            Box {
              val allClips = project.audioTracks.flatMap { tr -> tr.clips.map { tr to it } }
              val boundClipName = allClips.firstOrNull { it.second.clipId == activeLipTrack.audioClipId }?.second?.name ?: "Select Clip"
              OutlinedButton(onClick = { showClipBindMenu = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Clip: $boundClipName", style = MaterialTheme.typography.labelSmall)
              }
              DropdownMenu(expanded = showClipBindMenu, onDismissRequest = { showClipBindMenu = false }) {
                allClips.forEach { (tr, clip) ->
                  DropdownMenuItem(
                    text = { Text("${tr.name} / ${clip.name}") },
                    onClick = {
                      showClipBindMenu = false
                      callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) {
                        it.copy(audioTrackId = tr.trackId, audioClipId = clip.clipId)
                      }
                    },
                  )
                }
              }
            }
          }

          // Generate Actions
          if (activeAnalysis != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilledTonalButton(
                onClick = { callbacks.onGenerateLipSyncFromAnalysis(activeLipTrack.lipSyncTrackId, activeAnalysis.analysisId) },
                enabled = activeAnalysis.phonemes.isNotEmpty() || activeAnalysis.words.isNotEmpty(),
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("generate_lipsync_btn"),
              ) {
                Text("Generate Visemes", style = MaterialTheme.typography.labelSmall)
              }
              OutlinedButton(
                onClick = { callbacks.onGenerateAcousticVadLipSync(activeLipTrack.lipSyncTrackId, activeAnalysis.analysisId) },
                enabled = activeAnalysis.segments.isNotEmpty(),
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("generate_vad_lipsync_btn"),
              ) {
                Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("VAD Cadence", style = MaterialTheme.typography.labelSmall)
              }
            }
            OutlinedButton(
              onClick = {
                callbacks.onRegenerateLipSyncRange(
                  activeLipTrack.lipSyncTrackId,
                  activeAnalysis.analysisId,
                  playheadMs,
                  playheadMs + 1500L,
                )
              },
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("regenerate_lipsync_range_btn"),
            ) {
              Text("Regenerate Next 1.5s (Keep Manual Overrides)", style = MaterialTheme.typography.labelSmall)
            }
          }

          // Timing, Smoothing, Intensity Sliders
          Text(
            text = "Offset: ${activeLipTrack.timingOffsetMs}ms • Smoothing: ${(activeLipTrack.transitionSmoothing * 100).roundToInt()}% • Intensity: ${(activeLipTrack.globalIntensity * 100).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
          )
          Slider(
            value = activeLipTrack.timingOffsetMs.toFloat(),
            onValueChange = { v ->
              callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(timingOffsetMs = v.roundToLong()) }
            },
            valueRange = -500f..500f,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Slider(
              value = activeLipTrack.transitionSmoothing,
              onValueChange = { v ->
                callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(transitionSmoothing = v) }
              },
              valueRange = 0f..1f,
              modifier = Modifier.weight(1f),
            )
            Slider(
              value = activeLipTrack.globalIntensity,
              onValueChange = { v ->
                callbacks.onUpdateLipSyncTrackMeta(activeLipTrack.lipSyncTrackId) { it.copy(globalIntensity = v) }
              },
              valueRange = 0.2f..1.5f,
              modifier = Modifier.weight(1f),
            )
          }

          // Manual Viseme Keyframe Picker (all 16 Visemes)
          Text(
            text = "Manual Viseme Override @ ${formatMsShort(playheadMs)} (${activeLipTrack.keyframes.size} keys)",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Viseme.entries.forEach { viseme ->
              FilterChip(
                selected = livePose.viseme == viseme,
                onClick = { callbacks.onSetManualVisemeAtTime(activeLipTrack.lipSyncTrackId, playheadMs, viseme) },
                label = { Text(viseme.code, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("manual_viseme_${viseme.name.lowercase()}"),
              )
            }
          }
        }
      }
    }

    // 3. Phoneme -> Viseme Mapping Rules
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Phoneme-Viseme Map", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
              selected = showMappingEditor,
              onClick = { showMappingEditor = !showMappingEditor },
              label = { Text(if (showMappingEditor) "Hide" else "Configure", style = MaterialTheme.typography.labelSmall) },
            )
            OutlinedButton(
              onClick = callbacks.onResetPhonemeVisemeRules,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Text("Reset", style = MaterialTheme.typography.labelSmall)
            }
          }
        }

        if (showMappingEditor) {
          val resolved = PhonemeVisemeMapper.resolvedRules(project.phonemeVisemeConfig)
          OutlinedTextField(
            value = customRulePhoneme,
            onValueChange = { customRulePhoneme = it.uppercase() },
            label = { Text("Phoneme Token (e.g. AA, M, F, TH)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          val mapped = PhonemeVisemeMapper.mapPhoneme(customRulePhoneme, project.phonemeVisemeConfig)
          Text(
            text = "'$customRulePhoneme' -> ${mapped.label} (${resolved.size} rules active)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Viseme.entries.forEach { targetViseme ->
              FilterChip(
                selected = mapped == targetViseme,
                onClick = { callbacks.onUpdatePhonemeVisemeRule(customRulePhoneme, targetViseme) },
                label = { Text(targetViseme.code, style = MaterialTheme.typography.labelSmall) },
              )
            }
          }
        }
      }
    }
  }
}
