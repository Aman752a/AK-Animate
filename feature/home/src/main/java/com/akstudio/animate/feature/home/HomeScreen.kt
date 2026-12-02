package com.akstudio.animate.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akstudio.animate.core.common.ColorSwatchChip
import com.akstudio.animate.core.common.StudioSwatches
import com.akstudio.animate.core.common.TimecodeFormatter
import com.akstudio.animate.core.database.ProjectIndexEntity
import com.akstudio.animate.core.model.BackgroundMode
import com.akstudio.animate.core.model.CanvasPreset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  viewModel: HomeViewModel,
  onOpenProject: (projectId: String, preferRecovery: Boolean) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var showNewProjectDialog by remember { mutableStateOf(false) }
  var projectToRename by remember { mutableStateOf<ProjectIndexEntity?>(null) }
  var projectToDelete by remember { mutableStateOf<ProjectIndexEntity?>(null) }

  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      when (event) {
        is HomeEvent.OpenWorkspace -> onOpenProject(event.projectId, event.preferRecovery)
      }
    }
  }

  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.size(36.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Default.Animation,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
            Spacer(Modifier.width(12.dp))
            Column {
              Text(
                text = "AK Animate Studio",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "2D Vector & Frame Authoring",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        actions = {
          IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("home_settings_button"),
          ) {
            Icon(Icons.Default.Settings, contentDescription = "Studio Preferences")
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ),
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { showNewProjectDialog = true },
        modifier = Modifier.testTag("new_project_fab"),
        containerColor = MaterialTheme.colorScheme.primary,
      ) {
        Icon(Icons.Default.Add, contentDescription = "Create New Animation Project")
      }
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
    ) {
      val isWide = maxWidth >= 720.dp

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        item {
          StudioHeroBanner(
            onCreateClick = { showNewProjectDialog = true },
            isWide = isWide,
          )
        }

        item {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "QUICK START PRESETS",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              items(CanvasPreset.entries) { preset ->
                PresetCard(
                  preset = preset,
                  onClick = { viewModel.createFromPreset(preset) },
                )
              }
            }
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "RECENT PROJECTS (${state.recentProjects.size})",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            OutlinedTextField(
              value = state.searchQuery,
              onValueChange = viewModel::onSearchQueryChanged,
              placeholder = { Text("Filter .akani projects...") },
              leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
              singleLine = true,
              modifier = Modifier.widthIn(max = 280.dp).testTag("home_search_input"),
            )
          }
        }

        if (state.recentProjects.isEmpty()) {
          item {
            EmptyProjectsCard(onCreateClick = { showNewProjectDialog = true })
          }
        } else {
          items(state.recentProjects, key = { it.projectId }) { project ->
            ProjectIndexCard(
              project = project,
              onOpen = { viewModel.openProject(project.projectId, preferRecovery = false) },
              onRecover = { viewModel.openProject(project.projectId, preferRecovery = true) },
              onRename = { projectToRename = project },
              onDuplicate = { viewModel.duplicateProject(project.projectId) },
              onBackup = { viewModel.backupProject(project.projectId) },
              onDelete = { projectToDelete = project },
            )
          }
        }
      }
    }
  }

  if (showNewProjectDialog) {
    NewProjectDialog(
      onDismiss = { showNewProjectDialog = false },
      onCreate = { name, w, h, fps, bgMode, bgColor ->
        showNewProjectDialog = false
        viewModel.createNewProject(name, w, h, fps, bgMode, bgColor)
      },
    )
  }

  projectToRename?.let { entity ->
    RenameProjectDialog(
      currentName = entity.projectName,
      onDismiss = { projectToRename = null },
      onConfirm = { newName ->
        projectToRename = null
        viewModel.renameProject(entity.projectId, newName)
      },
    )
  }

  projectToDelete?.let { entity ->
    AlertDialog(
      onDismissRequest = { projectToDelete = null },
      title = { Text("Delete Project?") },
      text = { Text("Remove '${entity.projectName}' and its .akani archive from local storage? Backups remain untouched.") },
      confirmButton = {
        Button(
          onClick = {
            projectToDelete = null
            viewModel.deleteProject(entity.projectId)
          },
          modifier = Modifier.testTag("confirm_delete_project"),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { projectToDelete = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun StudioHeroBanner(
  onCreateClick: () -> Unit,
  isWide: Boolean,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    tonalElevation = 4.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .background(
            Brush.linearGradient(
              colors =
                listOf(
                  MaterialTheme.colorScheme.surfaceContainerHigh,
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                ),
            ),
          )
          .padding(20.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Production Workspace",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
          )
          Spacer(Modifier.height(6.dp))
          Text(
            text = "Multi-layer timeline, vector & pressure-sensitive brush engine, symbols, and offline .akani archives.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (!isWide) {
            Spacer(Modifier.height(14.dp))
            Button(
              onClick = onCreateClick,
              modifier = Modifier.testTag("hero_new_project_button"),
            ) {
              Icon(Icons.Default.MovieCreation, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text("New Animation Project")
            }
          }
        }
        if (isWide) {
          Spacer(Modifier.width(24.dp))
          Button(
            onClick = onCreateClick,
            modifier = Modifier.testTag("hero_new_project_button"),
          ) {
            Icon(Icons.Default.MovieCreation, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("New Animation Project")
          }
        }
      }
    }
  }
}

@Composable
private fun PresetCard(
  preset: CanvasPreset,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.width(176.dp).testTag("preset_${preset.name.lowercase()}"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = preset.label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "${preset.width} × ${preset.height} px • 24 fps",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
      )
    }
  }
}

@Composable
private fun EmptyProjectsCard(onCreateClick: () -> Unit) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Default.FolderOpen,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(40.dp),
      )
      Text(
        text = "No .akani Projects Yet",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = "Create a new scene or pick a resolution preset above to launch the Studio Workspace.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      OutlinedButton(onClick = onCreateClick) {
        Icon(Icons.Default.Add, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Create Project")
      }
    }
  }
}

@Composable
private fun ProjectIndexCard(
  project: ProjectIndexEntity,
  onOpen: () -> Unit,
  onRecover: () -> Unit,
  onRename: () -> Unit,
  onDuplicate: () -> Unit,
  onBackup: () -> Unit,
  onDelete: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }

  Card(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).testTag("project_card_${project.projectId}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = project.projectName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${project.canvasWidth}×${project.canvasHeight} • ${project.fps} FPS • ${project.sceneCount} Scene(s) • ${TimecodeFormatter.formatRelativeDate(project.updatedAtMillis)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (project.hasAutoSaveRecovery) {
          AssistChip(
            onClick = onRecover,
            label = { Text("Recover Auto-Save") },
            leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp)) },
          )
        }
      }

      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(Icons.Default.MoreVert, contentDescription = "Project Actions")
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
          DropdownMenuItem(
            text = { Text("Open in Workspace") },
            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onOpen()
            },
          )
          DropdownMenuItem(
            text = { Text("Rename") },
            leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onRename()
            },
          )
          DropdownMenuItem(
            text = { Text("Duplicate") },
            leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onDuplicate()
            },
          )
          DropdownMenuItem(
            text = { Text("Backup .akani") },
            leadingIcon = { Icon(Icons.Default.Backup, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onBackup()
            },
          )
          DropdownMenuItem(
            text = { Text("Delete") },
            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onDelete()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun NewProjectDialog(
  onDismiss: () -> Unit,
  onCreate: (String, Int, Int, Int, BackgroundMode, Long) -> Unit,
) {
  var name by remember { mutableStateOf("My Animation") }
  var widthText by remember { mutableStateOf("1920") }
  var heightText by remember { mutableStateOf("1080") }
  var selectedFps by remember { mutableStateOf(24) }
  var backgroundMode by remember { mutableStateOf(BackgroundMode.WHITE) }
  var customBgColor by remember { mutableStateOf(0xFF1E293B) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New Animation Project") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Project Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("new_project_name_input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = widthText,
            onValueChange = { widthText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Width (px)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = heightText,
            onValueChange = { heightText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Height (px)") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Text("Frame Rate (FPS)", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(12, 24, 30, 60).forEach { fps ->
            FilterChip(
              selected = selectedFps == fps,
              onClick = { selectedFps = fps },
              label = { Text("$fps") },
            )
          }
        }
        Text("Stage Background", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          BackgroundMode.entries.forEach { mode ->
            FilterChip(
              selected = backgroundMode == mode,
              onClick = { backgroundMode = mode },
              label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
            )
          }
        }
        if (backgroundMode == BackgroundMode.CUSTOM) {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioSwatches.defaultPalette.take(6).forEach { argb ->
              ColorSwatchChip(
                colorArgb = argb,
                isSelected = customBgColor == argb,
                contentDescription = "Select custom stage color",
                onClick = { customBgColor = argb },
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val w = widthText.toIntOrNull()?.coerceIn(64, 7680) ?: 1920
          val h = heightText.toIntOrNull()?.coerceIn(64, 4320) ?: 1080
          onCreate(name, w, h, selectedFps, backgroundMode, customBgColor)
        },
        modifier = Modifier.testTag("create_project_confirm_button"),
      ) {
        Text("Create")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun RenameProjectDialog(
  currentName: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember { mutableStateOf(currentName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename Project") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("New Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { onConfirm(name) }) { Text("Save") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
