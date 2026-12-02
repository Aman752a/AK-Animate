package com.akstudio.animate.feature.symbols

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.model.Symbol
import kotlin.math.max

object SymbolEngine {

  fun collectDirectChildSymbolIds(symbol: Symbol): Set<String> {
    val ids = LinkedHashSet<String>()
    for (layer in symbol.layers) {
      for (frame in layer.frames) {
        for (obj in frame.objects) {
          if (obj.objectType == ObjectType.SYMBOL_INSTANCE && obj.symbolId != null) {
            ids.add(obj.symbolId!!)
          }
        }
      }
    }
    return ids
  }

  fun collectTransitiveDependencies(
    symbolId: String,
    symbolsById: Map<String, Symbol>,
  ): Set<String> {
    val visited = LinkedHashSet<String>()
    val stack = ArrayDeque<String>()
    val root = symbolsById[symbolId] ?: return emptySet()
    collectDirectChildSymbolIds(root).forEach { stack.addLast(it) }
    while (stack.isNotEmpty()) {
      val current = stack.removeLast()
      if (!visited.add(current)) continue
      val childSym = symbolsById[current] ?: continue
      for (grandChildId in collectDirectChildSymbolIds(childSym)) {
        if (grandChildId !in visited) {
          stack.addLast(grandChildId)
        }
      }
    }
    return visited
  }

  /**
   * Returns true if placing/inserting [candidateChildSymbolId] inside [targetParentSymbolId]
   * would create a self-reference or ancestor cycle.
   */
  fun wouldCreateCycle(
    symbols: List<Symbol>,
    targetParentSymbolId: String?,
    candidateChildSymbolId: String,
  ): Boolean {
    if (targetParentSymbolId == null) return false
    if (targetParentSymbolId == candidateChildSymbolId) return true
    val symbolsById = symbols.associateBy { it.symbolId }
    val descendantsOfCandidate = collectTransitiveDependencies(candidateChildSymbolId, symbolsById)
    return targetParentSymbolId in descendantsOfCandidate
  }

  fun wouldObjectsCreateCycle(
    symbols: List<Symbol>,
    targetParentSymbolId: String?,
    objects: List<AnimationObject>,
  ): Boolean {
    if (targetParentSymbolId == null) return false
    return objects.any { obj ->
      obj.objectType == ObjectType.SYMBOL_INSTANCE &&
        obj.symbolId != null &&
        wouldCreateCycle(symbols, targetParentSymbolId, obj.symbolId!!)
    }
  }

  fun createInstance(
    symbol: Symbol,
    centerX: Float,
    centerY: Float,
    customName: String? = null,
  ): AnimationObject {
    val bounds = computeSymbolFirstFrameBounds(symbol)
    val w = max(32f, bounds[2] - bounds[0])
    val h = max(32f, bounds[3] - bounds[1])
    val x = centerX - w * symbol.registrationX
    val y = centerY - h * symbol.registrationY
    return AnimationObject(
      objectId = IdGenerator.newId("symInst"),
      name = customName?.takeIf { it.isNotBlank() } ?: symbol.symbolName,
      objectType = ObjectType.SYMBOL_INSTANCE,
      x = x,
      y = y,
      width = w,
      height = h,
      pivotOffsetX = symbol.registrationX,
      pivotOffsetY = symbol.registrationY,
      symbolId = symbol.symbolId,
    )
  }

  fun swapSymbolInstance(
    instance: AnimationObject,
    targetSymbol: Symbol,
  ): AnimationObject =
    instance.copy(
      symbolId = targetSymbol.symbolId,
      name = targetSymbol.symbolName,
      pivotOffsetX = targetSymbol.registrationX,
      pivotOffsetY = targetSymbol.registrationY,
    )

  fun duplicateSymbol(
    source: Symbol,
    existingSymbols: List<Symbol>,
  ): Symbol {
    val existingNames = existingSymbols.mapTo(HashSet()) { it.symbolName }
    var candidate = "${source.symbolName} Copy"
    var idx = 2
    while (candidate in existingNames) {
      candidate = "${source.symbolName} Copy $idx"
      idx++
    }
    val now = System.currentTimeMillis()
    val layerIdMap = source.layers.associate { it.layerId to IdGenerator.newId("symlayer") }
    val objIdMap = HashMap<String, String>()
    source.layers.forEach { layer ->
      layer.frames.forEach { frame ->
        frame.objects.forEach { obj ->
          objIdMap.getOrPut(obj.objectId) { IdGenerator.newId("obj") }
        }
      }
    }
    val rigIdMap = source.rigs.associate { it.rigId to IdGenerator.newId("rig") }
    val clonedLayers =
      source.layers.map { layer ->
        layer.copy(
          layerId = layerIdMap[layer.layerId] ?: IdGenerator.newId("symlayer"),
          frames =
            layer.frames.map { frame ->
              frame.copy(
                objects =
                  frame.objects.map { obj ->
                    obj.copy(objectId = objIdMap[obj.objectId] ?: IdGenerator.newId("obj"))
                  },
                rigKeyframes =
                  frame.rigKeyframes.map { rk ->
                    rk.copy(rigId = rigIdMap[rk.rigId] ?: rk.rigId)
                  },
              )
            },
        )
      }
    val clonedRigs =
      source.rigs.map { rig ->
        rig.copy(
          rigId = rigIdMap[rig.rigId] ?: IdGenerator.newId("rig"),
          layerId = rig.layerId?.let { layerIdMap[it] ?: it },
          skinBindings =
            rig.skinBindings.map { binding ->
              val mappedObjId = objIdMap[binding.objectId] ?: binding.objectId
              binding.copy(
                objectId = mappedObjId,
                bindObjectSnapshot = binding.bindObjectSnapshot?.copy(objectId = mappedObjId),
              )
            },
        )
      }
    return source.copy(
      symbolId = IdGenerator.newId("sym"),
      symbolName = candidate,
      layers = clonedLayers,
      rigs = clonedRigs,
      createdAtMillis = now,
      updatedAtMillis = now,
    )
  }

  fun renameSymbol(
    project: AnimationProject,
    symbolId: String,
    newName: String,
  ): AnimationProject {
    val clean = newName.trim()
    if (clean.isEmpty()) return project
    val now = System.currentTimeMillis()
    return project.copy(
      symbols =
        project.symbols.map { sym ->
          if (sym.symbolId == symbolId) sym.copy(symbolName = clean, updatedAtMillis = now) else sym
        },
    )
  }

  fun replaceAllSymbolUsages(
    project: AnimationProject,
    oldSymbolId: String,
    newSymbolId: String,
  ): AnimationProject {
    if (oldSymbolId == newSymbolId) return project
    val target = project.symbols.firstOrNull { it.symbolId == newSymbolId } ?: return project
    fun remapLayers(layers: List<AnimationLayer>): List<AnimationLayer> =
      layers.map { layer ->
        layer.copy(
          frames =
            layer.frames.map { frame ->
              frame.copy(
                objects =
                  frame.objects.map { obj ->
                    if (obj.objectType == ObjectType.SYMBOL_INSTANCE && obj.symbolId == oldSymbolId) {
                      swapSymbolInstance(obj, target)
                    } else {
                      obj
                    }
                  },
              )
            },
        )
      }

    return project.copy(
      scenes = project.scenes.map { sc -> sc.copy(layers = remapLayers(sc.layers)) },
      symbols =
        project.symbols.map { sym ->
          if (wouldCreateCycle(project.symbols, sym.symbolId, newSymbolId)) sym
          else sym.copy(layers = remapLayers(sym.layers))
        },
    )
  }

  fun breakApartInstance(
    instance: AnimationObject,
    symbol: Symbol,
    frameNumber: Int = 1,
  ): List<AnimationObject> {
    val bounds = computeSymbolFirstFrameBounds(symbol)
    val baseX = bounds[0]
    val baseY = bounds[1]
    val refW = max(1f, bounds[2] - baseX)
    val refH = max(1f, bounds[3] - baseY)
    val sx = instance.width / refW
    val sy = instance.height / refH
    val out = mutableListOf<AnimationObject>()
    for (layer in symbol.layers.asReversed()) {
      if (!layer.isVisible) continue
      val frame =
        layer.frames
          .filter { it.frameNumber <= frameNumber }
          .maxByOrNull { it.frameNumber }
          ?: continue
      for (child in frame.objects) {
        val localX = (child.x - baseX) * sx * instance.scaleX
        val localY = (child.y - baseY) * sy * instance.scaleY
        out.add(
          child.copy(
            objectId = IdGenerator.newId("obj"),
            x = instance.x + localX,
            y = instance.y + localY,
            width = max(1f, child.width * sx * instance.scaleX),
            height = max(1f, child.height * sy * instance.scaleY),
            rotationDegrees = child.rotationDegrees + instance.rotationDegrees,
            opacity = (child.opacity * instance.opacity).coerceIn(0f, 1f),
            points =
              child.points.map { pt ->
                pt.copy(
                  x = instance.x + (pt.x - baseX) * sx * instance.scaleX,
                  y = instance.y + (pt.y - baseY) * sy * instance.scaleY,
                  controlInX = pt.controlInX?.let { instance.x + (it - baseX) * sx * instance.scaleX },
                  controlInY = pt.controlInY?.let { instance.y + (it - baseY) * sy * instance.scaleY },
                  controlOutX = pt.controlOutX?.let { instance.x + (it - baseX) * sx * instance.scaleX },
                  controlOutY = pt.controlOutY?.let { instance.y + (it - baseY) * sy * instance.scaleY },
                )
              },
          ),
        )
      }
    }
    return out
  }

  fun toEditableScene(symbol: Symbol, currentFrame: Int = 1): Scene =
    Scene(
      sceneId = symbol.symbolId,
      sceneName = symbol.symbolName,
      layers = symbol.layers,
      totalFrames = symbol.totalFrames.coerceAtLeast(1),
      currentFrame = currentFrame.coerceIn(1, symbol.totalFrames.coerceAtLeast(1)),
      rigs = symbol.rigs,
    )

  fun applyEditedScene(symbol: Symbol, editedScene: Scene): Symbol =
    symbol.copy(
      layers = editedScene.layers,
      totalFrames = editedScene.totalFrames.coerceAtLeast(1),
      rigs = editedScene.rigs,
      updatedAtMillis = System.currentTimeMillis(),
    )

  fun countInstancesInProject(project: AnimationProject, symbolId: String): Int {
    var count = 0
    for (scene in project.scenes) {
      for (layer in scene.layers) {
        for (frame in layer.frames) {
          count += frame.objects.count { it.objectType == ObjectType.SYMBOL_INSTANCE && it.symbolId == symbolId }
        }
      }
    }
    for (sym in project.symbols) {
      if (sym.symbolId == symbolId) continue
      for (layer in sym.layers) {
        for (frame in layer.frames) {
          count += frame.objects.count { it.objectType == ObjectType.SYMBOL_INSTANCE && it.symbolId == symbolId }
        }
      }
    }
    return count
  }

  private fun computeSymbolFirstFrameBounds(symbol: Symbol): FloatArray {
    val frame1Objs =
      symbol.layers.flatMap { layer ->
        layer.frames.firstOrNull { it.frameNumber == 1 }?.objects.orEmpty()
      }
    val objects =
      frame1Objs.ifEmpty {
        symbol.layers.flatMap { layer -> layer.frames.flatMap { it.objects } }
      }
    if (objects.isEmpty()) return floatArrayOf(0f, 0f, 160f, 160f)
    return SymbolFactory.computeGroupBounds(objects)
  }
}
