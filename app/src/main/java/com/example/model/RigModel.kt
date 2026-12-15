package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class BoneInterpolationCurve(val id: String, val labelPt: String) {
    LINEAR("LINEAR", "Linear"),
    EASE_IN_OUT("EASE_IN_OUT", "Suave (Ease)"),
    BEZIER("BEZIER", "Bézier"),
    STEP("STEP", "Degrau");

    companion object {
        fun fromId(raw: String?): BoneInterpolationCurve =
            entries.firstOrNull { it.id.equals(raw?.trim(), true) } ?: EASE_IN_OUT
    }
}

data class RigPin(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float,
    val targetX: Float = x,
    val targetY: Float = y,
    val radius: Float = 42f,
    val isPinned: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("targetX", targetX.toDouble())
        put("targetY", targetY.toDouble())
        put("radius", radius.toDouble())
        put("isPinned", isPinned)
    }

    companion object {
        fun fromJson(obj: JSONObject): RigPin = RigPin(
            id = obj.optString("id", UUID.randomUUID().toString()),
            x = obj.optDouble("x", 0.0).toFloat(),
            y = obj.optDouble("y", 0.0).toFloat(),
            targetX = obj.optDouble("targetX", obj.optDouble("x", 0.0)).toFloat(),
            targetY = obj.optDouble("targetY", obj.optDouble("y", 0.0)).toFloat(),
            radius = obj.optDouble("radius", 42.0).toFloat().coerceAtLeast(8f),
            isPinned = obj.optBoolean("isPinned", true)
        )
    }
}

data class RigVertex(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float,
    val u: Float = 0f,
    val v: Float = 0f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("u", u.toDouble())
        put("v", v.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): RigVertex = RigVertex(
            id = obj.optString("id", UUID.randomUUID().toString()),
            x = obj.optDouble("x", 0.0).toFloat(),
            y = obj.optDouble("y", 0.0).toFloat(),
            u = obj.optDouble("u", 0.0).toFloat(),
            v = obj.optDouble("v", 0.0).toFloat()
        )
    }
}

data class RigTriangle(
    val i0: Int,
    val i1: Int,
    val i2: Int
) {
    fun toJson(): JSONArray = JSONArray().apply {
        put(i0); put(i1); put(i2)
    }

    companion object {
        fun fromJson(arr: JSONArray): RigTriangle = RigTriangle(
            i0 = arr.optInt(0, 0),
            i1 = arr.optInt(1, 0),
            i2 = arr.optInt(2, 0)
        )
    }
}

data class RigMesh(
    val id: String = UUID.randomUUID().toString(),
    val ownerLayerId: String? = null,
    val ownerSymbolInstanceId: String? = null,
    val vertices: List<RigVertex> = emptyList(),
    val triangles: List<RigTriangle> = emptyList(),
    /** Optional per-vertex bone weights: vertexId -> (boneId -> weight in 0f..1f). When empty, auto inverse-distance weights apply. */
    val weightsByVertexId: Map<String, Map<String, Float>> = emptyMap(),
    val pins: List<RigPin> = emptyList()
) {
    fun hasCustomWeights(): Boolean = weightsByVertexId.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ownerLayerId", ownerLayerId ?: "")
        put("ownerSymbolInstanceId", ownerSymbolInstanceId ?: "")
        put("vertices", JSONArray().apply { vertices.forEach { put(it.toJson()) } })
        put("triangles", JSONArray().apply { triangles.forEach { put(it.toJson()) } })
        put("pins", JSONArray().apply { pins.forEach { put(it.toJson()) } })
        put("weightsByVertexId", JSONObject().apply {
            weightsByVertexId.forEach { (vId, boneMap) ->
                put(vId, JSONObject().apply {
                    boneMap.forEach { (bId, w) -> put(bId, w.toDouble()) }
                })
            }
        })
    }

    companion object {
        fun fromJson(obj: JSONObject): RigMesh {
            val verts = mutableListOf<RigVertex>()
            obj.optJSONArray("vertices")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { verts.add(RigVertex.fromJson(it)) }
                }
            }
            val tris = mutableListOf<RigTriangle>()
            obj.optJSONArray("triangles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONArray(i)?.let { tris.add(RigTriangle.fromJson(it)) }
                }
            }
            val pinList = mutableListOf<RigPin>()
            obj.optJSONArray("pins")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { pinList.add(RigPin.fromJson(it)) }
                }
            }
            val wMap = linkedMapOf<String, Map<String, Float>>()
            obj.optJSONObject("weightsByVertexId")?.let { wObj ->
                val keys = wObj.keys()
                while (keys.hasNext()) {
                    val vid = keys.next()
                    val bObj = wObj.optJSONObject(vid) ?: continue
                    val bMap = linkedMapOf<String, Float>()
                    val bKeys = bObj.keys()
                    while (bKeys.hasNext()) {
                        val bid = bKeys.next()
                        bMap[bid] = bObj.optDouble(bid, 0.0).toFloat().coerceIn(0f, 1f)
                    }
                    if (bMap.isNotEmpty()) wMap[vid] = bMap
                }
            }
            return RigMesh(
                id = obj.optString("id", UUID.randomUUID().toString()),
                ownerLayerId = obj.optString("ownerLayerId", "").ifBlank { null },
                ownerSymbolInstanceId = obj.optString("ownerSymbolInstanceId", "").ifBlank { null },
                vertices = verts,
                triangles = tris,
                weightsByVertexId = wMap,
                pins = pinList
            )
        }
    }
}

/**
 * Bendy-Bone ("Osso Manipulável") supporting Parent-Child hierarchy, Rubber Hose spline curvature,
 * and optional attachment to either a Layer OR a CS3 Symbol Instance.
 */
data class RigBone(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Osso",
    val parentBoneId: String? = null,
    val headX: Float,
    val headY: Float,
    val tailX: Float,
    val tailY: Float,
    val curvature: Float = 0f,
    val attachedLayerId: String? = null,
    val attachedSymbolInstanceId: String? = null,
    val colorArgb: Long = 0xFF00E5FFL
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("parentBoneId", parentBoneId ?: "")
        put("headX", headX.toDouble())
        put("headY", headY.toDouble())
        put("tailX", tailX.toDouble())
        put("tailY", tailY.toDouble())
        put("curvature", curvature.toDouble())
        put("attachedLayerId", attachedLayerId ?: "")
        put("attachedSymbolInstanceId", attachedSymbolInstanceId ?: "")
        put("colorArgb", colorArgb)
    }

    companion object {
        fun fromJson(obj: JSONObject): RigBone = RigBone(
            id = obj.optString("id", UUID.randomUUID().toString()),
            name = obj.optString("name", "Osso"),
            parentBoneId = obj.optString("parentBoneId", "").ifBlank { null },
            headX = obj.optDouble("headX", 0.0).toFloat(),
            headY = obj.optDouble("headY", 0.0).toFloat(),
            tailX = obj.optDouble("tailX", 120.0).toFloat(),
            tailY = obj.optDouble("tailY", 0.0).toFloat(),
            curvature = obj.optDouble("curvature", 0.0).toFloat(),
            attachedLayerId = obj.optString("attachedLayerId", "").ifBlank { null },
            attachedSymbolInstanceId = obj.optString("attachedSymbolInstanceId", "").ifBlank { null },
            colorArgb = obj.optLong("colorArgb", 0xFF00E5FFL)
        )
    }
}

data class BoneKeyframe(
    val tick: Int = 0,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val curvature: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    /** Preserves exact Rig pose & hierarchy while swapping the rendered CS3 Symbol Definition ID at this frame/tick. */
    val attachedSymbolIdOverride: String? = null,
    val curveType: BoneInterpolationCurve = BoneInterpolationCurve.EASE_IN_OUT
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("tick", tick)
        put("offsetX", offsetX.toDouble())
        put("offsetY", offsetY.toDouble())
        put("rotationDeg", rotationDeg.toDouble())
        put("curvature", curvature.toDouble())
        put("scaleX", scaleX.toDouble())
        put("scaleY", scaleY.toDouble())
        put("attachedSymbolIdOverride", attachedSymbolIdOverride ?: "")
        put("curveType", curveType.id)
    }

    companion object {
        fun fromJson(obj: JSONObject): BoneKeyframe = BoneKeyframe(
            tick = obj.optInt("tick", 0).coerceAtLeast(0),
            offsetX = obj.optDouble("offsetX", 0.0).toFloat(),
            offsetY = obj.optDouble("offsetY", 0.0).toFloat(),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            curvature = obj.optDouble("curvature", 0.0).toFloat(),
            scaleX = obj.optDouble("scaleX", 1.0).toFloat(),
            scaleY = obj.optDouble("scaleY", 1.0).toFloat(),
            attachedSymbolIdOverride = obj.optString("attachedSymbolIdOverride", "").ifBlank { null },
            curveType = BoneInterpolationCurve.fromId(obj.optString("curveType"))
        )
    }
}

data class BoneTrack(
    val boneId: String,
    val keyframes: List<BoneKeyframe> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("boneId", boneId)
        put("keyframes", JSONArray().apply { keyframes.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): BoneTrack {
            val kfs = mutableListOf<BoneKeyframe>()
            obj.optJSONArray("keyframes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { kfs.add(BoneKeyframe.fromJson(it)) }
                }
            }
            return BoneTrack(
                boneId = obj.optString("boneId", ""),
                keyframes = kfs.sortedBy { it.tick }
            )
        }
    }
}

data class RigSetup(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Esqueleto 1",
    val isVisible: Boolean = true,
    val bones: List<RigBone> = emptyList(),
    val meshes: List<RigMesh> = emptyList(),
    val tracks: List<BoneTrack> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isVisible", isVisible)
        put("bones", JSONArray().apply { bones.forEach { put(it.toJson()) } })
        put("meshes", JSONArray().apply { meshes.forEach { put(it.toJson()) } })
        put("tracks", JSONArray().apply { tracks.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): RigSetup {
            val bones = mutableListOf<RigBone>()
            obj.optJSONArray("bones")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { bones.add(RigBone.fromJson(it)) }
                }
            }
            val meshes = mutableListOf<RigMesh>()
            obj.optJSONArray("meshes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { meshes.add(RigMesh.fromJson(it)) }
                }
            }
            val tracks = mutableListOf<BoneTrack>()
            obj.optJSONArray("tracks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { tracks.add(BoneTrack.fromJson(it)) }
                }
            }
            return RigSetup(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Esqueleto 1"),
                isVisible = obj.optBoolean("isVisible", true),
                bones = bones,
                meshes = meshes,
                tracks = tracks
            )
        }
    }
}
