package com.akstudio.animate.feature.audio.undo

import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.undo.StudioUndoCommand

data class ProjectSnapshotAudioCommand(
  override val label: String,
  val before: AnimationProject,
  val after: AnimationProject,
) : StudioUndoCommand {
  override fun apply(project: AnimationProject): AnimationProject = after
  override fun revert(project: AnimationProject): AnimationProject = before
}

/**
 * Buffers continuous interactive pointer gestures (such as dragging or trimming an audio clip)
 * so that releasing the drag emits one atomic undo entry instead of dozens of per-frame entries.
 */
class GroupedAudioGestureSession {
  private var beforeSnapshot: AnimationProject? = null
  private var gestureLabel: String = "Edit Audio Clip"

  val isActive: Boolean
    get() = beforeSnapshot != null

  fun begin(project: AnimationProject, label: String) {
    if (beforeSnapshot == null) {
      beforeSnapshot = project
      gestureLabel = label
    }
  }

  fun finish(currentProject: AnimationProject): ProjectSnapshotAudioCommand? {
    val before = beforeSnapshot ?: return null
    beforeSnapshot = null
    if (before == currentProject) return null
    return ProjectSnapshotAudioCommand(label = gestureLabel, before = before, after = currentProject)
  }

  fun cancel(): AnimationProject? {
    val before = beforeSnapshot
    beforeSnapshot = null
    return before
  }
}
