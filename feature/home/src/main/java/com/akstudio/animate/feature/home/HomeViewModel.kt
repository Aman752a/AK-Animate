package com.akstudio.animate.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexEntity
import com.akstudio.animate.core.model.BackgroundMode
import com.akstudio.animate.core.model.CanvasPreset
import com.akstudio.animate.core.model.ProjectFactory
import com.akstudio.animate.core.model.StageBackground
import com.akstudio.animate.core.storage.ProjectStorageRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
  val recentProjects: List<ProjectIndexEntity> = emptyList(),
  val searchQuery: String = "",
  val isBusy: Boolean = false,
  val statusMessage: String? = null,
)

sealed interface HomeEvent {
  data class OpenWorkspace(val projectId: String, val preferRecovery: Boolean = false) : HomeEvent
}

class HomeViewModel(
  private val storageRepository: ProjectStorageRepository,
) : ViewModel() {

  private val searchQuery = MutableStateFlow("")
  private val isBusy = MutableStateFlow(false)
  private val statusMessage = MutableStateFlow<String?>(null)

  private val _events = MutableSharedFlow<HomeEvent>()
  val events = _events.asSharedFlow()

  val uiState: StateFlow<HomeUiState> =
    combine(
      storageRepository.recentProjects,
      searchQuery,
      isBusy,
      statusMessage,
    ) { projects, query, busy, msg ->
      val filtered =
        if (query.isBlank()) projects
        else projects.filter { it.projectName.contains(query, ignoreCase = true) }
      HomeUiState(
        recentProjects = filtered,
        searchQuery = query,
        isBusy = busy,
        statusMessage = msg,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = HomeUiState(),
    )

  fun onSearchQueryChanged(query: String) {
    searchQuery.value = query
  }

  fun clearStatusMessage() {
    statusMessage.value = null
  }

  fun createNewProject(
    name: String,
    width: Int,
    height: Int,
    fps: Int,
    backgroundMode: BackgroundMode,
    customBackgroundArgb: Long,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val template =
        ProjectFactory.createNewProject(
          projectName = name,
          canvasWidth = width,
          canvasHeight = height,
          fps = fps,
          background =
            StageBackground(
              mode = backgroundMode,
              colorArgb = if (backgroundMode == BackgroundMode.WHITE) 0xFFFFFFFF else customBackgroundArgb,
            ),
        )
      when (val res = storageRepository.createProject(name, width, height, fps, template)) {
        is StudioResult.Success -> {
          isBusy.value = false
          _events.emit(HomeEvent.OpenWorkspace(res.data.projectId, preferRecovery = false))
        }
        is StudioResult.Error -> {
          isBusy.value = false
          statusMessage.value = res.message
        }
      }
    }
  }

  fun createFromPreset(preset: CanvasPreset) {
    createNewProject(
      name = "Untitled ${preset.width}x${preset.height}",
      width = preset.width,
      height = preset.height,
      fps = 24,
      backgroundMode = BackgroundMode.WHITE,
      customBackgroundArgb = 0xFFFFFFFF,
    )
  }

  fun openProject(projectId: String, preferRecovery: Boolean = false) {
    viewModelScope.launch {
      _events.emit(HomeEvent.OpenWorkspace(projectId, preferRecovery))
    }
  }

  fun renameProject(projectId: String, newName: String) {
    viewModelScope.launch {
      when (val res = storageRepository.renameProject(projectId, newName)) {
        is StudioResult.Success -> statusMessage.value = "Project renamed"
        is StudioResult.Error -> statusMessage.value = res.message
      }
    }
  }

  fun duplicateProject(projectId: String) {
    viewModelScope.launch {
      when (val res = storageRepository.duplicateProject(projectId)) {
        is StudioResult.Success -> statusMessage.value = "Duplicated '${res.data.projectName}'"
        is StudioResult.Error -> statusMessage.value = res.message
      }
    }
  }

  fun backupProject(projectId: String) {
    viewModelScope.launch {
      when (val res = storageRepository.createBackup(projectId)) {
        is StudioResult.Success -> statusMessage.value = "Backup saved: ${res.data.name}"
        is StudioResult.Error -> statusMessage.value = res.message
      }
    }
  }

  fun deleteProject(projectId: String) {
    viewModelScope.launch {
      when (val res = storageRepository.deleteProject(projectId)) {
        is StudioResult.Success -> statusMessage.value = "Project deleted"
        is StudioResult.Error -> statusMessage.value = res.message
      }
    }
  }

  class Factory(
    private val storageRepository: ProjectStorageRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      HomeViewModel(storageRepository) as T
  }
}
