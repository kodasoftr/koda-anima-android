package com.example.engine

import android.content.Context
import com.example.model.AnimationProject
import com.example.model.CutOutDeformer
import com.example.model.CutOutDeformerType
import com.example.model.CutOutPegNode
import com.example.model.DrawingSubstitutionSlot
import com.example.model.HarmonyNode
import com.example.model.HarmonyNodeType
import com.example.model.HarmonyWorkspaceState
import com.example.model.MasterControllerPose
import com.example.model.PegPoseSnapshot
import com.example.model.XsheetRow
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Pure Kotlin engine managing Toon Boom Harmony-style Cut-Out Pegs, Deformers,
 * interactive Node View graph, Drawing Substitutions, Master Controller pose blending,
 * Xsheet exposure generation, and local JSON persistence (100% offline).
 */
object WorkspaceAndCutOutEngine {

    fun createDefaultState(project: AnimationProject): HarmonyWorkspaceState {
        val masterPeg = CutOutPegNode(
            id = "peg_master",
            name = "Master-P",
            parentId = null,
            pivotX = 0.5f,
            pivotY = 0.85f
        )
        val bodyPeg = CutOutPegNode(
            id = "peg_body",
            name = "Corpo-P",
            parentId = masterPeg.id,
            pivotX = 0.5f,
            pivotY = 0.62f
        )
        val headPeg = CutOutPegNode(
            id = "peg_head",
            name = "Cabeca-P",
            parentId = bodyPeg.id,
            pivotX = 0.5f,
            pivotY = 0.34f
        )

        val compId = "node_composite"
        val displayId = "node_display"
        val writeId = "node_write"
        val cardId = "node_colour_card"

        val nodes = mutableListOf<HarmonyNode>()
        nodes.add(
            HarmonyNode(
                id = "node_peg_master",
                label = masterPeg.name,
                type = HarmonyNodeType.PEG,
                x = 0.50f,
                y = 0.12f,
                linkedPegId = masterPeg.id
            )
        )
        val layers = project.frames.firstOrNull()?.layers ?: emptyList()
        val readIds = mutableListOf<String>()
        if (layers.isEmpty()) {
            val rId = "node_read_0"
            readIds.add(rId)
            nodes.add(
                HarmonyNode(
                    id = rId,
                    label = "Desenho 1",
                    type = HarmonyNodeType.READ,
                    x = 0.48f,
                    y = 0.38f,
                    inputNodeIds = listOf("node_peg_master")
                )
            )
        } else {
            val count = layers.size.coerceAtMost(5)
            layers.take(count).forEachIndexed { idx, layer ->
                val xPos = if (count == 1) 0.50f else (0.18f + (idx.toFloat() / (count - 1)) * 0.64f)
                val rId = "node_read_${idx}"
                readIds.add(rId)
                nodes.add(
                    HarmonyNode(
                        id = rId,
                        label = layer.name.take(12),
                        type = HarmonyNodeType.READ,
                        x = xPos,
                        y = 0.38f,
                        linkedLayerId = layer.id,
                        inputNodeIds = listOf("node_peg_master")
                    )
                )
            }
        }
        nodes.add(
            HarmonyNode(
                id = cardId,
                label = "Colour-Card",
                type = HarmonyNodeType.COLOUR_CARD,
                x = 0.16f,
                y = 0.60f
            )
        )
        nodes.add(
            HarmonyNode(
                id = compId,
                label = "Composite",
                type = HarmonyNodeType.COMPOSITE,
                x = 0.50f,
                y = 0.62f,
                inputNodeIds = readIds + cardId
            )
        )
        nodes.add(
            HarmonyNode(
                id = displayId,
                label = "Display",
                type = HarmonyNodeType.DISPLAY,
                x = 0.35f,
                y = 0.85f,
                inputNodeIds = listOf(compId)
            )
        )
        nodes.add(
            HarmonyNode(
                id = writeId,
                label = "Write",
                type = HarmonyNodeType.WRITE,
                x = 0.65f,
                y = 0.85f,
                inputNodeIds = listOf(compId)
            )
        )

        val defaultSub = listOf(
            DrawingSubstitutionSlot(
                id = "sub_mouth",
                name = "Boca",
                variants = listOf("X_Fech", "A_Aberta", "E_Sorriso", "O_Redonda", "M_Labios"),
                activeIndex = 0
            ),
            DrawingSubstitutionSlot(
                id = "sub_hand_r",
                name = "Mão Dir.",
                variants = listOf("1_Aberta", "2_Punho", "3_Aponta", "4_Segura"),
                activeIndex = 0
            ),
            DrawingSubstitutionSlot(
                id = "sub_eyes",
                name = "Olhos",
                variants = listOf("1_Aberto", "2_Meio", "3_Pisca", "4_Bravo"),
                activeIndex = 0
            )
        )

        return HarmonyWorkspaceState(
            pegs = listOf(masterPeg, bodyPeg, headPeg),
            deformers = listOf(
                CutOutDeformer(
                    id = "def_arm_bone",
                    name = "Braço Bone",
                    type = CutOutDeformerType.BONE,
                    attachedPegId = bodyPeg.id
                )
            ),
            nodes = nodes,
            substitutions = defaultSub,
            masterPoses = listOf(
                MasterControllerPose(
                    id = "pose_neutral",
                    name = "Neutra",
                    snapshots = listOf(
                        PegPoseSnapshot(masterPeg.id, 0f, 0f, 0f, 1f, 1f),
                        PegPoseSnapshot(bodyPeg.id, 0f, 0f, 0f, 1f, 1f),
                        PegPoseSnapshot(headPeg.id, 0f, 0f, 0f, 1f, 1f)
                    )
                ),
                MasterControllerPose(
                    id = "pose_turn_r",
                    name = "Perfil Dir.",
                    snapshots = listOf(
                        PegPoseSnapshot(masterPeg.id, 18f, -6f, 4f, 1f, 1f),
                        PegPoseSnapshot(bodyPeg.id, 8f, -4f, 6f, 1.02f, 0.98f),
                        PegPoseSnapshot(headPeg.id, 12f, -3f, -8f, 1f, 1f)
                    )
                )
            )
        )
    }

    fun addPeg(state: HarmonyWorkspaceState, name: String, parentId: String?): HarmonyWorkspaceState {
        val cleanName = name.trim().ifBlank { "Peg_${state.pegs.size + 1}-P" }
        val newPeg = CutOutPegNode(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            parentId = parentId
        )
        val pegNode = HarmonyNode(
            id = "node_${newPeg.id.take(8)}",
            label = cleanName.take(12),
            type = HarmonyNodeType.PEG,
            x = (0.2f + (state.nodes.size % 5) * 0.14f).coerceIn(0.12f, 0.88f),
            y = 0.24f,
            linkedPegId = newPeg.id
        )
        return state.copy(
            pegs = state.pegs + newPeg,
            nodes = state.nodes + pegNode
        )
    }

    fun resetPegTransform(state: HarmonyWorkspaceState, pegId: String): HarmonyWorkspaceState =
        state.copy(
            pegs = state.pegs.map { peg ->
                if (peg.id == pegId) peg.copy(offsetX = 0f, offsetY = 0f, rotationDeg = 0f, scaleX = 1f, scaleY = 1f)
                else peg
            }
        )

    fun updatePeg(
        state: HarmonyWorkspaceState,
        pegId: String,
        transform: (CutOutPegNode) -> CutOutPegNode
    ): HarmonyWorkspaceState = state.copy(
        pegs = state.pegs.map { if (it.id == pegId) transform(it) else it }
    )

    fun addDeformer(
        state: HarmonyWorkspaceState,
        type: CutOutDeformerType,
        name: String,
        attachedPegId: String?
    ): HarmonyWorkspaceState {
        val def = CutOutDeformer(
            name = name.trim().ifBlank { "${type.labelPt} ${state.deformers.size + 1}" },
            type = type,
            attachedPegId = attachedPegId,
            pointsCount = when (type) {
                CutOutDeformerType.BONE -> 3
                CutOutDeformerType.CURVE -> 4
                CutOutDeformerType.ENVELOPE -> 8
                CutOutDeformerType.MESH -> 9
            }
        )
        return state.copy(deformers = state.deformers + def)
    }

    fun toggleDeformer(state: HarmonyWorkspaceState, deformerId: String): HarmonyWorkspaceState =
        state.copy(
            deformers = state.deformers.map {
                if (it.id == deformerId) it.copy(isEnabled = !it.isEnabled) else it
            }
        )

    fun addNode(
        state: HarmonyWorkspaceState,
        type: HarmonyNodeType,
        label: String? = null
    ): HarmonyWorkspaceState {
        val node = HarmonyNode(
            label = (label?.trim()?.takeIf { it.isNotBlank() } ?: type.shortLabel),
            type = type,
            x = (0.18f + (state.nodes.size % 5) * 0.16f).coerceIn(0.10f, 0.90f),
            y = (0.28f + ((state.nodes.size / 5) % 3) * 0.18f).coerceIn(0.10f, 0.90f)
        )
        val comp = state.nodes.firstOrNull { it.type == HarmonyNodeType.COMPOSITE }
        val updatedNodes = if (comp != null && type != HarmonyNodeType.DISPLAY && type != HarmonyNodeType.WRITE) {
            state.nodes.map {
                if (it.id == comp.id) it.copy(inputNodeIds = (it.inputNodeIds + node.id).distinct()) else it
            } + node
        } else {
            state.nodes + node
        }
        return state.copy(nodes = updatedNodes)
    }

    fun toggleNodeEnabled(state: HarmonyWorkspaceState, nodeId: String): HarmonyWorkspaceState =
        state.copy(
            nodes = state.nodes.map { if (it.id == nodeId) it.copy(enabled = !it.enabled) else it }
        )

    fun moveNode(state: HarmonyWorkspaceState, nodeId: String, xNorm: Float, yNorm: Float): HarmonyWorkspaceState =
        state.copy(
            nodes = state.nodes.map {
                if (it.id == nodeId) it.copy(x = xNorm.coerceIn(0.06f, 0.94f), y = yNorm.coerceIn(0.08f, 0.92f))
                else it
            }
        )

    fun connectNodes(state: HarmonyWorkspaceState, sourceId: String, targetId: String): HarmonyWorkspaceState {
        if (sourceId == targetId) return state
        return state.copy(
            nodes = state.nodes.map { node ->
                if (node.id == targetId) {
                    val exists = sourceId in node.inputNodeIds
                    val next = if (exists) node.inputNodeIds - sourceId else node.inputNodeIds + sourceId
                    node.copy(inputNodeIds = next)
                } else node
            }
        )
    }

    fun cycleSubstitution(state: HarmonyWorkspaceState, slotId: String, delta: Int): HarmonyWorkspaceState =
        state.copy(
            substitutions = state.substitutions.map { slot ->
                if (slot.id == slotId && slot.variants.isNotEmpty()) {
                    val next = ((slot.activeIndex + delta) % slot.variants.size + slot.variants.size) % slot.variants.size
                    slot.copy(activeIndex = next)
                } else slot
            }
        )

    fun addSubstitutionVariant(state: HarmonyWorkspaceState, slotId: String, label: String): HarmonyWorkspaceState {
        val clean = label.trim()
        if (clean.isBlank()) return state
        return state.copy(
            substitutions = state.substitutions.map { slot ->
                if (slot.id == slotId) {
                    val updated = slot.variants + clean
                    slot.copy(variants = updated, activeIndex = updated.lastIndex)
                } else slot
            }
        )
    }

    fun saveMasterPose(state: HarmonyWorkspaceState, name: String): HarmonyWorkspaceState {
        val pose = MasterControllerPose(
            name = name.trim().ifBlank { "Pose ${state.masterPoses.size + 1}" },
            snapshots = state.pegs.map {
                PegPoseSnapshot(
                    pegId = it.id,
                    offsetX = it.offsetX,
                    offsetY = it.offsetY,
                    rotationDeg = it.rotationDeg,
                    scaleX = it.scaleX,
                    scaleY = it.scaleY
                )
            }
        )
        return state.copy(masterPoses = state.masterPoses + pose)
    }

    fun blendMasterPoses(
        state: HarmonyWorkspaceState,
        poseA: MasterControllerPose,
        poseB: MasterControllerPose,
        t: Float
    ): HarmonyWorkspaceState {
        val k = t.coerceIn(0f, 1f)
        val mapA = poseA.snapshots.associateBy { it.pegId }
        val mapB = poseB.snapshots.associateBy { it.pegId }
        val updatedPegs = state.pegs.map { peg ->
            val a = mapA[peg.id]
            val b = mapB[peg.id]
            if (a != null && b != null) {
                peg.copy(
                    offsetX = a.offsetX + (b.offsetX - a.offsetX) * k,
                    offsetY = a.offsetY + (b.offsetY - a.offsetY) * k,
                    rotationDeg = a.rotationDeg + (b.rotationDeg - a.rotationDeg) * k,
                    scaleX = a.scaleX + (b.scaleX - a.scaleX) * k,
                    scaleY = a.scaleY + (b.scaleY - a.scaleY) * k
                )
            } else peg
        }
        return state.copy(pegs = updatedPegs, masterBlendValue = k)
    }

    fun buildXsheetRows(project: AnimationProject, state: HarmonyWorkspaceState): List<XsheetRow> {
        val activeSub = state.substitutions.firstOrNull()?.activeLabel ?: "1"
        return project.frames.mapIndexed { idx, frame ->
            val strokeCount = frame.layers.sumOf { it.strokes.size } + frame.localLayers.sumOf { it.strokes.size }
            val hold = frame.holdFrames.coerceAtLeast(1)
            XsheetRow(
                frameIndex = idx,
                exposureLabel = "D${idx + 1}",
                holdCount = hold,
                substitutionCode = activeSub,
                strokeCount = strokeCount
            )
        }
    }

    fun saveState(context: Context, projectId: String, state: HarmonyWorkspaceState) {
        runCatching {
            val dir = File(context.filesDir, "cutout_studio").apply { mkdirs() }
            val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            File(dir, "$safeId.json").writeText(state.toJson().toString(), Charsets.UTF_8)
        }
    }

    fun loadState(context: Context, project: AnimationProject): HarmonyWorkspaceState {
        return runCatching {
            val safeId = project.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(File(context.filesDir, "cutout_studio"), "$safeId.json")
            if (!file.exists()) createDefaultState(project)
            else {
                val loaded = HarmonyWorkspaceState.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
                if (loaded.nodes.isEmpty() && loaded.pegs.isEmpty()) createDefaultState(project) else loaded
            }
        }.getOrElse { createDefaultState(project) }
    }
}
