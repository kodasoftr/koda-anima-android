package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Graphic interface layout themes that genuinely redistribute the entire editor workspace
 * to match iconic animation applications (both PC Desktop & Mobile adapted layouts).
 */
enum class WorkspaceUiTheme(
    val id: String,
    val labelPt: String,
    val referencePt: String,
    val descriptionPt: String,
    val bgArgb: Long,
    val panelArgb: Long,
    val panelAltArgb: Long,
    val accentArgb: Long,
    val textArgb: Long,
    val borderArgb: Long
) {
    KODANIMA_MOD(
        id = "KODANIMA_MOD",
        labelPt = "Kodanima Mod",
        referencePt = "Interface Padrão",
        descriptionPt = "Layout original do Koda Anima com todas as ferramentas e menus flutuantes.",
        bgArgb = 0xFF0E0D15,
        panelArgb = 0xFF171522,
        panelAltArgb = 0xFF211E30,
        accentArgb = 0xFF9B7BFF,
        textArgb = 0xFFF2F0FA,
        borderArgb = 0xFF332E4A
    ),
    TONY_MODE(
        id = "TONY_MODE",
        labelPt = "Tony Mode",
        referencePt = "Estúdio Cut-Out & Nós",
        descriptionPt = "Estúdio cut-out profissional: Node View, Xsheet, Pegs/Deformers, Substituições e Master Controller.",
        bgArgb = 0xFF2B2B2B,
        panelArgb = 0xFF383838,
        panelAltArgb = 0xFF444444,
        accentArgb = 0xFF4FA3FF,
        textArgb = 0xFFEAEAEA,
        borderArgb = 0xFF565656
    ),
    CLIP_MODE(
        id = "CLIP_MODE",
        labelPt = "Clip Mode",
        referencePt = "Estúdio de Ilustração & Cels",
        descriptionPt = "Sub-Tools com curvas de traço, Tool Property, Color Wheel, Navigator, Pastas de Animação, Light Table e Cels.",
        bgArgb = 0xFF242629,
        panelArgb = 0xFF32353A,
        panelAltArgb = 0xFF3D4148,
        accentArgb = 0xFF3FA9F5,
        textArgb = 0xFFE6E9EE,
        borderArgb = 0xFF4F545E
    ),
    CLIP_NEX(
        id = "CLIP_NEX",
        labelPt = "Clip Neo",
        referencePt = "Estúdio Minimalista de Papel",
        descriptionPt = "Canvas limpo, dock compacto de ferramentas, gaveta de camadas, Frames Viewer e áudio sincronizado.",
        bgArgb = 0xFF1A1B1E,
        panelArgb = 0xFF25262B,
        panelAltArgb = 0xFF303238,
        accentArgb = 0xFFFF3B5C,
        textArgb = 0xFFF5F6FA,
        borderArgb = 0xFF3D4049
    ),
    FLAX_NEO(
        id = "FLAX_NEO",
        labelPt = "Flax Neo",
        referencePt = "Estúdio de Símbolos & Quadros",
        descriptionPt = "Palco centralizado, linha do tempo F5/F6/F7 com interpolação e painel Properties/Library/Swatches.",
        bgArgb = 0xFF1E1E1E,
        panelArgb = 0xFF2A2A2A,
        panelAltArgb = 0xFF353535,
        accentArgb = 0xFF1473E6,
        textArgb = 0xFFECECEC,
        borderArgb = 0xFF484848
    );

    companion object {
        fun fromId(raw: String?): WorkspaceUiTheme =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: KODANIMA_MOD
    }
}

// ----------------------------------------------------------------------------
// TOON BOOM HARMONY-STYLE CUT-OUT RIGGING, NODE VIEW, XSHEET & SUBSTITUTIONS
// ----------------------------------------------------------------------------

enum class CutOutDeformerType(val id: String, val labelPt: String) {
    BONE("bone", "Osso (Bone)"),
    CURVE("curve", "Curva"),
    ENVELOPE("envelope", "Envelope"),
    MESH("mesh", "Malha (Warp)");

    companion object {
        fun fromId(raw: String?): CutOutDeformerType =
            entries.firstOrNull { it.id == raw } ?: BONE
    }
}

data class CutOutPegNode(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Master-P",
    val parentId: String? = null,
    val linkedLayerIndex: Int? = null,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val zDepth: Float = 0f,
    val isLocked: Boolean = false,
    val isVisible: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        if (parentId != null) put("parentId", parentId)
        if (linkedLayerIndex != null) put("linkedLayerIndex", linkedLayerIndex)
        put("pivotX", pivotX.toDouble())
        put("pivotY", pivotY.toDouble())
        put("offsetX", offsetX.toDouble())
        put("offsetY", offsetY.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("scaleX", scaleX.toDouble())
        put("scaleY", scaleY.toDouble())
        put("zDepth", zDepth.toDouble())
        put("isLocked", isLocked)
        put("isVisible", isVisible)
    }

    companion object {
        fun fromJson(obj: JSONObject): CutOutPegNode = CutOutPegNode(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Peg-P"),
            parentId = obj.optString("parentId", "").ifBlank { null },
            linkedLayerIndex = if (obj.has("linkedLayerIndex")) obj.optInt("linkedLayerIndex") else null,
            pivotX = obj.optDouble("pivotX", 0.5).toFloat().coerceIn(0f, 1f),
            pivotY = obj.optDouble("pivotY", 0.5).toFloat().coerceIn(0f, 1f),
            offsetX = obj.optDouble("offsetX", 0.0).toFloat(),
            offsetY = obj.optDouble("offsetY", 0.0).toFloat(),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            scaleX = obj.optDouble("scaleX", 1.0).toFloat().coerceIn(0.05f, 10f),
            scaleY = obj.optDouble("scaleY", 1.0).toFloat().coerceIn(0.05f, 10f),
            zDepth = obj.optDouble("zDepth", 0.0).toFloat(),
            isLocked = obj.optBoolean("isLocked", false),
            isVisible = obj.optBoolean("isVisible", true)
        )
    }
}

data class CutOutDeformer(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Deformer",
    val type: CutOutDeformerType = CutOutDeformerType.BONE,
    val attachedPegId: String? = null,
    val strength: Float = 0.75f,
    val pointsCount: Int = 4,
    val isEnabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.id)
        if (attachedPegId != null) put("attachedPegId", attachedPegId)
        put("strength", strength.toDouble())
        put("pointsCount", pointsCount.coerceIn(2, 16))
        put("isEnabled", isEnabled)
    }

    companion object {
        fun fromJson(obj: JSONObject): CutOutDeformer = CutOutDeformer(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Deformer"),
            type = CutOutDeformerType.fromId(obj.optString("type", "bone")),
            attachedPegId = obj.optString("attachedPegId", "").ifBlank { null },
            strength = obj.optDouble("strength", 0.75).toFloat().coerceIn(0f, 1f),
            pointsCount = obj.optInt("pointsCount", 4).coerceIn(2, 16),
            isEnabled = obj.optBoolean("isEnabled", true)
        )
    }
}

enum class HarmonyNodeType(val id: String, val shortLabel: String, val colorArgb: Long) {
    PEG("peg", "PEG", 0xFF47C1BF),
    READ("read", "READ", 0xFF4FA3FF),
    COMPOSITE("composite", "COMP", 0xFF9B7BFF),
    CUTTER("cutter", "CUT", 0xFFF5A623),
    COLOUR_CARD("colour_card", "CARD", 0xFFE86C8D),
    EFFECT_GLOW("effect_glow", "GLOW", 0xFFFFD166),
    EFFECT_BLUR("effect_blur", "BLUR", 0xFF7FD1B9),
    EFFECT_SHADOW("effect_shadow", "SHDW", 0xFF6B7280),
    COLOUR_SCALE("colour_scale", "CSCL", 0xFFD97706),
    TRANSPARENCY("transparency", "TRNP", 0xFF93C5FD),
    DISPLAY("display", "DISP", 0xFF5AD469),
    WRITE("write", "WRITE", 0xFFFF6B6B);

    companion object {
        fun fromId(raw: String?): HarmonyNodeType =
            entries.firstOrNull { it.id == raw } ?: READ
    }
}

data class HarmonyNode(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val type: HarmonyNodeType,
    val x: Float,
    val y: Float,
    val enabled: Boolean = true,
    val linkedLayerId: String? = null,
    val linkedPegId: String? = null,
    val inputNodeIds: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("type", type.id)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("enabled", enabled)
        if (linkedLayerId != null) put("linkedLayerId", linkedLayerId)
        if (linkedPegId != null) put("linkedPegId", linkedPegId)
        val arr = JSONArray()
        inputNodeIds.forEach { arr.put(it) }
        put("inputNodeIds", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): HarmonyNode {
            val inputs = mutableListOf<String>()
            obj.optJSONArray("inputNodeIds")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotBlank()) inputs.add(v)
                }
            }
            return HarmonyNode(
                id = obj.optString("id", UUID.randomUUID().toString()),
                label = obj.optString("label", "Node"),
                type = HarmonyNodeType.fromId(obj.optString("type", "read")),
                x = obj.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                y = obj.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                enabled = obj.optBoolean("enabled", true),
                linkedLayerId = obj.optString("linkedLayerId", "").ifBlank { null },
                linkedPegId = obj.optString("linkedPegId", "").ifBlank { null },
                inputNodeIds = inputs
            )
        }
    }
}

data class DrawingSubstitutionSlot(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Mão D",
    val variants: List<String> = listOf("1_Aberta", "2_Punho", "3_Aponta", "4_Paz"),
    val activeIndex: Int = 0
) {
    val activeLabel: String
        get() = variants.getOrElse(activeIndex.coerceIn(0, (variants.size - 1).coerceAtLeast(0))) { "—" }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("activeIndex", activeIndex)
        val arr = JSONArray()
        variants.forEach { arr.put(it) }
        put("variants", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): DrawingSubstitutionSlot {
            val list = mutableListOf<String>()
            obj.optJSONArray("variants")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotBlank()) list.add(v)
                }
            }
            return DrawingSubstitutionSlot(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Subst."),
                variants = if (list.isNotEmpty()) list else listOf("1_Base"),
                activeIndex = obj.optInt("activeIndex", 0).coerceAtLeast(0)
            )
        }
    }
}

data class PegPoseSnapshot(
    val pegId: String,
    val offsetX: Float,
    val offsetY: Float,
    val rotationDeg: Float,
    val scaleX: Float,
    val scaleY: Float
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pegId", pegId)
        put("offsetX", offsetX.toDouble())
        put("offsetY", offsetY.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("scaleX", scaleX.toDouble())
        put("scaleY", scaleY.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): PegPoseSnapshot = PegPoseSnapshot(
            pegId = obj.optString("pegId", ""),
            offsetX = obj.optDouble("offsetX", 0.0).toFloat(),
            offsetY = obj.optDouble("offsetY", 0.0).toFloat(),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            scaleX = obj.optDouble("scaleX", 1.0).toFloat(),
            scaleY = obj.optDouble("scaleY", 1.0).toFloat()
        )
    }
}

data class MasterControllerPose(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Pose A",
    val snapshots: List<PegPoseSnapshot> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        val arr = JSONArray()
        snapshots.forEach { arr.put(it.toJson()) }
        put("snapshots", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): MasterControllerPose {
            val snaps = mutableListOf<PegPoseSnapshot>()
            obj.optJSONArray("snapshots")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { snaps.add(PegPoseSnapshot.fromJson(it)) }
                }
            }
            return MasterControllerPose(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Pose"),
                snapshots = snaps
            )
        }
    }
}

enum class CutOutTweenType(val id: String, val labelPt: String) {
    STOP_MOTION("stop_motion", "Stop-Motion"),
    CLASSIC("classic", "Classic Tween"),
    MOTION_EASE("motion_ease", "Motion Ease"),
    SHAPE_MORPH("shape_morph", "Shape Tween");

    companion object {
        fun fromId(raw: String?): CutOutTweenType =
            entries.firstOrNull { it.id == raw } ?: STOP_MOTION
    }
}

data class XsheetRow(
    val frameIndex: Int,
    val exposureLabel: String,
    val holdCount: Int,
    val substitutionCode: String,
    val strokeCount: Int
)

data class HarmonyWorkspaceState(
    val pegs: List<CutOutPegNode> = emptyList(),
    val deformers: List<CutOutDeformer> = emptyList(),
    val nodes: List<HarmonyNode> = emptyList(),
    val substitutions: List<DrawingSubstitutionSlot> = emptyList(),
    val masterPoses: List<MasterControllerPose> = emptyList(),
    val animateModeOn: Boolean = true,
    val stopMotionKeyframes: Boolean = false,
    val tweenType: CutOutTweenType = CutOutTweenType.CLASSIC,
    val lightTableEnabled: Boolean = false,
    val flaxTimelineOnTop: Boolean = false,
    val masterBlendValue: Float = 0f,
    val autoActionLogs: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("animateModeOn", animateModeOn)
        put("stopMotionKeyframes", stopMotionKeyframes)
        put("tweenType", tweenType.id)
        put("lightTableEnabled", lightTableEnabled)
        put("flaxTimelineOnTop", flaxTimelineOnTop)
        put("masterBlendValue", masterBlendValue.toDouble())
        put("pegs", JSONArray().apply { pegs.forEach { put(it.toJson()) } })
        put("deformers", JSONArray().apply { deformers.forEach { put(it.toJson()) } })
        put("nodes", JSONArray().apply { nodes.forEach { put(it.toJson()) } })
        put("substitutions", JSONArray().apply { substitutions.forEach { put(it.toJson()) } })
        put("masterPoses", JSONArray().apply { masterPoses.forEach { put(it.toJson()) } })
        put("autoActionLogs", JSONArray().apply { autoActionLogs.take(20).forEach { put(it) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): HarmonyWorkspaceState {
            val pegs = mutableListOf<CutOutPegNode>()
            obj.optJSONArray("pegs")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { pegs.add(CutOutPegNode.fromJson(it)) }
            }
            val defs = mutableListOf<CutOutDeformer>()
            obj.optJSONArray("deformers")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { defs.add(CutOutDeformer.fromJson(it)) }
            }
            val nodes = mutableListOf<HarmonyNode>()
            obj.optJSONArray("nodes")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { nodes.add(HarmonyNode.fromJson(it)) }
            }
            val subs = mutableListOf<DrawingSubstitutionSlot>()
            obj.optJSONArray("substitutions")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { subs.add(DrawingSubstitutionSlot.fromJson(it)) }
            }
            val poses = mutableListOf<MasterControllerPose>()
            obj.optJSONArray("masterPoses")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { poses.add(MasterControllerPose.fromJson(it)) }
            }
            val logs = mutableListOf<String>()
            obj.optJSONArray("autoActionLogs")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotBlank()) logs.add(s)
                }
            }
            return HarmonyWorkspaceState(
                pegs = pegs,
                deformers = defs,
                nodes = nodes,
                substitutions = subs,
                masterPoses = poses,
                animateModeOn = obj.optBoolean("animateModeOn", true),
                stopMotionKeyframes = obj.optBoolean("stopMotionKeyframes", false),
                tweenType = CutOutTweenType.fromId(obj.optString("tweenType", "classic")),
                lightTableEnabled = obj.optBoolean("lightTableEnabled", false),
                flaxTimelineOnTop = obj.optBoolean("flaxTimelineOnTop", false),
                masterBlendValue = obj.optDouble("masterBlendValue", 0.0).toFloat().coerceIn(0f, 1f),
                autoActionLogs = logs
            )
        }
    }
}
