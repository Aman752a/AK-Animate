package com.akstudio.animate.feature.export

import android.Manifest
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.akstudio.animate.core.model.ExportBitrateCalculator
import com.akstudio.animate.core.model.ExportBitratePreset
import com.akstudio.animate.core.model.ExportFormat
import com.akstudio.animate.core.model.ExportFpsOption
import com.akstudio.animate.core.model.ExportHistoryEntry
import com.akstudio.animate.core.model.ExportJobStatus
import com.akstudio.animate.core.model.ExportProgressState
import com.akstudio.animate.core.model.ExportResolution
import com.akstudio.animate.core.model.ExportSettings
import com.akstudio.animate.core.model.VideoCodecOption
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportDialog(
  currentSettings: ExportSettings,
  currentFrame: Int,
  capabilities: DeviceExportCapabilities,
  onDismiss: () -> Unit,
  onSaveSettings: (ExportSettings) -> Unit,
  onExportPngFrame: (ExportResolution) -> Unit,
  projectName: String = "Animation",
  projectWidthPx: Int = 1920,
  projectHeightPx: Int = 1080,
  projectFps: Int = 24,
  totalFrames: Int = 120,
  audioTrackCount: Int = 0,
  progressState: ExportProgressState = ExportProgressState(),
  exportHistory: List<ExportHistoryEntry> = emptyList(),
  onStartExport: (ExportSettings) -> Unit = { settings ->
    if (settings.format == ExportFormat.PNG) onExportPngFrame(settings.resolution)
  },
  onPauseExport: () -> Unit = {},
  onResumeExport: () -> Unit = {},
  onCancelExport: () -> Unit = {},
  onDismissCompletedStatus: () -> Unit = {},
  onDeleteHistoryEntry: (String) -> Unit = {},
  onCleanupHistoryAndTemp: () -> Unit = {},
) {
  val context = LocalContext.current
  var selectedTab by remember { mutableIntStateOf(0) }

  var format by remember(currentSettings.format) { mutableStateOf(currentSettings.format) }
  var resolution by remember(currentSettings.resolution) { mutableStateOf(currentSettings.resolution) }
  var fpsOverride by remember(currentSettings.fpsOverride) { mutableStateOf(currentSettings.fpsOverride) }
  var videoCodec by remember(currentSettings.videoCodec) { mutableStateOf(currentSettings.videoCodec) }
  var bitratePreset by remember(currentSettings.bitratePreset) { mutableStateOf(currentSettings.bitratePreset) }
  var customBitrateText by remember(currentSettings.customBitrateKbps) {
    mutableStateOf(currentSettings.customBitrateKbps.toString())
  }
  var qualityPercent by remember(currentSettings.qualityPercent) { mutableIntStateOf(currentSettings.qualityPercent) }
  var audioBitrateKbps by remember(currentSettings.audioBitrateKbps) { mutableIntStateOf(currentSettings.audioBitrateKbps) }
  var includeAudio by remember(currentSettings.includeAudio) { mutableStateOf(currentSettings.includeAudio) }
  var saveToGallery by remember(currentSettings.saveToGallery) { mutableStateOf(currentSettings.saveToGallery) }
  var gifLoopForever by remember(currentSettings.gifLoopForever) { mutableStateOf(currentSettings.gifLoopForever) }
  var transparentBackground by remember(currentSettings.transparentBackground) {
    mutableStateOf(currentSettings.transparentBackground)
  }
  var startFrameText by remember(currentSettings.startFrame) {
    mutableStateOf(currentSettings.startFrame.coerceIn(1, max(1, totalFrames)).toString())
  }
  var endFrameText by remember(currentSettings.endFrame, totalFrames) {
    mutableStateOf((currentSettings.endFrame ?: max(1, totalFrames)).coerceIn(1, max(1, totalFrames)).toString())
  }

  var pendingSaveCopyEntry by remember { mutableStateOf<ExportHistoryEntry?>(null) }
  var pendingExportAfterPermission by remember { mutableStateOf<ExportSettings?>(null) }

  val saveCopyLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val entry = pendingSaveCopyEntry
      pendingSaveCopyEntry = null
      if (uri != null && entry != null) {
        val ok = MediaStoreExportPublisher.copyExportToUri(context, File(entry.filePath), uri)
        Toast.makeText(
          context,
          if (ok) "Saved copy of ${entry.fileName}" else "Unable to save copy",
          Toast.LENGTH_SHORT,
        ).show()
      }
    }

  val legacyStoragePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val queued = pendingExportAfterPermission
      pendingExportAfterPermission = null
      if (queued != null) {
        if (!granted) {
          Toast.makeText(
            context,
            "Storage permission denied; exporting to internal AK Animate vault.",
            Toast.LENGTH_SHORT,
          ).show()
        }
        onStartExport(queued.copy(saveToGallery = granted && queued.saveToGallery))
      }
    }

  fun buildCurrentSettings(): ExportSettings {
    val parsedStart = (startFrameText.toIntOrNull() ?: 1).coerceIn(1, max(1, totalFrames))
    val parsedEnd = (endFrameText.toIntOrNull() ?: max(1, totalFrames)).coerceIn(parsedStart, max(1, totalFrames))
    val parsedCustomKbps = (customBitrateText.toIntOrNull() ?: 12_000).coerceIn(500, 120_000)
    return currentSettings.copy(
      resolution = resolution,
      format = format,
      fpsOverride = fpsOverride,
      includeAudio = includeAudio,
      transparentBackground = if (format == ExportFormat.MP4) false else transparentBackground,
      qualityPercent = qualityPercent.coerceIn(20, 100),
      videoCodec = videoCodec,
      bitratePreset = bitratePreset,
      customBitrateKbps = parsedCustomKbps,
      audioBitrateKbps = audioBitrateKbps,
      gifLoopForever = gifLoopForever,
      saveToGallery = saveToGallery,
      startFrame = parsedStart,
      endFrame = parsedEnd,
    )
  }

  fun triggerExport() {
    val assembled = buildCurrentSettings()
    onSaveSettings(assembled)
    if (assembled.saveToGallery && ExportStoragePermissionHelper.needsLegacyWritePermission(context)) {
      pendingExportAfterPermission = assembled
      legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
      onStartExport(assembled)
    }
  }

  val targetW = if (resolution == ExportResolution.PROJECT_NATIVE) projectWidthPx else resolution.widthPx
  val targetH = if (resolution == ExportResolution.PROJECT_NATIVE) projectHeightPx else resolution.heightPx
  val effectiveFps = (fpsOverride ?: projectFps).coerceIn(1, 120)
  val parsedStart = (startFrameText.toIntOrNull() ?: 1).coerceIn(1, max(1, totalFrames))
  val parsedEnd = (endFrameText.toIntOrNull() ?: max(1, totalFrames)).coerceIn(parsedStart, max(1, totalFrames))
  val durationMs =
    if (format == ExportFormat.PNG) 0L
    else (((parsedEnd - parsedStart + 1).toLong() * 1000L) / projectFps.coerceAtLeast(1).toLong())
  val outputFrames =
    if (format == ExportFormat.PNG) 1
    else max(1, ((durationMs.toDouble() * effectiveFps) / 1000.0).roundToInt())
  val parsedCustomKbps = (customBitrateText.toIntOrNull() ?: 12_000).coerceIn(500, 120_000)
  val resolvedVideoBitrateKbps =
    ExportBitrateCalculator.resolveTargetVideoBitrateKbps(
      widthPx = targetW,
      heightPx = targetH,
      fps = effectiveFps,
      preset = bitratePreset,
      qualityPercent = qualityPercent,
      customBitrateKbps = parsedCustomKbps,
    )
  val estimatedBytes =
    ExportBitrateCalculator.estimateFileSizeBytes(
      format = format,
      widthPx = targetW,
      heightPx = targetH,
      durationMs = durationMs,
      videoBitrateKbps = resolvedVideoBitrateKbps,
      audioBitrateKbps = audioBitrateKbps,
      includeAudio = includeAudio && audioTrackCount > 0,
      outputFrameCount = outputFrames,
    )

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      tonalElevation = 6.dp,
      color = MaterialTheme.colorScheme.surface,
      modifier =
        Modifier
          .padding(horizontal = 16.dp, vertical = 20.dp)
          .fillMaxWidth()
          .widthIn(max = 620.dp)
          .heightIn(max = 760.dp)
          .testTag("export_studio_dialog"),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.MovieFilter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
              Text(
                text = "Export Studio",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "$projectName • ${projectWidthPx}×${projectHeightPx} @ ${projectFps}fps",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          TextButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("export_close_button"),
          ) {
            Text("Close")
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TabRow(selectedTabIndex = selectedTab) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Export Settings") },
            icon = { Icon(Icons.Default.MovieFilter, contentDescription = null) },
            modifier = Modifier.testTag("export_tab_settings"),
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("History (${exportHistory.size})") },
            icon = { Icon(Icons.Default.History, contentDescription = null) },
            modifier = Modifier.testTag("export_tab_history"),
          )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (selectedTab == 0) {
          Column(
            modifier =
              Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (progressState.status != ExportJobStatus.IDLE) {
              ExportProgressCard(
                progressState = progressState,
                onPause = onPauseExport,
                onResume = onResumeExport,
                onCancel = onCancelExport,
                onDismiss = onDismissCompletedStatus,
                onOpenEntry = { entry -> openExportEntry(context, entry) },
                onShareEntry = { entry -> shareExportEntry(context, entry) },
                onSaveCopyEntry = { entry ->
                  pendingSaveCopyEntry = entry
                  saveCopyLauncher.launch(entry.fileName)
                },
              )
            }

            SectionTitle("Export Format")
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              ExportFormat.entries.forEach { fmt ->
                FilterChip(
                  selected = format == fmt,
                  onClick = { format = fmt },
                  label = { Text(fmt.displayLabel) },
                  modifier =
                    Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("export_format_${fmt.name.lowercase(Locale.US)}"),
                )
              }
            }

            SectionTitle("Resolution")
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              ExportResolution.entries.forEach { res ->
                FilterChip(
                  selected = resolution == res,
                  onClick = { resolution = res },
                  label = { Text(res.displayLabel) },
                  modifier =
                    Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("export_resolution_${res.name.lowercase(Locale.US)}"),
                )
              }
            }

            if (format != ExportFormat.PNG) {
              SectionTitle("Frame Rate (FPS)")
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                FilterChip(
                  selected = fpsOverride == null,
                  onClick = { fpsOverride = null },
                  label = { Text("Project ($projectFps)") },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_fps_project"),
                )
                ExportFpsOption.entries.forEach { opt ->
                  FilterChip(
                    selected = fpsOverride == opt.fps,
                    onClick = { fpsOverride = opt.fps },
                    label = { Text(opt.label) },
                    modifier =
                      Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_fps_${opt.fps}"),
                  )
                }
              }

              SectionTitle("Frame Range (1–${max(1, totalFrames)})")
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
              ) {
                OutlinedTextField(
                  value = startFrameText,
                  onValueChange = { startFrameText = it.filter { ch -> ch.isDigit() } },
                  label = { Text("Start") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.weight(1f).testTag("export_start_frame_input"),
                )
                OutlinedTextField(
                  value = endFrameText,
                  onValueChange = { endFrameText = it.filter { ch -> ch.isDigit() } },
                  label = { Text("End") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.weight(1f).testTag("export_end_frame_input"),
                )
                TextButton(
                  onClick = {
                    startFrameText = "1"
                    endFrameText = max(1, totalFrames).toString()
                  },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_full_range_button"),
                ) {
                  Text("Full")
                }
              }
            }

            if (format == ExportFormat.MP4) {
              SectionTitle("Video Codec & Bitrate")
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                VideoCodecOption.entries.forEach { codec ->
                  FilterChip(
                    selected = videoCodec == codec,
                    onClick = { videoCodec = codec },
                    label = { Text(codec.displayLabel) },
                    modifier =
                      Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_codec_${codec.name.lowercase(Locale.US)}"),
                  )
                }
              }

              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                ExportBitratePreset.entries.forEach { preset ->
                  FilterChip(
                    selected = bitratePreset == preset,
                    onClick = { bitratePreset = preset },
                    label = { Text(preset.label) },
                    modifier =
                      Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_bitrate_preset_${preset.name.lowercase(Locale.US)}"),
                  )
                }
              }

              if (bitratePreset == ExportBitratePreset.CUSTOM) {
                OutlinedTextField(
                  value = customBitrateText,
                  onValueChange = { customBitrateText = it.filter { ch -> ch.isDigit() } },
                  label = { Text("Custom Video Bitrate (kbps)") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.fillMaxWidth().testTag("export_custom_bitrate_input"),
                )
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("Quality", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("$qualityPercent%", style = MaterialTheme.typography.labelMedium)
              }
              Slider(
                value = qualityPercent.toFloat(),
                onValueChange = { qualityPercent = it.roundToInt().coerceIn(20, 100) },
                valueRange = 20f..100f,
                modifier = Modifier.testTag("export_quality_slider"),
              )
            }

            if (format == ExportFormat.MP4) {
              ExportToggleRow(
                title = "Include Mixed Audio (AAC)",
                subtitle =
                  if (audioTrackCount > 0) "$audioTrackCount audio track(s) • ${audioBitrateKbps} kbps AAC-LC"
                  else "No audio tracks in project (video-only MP4)",
                checked = includeAudio,
                onCheckedChange = { includeAudio = it },
                testTag = "export_toggle_audio",
              )
              if (includeAudio) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf(128, 192, 256, 320).forEach { kbps ->
                    FilterChip(
                      selected = audioBitrateKbps == kbps,
                      onClick = { audioBitrateKbps = kbps },
                      label = { Text("$kbps kbps") },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("export_audio_bitrate_$kbps"),
                    )
                  }
                }
              }
            }

            if (format == ExportFormat.GIF) {
              ExportToggleRow(
                title = "Loop GIF Forever",
                subtitle = "Writes Netscape 2.0 infinite loop block",
                checked = gifLoopForever,
                onCheckedChange = { gifLoopForever = it },
                testTag = "export_toggle_gif_loop",
              )
            }

            if (format != ExportFormat.MP4) {
              ExportToggleRow(
                title = "Transparent Background",
                subtitle = "Preserve stage alpha channel instead of solid stage backdrop",
                checked = transparentBackground,
                onCheckedChange = { transparentBackground = it },
                testTag = "export_toggle_transparent",
              )
            }

            ExportToggleRow(
              title = "Save to Device Gallery (MediaStore)",
              subtitle =
                if (ExportStoragePermissionHelper.needsLegacyWritePermission(context))
                  "Android 7–9: requests storage write permission on export"
                else "Zero-permission scoped MediaStore export",
              checked = saveToGallery,
              onCheckedChange = { saveToGallery = it },
              testTag = "export_toggle_gallery",
            )

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = "Output Estimate & Hardware Diagnostics",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                )
                val bitInfo =
                  if (format == ExportFormat.MP4) " • ${resolvedVideoBitrateKbps} kbps ${videoCodec.displayLabel}"
                  else ""
                Text(
                  text = "${targetW}×${targetH} • $outputFrames frame(s) @ ${effectiveFps}fps$bitInfo • ~${formatFileSize(estimatedBytes)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    "Encoder Caps: Max ${capabilities.maxAvcWidth}×${capabilities.maxAvcHeight} • " +
                      "720p: ${yesNo(capabilities.supportsAvc720p)} • " +
                      "1080p: ${yesNo(capabilities.supportsAvc1080p)} • " +
                      "4K: ${yesNo(capabilities.supportsHevc4K)} • " +
                      "AAC: ${yesNo(capabilities.supportsAac)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (format == ExportFormat.MP4 && resolution == ExportResolution.UHD_4K && !capabilities.supportsHevc4K) {
                  Text(
                    text = "Notice: Hardware 4K encoder was not reported on this device. Export will attempt fallback codec or fail safely without crashing.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          HorizontalDivider()
          Spacer(modifier = Modifier.height(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
              onClick = {
                onSaveSettings(buildCurrentSettings())
                Toast.makeText(context, "Export preset saved", Toast.LENGTH_SHORT).show()
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_save_settings_button"),
            ) {
              Text("Save Preset")
            }

            Button(
              enabled = !progressState.isActive,
              onClick = { triggerExport() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_start_button"),
            ) {
              Text(
                when (format) {
                  ExportFormat.PNG -> "Export Frame $currentFrame PNG"
                  ExportFormat.MP4 -> "Export MP4 Video"
                  ExportFormat.GIF -> "Export Animated GIF"
                  ExportFormat.PNG_SEQUENCE -> "Export PNG Sequence"
                },
              )
            }
          }
        } else {
          ExportHistoryTab(
            entries = exportHistory,
            modifier = Modifier.weight(1f, fill = true),
            onOpen = { openExportEntry(context, it) },
            onShare = { shareExportEntry(context, it) },
            onSaveCopy = {
              pendingSaveCopyEntry = it
              saveCopyLauncher.launch(it.fileName)
            },
            onDelete = { onDeleteHistoryEntry(it.exportId) },
            onCleanup = onCleanupHistoryAndTemp,
          )
        }
      }
    }
  }
}

@Composable
private fun SectionTitle(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.primary,
  )
}

@Composable
private fun ExportToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
      Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportProgressCard(
  progressState: ExportProgressState,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onCancel: () -> Unit,
  onDismiss: () -> Unit,
  onOpenEntry: (ExportHistoryEntry) -> Unit,
  onShareEntry: (ExportHistoryEntry) -> Unit,
  onSaveCopyEntry: (ExportHistoryEntry) -> Unit,
) {
  val containerColor =
    when (progressState.status) {
      ExportJobStatus.COMPLETED -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
      ExportJobStatus.FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
      ExportJobStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceContainerHighest
      else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = containerColor,
    modifier = Modifier.fillMaxWidth().testTag("export_progress_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          when (progressState.status) {
            ExportJobStatus.COMPLETED ->
              Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            ExportJobStatus.FAILED ->
              Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            else ->
              Icon(Icons.Default.MovieFilter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          }
          Text(
            text = "${progressState.status.label} • ${progressState.resolutionLabel} @ ${progressState.fps}fps",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
        Text(
          text = "${(progressState.progress * 100f).roundToInt().coerceIn(0, 100)}%",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
        )
      }

      if (progressState.isActive) {
        LinearProgressIndicator(
          progress = { progressState.progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().testTag("export_progress_bar"),
        )
      }

      Text(
        text = progressState.stageMessage,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

      if (progressState.isActive && progressState.totalFrames > 0) {
        val etaSec = (progressState.estimatedRemainingMs / 1000L).coerceAtLeast(0L)
        Text(
          text = "Frame ${progressState.currentFrame}/${progressState.totalFrames}" +
            if (etaSec > 0L) " • Est. ${etaSec}s remaining" else "",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (progressState.isActive) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (progressState.canPauseResume) {
            FilledTonalButton(
              onClick = if (progressState.isPaused) onResume else onPause,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_pause_resume_button"),
            ) {
              Icon(
                imageVector = if (progressState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (progressState.isPaused) "Resume" else "Pause")
            }
          }
          OutlinedButton(
            onClick = onCancel,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("export_cancel_button"),
          ) {
            Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Cancel")
          }
        }
      } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          val entry = progressState.historyEntry
          if (progressState.status == ExportJobStatus.COMPLETED && entry != null) {
            FilledTonalButton(
              onClick = { onOpenEntry(entry) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_result_open_button"),
            ) {
              Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Open")
            }
            FilledTonalButton(
              onClick = { onShareEntry(entry) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_result_share_button"),
            ) {
              Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Share")
            }
            OutlinedButton(
              onClick = { onSaveCopyEntry(entry) },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("export_result_save_copy_button"),
            ) {
              Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Save Copy")
            }
          }
          TextButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("export_result_dismiss_button"),
          ) {
            Text("Dismiss")
          }
        }
      }
    }
  }
}

@Composable
private fun ExportHistoryTab(
  entries: List<ExportHistoryEntry>,
  modifier: Modifier = Modifier,
  onOpen: (ExportHistoryEntry) -> Unit,
  onShare: (ExportHistoryEntry) -> Unit,
  onSaveCopy: (ExportHistoryEntry) -> Unit,
  onDelete: (ExportHistoryEntry) -> Unit,
  onCleanup: () -> Unit,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${entries.size} Exported Item(s)",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
      )
      TextButton(
        onClick = onCleanup,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("export_prune_history_button"),
      ) {
        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Clean Temp & Missing")
      }
    }

    if (entries.isEmpty()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
      ) {
        Column(
          modifier = Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            Icons.Default.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
          )
          Text("No exports yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
          Text(
            "Completed MP4, GIF, PNG, and PNG Sequence exports will appear here for sharing and management.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().testTag("export_history_list"),
      ) {
        items(entries, key = { it.exportId }) { entry ->
          val fileExists = File(entry.filePath).exists()
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().testTag("export_history_item_${entry.exportId}"),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = entry.fileName,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = entry.format.name,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
              }

              val audioText = if (entry.hasAudio) " • Audio" else ""
              val dateText =
                remember(entry.createdAtMillis) {
                  SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(entry.createdAtMillis))
                }
              Text(
                text = "${entry.widthPx}×${entry.heightPx} • ${entry.fps}fps • ${entry.frameCount}f • ${formatFileSize(entry.fileSizeBytes)}$audioText • $dateText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (!fileExists) {
                Text(
                  text = "Local vault file removed",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.error,
                )
              } else if (entry.statusMessage.isNotBlank()) {
                Text(
                  text = entry.statusMessage,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(
                  enabled = fileExists,
                  onClick = { onOpen(entry) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_history_open_${entry.exportId}"),
                ) {
                  Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open export")
                }
                IconButton(
                  enabled = fileExists,
                  onClick = { onShare(entry) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_history_share_${entry.exportId}"),
                ) {
                  Icon(Icons.Default.Share, contentDescription = "Share export")
                }
                IconButton(
                  enabled = fileExists,
                  onClick = { onSaveCopy(entry) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_history_save_copy_${entry.exportId}"),
                ) {
                  Icon(Icons.Default.Download, contentDescription = "Save copy")
                }
                IconButton(
                  onClick = { onDelete(entry) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("export_history_delete_${entry.exportId}"),
                ) {
                  Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Delete export",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun openExportEntry(context: Context, entry: ExportHistoryEntry) {
  val intent = MediaStoreExportPublisher.createViewIntent(context, entry)
  if (intent == null) {
    Toast.makeText(context, "Export file not available", Toast.LENGTH_SHORT).show()
    return
  }
  runCatching { context.startActivity(intent) }.onFailure {
    Toast.makeText(context, "No viewer app found for ${entry.format.displayLabel}", Toast.LENGTH_SHORT).show()
  }
}

private fun shareExportEntry(context: Context, entry: ExportHistoryEntry) {
  val intent = MediaStoreExportPublisher.createShareIntent(context, entry)
  if (intent == null) {
    Toast.makeText(context, "Export file not available", Toast.LENGTH_SHORT).show()
    return
  }
  runCatching { context.startActivity(intent) }.onFailure {
    Toast.makeText(context, "Unable to open share sheet", Toast.LENGTH_SHORT).show()
  }
}

private fun yesNo(value: Boolean): String = if (value) "Ready" else "Fallback"

private fun formatFileSize(bytes: Long): String =
  when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
  }
