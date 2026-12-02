package com.akstudio.animate.core.undo

import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.FrameType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface StudioUndoCommand {
  val label: String
  fun apply(project: AnimationProject): AnimationProject
  fun revert(project: AnimationProject): AnimationProject
}

data class AddObjectsCommand(
  val sceneId: String,
  val layerId: String,
  val frameNumber: Int,
  val addedObjects: List<AnimationObject>,
  override val label: String,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject =
    mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      val existingIds = list.mapTo(HashSet()) { it.objectId }
      list + addedObjects.filterNot { it.objectId in existingIds }
    }

  override fun revert(project: AnimationProject): AnimationProject {
    val removeIds = addedObjects.mapTo(HashSet()) { it.objectId }
    return mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.filterNot { it.objectId in removeIds }
    }
  }
}

data class DeleteObjectsCommand(
  val sceneId: String,
  val layerId: String,
  val frameNumber: Int,
  val deletedEntries: List<Pair<Int, AnimationObject>>,
  override val label: String,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject {
    val removeIds = deletedEntries.mapTo(HashSet()) { it.second.objectId }
    return mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.filterNot { it.objectId in removeIds }
    }
  }

  override fun revert(project: AnimationProject): AnimationProject =
    mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      val mutable = list.toMutableList()
      deletedEntries.sortedBy { it.first }.forEach { (idx, obj) ->
        if (mutable.none { it.objectId == obj.objectId }) {
          mutable.add(idx.coerceIn(0, mutable.size), obj)
        }
      }
      mutable
    }
}

data class UpdateObjectsCommand(
  val sceneId: String,
  val layerId: String,
  val frameNumber: Int,
  val beforeObjects: List<AnimationObject>,
  val afterObjects: List<AnimationObject>,
  override val label: String,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject {
    val map = afterObjects.associateBy { it.objectId }
    return mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.map { map[it.objectId] ?: it }
    }
  }

  override fun revert(project: AnimationProject): AnimationProject {
    val map = beforeObjects.associateBy { it.objectId }
    return mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.map { map[it.objectId] ?: it }
    }
  }
}

data class ReplaceFrameObjectsCommand(
  val sceneId: String,
  val layerId: String,
  val frameNumber: Int,
  val removedIds: Set<String>,
  val replacementObjects: List<AnimationObject>,
  val restoredObjects: List<AnimationObject>,
  override val label: String,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject =
    mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.filterNot { it.objectId in removedIds } + replacementObjects
    }

  override fun revert(project: AnimationProject): AnimationProject {
    val replacementIds = replacementObjects.mapTo(HashSet()) { it.objectId }
    return mutateFrameObjects(project, sceneId, layerId, frameNumber) { list ->
      list.filterNot { it.objectId in replacementIds } + restoredObjects
    }
  }
}

data class BatchEraseFrameCommand(
  val sceneId: String,
  val layerId: String,
  val frameNumber: Int,
  val beforeObjects: List<AnimationObject>,
  val afterObjects: List<AnimationObject>,
  override val label: String,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject =
    mutateFrameObjects(project, sceneId, layerId, frameNumber) { afterObjects }

  override fun revert(project: AnimationProject): AnimationProject =
    mutateFrameObjects(project, sceneId, layerId, frameNumber) { beforeObjects }
}

private data class ProjectSnapshotCommand(
  override val label: String,
  val before: AnimationProject,
  val after: AnimationProject,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject = after
  override fun revert(project: AnimationProject): AnimationProject = before
}

private fun mutateFrameObjects(
  project: AnimationProject,
  sceneId: String,
  layerId: String,
  frameNumber: Int,
  transform: (List<AnimationObject>) -> List<AnimationObject>,
): AnimationProject {
  fun mutateLayers(layers: List<com.akstudio.animate.core.model.AnimationLayer>): List<com.akstudio.animate.core.model.AnimationLayer> =
    layers.map { layer ->
      if (layer.layerId != layerId) return@map layer
      val exact = layer.frames.firstOrNull { it.frameNumber == frameNumber }
      val baseFrame =
        exact
          ?: resolveFrameSnapshot(layer.frames, frameNumber)?.copy(
            frameNumber = frameNumber,
            frameType = FrameType.KEYFRAME,
          )
          ?: AnimationFrame(frameNumber = frameNumber, frameType = FrameType.KEYFRAME)
      val updatedObjects = transform(baseFrame.objects)
      val updatedFrame =
        baseFrame.copy(
          frameType = if (updatedObjects.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
          objects = updatedObjects,
        )
      val mergedFrames =
        (layer.frames.filterNot { it.frameNumber == frameNumber } + updatedFrame).sortedBy { it.frameNumber }
      layer.copy(frames = mergedFrames)
    }

  if (project.scenes.any { it.sceneId == sceneId }) {
    val scenes =
      project.scenes.map { scene ->
        if (scene.sceneId != sceneId) return@map scene
        scene.copy(layers = mutateLayers(scene.layers))
      }
    return project.copy(scenes = scenes)
  }

  val now = System.currentTimeMillis()
  val symbols =
    project.symbols.map { symbol ->
      if (symbol.symbolId != sceneId) return@map symbol
      symbol.copy(layers = mutateLayers(symbol.layers), updatedAtMillis = now)
    }
  return project.copy(symbols = symbols)
}

private fun resolveFrameSnapshot(frames: List<AnimationFrame>, frameNumber: Int): AnimationFrame? {
  var candidate: AnimationFrame? = null
  for (frame in frames.sortedBy { it.frameNumber }) {
    if (frame.frameNumber <= frameNumber) candidate = frame else break
  }
  return candidate
}

data class HistoryEntry(
  val id: String,
  val label: String,
  val timestampMillis: Long,
  val command: StudioUndoCommand? = null,
)

data class UndoUiState(
  val entries: List<HistoryEntry> = emptyList(),
  val currentIndex: Int = -1,
) {
  val canUndo: Boolean get() = currentIndex > 0
  val canRedo: Boolean get() = currentIndex in 0 until entries.lastIndex
  val nextUndoLabel: String? get() = if (canUndo) entries[currentIndex].label else null
  val nextRedoLabel: String? get() = if (canRedo) entries[currentIndex + 1].label else null
}

class UndoManager(private val maxHistorySize: Int = 120) {
  private val _state = MutableStateFlow(UndoUiState())
  val state: StateFlow<UndoUiState> = _state.asStateFlow()

  private var currentProject: AnimationProject? = null

  fun initialize(initialProject: AnimationProject) {
    currentProject = initialProject
    val initialEntry =
      HistoryEntry(
        id = "hist_0",
        label = "Open Project",
        timestampMillis = System.currentTimeMillis(),
        command = null,
      )
    _state.value = UndoUiState(entries = listOf(initialEntry), currentIndex = 0)
  }

  fun execute(command: StudioUndoCommand): AnimationProject? {
    val base = currentProject ?: return null
    val next = command.apply(base)
    currentProject = next
    pushHistoryEntry(command.label, command)
    return next
  }

  fun recordCommandApplied(command: StudioUndoCommand, resultingProject: AnimationProject) {
    currentProject = resultingProject
    pushHistoryEntry(command.label, command)
  }

  fun record(label: String, projectSnapshot: AnimationProject) {
    val before = currentProject
    currentProject = projectSnapshot
    val cmd = if (before != null) ProjectSnapshotCommand(label, before, projectSnapshot) else null
    pushHistoryEntry(label, cmd)
  }

  private fun pushHistoryEntry(label: String, command: StudioUndoCommand?) {
    val current = _state.value
    val truncated =
      if (current.currentIndex >= 0 && current.currentIndex < current.entries.size) {
        current.entries.subList(0, current.currentIndex + 1)
      } else {
        emptyList()
      }
    val nextEntry =
      HistoryEntry(
        id = "hist_${System.nanoTime()}",
        label = label,
        timestampMillis = System.currentTimeMillis(),
        command = command,
      )
    val updated = (truncated + nextEntry).takeLast(maxHistorySize)
    _state.value = UndoUiState(entries = updated, currentIndex = updated.lastIndex)
  }

  fun undo(): AnimationProject? {
    val current = _state.value
    val project = currentProject ?: return null
    if (!current.canUndo) return null
    val entry = current.entries[current.currentIndex]
    val reverted = entry.command?.revert(project) ?: project
    currentProject = reverted
    _state.value = current.copy(currentIndex = current.currentIndex - 1)
    return reverted
  }

  fun redo(): AnimationProject? {
    val current = _state.value
    val project = currentProject ?: return null
    if (!current.canRedo) return null
    val nextIndex = current.currentIndex + 1
    val entry = current.entries[nextIndex]
    val applied = entry.command?.apply(project) ?: project
    currentProject = applied
    _state.value = current.copy(currentIndex = nextIndex)
    return applied
  }

  fun jumpTo(index: Int): AnimationProject? {
    val current = _state.value
    if (index !in current.entries.indices) return null
    var proj = currentProject ?: return null
    var cursor = current.currentIndex
    while (cursor > index) {
      proj = current.entries[cursor].command?.revert(proj) ?: proj
      cursor--
    }
    while (cursor < index) {
      cursor++
      proj = current.entries[cursor].command?.apply(proj) ?: proj
    }
    currentProject = proj
    _state.value = current.copy(currentIndex = index)
    return proj
  }
}
