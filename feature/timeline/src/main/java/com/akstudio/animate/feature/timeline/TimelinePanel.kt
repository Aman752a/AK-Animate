package com.akstudio.animate.feature.timeline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.TimecodeFormatter
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AudioTrack
import com.akstudio.animate.core.model.CharacterLipSyncTrack
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.ProjectOnionSkinSettings
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.TweenType
import kotlin.math.roundToInt

@Composable
fun TimelinePanel(
  scene: Scene,
  fps: Int,
  currentFrame: Int,
  activeLayerId: String,
  isPlaying: Boolean,
  isLooping: Boolean,
  onionSkinEnabled: Boolean,
  isExpanded: Boolean,
  onToggleExpand: () -> Unit,
  onSelectFrame: (frameNumber: Int, layerId: String?) -> Unit,
  onTogglePlay: () -> Unit,
  onStepBackward: () -> Unit,
  onStepForward: () -> Unit,
  onRewindToStart: () -> Unit,
  onToggleLoop: () -> Unit,
  onToggleOnionSkin: () -> Unit,
  onInsertKeyframe: () -> Unit,
  onInsertBlankKeyframe: () -> Unit,
  onAddLayer: () -> Unit,
  onToggleLayerVisibility: (String) -> Unit,
  onToggleLayerLock: (String) -> Unit,
  modifier: Modifier = Modifier,
  onionSkinSettings: ProjectOnionSkinSettings = ProjectOnionSkinSettings(enabled = onionSkinEnabled),
  selectedFrameRange: TimelineFrameRange = TimelineFrameRange(currentFrame, currentFrame),
  isRangeSelectionMode: Boolean = false,
  hasCopiedFrames: Boolean = false,
  timelineZoom: Float = 1f,
  panelHeightDp: Float = 112f,
  onStopPlayback: () -> Unit = onRewindToStart,
  onJumpToLastFrame: () -> Unit = {},
  onChangeFps: (Int) -> Unit = {},
  onUpdateOnionSkinSettings: (ProjectOnionSkinSettings) -> Unit = {},
  onToggleRangeSelectionMode: () -> Unit = {},
  onInsertFrame: () -> Unit = {},
  onExtendFrameToPlayhead: () -> Unit = {},
  onDuplicateFrame: () -> Unit = {},
  onCopyFrames: () -> Unit = {},
  onPasteFrames: () -> Unit = {},
  onClearFrame: () -> Unit = {},
  onDeleteFrame: () -> Unit = {},
  onZoomTimeline: (Float) -> Unit = {},
  onResizeHeightDelta: ((Float) -> Unit)? = null,
  onAddFolderLayer: () -> Unit = {},
  onDuplicateLayer: (String) -> Unit = {},
  onToggleFolderExpanded: (String) -> Unit = {},
  selectedLayerIds: Set<String> = setOf(activeLayerId),
  isTweenEditingMode: Boolean = false,
  onToggleLayerMultiSelect: (String) -> Unit = {},
  onCreateMotionTween: () -> Unit = {},
  onCreateClassicTween: () -> Unit = {},
  onCreateShapeTween: () -> Unit = {},
  onRemoveTween: () -> Unit = {},
  onToggleTweenEditingMode: () -> Unit = {},
  audioTracks: List<AudioTrack> = emptyList(),
  lipSyncTracks: List<CharacterLipSyncTrack> = emptyList(),
) {
  val frameListState = rememberLazyListState()
  val layerVerticalScroll = rememberScrollState()
  val frameCount = scene.totalFrames.coerceAtLeast(30)
  val frameNumbers = remember(frameCount) { (1..frameCount).toList() }
  val visibleLayerEntries = remember(scene.layers) { TimelineRenderer.resolveVisibleLayerEntries(scene.layers) }
  val zoomConfig = remember(timelineZoom) { TimelineZoomConfig(zoomLevel = timelineZoom) }
  val rulerStep = remember(zoomConfig.clampedZoom) { TimelineRenderer.computeRulerStep(zoomConfig.clampedZoom) }

  var showFpsMenu by remember { mutableStateOf(false) }
  var showOnionMenu by remember { mutableStateOf(false) }
  var showFrameActionsMenu by remember { mutableStateOf(false) }
  var showTweenMenu by remember { mutableStateOf(false) }

  LaunchedEffect(currentFrame) {
    val idx = (currentFrame - 1).coerceIn(0, frameNumbers.lastIndex)
    val visible = frameListState.layoutInfo.visibleItemsInfo
    if (visible.none { it.index == idx }) {
      frameListState.animateScrollToItem((idx - 4).coerceAtLeast(0))
    }
  }

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 2.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column {
      // Optional top resize handle when expanded on desktop/landscape
      if (isExpanded && onResizeHeightDelta != null) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .height(10.dp)
              .background(MaterialTheme.colorScheme.surfaceContainer)
              .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                  onResizeHeightDelta(-dragAmount / density)
                }
              }
              .testTag("timeline_resize_handle"),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier
                .width(42.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
          )
        }
      }

      // Transport & Keyframe Header Bar (Single row on landscape, 2 compact rows on portrait)
      BoxWithConstraints(
        modifier =
          Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 6.dp, vertical = 4.dp),
      ) {
        val isCompactHeader = maxWidth < 580.dp

        @Composable
        fun TransportButtonsCluster() {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
          ) {
            IconButton(onClick = onRewindToStart, modifier = Modifier.size(30.dp).testTag("timeline_rewind")) {
              Icon(Icons.Default.FirstPage, contentDescription = "First Frame", modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onStepBackward, modifier = Modifier.size(30.dp).testTag("timeline_prev_frame")) {
              Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Frame", modifier = Modifier.size(17.dp))
            }
            Surface(
              onClick = onTogglePlay,
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp).testTag("timeline_play_pause"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                  contentDescription = if (isPlaying) "Pause" else "Play",
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(19.dp),
                )
              }
            }
            IconButton(onClick = onStopPlayback, modifier = Modifier.size(30.dp).testTag("timeline_stop")) {
              Icon(Icons.Default.Stop, contentDescription = "Stop Playback", modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onStepForward, modifier = Modifier.size(30.dp).testTag("timeline_next_frame")) {
              Icon(Icons.Default.ChevronRight, contentDescription = "Next Frame", modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onJumpToLastFrame, modifier = Modifier.size(30.dp).testTag("timeline_last_frame")) {
              Icon(Icons.AutoMirrored.Filled.LastPage, contentDescription = "Last Frame", modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onToggleLoop, modifier = Modifier.size(30.dp).testTag("timeline_loop")) {
              Icon(
                imageVector = Icons.Default.Loop,
                contentDescription = "Loop Playback",
                tint = if (isLooping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
              )
            }
          }
        }

        @Composable
        fun FrameToolsCluster(clusterModifier: Modifier = Modifier) {
          Row(
            modifier = clusterModifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement =
              if (isCompactHeader) Arrangement.spacedBy(3.dp, Alignment.Start)
              else Arrangement.spacedBy(4.dp, Alignment.End),
          ) {
          Box {
            Surface(
              onClick = { showFpsMenu = true },
              color = MaterialTheme.colorScheme.surfaceContainer,
              shape = RoundedCornerShape(6.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.testTag("timeline_fps_button"),
            ) {
              val normRange = selectedFrameRange.normalized()
              val frameLabel =
                if (normRange.isSingleFrame) "F$currentFrame"
                else "F${normRange.startFrame}-${normRange.endFrame}"
              Text(
                text = "$frameLabel • ${TimecodeFormatter.formatFrameTime(currentFrame, fps)} • ${fps}fps",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
              )
            }
            DropdownMenu(expanded = showFpsMenu, onDismissRequest = { showFpsMenu = false }) {
              SupportedFpsPresets.all.forEach { presetFps ->
                DropdownMenuItem(
                  text = { Text("${if (fps == presetFps) "✓ " else ""}$presetFps FPS") },
                  onClick = {
                    showFpsMenu = false
                    onChangeFps(presetFps)
                  },
                )
              }
            }
          }

          Surface(
            onClick = onToggleOnionSkin,
            shape = RoundedCornerShape(6.dp),
            color =
              if (onionSkinEnabled) MaterialTheme.colorScheme.secondaryContainer
              else MaterialTheme.colorScheme.surfaceContainer,
            border =
              BorderStroke(
                1.dp,
                if (onionSkinEnabled) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.outlineVariant,
              ),
            modifier = Modifier.testTag("timeline_onion_skin"),
          ) {
            Text(
              text = "Onion",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            )
          }

          Box {
            IconButton(
              onClick = { showOnionMenu = true },
              modifier = Modifier.size(28.dp).testTag("timeline_onion_settings_button"),
            ) {
              Icon(Icons.Default.Tune, contentDescription = "Onion Skin Settings", modifier = Modifier.size(15.dp))
            }
            DropdownMenu(expanded = showOnionMenu, onDismissRequest = { showOnionMenu = false }) {
              Column(
                modifier = Modifier.width(230.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text("Onion Skin Engine", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Prev Frames: ${onionSkinSettings.framesBefore}", style = MaterialTheme.typography.labelSmall)
                  Row {
                    Surface(
                      onClick = {
                        onUpdateOnionSkinSettings(
                          onionSkinSettings.copy(framesBefore = (onionSkinSettings.framesBefore - 1).coerceAtLeast(0)),
                        )
                      },
                      shape = RoundedCornerShape(4.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                      Text(" - ", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Surface(
                      onClick = {
                        onUpdateOnionSkinSettings(
                          onionSkinSettings.copy(framesBefore = (onionSkinSettings.framesBefore + 1).coerceAtMost(5)),
                        )
                      },
                      shape = RoundedCornerShape(4.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                      Text(" + ", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                  }
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Next Frames: ${onionSkinSettings.framesAfter}", style = MaterialTheme.typography.labelSmall)
                  Row {
                    Surface(
                      onClick = {
                        onUpdateOnionSkinSettings(
                          onionSkinSettings.copy(framesAfter = (onionSkinSettings.framesAfter - 1).coerceAtLeast(0)),
                        )
                      },
                      shape = RoundedCornerShape(4.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                      Text(" - ", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Surface(
                      onClick = {
                        onUpdateOnionSkinSettings(
                          onionSkinSettings.copy(framesAfter = (onionSkinSettings.framesAfter + 1).coerceAtMost(5)),
                        )
                      },
                      shape = RoundedCornerShape(4.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                      Text(" + ", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                  }
                }
                Text(
                  text = "Opacity: ${(onionSkinSettings.baseOpacity * 100).roundToInt()}%",
                  style = MaterialTheme.typography.labelSmall,
                )
                Slider(
                  value = onionSkinSettings.baseOpacity,
                  onValueChange = { onUpdateOnionSkinSettings(onionSkinSettings.copy(baseOpacity = it)) },
                  valueRange = 0.08f..0.85f,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Prev Tint", style = MaterialTheme.typography.labelSmall)
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0xFF29B6F6L, 0xFF2EC4B6L, 0xFF6C63FFL).forEach { col ->
                      Box(
                        modifier =
                          Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(col.toInt()))
                            .border(
                              width = if (onionSkinSettings.beforeTintArgb == col) 2.dp else 0.5.dp,
                              color = Color.White,
                              shape = CircleShape,
                            )
                            .clickable { onUpdateOnionSkinSettings(onionSkinSettings.copy(beforeTintArgb = col)) },
                      )
                    }
                  }
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Next Tint", style = MaterialTheme.typography.labelSmall)
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0xFFFF7043L, 0xFFE63946L, 0xFFFFBF69L).forEach { col ->
                      Box(
                        modifier =
                          Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(col.toInt()))
                            .border(
                              width = if (onionSkinSettings.afterTintArgb == col) 2.dp else 0.5.dp,
                              color = Color.White,
                              shape = CircleShape,
                            )
                            .clickable { onUpdateOnionSkinSettings(onionSkinSettings.copy(afterTintArgb = col)) },
                      )
                    }
                  }
                }
              }
            }
          }

          Surface(
            onClick = onToggleRangeSelectionMode,
            shape = RoundedCornerShape(6.dp),
            color =
              if (isRangeSelectionMode) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainer,
            border =
              BorderStroke(
                1.dp,
                if (isRangeSelectionMode) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
              ),
            modifier = Modifier.testTag("timeline_range_toggle"),
          ) {
            Text(
              text = "Range",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
          }

          IconButton(
            onClick = { onZoomTimeline((zoomConfig.clampedZoom - 0.2f).coerceAtLeast(zoomConfig.minZoom)) },
            modifier = Modifier.size(28.dp).testTag("timeline_zoom_out"),
          ) {
            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out Timeline", modifier = Modifier.size(15.dp))
          }
          IconButton(
            onClick = { onZoomTimeline((zoomConfig.clampedZoom + 0.2f).coerceAtMost(zoomConfig.maxZoom)) },
            modifier = Modifier.size(28.dp).testTag("timeline_zoom_in"),
          ) {
            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In Timeline", modifier = Modifier.size(15.dp))
          }

          IconButton(onClick = onInsertFrame, modifier = Modifier.size(28.dp).testTag("timeline_insert_frame")) {
            Icon(
              Icons.Default.AddBox,
              contentDescription = "Insert Frame (F5)",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
          }
          IconButton(onClick = onInsertKeyframe, modifier = Modifier.size(28.dp).testTag("timeline_insert_keyframe")) {
            Icon(
              Icons.Default.FiberManualRecord,
              contentDescription = "Insert Keyframe (F6)",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(15.dp),
            )
          }
          IconButton(
            onClick = onInsertBlankKeyframe,
            modifier = Modifier.size(28.dp).testTag("timeline_insert_blank_keyframe"),
          ) {
            Icon(
              Icons.Default.RadioButtonUnchecked,
              contentDescription = "Insert Blank Keyframe (F7)",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(15.dp),
            )
          }

          Box {
            Surface(
              onClick = { showTweenMenu = true },
              shape = RoundedCornerShape(6.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
              modifier = Modifier.testTag("timeline_tween_menu_button"),
            ) {
              Text(
                text = "Tween",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
              )
            }
            DropdownMenu(expanded = showTweenMenu, onDismissRequest = { showTweenMenu = false }) {
              DropdownMenuItem(
                text = { Text("Create Motion Tween") },
                onClick = { showTweenMenu = false; onCreateMotionTween() },
                modifier = Modifier.testTag("timeline_create_motion_tween"),
              )
              DropdownMenuItem(
                text = { Text("Create Classic Tween") },
                onClick = { showTweenMenu = false; onCreateClassicTween() },
                modifier = Modifier.testTag("timeline_create_classic_tween"),
              )
              DropdownMenuItem(
                text = { Text("Create Shape Tween") },
                onClick = { showTweenMenu = false; onCreateShapeTween() },
                modifier = Modifier.testTag("timeline_create_shape_tween"),
              )
              HorizontalDivider()
              DropdownMenuItem(
                text = { Text("Remove Tween") },
                onClick = { showTweenMenu = false; onRemoveTween() },
                modifier = Modifier.testTag("timeline_remove_tween"),
              )
            }
          }

          Surface(
            onClick = onToggleTweenEditingMode,
            shape = RoundedCornerShape(6.dp),
            color =
              if (isTweenEditingMode) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainer,
            border =
              BorderStroke(
                1.dp,
                if (isTweenEditingMode) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
              ),
            modifier = Modifier.testTag("timeline_tween_edit_toggle"),
          ) {
            Text(
              text = "Edit",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
          }

          Box {
            IconButton(
              onClick = { showFrameActionsMenu = true },
              modifier = Modifier.size(28.dp).testTag("timeline_frame_actions_button"),
            ) {
              Icon(Icons.Default.MoreVert, contentDescription = "Frame Actions", modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = showFrameActionsMenu, onDismissRequest = { showFrameActionsMenu = false }) {
              DropdownMenuItem(
                text = { Text("Insert Frame (F5)") },
                onClick = { showFrameActionsMenu = false; onInsertFrame() },
              )
              DropdownMenuItem(
                text = { Text("Extend Span to F$currentFrame") },
                onClick = { showFrameActionsMenu = false; onExtendFrameToPlayhead() },
              )
              DropdownMenuItem(
                text = { Text("Insert Keyframe (F6)") },
                onClick = { showFrameActionsMenu = false; onInsertKeyframe() },
              )
              DropdownMenuItem(
                text = { Text("Insert Blank Keyframe (F7)") },
                onClick = { showFrameActionsMenu = false; onInsertBlankKeyframe() },
              )
              DropdownMenuItem(
                text = { Text("Duplicate Frame") },
                onClick = { showFrameActionsMenu = false; onDuplicateFrame() },
              )
              HorizontalDivider()
              DropdownMenuItem(
                text = { Text("Copy Frame(s)") },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { showFrameActionsMenu = false; onCopyFrames() },
              )
              DropdownMenuItem(
                text = { Text("Paste Frame(s)") },
                enabled = hasCopiedFrames,
                leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { showFrameActionsMenu = false; onPasteFrames() },
              )
              DropdownMenuItem(
                text = { Text("Clear Frame(s)") },
                leadingIcon = { Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { showFrameActionsMenu = false; onClearFrame() },
              )
              DropdownMenuItem(
                text = { Text("Delete Frame(s)") },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp)) },
                onClick = { showFrameActionsMenu = false; onDeleteFrame() },
              )
            }
          }

          IconButton(onClick = onAddLayer, modifier = Modifier.size(28.dp).testTag("timeline_add_layer")) {
            Icon(Icons.Default.Add, contentDescription = "Add Layer", modifier = Modifier.size(17.dp))
          }
          if (!isCompactHeader) {
            IconButton(onClick = onToggleExpand, modifier = Modifier.size(28.dp).testTag("timeline_toggle_expand")) {
              Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = "Toggle Timeline Size",
                modifier = Modifier.size(17.dp),
              )
            }
          }
        }
        }

        if (isCompactHeader) {
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              TransportButtonsCluster()
              IconButton(onClick = onToggleExpand, modifier = Modifier.size(28.dp).testTag("timeline_toggle_expand")) {
                Icon(
                  imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                  contentDescription = "Toggle Timeline Size",
                  modifier = Modifier.size(17.dp),
                )
              }
            }
            FrameToolsCluster(Modifier.fillMaxWidth())
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            TransportButtonsCluster()
            FrameToolsCluster(Modifier.weight(1f))
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (isExpanded) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
          val layerColWidth = if (maxWidth < 520.dp) 132.dp else 160.dp
          val cellWidth = zoomConfig.cellWidthDp.dp
          val rowHeightDp = 32f
          val rowHeight = rowHeightDp.dp
          val bodyHeight =
            if (onResizeHeightDelta != null) {
              panelHeightDp.coerceIn(96f, 380f).dp
            } else {
              (visibleLayerEntries.size * 34 + 34).coerceIn(110, 210).dp
            }

          Row(modifier = Modifier.fillMaxWidth().height(bodyHeight)) {
            // Left Layer Header Column (Scrolls vertically in sync with Right Frame Tracks)
            Column(modifier = Modifier.width(layerColWidth).fillMaxHeight()) {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = scene.sceneName,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = onAddFolderLayer,
                  modifier = Modifier.size(20.dp).testTag("timeline_add_folder"),
                ) {
                  Icon(
                    Icons.Default.CreateNewFolder,
                    contentDescription = "Add Layer Folder",
                    modifier = Modifier.size(13.dp),
                  )
                }
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(layerVerticalScroll)) {
                  visibleLayerEntries.forEach { entry ->
                    TimelineLayerHeaderRow(
                      layer = entry.layer,
                      depth = entry.depth,
                      isSelected = entry.layer.layerId == activeLayerId,
                      isMultiSelected = entry.layer.layerId in selectedLayerIds,
                      onSelect = { onSelectFrame(currentFrame, entry.layer.layerId) },
                      onToggleMultiSelect = { onToggleLayerMultiSelect(entry.layer.layerId) },
                      onToggleVisibility = { onToggleLayerVisibility(entry.layer.layerId) },
                      onToggleLock = { onToggleLayerLock(entry.layer.layerId) },
                      onToggleFolderExpanded = { onToggleFolderExpanded(entry.layer.layerId) },
                      onDuplicateLayer = { onDuplicateLayer(entry.layer.layerId) },
                      modifier = Modifier.height(rowHeight),
                    )
                  }
                }
              }
            }

            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Right Virtualized Frames Grid + Drag-Scrubbable Ruler
            val density = LocalDensity.current
            val cellWidthPx = with(density) { cellWidth.toPx() }.coerceAtLeast(1f)
            val activeLayerObj = scene.layers.firstOrNull { it.layerId == activeLayerId }
            val selectedTween = activeLayerObj?.let { TimelineController.resolveTweenAt(it, currentFrame) }

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
              // Dedicated Drag-and-Drop Scrubbable Frame Ruler
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clipToBounds()
                    .testTag("timeline_ruler_scrub")
                    .pointerInput(cellWidthPx, frameCount) {
                      awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun scrubToX(localX: Float) {
                          val scrollOffsetTotal =
                            frameListState.firstVisibleItemIndex * cellWidthPx +
                              frameListState.firstVisibleItemScrollOffset
                          val targetFrame =
                            (((scrollOffsetTotal + localX) / cellWidthPx).toInt() + 1).coerceIn(1, frameCount)
                          onSelectFrame(targetFrame, null)
                        }
                        scrubToX(down.position.x)
                        down.consume()
                        while (true) {
                          val ev = awaitPointerEvent()
                          val ch = ev.changes.firstOrNull() ?: break
                          if (!ch.pressed) break
                          scrubToX(ch.position.x)
                          ch.consume()
                        }
                      }
                    },
              ) {
                val firstIdx = frameListState.firstVisibleItemIndex.coerceIn(0, frameNumbers.lastIndex)
                val scrollPx = frameListState.firstVisibleItemScrollOffset
                val visibleWindowCount = 60
                val endIdx = (firstIdx + visibleWindowCount).coerceAtMost(frameNumbers.lastIndex)
                Row(
                  modifier =
                    Modifier
                      .fillMaxHeight()
                      .offset { IntOffset(-scrollPx, 0) },
                ) {
                  for (idx in firstIdx..endIdx) {
                    val frameNum = frameNumbers[idx]
                    val isCurrent = frameNum == currentFrame
                    val inSelectedRange = selectedFrameRange.contains(frameNum)
                    Box(
                      modifier =
                        Modifier
                          .width(cellWidth)
                          .fillMaxHeight()
                          .background(
                            when {
                              isCurrent -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                              inSelectedRange && !selectedFrameRange.isSingleFrame ->
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                              else -> MaterialTheme.colorScheme.surfaceContainer
                            },
                          )
                          .testTag("timeline_ruler_$frameNum"),
                      contentAlignment = Alignment.Center,
                    ) {
                      if (frameNum == 1 || frameNum % rulerStep == 0) {
                        Text(
                          text = "$frameNum",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                          color =
                            if (isCurrent) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                        )
                      } else if (isCurrent) {
                        Box(
                          modifier =
                            Modifier
                              .size(6.dp)
                              .clip(CircleShape)
                              .background(MaterialTheme.colorScheme.error),
                        )
                      }
                      if (isCurrent) {
                        Box(
                          modifier =
                            Modifier
                              .align(Alignment.BottomCenter)
                              .fillMaxWidth()
                              .height(2.dp)
                              .background(MaterialTheme.colorScheme.error),
                        )
                      }
                    }
                  }
                }
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

              LazyRow(
                state = frameListState,
                modifier = Modifier.fillMaxWidth().weight(1f),
              ) {
                items(frameNumbers, key = { it }) { frameNum ->
                  val isCurrent = frameNum == currentFrame
                  val inSelectedRange = selectedFrameRange.contains(frameNum)

                  Column(
                    modifier = Modifier.width(cellWidth).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    // Vertically-synced Layer Frame Cells
                    Box(
                      modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                      contentAlignment = Alignment.TopStart,
                    ) {
                      Column(
                        modifier =
                          Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(align = Alignment.Top, unbounded = true)
                            .offset { IntOffset(0, -layerVerticalScroll.value) },
                      ) {
                        visibleLayerEntries.forEach { entry ->
                          val layer = entry.layer
                          val cellKind = TimelineController.resolveKeyframeStateAt(layer, frameNum)
                          val activeTweenHere = TimelineController.resolveTweenAt(layer, frameNum)
                          val isTweenEnd = TimelineController.isTweenEndFrame(layer, frameNum)
                          val isActiveLayer = layer.layerId == activeLayerId
                          val isSelectedCell = isCurrent && isActiveLayer
                          val isRangeSelectedCell = inSelectedRange && isActiveLayer && !selectedFrameRange.isSingleFrame
                          val isInSelectedTween =
                            isActiveLayer &&
                              selectedTween != null &&
                              frameNum in selectedTween.startFrame..selectedTween.endFrame
                          val exactFrame = layer.frames.firstOrNull { it.frameNumber == frameNum }
                          val nextKind =
                            if (cellKind == FrameCellKind.EXTENDED_CONTENT) {
                              TimelineController.resolveKeyframeStateAt(layer, frameNum + 1)
                            } else {
                              null
                            }
                          val isSpanEnd =
                            cellKind == FrameCellKind.EXTENDED_CONTENT &&
                              nextKind != FrameCellKind.EXTENDED_CONTENT &&
                              frameNum == scene.totalFrames.coerceAtMost(frameNum)

                          val tweenColor =
                            when (activeTweenHere?.tweenType) {
                              TweenType.MOTION -> Color(0xFF00B4D8)
                              TweenType.SHAPE -> Color(0xFF2EC4B6)
                              TweenType.CLASSIC -> MaterialTheme.colorScheme.tertiary
                              null -> MaterialTheme.colorScheme.tertiary
                            }

                          Box(
                            modifier =
                              Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .background(
                                  when {
                                    layer.layerType == LayerType.FOLDER ->
                                      MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
                                    isSelectedCell -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                    isRangeSelectedCell -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    isCurrent -> MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                                    activeTweenHere != null ->
                                      tweenColor.copy(alpha = if (isInSelectedTween) 0.24f else 0.14f)
                                    cellKind == FrameCellKind.CONTENT_KEYFRAME || cellKind == FrameCellKind.EXTENDED_CONTENT ->
                                      MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
                                    cellKind == FrameCellKind.BLANK_KEYFRAME || cellKind == FrameCellKind.EXTENDED_BLANK ->
                                      MaterialTheme.colorScheme.surfaceContainerLow
                                    else -> Color.Transparent
                                  },
                                )
                                .border(
                                  width = if (isSelectedCell || isRangeSelectedCell || isInSelectedTween) 1.dp else 0.5.dp,
                                  color =
                                    when {
                                      isSelectedCell -> MaterialTheme.colorScheme.primary
                                      isRangeSelectedCell -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                      isInSelectedTween -> tweenColor.copy(alpha = 0.75f)
                                      else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    },
                                )
                                .clickable { onSelectFrame(frameNum, layer.layerId) }
                                .testTag("timeline_cell_${layer.layerId}_$frameNum"),
                            contentAlignment = Alignment.Center,
                          ) {
                            if (layer.layerType != LayerType.FOLDER) {
                              when {
                                cellKind == FrameCellKind.TWEEN_KEYFRAME -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(tweenColor),
                                  )
                                }
                                isTweenEnd && activeTweenHere != null -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(tweenColor.copy(alpha = 0.85f)),
                                  )
                                }
                                cellKind == FrameCellKind.TWEEN_SPAN -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(tweenColor.copy(alpha = 0.82f)),
                                  )
                                }
                                cellKind == FrameCellKind.CONTENT_KEYFRAME -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurface),
                                  )
                                }
                                cellKind == FrameCellKind.BLANK_KEYFRAME -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                                  )
                                }
                                cellKind == FrameCellKind.EXTENDED_CONTENT && isSpanEnd -> {
                                  Box(
                                    modifier =
                                      Modifier
                                        .width(5.dp)
                                        .height(9.dp)
                                        .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                                  )
                                }
                                else -> Unit
                              }
                            }
                            if (exactFrame != null && exactFrame.label.isNotBlank()) {
                              Box(
                                modifier =
                                  Modifier
                                    .align(Alignment.TopEnd)
                                    .size(5.dp)
                                    .background(MaterialTheme.colorScheme.secondary),
                              )
                            }
                            if (isCurrent) {
                              Box(
                                modifier =
                                  Modifier
                                    .align(Alignment.CenterStart)
                                    .width(1.5.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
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
          }
        }
      }
      if (audioTracks.isNotEmpty() || lipSyncTracks.isNotEmpty()) {
        val currentMs = (((currentFrame - 1).coerceAtLeast(0)) * 1000L) / fps.coerceAtLeast(1)
        val activeClipsCount =
          audioTracks.count { tr ->
            !tr.isMuted && tr.clips.any { clip -> currentMs in clip.startTimeMs..clip.endTimeMs }
          }
        val activeVisemeSummary =
          lipSyncTracks
            .filter { it.isEnabled }
            .mapNotNull { tr ->
              val kf =
                tr.keyframes
                  .filter { (it.timeMs + tr.timingOffsetMs) <= currentMs }
                  .maxByOrNull { it.timeMs }
              kf?.let { "${tr.characterName}:${it.viseme.code}" }
            }
            .take(2)
            .joinToString(" • ")
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceContainer)
              .padding(horizontal = 8.dp, vertical = 2.dp)
              .testTag("timeline_audio_lipsync_strip"),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Audio: ${audioTracks.size} track(s) ($activeClipsCount active)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          if (activeVisemeSummary.isNotBlank()) {
            Text(
              text = "Visemes: $activeVisemeSummary",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TimelineLayerHeaderRow(
  layer: AnimationLayer,
  depth: Int,
  isSelected: Boolean,
  isMultiSelected: Boolean,
  onSelect: () -> Unit,
  onToggleMultiSelect: () -> Unit,
  onToggleVisibility: () -> Unit,
  onToggleLock: () -> Unit,
  onToggleFolderExpanded: () -> Unit,
  onDuplicateLayer: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .background(
          when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
            isMultiSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.36f)
            else -> Color.Transparent
          },
        )
        .clickable(onClick = onSelect)
        .padding(start = (4 + depth * 10).dp, end = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (layer.layerType == LayerType.FOLDER) {
      IconButton(onClick = onToggleFolderExpanded, modifier = Modifier.size(18.dp)) {
        Icon(
          imageVector = if (layer.isExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
          contentDescription = "Toggle Folder",
          modifier = Modifier.size(13.dp),
        )
      }
    }
    Box(
      modifier =
        Modifier
          .size(14.dp)
          .clip(CircleShape)
          .background(
            if (isMultiSelected) MaterialTheme.colorScheme.primary
            else Color(layer.outlineColorArgb.toInt()).copy(alpha = 0.25f),
          )
          .clickable(onClick = onToggleMultiSelect)
          .testTag("timeline_layer_multiselect_${layer.layerId}"),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector =
          when (layer.layerType) {
            LayerType.FOLDER -> if (layer.isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder
            else -> Icons.Default.Layers
          },
        contentDescription = "Select Layer",
        tint =
          when {
            isMultiSelected -> MaterialTheme.colorScheme.onPrimary
            layer.layerType == LayerType.GUIDE -> MaterialTheme.colorScheme.tertiary
            else -> Color(layer.outlineColorArgb.toInt())
          },
        modifier = Modifier.size(10.dp),
      )
    }
    Spacer(Modifier.width(4.dp))
    Text(
      text = layer.layerName,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    IconButton(onClick = onDuplicateLayer, modifier = Modifier.size(20.dp)) {
      Icon(
        imageVector = Icons.Default.ContentCopy,
        contentDescription = "Duplicate Layer",
        modifier = Modifier.size(11.dp),
      )
    }
    IconButton(onClick = onToggleVisibility, modifier = Modifier.size(20.dp)) {
      Icon(
        imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
        contentDescription = "Layer Visibility",
        modifier = Modifier.size(12.dp),
      )
    }
    IconButton(onClick = onToggleLock, modifier = Modifier.size(20.dp)) {
      Icon(
        imageVector = if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
        contentDescription = "Layer Lock",
        modifier = Modifier.size(12.dp),
      )
    }
  }
}
