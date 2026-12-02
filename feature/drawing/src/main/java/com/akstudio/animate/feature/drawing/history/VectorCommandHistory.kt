package com.akstudio.animate.feature.drawing.history

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.undo.AddObjectsCommand
import com.akstudio.animate.core.undo.BatchEraseFrameCommand
import com.akstudio.animate.core.undo.DeleteObjectsCommand
import com.akstudio.animate.core.undo.ReplaceFrameObjectsCommand
import com.akstudio.animate.core.undo.StudioUndoCommand
import com.akstudio.animate.core.undo.UpdateObjectsCommand

object VectorCommandHistory {

  fun addObject(
    sceneId: String,
    layerId: String,
    frameNumber: Int,
    obj: AnimationObject,
    label: String,
  ): StudioUndoCommand =
    AddObjectsCommand(
      sceneId = sceneId,
      layerId = layerId,
      frameNumber = frameNumber,
      addedObjects = listOf(obj),
      label = label,
    )

  fun deleteObjects(
    sceneId: String,
    layerId: String,
    frameNumber: Int,
    currentObjects: List<AnimationObject>,
    removeIds: Set<String>,
    label: String,
  ): StudioUndoCommand {
    val entries =
      currentObjects.mapIndexedNotNull { idx, obj ->
        if (obj.objectId in removeIds) idx to obj else null
      }
    return DeleteObjectsCommand(
      sceneId = sceneId,
      layerId = layerId,
      frameNumber = frameNumber,
      deletedEntries = entries,
      label = label,
    )
  }

  fun updateObjects(
    sceneId: String,
    layerId: String,
    frameNumber: Int,
    currentObjects: List<AnimationObject>,
    updatedObjects: List<AnimationObject>,
    label: String,
  ): StudioUndoCommand {
    val updatedIds = updatedObjects.mapTo(HashSet()) { it.objectId }
    val before = currentObjects.filter { it.objectId in updatedIds }
    return UpdateObjectsCommand(
      sceneId = sceneId,
      layerId = layerId,
      frameNumber = frameNumber,
      beforeObjects = before,
      afterObjects = updatedObjects,
      label = label,
    )
  }

  fun replaceObjects(
    sceneId: String,
    layerId: String,
    frameNumber: Int,
    currentObjects: List<AnimationObject>,
    removedIds: Set<String>,
    replacementObjects: List<AnimationObject>,
    label: String,
  ): StudioUndoCommand {
    val restored = currentObjects.filter { it.objectId in removedIds }
    return ReplaceFrameObjectsCommand(
      sceneId = sceneId,
      layerId = layerId,
      frameNumber = frameNumber,
      removedIds = removedIds,
      replacementObjects = replacementObjects,
      restoredObjects = restored,
      label = label,
    )
  }

  fun batchErase(
    sceneId: String,
    layerId: String,
    frameNumber: Int,
    beforeObjects: List<AnimationObject>,
    afterObjects: List<AnimationObject>,
    label: String = "Erase Stroke",
  ): StudioUndoCommand =
    BatchEraseFrameCommand(
      sceneId = sceneId,
      layerId = layerId,
      frameNumber = frameNumber,
      beforeObjects = beforeObjects,
      afterObjects = afterObjects,
      label = label,
    )
}
