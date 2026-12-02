package com.akstudio.animate.feature.workspace

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.CharacterRig
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.RigMode
import com.akstudio.animate.core.model.RigTool
import com.akstudio.animate.core.model.Scene
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.feature.rigging.EvaluatedRig
import com.akstudio.animate.feature.rigging.KinematicsEngine
import com.akstudio.animate.feature.rigging.PoseController
import com.akstudio.animate.feature.rigging.RigControlHandle
import com.akstudio.animate.feature.rigging.RigHierarchyEngine
import com.akstudio.animate.feature.rigging.RigHitResult
import com.akstudio.animate.feature.rigging.RigInteractionEngine
import com.akstudio.animate.feature.rigging.RigTimelineEvaluator
import com.akstudio.animate.feature.rigging.WeightPaintEngine
import kotlin.math.hypot

internal sealed interface ActiveRigDrag {
  data object None : ActiveRigDrag

  data class CreateBone(
    val rigId: String,
    val createdNewRig: Boolean,
    val parentBoneId: String?,
    val headX: Float,
    val headY: Float,
    val newBoneId: String,
  ) : ActiveRigDrag

  data class IkTargetDrag(val rigId: String, val targetId: String) : ActiveRigDrag
  data class PoleVectorDrag(val rigId: String, val targetId: String) : ActiveRigDrag
  data class ControlHandleDrag(
    val rigId: String,
    val handle: RigControlHandle,
    val lastStageX: Float,
    val lastStageY: Float,
  ) : ActiveRigDrag

  data class BoneTailDrag(
    val rigId: String,
    val boneId: String,
    val resizeInBindMode: Boolean,
  ) : ActiveRigDrag

  data class BoneHeadDrag(
    val rigId: String,
    val boneId: String,
    val lastStageX: Float,
    val lastStageY: Float,
  ) : ActiveRigDrag

  data class WeightPaintStroke(
    val rigId: String,
    val boneId: String,
  ) : ActiveRigDrag
}

internal data class RigPointerDispatchResult(
  val updatedScene: Scene? = null,
  val selectedRigId: String? = null,
  val selectedBoneId: String? = null,
  val clearSelectedBone: Boolean = false,
  val selectedIkTargetId: String? = null,
  val clearSelectedIkTarget: Boolean = false,
  val weightBrushCursor: PathPoint? = null,
  val commitHistoryLabel: String? = null,
  val statusBanner: String? = null,
  val consumed: Boolean = false,
)

internal class RiggingPointerSession {
  private var activeDrag: ActiveRigDrag = ActiveRigDrag.None
  private var modifiedDuringDrag = false

  fun reset() {
    activeDrag = ActiveRigDrag.None
    modifiedDuringDrag = false
  }

  fun onHover(
    event: UnifiedPointerEvent,
    state: WorkspaceUiState,
  ): PathPoint? =
    if (state.isRigWorkspaceActive && state.rigTool == RigTool.WEIGHT_PAINT) {
      PathPoint(event.stageX, event.stageY)
    } else {
      null
    }

  fun handlePointer(
    event: UnifiedPointerEvent,
    state: WorkspaceUiState,
    scene: Scene,
    currentLayerObjects: List<AnimationObject>,
  ): RigPointerDispatchResult {
    val evaluatedRigs = FrameEvaluator.evaluateSceneRigsAtFrame(scene, state.currentFrame)

    when (event.action) {
      PointerAction.DOWN -> {
        modifiedDuringDrag = false
        activeDrag = ActiveRigDrag.None
        return handleDown(event, state, scene, evaluatedRigs, currentLayerObjects)
      }
      PointerAction.MOVE -> return handleMove(event, state, scene, currentLayerObjects)
      PointerAction.UP, PointerAction.CANCEL -> return handleUp(event, state, scene, currentLayerObjects)
      else -> return RigPointerDispatchResult()
    }
  }

  private fun handleDown(
    event: UnifiedPointerEvent,
    state: WorkspaceUiState,
    scene: Scene,
    evaluatedRigs: List<EvaluatedRig>,
    currentLayerObjects: List<AnimationObject>,
  ): RigPointerDispatchResult {
    val activeRig = resolveActiveRig(scene, evaluatedRigs, state.activeRigId)

    // 1. Weight Painting Tool
    if (state.rigTool == RigTool.WEIGHT_PAINT) {
      val rig = activeRig?.rig ?: return RigPointerDispatchResult(
        statusBanner = "Create or select a rig before painting weights.",
        consumed = true,
      )
      val boneId =
        state.selectedBoneId?.takeIf { id -> rig.bones.any { it.boneId == id } }
          ?: rig.bones.firstOrNull()?.boneId
          ?: return RigPointerDispatchResult(statusBanner = "Add a bone first.", consumed = true)

      val painted =
        WeightPaintEngine.paintAt(
          rig = rig,
          selectedBoneId = boneId,
          stageX = event.stageX,
          stageY = event.stageY,
          brushRadius = state.weightBrushRadius,
          brushStrength = state.weightBrushStrength,
          pressure = event.pressure,
          mode = state.weightPaintMode,
          frameObjects = currentLayerObjects,
        )
      activeDrag = ActiveRigDrag.WeightPaintStroke(rig.rigId, boneId)
      modifiedDuringDrag = true
      val updatedScene = replaceRigInScene(scene, painted, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = false)
      return RigPointerDispatchResult(
        updatedScene = updatedScene,
        selectedRigId = rig.rigId,
        selectedBoneId = boneId,
        weightBrushCursor = PathPoint(event.stageX, event.stageY),
        consumed = true,
      )
    }

    // 2. Create Bone Tool
    if (state.rigTool == RigTool.CREATE_BONE) {
      val existingRig = activeRig?.rig
      val rigToEdit =
        existingRig ?: CharacterRig(
          rigId = IdGenerator.newId("rig"),
          name = "Character Rig",
          layerId = state.activeLayerId,
          rootX = event.stageX,
          rootY = event.stageY,
        )
      val evalToUse = activeRig ?: KinematicsEngine.evaluateRig(rigToEdit, applyIk = false)
      var parentBoneId = state.selectedBoneId?.takeIf { id -> rigToEdit.bones.any { it.boneId == id } }
      var headX = event.stageX
      var headY = event.stageY

      // Snap head to existing bone tail if tapped near a bone joint
      val hit =
        RigInteractionEngine.hitTestRig(
          rig = rigToEdit,
          eval = evalToUse,
          stageX = event.stageX,
          stageY = event.stageY,
          zoom = state.viewportTransform.zoom,
          rigMode = state.rigMode,
          rigTool = RigTool.SELECT,
        )
      when (hit) {
        is RigHitResult.BoneTailHit -> {
          parentBoneId = hit.boneId
          evalToUse.worldTransforms[hit.boneId]?.let {
            headX = it.tailX
            headY = it.tailY
          }
        }
        is RigHitResult.BoneBodyHit -> {
          parentBoneId = hit.boneId
          evalToUse.worldTransforms[hit.boneId]?.let {
            headX = it.tailX
            headY = it.tailY
          }
        }
        else -> {
          if (parentBoneId != null) {
            val pWt = evalToUse.worldTransforms[parentBoneId]
            if (pWt != null && hypot((event.stageX - pWt.tailX).toDouble(), (event.stageY - pWt.tailY).toDouble()) <= 36f) {
              headX = pWt.tailX
              headY = pWt.tailY
            }
          }
        }
      }

      val (withBone, createdBone) =
        RigHierarchyEngine.addBone(
          rig = rigToEdit,
          name = "Bone ${rigToEdit.bones.size + 1}",
          parentBoneId = parentBoneId,
          headWorldX = headX,
          headWorldY = headY,
          tailWorldX = event.stageX + 24f,
          tailWorldY = event.stageY,
        )
      activeDrag =
        ActiveRigDrag.CreateBone(
          rigId = withBone.rigId,
          createdNewRig = existingRig == null,
          parentBoneId = parentBoneId,
          headX = headX,
          headY = headY,
          newBoneId = createdBone.boneId,
        )
      modifiedDuringDrag = true
      val updatedScene =
        if (existingRig == null) {
          scene.copy(rigs = scene.rigs + withBone)
        } else {
          replaceRigInScene(scene, withBone, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = false)
        }
      return RigPointerDispatchResult(
        updatedScene = updatedScene,
        selectedRigId = withBone.rigId,
        selectedBoneId = createdBone.boneId,
        consumed = true,
      )
    }

    // 3. Hit-test visible rigs (active rig first, then others)
    val orderedEvaluated =
      buildList {
        activeRig?.let { add(it) }
        evaluatedRigs.filter { it.rig.rigId != activeRig?.rig?.rigId }.forEach { add(it) }
      }

    var hitResult: RigHitResult? = null
    for (eval in orderedEvaluated) {
      val candidate =
        RigInteractionEngine.hitTestRig(
          rig = eval.rig,
          eval = eval,
          stageX = event.stageX,
          stageY = event.stageY,
          zoom = state.viewportTransform.zoom,
          rigMode = state.rigMode,
          rigTool = state.rigTool,
        )
      if (candidate != null) {
        hitResult = candidate
        break
      }
    }

    if (hitResult == null) {
      return RigPointerDispatchResult(
        clearSelectedBone = true,
        clearSelectedIkTarget = true,
        consumed = false, // Let normal canvas selection happen if user clicked empty stage with Select tool
      )
    }

    return when (hitResult) {
      is RigHitResult.ControlHandleHit -> {
        activeDrag =
          ActiveRigDrag.ControlHandleDrag(
            rigId = hitResult.rigId,
            handle = hitResult.handle,
            lastStageX = event.stageX,
            lastStageY = event.stageY,
          )
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedBoneId = hitResult.handle.boneId,
          selectedIkTargetId = hitResult.handle.ikTargetId,
          consumed = true,
        )
      }
      is RigHitResult.IkTargetHit -> {
        activeDrag = ActiveRigDrag.IkTargetDrag(hitResult.rigId, hitResult.targetId)
        val rig = orderedEvaluated.firstOrNull { it.rig.rigId == hitResult.rigId }?.rig
        val endBoneId = rig?.ikTargets?.firstOrNull { it.targetId == hitResult.targetId }?.endBoneId
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedBoneId = endBoneId,
          selectedIkTargetId = hitResult.targetId,
          consumed = true,
        )
      }
      is RigHitResult.PoleVectorHit -> {
        activeDrag = ActiveRigDrag.PoleVectorDrag(hitResult.rigId, hitResult.targetId)
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedIkTargetId = hitResult.targetId,
          consumed = true,
        )
      }
      is RigHitResult.BoneTailHit -> {
        val resizeMode = state.rigMode == RigMode.RIGGING && state.rigTool == RigTool.SELECT
        activeDrag = ActiveRigDrag.BoneTailDrag(hitResult.rigId, hitResult.boneId, resizeInBindMode = resizeMode)
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedBoneId = hitResult.boneId,
          clearSelectedIkTarget = true,
          consumed = true,
        )
      }
      is RigHitResult.BoneHeadHit -> {
        if (state.rigTool == RigTool.FK_ROTATE) {
          activeDrag = ActiveRigDrag.BoneTailDrag(hitResult.rigId, hitResult.boneId, resizeInBindMode = false)
        } else {
          activeDrag = ActiveRigDrag.BoneHeadDrag(hitResult.rigId, hitResult.boneId, event.stageX, event.stageY)
        }
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedBoneId = hitResult.boneId,
          clearSelectedIkTarget = true,
          consumed = true,
        )
      }
      is RigHitResult.BoneBodyHit -> {
        if (state.rigTool == RigTool.FK_ROTATE || state.rigMode == RigMode.ANIMATION) {
          activeDrag = ActiveRigDrag.BoneTailDrag(hitResult.rigId, hitResult.boneId, resizeInBindMode = false)
        } else {
          activeDrag = ActiveRigDrag.BoneHeadDrag(hitResult.rigId, hitResult.boneId, event.stageX, event.stageY)
        }
        RigPointerDispatchResult(
          selectedRigId = hitResult.rigId,
          selectedBoneId = hitResult.boneId,
          clearSelectedIkTarget = true,
          consumed = true,
        )
      }
    }
  }

  private fun handleMove(
    event: UnifiedPointerEvent,
    state: WorkspaceUiState,
    scene: Scene,
    currentLayerObjects: List<AnimationObject>,
  ): RigPointerDispatchResult {
    val drag = activeDrag
    if (drag is ActiveRigDrag.None) return RigPointerDispatchResult()

    val currentEval = FrameEvaluator.evaluateSceneRigsAtFrame(scene, state.currentFrame)
    when (drag) {
      is ActiveRigDrag.WeightPaintStroke -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: scene.rigs.firstOrNull { it.rigId == drag.rigId } ?: return RigPointerDispatchResult(consumed = true)
        val painted =
          WeightPaintEngine.paintAt(
            rig = rig,
            selectedBoneId = drag.boneId,
            stageX = event.stageX,
            stageY = event.stageY,
            brushRadius = state.weightBrushRadius,
            brushStrength = state.weightBrushStrength,
            pressure = event.pressure,
            mode = state.weightPaintMode,
            frameObjects = currentLayerObjects,
          )
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, painted, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = false),
          weightBrushCursor = PathPoint(event.stageX, event.stageY),
          consumed = true,
        )
      }
      is ActiveRigDrag.CreateBone -> {
        val rig = scene.rigs.firstOrNull { it.rigId == drag.rigId } ?: return RigPointerDispatchResult(consumed = true)
        val resized = KinematicsEngine.resizeBoneFromTail(rig, drag.newBoneId, event.stageX, event.stageY, updateBindPose = true)
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, resized, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = false),
          consumed = true,
        )
      }
      is ActiveRigDrag.IkTargetDrag -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: return RigPointerDispatchResult(consumed = true)
        val solved = RigInteractionEngine.moveIkTarget(rig, drag.targetId, event.stageX, event.stageY)
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, solved, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = true),
          consumed = true,
        )
      }
      is ActiveRigDrag.PoleVectorDrag -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: return RigPointerDispatchResult(consumed = true)
        val solved = RigInteractionEngine.movePoleVector(rig, drag.targetId, event.stageX, event.stageY)
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, solved, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = true),
          consumed = true,
        )
      }
      is ActiveRigDrag.ControlHandleDrag -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: return RigPointerDispatchResult(consumed = true)
        val solved =
          RigInteractionEngine.dragControlHandle(
            rig = rig,
            handle = drag.handle,
            stageX = event.stageX,
            stageY = event.stageY,
            lastStageX = drag.lastStageX,
            lastStageY = drag.lastStageY,
          )
        activeDrag = drag.copy(lastStageX = event.stageX, lastStageY = event.stageY)
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, solved, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = true),
          consumed = true,
        )
      }
      is ActiveRigDrag.BoneTailDrag -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: return RigPointerDispatchResult(consumed = true)
        val updatedRig =
          if (drag.resizeInBindMode) {
            KinematicsEngine.resizeBoneFromTail(rig, drag.boneId, event.stageX, event.stageY, updateBindPose = true)
          } else {
            KinematicsEngine.rotateBoneFkToPoint(rig, drag.boneId, event.stageX, event.stageY)
          }
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, updatedRig, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = !drag.resizeInBindMode),
          consumed = true,
        )
      }
      is ActiveRigDrag.BoneHeadDrag -> {
        val rig = currentEval.firstOrNull { it.rig.rigId == drag.rigId }?.rig ?: return RigPointerDispatchResult(consumed = true)
        val dx = event.stageX - drag.lastStageX
        val dy = event.stageY - drag.lastStageY
        val updatedRig =
          KinematicsEngine.moveBoneHead(
            rig = rig,
            boneId = drag.boneId,
            deltaWorldX = dx,
            deltaWorldY = dy,
            updateBindPose = state.rigMode == RigMode.RIGGING,
          )
        activeDrag = drag.copy(lastStageX = event.stageX, lastStageY = event.stageY)
        modifiedDuringDrag = true
        return RigPointerDispatchResult(
          updatedScene = replaceRigInScene(scene, updatedRig, state.activeLayerId, state.currentFrame, state.rigMode, syncKeyframe = state.rigMode == RigMode.ANIMATION),
          consumed = true,
        )
      }
      ActiveRigDrag.None -> return RigPointerDispatchResult()
    }
  }

  private fun handleUp(
    event: UnifiedPointerEvent,
    state: WorkspaceUiState,
    scene: Scene,
    currentLayerObjects: List<AnimationObject>,
  ): RigPointerDispatchResult {
    val drag = activeDrag
    if (drag is ActiveRigDrag.None) return RigPointerDispatchResult()
    val moveRes =
      if (event.action == PointerAction.UP) {
        handleMove(event, state, scene, currentLayerObjects)
      } else {
        RigPointerDispatchResult(consumed = true)
      }
    val wasModified = modifiedDuringDrag
    reset()
    val label =
      when (drag) {
        is ActiveRigDrag.CreateBone -> "Create Bone"
        is ActiveRigDrag.IkTargetDrag -> "Drag IK Target"
        is ActiveRigDrag.PoleVectorDrag -> "Adjust Pole Vector"
        is ActiveRigDrag.ControlHandleDrag -> "Move Control (${drag.handle.label})"
        is ActiveRigDrag.BoneTailDrag -> if (drag.resizeInBindMode) "Edit Bone Transform" else "Rotate Bone FK"
        is ActiveRigDrag.BoneHeadDrag -> "Move Bone Joint"
        is ActiveRigDrag.WeightPaintStroke -> "Paint Skin Weights"
        ActiveRigDrag.None -> "Edit Rig"
      }
    return moveRes.copy(
      weightBrushCursor = if (drag is ActiveRigDrag.WeightPaintStroke) null else moveRes.weightBrushCursor,
      commitHistoryLabel = if (wasModified) label else null,
      consumed = true,
    )
  }

  companion object {
    fun resolveActiveRig(
      scene: Scene,
      evaluatedRigs: List<EvaluatedRig>,
      activeRigId: String?,
    ): EvaluatedRig? =
      activeRigId?.let { id -> evaluatedRigs.firstOrNull { it.rig.rigId == id } }
        ?: evaluatedRigs.firstOrNull()
        ?: scene.rigs.firstOrNull()?.let { KinematicsEngine.evaluateRig(it, applyIk = false) }

    fun replaceRigInScene(
      scene: Scene,
      updatedRig: CharacterRig,
      activeLayerId: String,
      currentFrame: Int,
      rigMode: RigMode,
      syncKeyframe: Boolean,
    ): Scene {
      val withRig =
        scene.copy(
          rigs =
            if (scene.rigs.any { it.rigId == updatedRig.rigId }) {
              scene.rigs.map { if (it.rigId == updatedRig.rigId) updatedRig else it }
            } else {
              scene.rigs + updatedRig
            },
        )
      val targetLayerId = updatedRig.layerId ?: activeLayerId
      val targetLayer = withRig.layers.firstOrNull { it.layerId == targetLayerId }
      val exactFrameHasRigState =
        targetLayer?.frames?.firstOrNull { it.frameNumber == currentFrame }
          ?.rigKeyframes?.any { it.rigId == updatedRig.rigId } == true

      return if (syncKeyframe && (rigMode == RigMode.ANIMATION || exactFrameHasRigState)) {
        RigTimelineEvaluator.upsertRigKeyframe(
          scene = withRig,
          layerId = targetLayerId,
          frameNumber = currentFrame,
          rig = updatedRig,
        )
      } else {
        withRig
      }
    }
  }
}
