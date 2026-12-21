package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Symmetry2DMode(val id: String, val labelPt: String) {
    OFF("off", "Desligado"),
    HORIZONTAL("h", "Espelho H"),
    VERTICAL("v", "Espelho V"),
    QUAD("quad", "4 Quadrantes"),
    RADIAL("radial", "Radial");

    companion object {
        fun fromId(raw: String?): Symmetry2DMode =
            entries.firstOrNull { it.id == raw } ?: OFF
    }
}

data class Symmetry2DSettings(
    val mode: Symmetry2DMode = Symmetry2DMode.OFF,
    val radialCount: Int = 6,
    val centerXNorm: Float = 0.5f,
    val centerYNorm: Float = 0.5f,
    val showGuideLines: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("mode", mode.id)
        put("radialCount", radialCount.coerceIn(3, 12))
        put("centerXNorm", centerXNorm.toDouble())
        put("centerYNorm", centerYNorm.toDouble())
        put("showGuideLines", showGuideLines)
    }

    companion object {
        fun fromJson(obj: JSONObject?): Symmetry2DSettings {
            if (obj == null) return Symmetry2DSettings()
            return Symmetry2DSettings(
                mode = Symmetry2DMode.fromId(obj.optString("mode", "off")),
                radialCount = obj.optInt("radialCount", 6).coerceIn(3, 12),
                centerXNorm = obj.optDouble("centerXNorm", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                centerYNorm = obj.optDouble("centerYNorm", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                showGuideLines = obj.optBoolean("showGuideLines", true)
            )
        }
    }
}

enum class CanvasDeformTool(val id: String, val labelPt: String) {
    NONE("none", "Normal"),
    LIQUIFY_PUSH("push", "Empurrar"),
    LIQUIFY_BLOAT("bloat", "Expandir"),
    LIQUIFY_PINCH("pinch", "Encolher"),
    SMUDGE("smudge", "Esfumar"),
    BLUR("blur", "Borrar")
}

data class DeformToolSettings(
    val activeTool: CanvasDeformTool = CanvasDeformTool.NONE,
    val radiusPx: Float = 85f,
    val strength: Float = 0.55f
)

enum class LipSyncViseme(val code: String, val labelPt: String) {
    SILENT("X", "Fechada"),
    M("M", "M/B/P"),
    A("A", "A"),
    E("E", "E"),
    I("I", "I"),
    O("O", "O"),
    U("U", "U"),
    F("F", "F/V"),
    L("L", "L/T/D");

    companion object {
        fun fromCode(raw: String?): LipSyncViseme =
            entries.firstOrNull { it.code == raw } ?: SILENT
    }
}

data class LipSyncCue(
    val id: String = UUID.randomUUID().toString(),
    val frameIndex: Int,
    val viseme: LipSyncViseme,
    val intensity: Float = 0.8f,
    val note: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("frameIndex", frameIndex.coerceAtLeast(0))
        put("viseme", viseme.code)
        put("intensity", intensity.coerceIn(0f, 1f).toDouble())
        put("note", note)
    }

    companion object {
        fun fromJson(obj: JSONObject): LipSyncCue = LipSyncCue(
            id = obj.optString("id", UUID.randomUUID().toString()),
            frameIndex = obj.optInt("frameIndex", 0).coerceAtLeast(0),
            viseme = LipSyncViseme.fromCode(obj.optString("viseme", "X")),
            intensity = obj.optDouble("intensity", 0.8).toFloat().coerceIn(0f, 1f),
            note = obj.optString("note", "")
        )
    }
}

data class MotionPathPoint(val x: Float, val y: Float)

data class MotionPathCurve(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Rota 1",
    val points: List<MotionPathPoint> = listOf(
        MotionPathPoint(0.15f, 0.7f),
        MotionPathPoint(0.45f, 0.25f),
        MotionPathPoint(0.85f, 0.65f)
    ),
    val startFrame: Int = 0,
    val endFrame: Int = 24,
    val autoOrient: Boolean = true,
    val targetLayerId: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("startFrame", startFrame.coerceAtLeast(0))
        put("endFrame", endFrame.coerceAtLeast(startFrame + 1))
        put("autoOrient", autoOrient)
        if (targetLayerId != null) put("targetLayerId", targetLayerId)
        val arr = JSONArray()
        points.forEach { pt ->
            arr.put(JSONObject().apply {
                put("x", pt.x.toDouble())
                put("y", pt.y.toDouble())
            })
        }
        put("points", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): MotionPathCurve {
            val pts = mutableListOf<MotionPathPoint>()
            obj.optJSONArray("points")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { p ->
                        pts.add(
                            MotionPathPoint(
                                x = p.optDouble("x", 0.5).toFloat(),
                                y = p.optDouble("y", 0.5).toFloat()
                            )
                        )
                    }
                }
            }
            val start = obj.optInt("startFrame", 0).coerceAtLeast(0)
            return MotionPathCurve(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Rota"),
                points = if (pts.size >= 2) pts else listOf(MotionPathPoint(0.15f, 0.7f), MotionPathPoint(0.85f, 0.3f)),
                startFrame = start,
                endFrame = obj.optInt("endFrame", 24).coerceAtLeast(start + 1),
                autoOrient = obj.optBoolean("autoOrient", true),
                targetLayerId = obj.optString("targetLayerId", "").ifBlank { null }
            )
        }
    }
}

enum class SceneTransitionType(val id: String, val labelPt: String) {
    CUT("cut", "Corte"),
    FADE_BLACK("fade_black", "Fade Preto"),
    FADE_WHITE("fade_white", "Fade Branco"),
    WIPE_LEFT("wipe_left", "Wipe Lateral");

    companion object {
        fun fromId(raw: String?): SceneTransitionType =
            entries.firstOrNull { it.id == raw } ?: CUT
    }
}

data class SceneTake(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Cena 1",
    val startFrame: Int = 0,
    val endFrame: Int = 11,
    val transitionType: SceneTransitionType = SceneTransitionType.CUT,
    val transitionFrames: Int = 4,
    val note: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("startFrame", startFrame.coerceAtLeast(0))
        put("endFrame", endFrame.coerceAtLeast(startFrame))
        put("transitionType", transitionType.id)
        put("transitionFrames", transitionFrames.coerceIn(0, 24))
        put("note", note)
    }

    companion object {
        fun fromJson(obj: JSONObject): SceneTake {
            val s = obj.optInt("startFrame", 0).coerceAtLeast(0)
            return SceneTake(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Cena"),
                startFrame = s,
                endFrame = obj.optInt("endFrame", s + 11).coerceAtLeast(s),
                transitionType = SceneTransitionType.fromId(obj.optString("transitionType", "cut")),
                transitionFrames = obj.optInt("transitionFrames", 4).coerceIn(0, 24),
                note = obj.optString("note", "")
            )
        }
    }
}

data class GraphCurveState(
    val p1X: Float = 0.25f,
    val p1Y: Float = 0.10f,
    val p2X: Float = 0.25f,
    val p2Y: Float = 1.00f,
    val presetName: String = "Ease In-Out"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("p1X", p1X.toDouble())
        put("p1Y", p1Y.toDouble())
        put("p2X", p2X.toDouble())
        put("p2Y", p2Y.toDouble())
        put("presetName", presetName)
    }

    companion object {
        val PRESETS = listOf(
            GraphCurveState(0.00f, 0.00f, 1.00f, 1.00f, "Linear"),
            GraphCurveState(0.42f, 0.00f, 1.00f, 1.00f, "Ease In"),
            GraphCurveState(0.00f, 0.00f, 0.58f, 1.00f, "Ease Out"),
            GraphCurveState(0.42f, 0.00f, 0.58f, 1.00f, "Ease In-Out"),
            GraphCurveState(0.18f, 0.90f, 0.25f, 1.00f, "Snappy"),
            GraphCurveState(0.34f, 1.38f, 0.64f, 1.00f, "Overshoot")
        )

        fun fromJson(obj: JSONObject?): GraphCurveState {
            if (obj == null) return GraphCurveState()
            return GraphCurveState(
                p1X = obj.optDouble("p1X", 0.25).toFloat().coerceIn(0f, 1f),
                p1Y = obj.optDouble("p1Y", 0.10).toFloat().coerceIn(-0.6f, 1.6f),
                p2X = obj.optDouble("p2X", 0.25).toFloat().coerceIn(0f, 1f),
                p2Y = obj.optDouble("p2Y", 1.00).toFloat().coerceIn(-0.6f, 1.6f),
                presetName = obj.optString("presetName", "Custom")
            )
        }
    }
}

data class PostFxSettings(
    val enabled: Boolean = false,
    val brightness: Float = 0f,          // -1f..1f
    val contrast: Float = 1f,            // 0.5f..1.8f
    val saturation: Float = 1f,          // 0f..2f
    val vignette: Float = 0f,            // 0f..1f
    val filmGrain: Float = 0f,           // 0f..1f
    val chromaticAberration: Float = 0f, // 0f..1f
    val shakeIntensity: Float = 0f       // 0f..1f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("brightness", brightness.toDouble())
        put("contrast", contrast.toDouble())
        put("saturation", saturation.toDouble())
        put("vignette", vignette.toDouble())
        put("filmGrain", filmGrain.toDouble())
        put("chromaticAberration", chromaticAberration.toDouble())
        put("shakeIntensity", shakeIntensity.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject?): PostFxSettings {
            if (obj == null) return PostFxSettings()
            return PostFxSettings(
                enabled = obj.optBoolean("enabled", false),
                brightness = obj.optDouble("brightness", 0.0).toFloat().coerceIn(-1f, 1f),
                contrast = obj.optDouble("contrast", 1.0).toFloat().coerceIn(0.5f, 1.8f),
                saturation = obj.optDouble("saturation", 1.0).toFloat().coerceIn(0f, 2f),
                vignette = obj.optDouble("vignette", 0.0).toFloat().coerceIn(0f, 1f),
                filmGrain = obj.optDouble("filmGrain", 0.0).toFloat().coerceIn(0f, 1f),
                chromaticAberration = obj.optDouble("chromaticAberration", 0.0).toFloat().coerceIn(0f, 1f),
                shakeIntensity = obj.optDouble("shakeIntensity", 0.0).toFloat().coerceIn(0f, 1f)
            )
        }
    }
}

enum class AssetLibraryCategory(val id: String, val labelPt: String) {
    EXPRESSAO("expressao", "Expressão"),
    MAO("mao", "Mão"),
    POSE("pose", "Pose"),
    CENARIO("cenario", "Cenário"),
    PROP("prop", "Objeto");

    companion object {
        fun fromId(raw: String?): AssetLibraryCategory =
            entries.firstOrNull { it.id == raw } ?: PROP
    }
}

data class ReusableAssetItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: AssetLibraryCategory = AssetLibraryCategory.PROP,
    val createdAtMs: Long = System.currentTimeMillis(),
    val strokeCount: Int = 0,
    val strokesJson: String = "[]"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("category", category.id)
        put("createdAtMs", createdAtMs)
        put("strokeCount", strokeCount)
        put("strokesJson", strokesJson)
    }

    companion object {
        fun fromJson(obj: JSONObject): ReusableAssetItem = ReusableAssetItem(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Asset"),
            category = AssetLibraryCategory.fromId(obj.optString("category", "prop")),
            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
            strokeCount = obj.optInt("strokeCount", 0),
            strokesJson = obj.optString("strokesJson", "[]")
        )
    }
}

data class ProAnimationBundle(
    val symmetry: Symmetry2DSettings = Symmetry2DSettings(),
    val lipSyncCues: List<LipSyncCue> = emptyList(),
    val motionPaths: List<MotionPathCurve> = emptyList(),
    val scenes: List<SceneTake> = emptyList(),
    val graphCurve: GraphCurveState = GraphCurveState(),
    val postFx: PostFxSettings = PostFxSettings(),
    val ikFlipBend: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("symmetry", symmetry.toJson())
        put("lipSyncCues", JSONArray().apply { lipSyncCues.forEach { put(it.toJson()) } })
        put("motionPaths", JSONArray().apply { motionPaths.forEach { put(it.toJson()) } })
        put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })
        put("graphCurve", graphCurve.toJson())
        put("postFx", postFx.toJson())
        put("ikFlipBend", ikFlipBend)
    }

    companion object {
        fun fromJson(obj: JSONObject?): ProAnimationBundle {
            if (obj == null) return ProAnimationBundle()
            val cues = mutableListOf<LipSyncCue>()
            obj.optJSONArray("lipSyncCues")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { cues.add(LipSyncCue.fromJson(it)) }
            }
            val paths = mutableListOf<MotionPathCurve>()
            obj.optJSONArray("motionPaths")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { paths.add(MotionPathCurve.fromJson(it)) }
            }
            val scenes = mutableListOf<SceneTake>()
            obj.optJSONArray("scenes")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { scenes.add(SceneTake.fromJson(it)) }
            }
            return ProAnimationBundle(
                symmetry = Symmetry2DSettings.fromJson(obj.optJSONObject("symmetry")),
                lipSyncCues = cues,
                motionPaths = paths,
                scenes = scenes,
                graphCurve = GraphCurveState.fromJson(obj.optJSONObject("graphCurve")),
                postFx = PostFxSettings.fromJson(obj.optJSONObject("postFx")),
                ikFlipBend = obj.optBoolean("ikFlipBend", false)
            )
        }
    }
}

enum class ProStudioTab(val id: String, val labelPt: String) {
    AUDIO_LIPSYNC("audio", "Áudio & Lip"),
    GRAPH("graph", "Curvas"),
    SYMMETRY_DEFORM("symmetry", "Simetria"),
    IK_PATHS("ik", "IK & Rotas"),
    SCENES_FX("fx", "Cenas & FX"),
    ASSETS_EXPORT("assets", "Assets & Exp")
}

data class ToolSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String
)
