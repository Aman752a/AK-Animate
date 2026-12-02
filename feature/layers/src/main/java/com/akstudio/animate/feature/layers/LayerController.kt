package com.akstudio.animate.feature.layers

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.LayerType
import com.akstudio.animate.core.model.Scene

data class VisibleLayerNode(
  val layer: AnimationLayer,
  val depth: Int,
)

object LayerController {

  val layerColorPalette: List<Long> =
    listOf(
      0xFF00D2FF,
      0xFFFF6B4A,
      0xFF6C63FF,
      0xFF2EC4B6,
      0xFFFFBF69,
      0xFFE63946,
      0xFFA8DADC,
      0xFFB5179E,
    )

  fun addLayer(
    scene: Scene,
    layerType: LayerType = LayerType.NORMAL,
    customName: String? = null,
    parentFolderId: String? = null,
  ): Pair<Scene, AnimationLayer> {
    val index = scene.layers.size + 1
    val defaultPrefix =
      when (layerType) {
        LayerType.NORMAL -> "Layer"
        LayerType.FOLDER -> "Folder"
        LayerType.GUIDE -> "Guide"
        LayerType.MASK -> "Mask"
        LayerType.MASKED -> "Masked"
        LayerType.AUDIO -> "Audio"
      }
    val layerColor = layerColorPalette[(index - 1) % layerColorPalette.size]
    val newLayer =
      AnimationLayer(
        layerId = IdGenerator.newId("layer"),
        layerName = customName ?: "$defaultPrefix $index",
        layerType = layerType,
        parentFolderId = if (layerType == LayerType.FOLDER) null else parentFolderId,
        outlineColorArgb = layerColor,
        frames = listOf(AnimationFrame(frameNumber = 1, frameType = FrameType.BLANK_KEYFRAME)),
      )
    val updatedLayers =
      if (parentFolderId != null && layerType != LayerType.FOLDER) {
        val parentIdx = scene.layers.indexOfFirst { it.layerId == parentFolderId }
        if (parentIdx >= 0) {
          val mutable = scene.layers.toMutableList()
          mutable.add(parentIdx + 1, newLayer)
          mutable
        } else {
          listOf(newLayer) + scene.layers
        }
      } else {
        listOf(newLayer) + scene.layers
      }
    return scene.copy(layers = updatedLayers) to newLayer
  }

  fun toggleVisibility(scene: Scene, layerId: String): Scene =
    scene.copy(
      layers =
        scene.layers.map {
          if (it.layerId == layerId) it.copy(isVisible = !it.isVisible) else it
        },
    )

  fun toggleLock(scene: Scene, layerId: String): Scene =
    scene.copy(
      layers =
        scene.layers.map {
          if (it.layerId == layerId) it.copy(isLocked = !it.isLocked) else it
        },
    )

  fun renameLayer(scene: Scene, layerId: String, newName: String): Scene {
    val clean = newName.trim().ifBlank { return scene }
    return scene.copy(
      layers =
        scene.layers.map {
          if (it.layerId == layerId) it.copy(layerName = clean) else it
        },
    )
  }

  fun duplicateLayer(scene: Scene, layerId: String): Pair<Scene, AnimationLayer?> {
    val idx = scene.layers.indexOfFirst { it.layerId == layerId }
    if (idx < 0) return scene to null
    val source = scene.layers[idx]
    val clonedFrames =
      source.frames.map { frame ->
        frame.copy(
          objects = frame.objects.map { obj -> obj.copy(objectId = IdGenerator.newId("obj")) },
        )
      }
    val cloned =
      source.copy(
        layerId = IdGenerator.newId("layer"),
        layerName = "${source.layerName} Copy",
        frames = clonedFrames,
      )
    val mutable = scene.layers.toMutableList()
    mutable.add(idx, cloned)
    return scene.copy(layers = mutable) to cloned
  }

  fun setLayerColor(scene: Scene, layerId: String, colorArgb: Long): Scene =
    scene.copy(
      layers =
        scene.layers.map {
          if (it.layerId == layerId) it.copy(outlineColorArgb = colorArgb) else it
        },
    )

  fun toggleFolderExpanded(scene: Scene, folderId: String): Scene =
    scene.copy(
      layers =
        scene.layers.map {
          if (it.layerId == folderId && it.layerType == LayerType.FOLDER) {
            it.copy(isExpanded = !it.isExpanded)
          } else {
            it
          }
        },
    )

  fun assignLayerToFolder(scene: Scene, layerId: String, folderId: String?): Scene {
    val target = scene.layers.firstOrNull { it.layerId == layerId } ?: return scene
    if (target.layerType == LayerType.FOLDER || layerId == folderId) return scene
    val validFolderId = folderId?.takeIf { fid -> scene.layers.any { it.layerId == fid && it.layerType == LayerType.FOLDER } }
    val withoutTarget = scene.layers.filterNot { it.layerId == layerId }.toMutableList()
    val updatedLayer = target.copy(parentFolderId = validFolderId)
    if (validFolderId != null) {
      val folderIdx = withoutTarget.indexOfFirst { it.layerId == validFolderId }
      if (folderIdx >= 0) {
        withoutTarget.add(folderIdx + 1, updatedLayer)
      } else {
        withoutTarget.add(0, updatedLayer)
      }
    } else {
      withoutTarget.add(0, updatedLayer)
    }
    return scene.copy(layers = withoutTarget)
  }

  fun moveLayer(scene: Scene, layerId: String, delta: Int): Scene {
    val idx = scene.layers.indexOfFirst { it.layerId == layerId }
    if (idx < 0) return scene
    val target = (idx + delta).coerceIn(0, scene.layers.lastIndex)
    return reorderLayer(scene, idx, target)
  }

  fun reorderLayer(scene: Scene, fromIndex: Int, toIndex: Int): Scene {
    if (fromIndex !in scene.layers.indices) return scene
    val safeTarget = toIndex.coerceIn(0, scene.layers.lastIndex)
    if (fromIndex == safeTarget) return scene
    val mutable = scene.layers.toMutableList()
    val removed = mutable.removeAt(fromIndex)
    mutable.add(safeTarget, removed)
    return scene.copy(layers = mutable)
  }

  fun deleteLayer(scene: Scene, layerId: String): Scene {
    if (scene.layers.size <= 1) return scene
    val remaining =
      scene.layers
        .filterNot { it.layerId == layerId }
        .map { layer ->
          if (layer.parentFolderId == layerId) layer.copy(parentFolderId = null) else layer
        }
    return if (remaining.isEmpty()) scene else scene.copy(layers = remaining)
  }

  fun isLayerEffectivelyLocked(layer: AnimationLayer, layers: List<AnimationLayer>): Boolean {
    if (layer.isLocked) return true
    val byId = layers.associateBy { it.layerId }
    var parentId = layer.parentFolderId
    var guard = 0
    while (parentId != null && guard < 16) {
      val parent = byId[parentId] ?: break
      if (parent.isLocked) return true
      parentId = parent.parentFolderId
      guard++
    }
    return false
  }

  fun visibleTimelineLayers(layers: List<AnimationLayer>): List<VisibleLayerNode> {
    val byId = layers.associateBy { it.layerId }
    val result = mutableListOf<VisibleLayerNode>()
    for (layer in layers) {
      var depth = 0
      var collapsedAncestor = false
      var parentId = layer.parentFolderId
      var guard = 0
      while (parentId != null && guard < 16) {
        val parent = byId[parentId] ?: break
        depth++
        if (!parent.isExpanded) {
          collapsedAncestor = true
          break
        }
        parentId = parent.parentFolderId
        guard++
      }
      if (!collapsedAncestor) {
        result.add(VisibleLayerNode(layer = layer, depth = depth))
      }
    }
    return result
  }
}
