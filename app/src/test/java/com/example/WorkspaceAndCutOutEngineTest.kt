package com.example

import com.example.engine.WorkspaceAndCutOutEngine
import com.example.model.AnimationProject
import com.example.model.CutOutDeformerType
import com.example.model.Frame
import com.example.model.HarmonyNodeType
import com.example.model.HarmonyWorkspaceState
import com.example.model.Layer
import com.example.model.WorkspaceUiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkspaceAndCutOutEngineTest {

    private fun sampleProject(): AnimationProject = AnimationProject(
        name = "TestCutOut",
        frames = listOf(
            Frame(layers = listOf(Layer(name = "Cabeca"), Layer(name = "Corpo")), holdFrames = 2),
            Frame(layers = listOf(Layer(name = "Cabeca"), Layer(name = "Corpo")), holdFrames = 1)
        )
    )

    @Test
    fun workspaceUiThemes_containsActiveModesAndRoundTripsById() {
        val ids = WorkspaceUiTheme.entries.map { it.id }.toSet()
        assertEquals(
            setOf("KODANIMA_MOD", "CLIP_MODE", "CLIP_NEX"),
            ids
        )
        WorkspaceUiTheme.entries.forEach { mode ->
            assertEquals(mode, WorkspaceUiTheme.fromId(mode.id))
        }
        assertEquals(WorkspaceUiTheme.KODANIMA_MOD, WorkspaceUiTheme.fromId("unknown_mode"))
        assertEquals(WorkspaceUiTheme.KODANIMA_MOD, WorkspaceUiTheme.fromId("TONY_MODE"))
        assertEquals(WorkspaceUiTheme.KODANIMA_MOD, WorkspaceUiTheme.fromId("FLAX_NEO"))
    }

    @Test
    fun pegsHierarchyAndTransformReset_workProperly() {
        var state = WorkspaceAndCutOutEngine.createDefaultState(sampleProject())
        val initialPegs = state.pegs.size
        val masterId = state.pegs.first().id

        state = WorkspaceAndCutOutEngine.addPeg(state, "BracoEsq-P", masterId)
        assertEquals(initialPegs + 1, state.pegs.size)
        val newPeg = state.pegs.last()
        assertEquals(masterId, newPeg.parentId)

        state = WorkspaceAndCutOutEngine.updatePeg(state, newPeg.id) {
            it.copy(offsetX = 45f, offsetY = -30f, rotationDeg = 22f, scaleX = 1.5f, scaleY = 1.5f)
        }
        state = WorkspaceAndCutOutEngine.resetPegTransform(state, newPeg.id)
        val resetPeg = state.pegs.first { it.id == newPeg.id }
        assertEquals(0f, resetPeg.offsetX, 0.001f)
        assertEquals(0f, resetPeg.rotationDeg, 0.001f)
        assertEquals(1f, resetPeg.scaleX, 0.001f)
    }

    @Test
    fun nodeViewAndDeformers_addToggleMoveAndConnect() {
        var state = WorkspaceAndCutOutEngine.createDefaultState(sampleProject())
        val beforeNodes = state.nodes.size
        state = WorkspaceAndCutOutEngine.addNode(state, HarmonyNodeType.EFFECT_GLOW, "GlowHero")
        assertEquals(beforeNodes + 1, state.nodes.size)
        val glowNode = state.nodes.last()
        assertTrue(glowNode.enabled)

        state = WorkspaceAndCutOutEngine.toggleNodeEnabled(state, glowNode.id)
        assertFalse(state.nodes.first { it.id == glowNode.id }.enabled)

        state = WorkspaceAndCutOutEngine.moveNode(state, glowNode.id, 0.72f, 0.44f)
        val moved = state.nodes.first { it.id == glowNode.id }
        assertEquals(0.72f, moved.x, 0.001f)
        assertEquals(0.44f, moved.y, 0.001f)

        val beforeDefs = state.deformers.size
        state = WorkspaceAndCutOutEngine.addDeformer(state, CutOutDeformerType.ENVELOPE, "EnvRosto", state.pegs.first().id)
        assertEquals(beforeDefs + 1, state.deformers.size)
        val env = state.deformers.last()
        state = WorkspaceAndCutOutEngine.toggleDeformer(state, env.id)
        assertFalse(state.deformers.first { it.id == env.id }.isEnabled)
    }

    @Test
    fun substitutionsAndMasterPoseBlend_cycleAndInterpolate() {
        var state = WorkspaceAndCutOutEngine.createDefaultState(sampleProject())
        val slot = state.substitutions.first()
        assertEquals(0, slot.activeIndex)

        state = WorkspaceAndCutOutEngine.cycleSubstitution(state, slot.id, 1)
        assertEquals(1, state.substitutions.first().activeIndex)

        state = WorkspaceAndCutOutEngine.cycleSubstitution(state, slot.id, -2)
        assertEquals(slot.variants.lastIndex, state.substitutions.first().activeIndex)

        val poseA = state.masterPoses[0]
        val poseB = state.masterPoses[1]
        val blended = WorkspaceAndCutOutEngine.blendMasterPoses(state, poseA, poseB, 0.5f)
        val master = blended.pegs.first()
        val expectedX = (poseA.snapshots.first().offsetX + poseB.snapshots.first().offsetX) * 0.5f
        assertEquals(expectedX, master.offsetX, 0.01f)
        assertEquals(0.5f, blended.masterBlendValue, 0.001f)
    }

    @Test
    fun xsheetRowsAndJsonRoundTrip_preserveState() {
        val project = sampleProject()
        val state = WorkspaceAndCutOutEngine.createDefaultState(project)
        val rows = WorkspaceAndCutOutEngine.buildXsheetRows(project, state)
        assertEquals(2, rows.size)
        assertEquals(2, rows[0].holdCount)
        assertEquals("D1", rows[0].exposureLabel)

        val restored = HarmonyWorkspaceState.fromJson(state.toJson())
        assertEquals(state.pegs.size, restored.pegs.size)
        assertEquals(state.nodes.size, restored.nodes.size)
        assertEquals(state.substitutions.size, restored.substitutions.size)
        assertNotNull(restored.masterPoses.firstOrNull())
    }
}
