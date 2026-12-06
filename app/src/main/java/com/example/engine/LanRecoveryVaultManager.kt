package com.example.engine

import android.content.Context
import com.example.model.AnimationProject
import com.example.model.DrawingStroke
import com.example.model.StrokePoint
import com.example.model.ToolType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Secret zipped recovery vault stored privately inside `context.filesDir/.kodanima_lan_vault/`.
 *
 * When a peer draws locally while temporarily disconnected or experiencing Wi-Fi instability in a LAN session,
 * every stroke is persisted inside a Rust-compressed ZIP archive (`.kzv`) invisible to external galleries.
 * Upon reconnecting to the room, any strokes not already present in the host's snapshot are automatically
 * restored into the project and transmitted back to the server.
 */
object LanRecoveryVaultManager {

    private const val VAULT_DIR_NAME = ".kodanima_lan_vault"

    data class PendingLanStrokeOp(
        val frameIndex: Int,
        val layerIndex: Int,
        val isLocalLayer: Boolean,
        val stroke: DrawingStroke,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private fun vaultDir(baseDir: File): File {
        val dir = File(baseDir, VAULT_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
        return dir
    }

    private fun sanitizeKey(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

    private fun vaultFileFor(baseDir: File, roomId: String, peerId: String): File {
        val safeRoom = sanitizeKey(roomId)
        val safePeer = sanitizeKey(peerId)
        return File(vaultDir(baseDir), "vault_${safeRoom}_${safePeer}.kzv")
    }

    @Synchronized
    fun recordOfflineStroke(
        context: Context,
        roomId: String,
        peerId: String,
        frameIndex: Int,
        layerIndex: Int,
        isLocalLayer: Boolean,
        stroke: DrawingStroke
    ) {
        recordOfflineStrokeInDir(context.filesDir, roomId, peerId, frameIndex, layerIndex, isLocalLayer, stroke)
    }

    @Synchronized
    fun recordOfflineStrokeInDir(
        baseDir: File,
        roomId: String,
        peerId: String,
        frameIndex: Int,
        layerIndex: Int,
        isLocalLayer: Boolean,
        stroke: DrawingStroke
    ) {
        if (roomId.isBlank() || peerId.isBlank()) return
        val existing = loadPendingOpsFromDir(baseDir, roomId, peerId).toMutableList()
        if (existing.any { it.stroke.id == stroke.id }) return
        existing.add(
            PendingLanStrokeOp(
                frameIndex = frameIndex,
                layerIndex = layerIndex,
                isLocalLayer = isLocalLayer,
                stroke = stroke
            )
        )
        writeOpsAtomic(vaultFileFor(baseDir, roomId, peerId), roomId, peerId, existing)
    }

    @Synchronized
    fun peekPendingCount(context: Context, roomId: String, peerId: String): Int =
        loadPendingOpsFromDir(context.filesDir, roomId, peerId).size

    @Synchronized
    fun loadAndDrainVault(context: Context, roomId: String, peerId: String): List<PendingLanStrokeOp> =
        loadAndDrainVaultInDir(context.filesDir, roomId, peerId)

    @Synchronized
    fun loadAndDrainVaultInDir(baseDir: File, roomId: String, peerId: String): List<PendingLanStrokeOp> {
        if (roomId.isBlank() || peerId.isBlank()) return emptyList()
        val f = vaultFileFor(baseDir, roomId, peerId)
        val ops = loadPendingOpsFromDir(baseDir, roomId, peerId)
        if (f.exists()) {
            runCatching { f.delete() }
        }
        return ops
    }

    @Synchronized
    fun loadPendingOpsFromDir(baseDir: File, roomId: String, peerId: String): List<PendingLanStrokeOp> {
        val f = vaultFileFor(baseDir, roomId, peerId)
        if (!f.exists() || !f.isFile) return emptyList()
        return try {
            val zipBytes = f.readBytes()
            val json = NativeRustBridge.decompressLanVaultZip(zipBytes) ?: return emptyList()
            parseOpsJson(json)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Merges recovered offline stroke ops into [syncedProject] while deduplicating by `stroke.id`.
     * Returns `(mergedProject, opsActuallyAdded)` so the caller can broadcast only missing strokes back to Host.
     */
    fun mergeRecoveredOpsIntoProject(
        syncedProject: AnimationProject,
        pendingOps: List<PendingLanStrokeOp>
    ): Pair<AnimationProject, List<PendingLanStrokeOp>> {
        if (pendingOps.isEmpty() || syncedProject.frames.isEmpty()) return syncedProject to emptyList()

        val existingIds = HashSet<String>(512)
        syncedProject.frames.forEach { f ->
            f.layers.forEach { l -> l.strokes.forEach { existingIds.add(it.id) } }
            f.localLayers.forEach { l -> l.strokes.forEach { existingIds.add(it.id) } }
        }

        val appliedOps = ArrayList<PendingLanStrokeOp>(pendingOps.size)
        val mutableFrames = syncedProject.frames.toMutableList()

        for (op in pendingOps) {
            if (!existingIds.add(op.stroke.id)) continue
            val fIdx = op.frameIndex.coerceIn(0, mutableFrames.lastIndex)
            val frame = mutableFrames[fIdx]
            if (op.isLocalLayer && frame.localLayers.isNotEmpty()) {
                val lIdx = op.layerIndex.coerceIn(0, frame.localLayers.lastIndex)
                val layer = frame.localLayers[lIdx]
                val nextLocals = frame.localLayers.toMutableList()
                nextLocals[lIdx] = layer.copy(
                    isVisible = true,
                    opacity = if (layer.opacity <= 0f) 1f else layer.opacity,
                    strokes = layer.strokes + op.stroke
                )
                mutableFrames[fIdx] = frame.copy(localLayers = nextLocals)
            } else if (frame.layers.isNotEmpty()) {
                val lIdx = op.layerIndex.coerceIn(0, frame.layers.lastIndex)
                val layer = frame.layers[lIdx]
                val nextLayers = frame.layers.toMutableList()
                nextLayers[lIdx] = layer.copy(
                    isVisible = true,
                    opacity = if (layer.opacity <= 0f) 1f else layer.opacity,
                    strokes = layer.strokes + op.stroke
                )
                mutableFrames[fIdx] = frame.copy(layers = nextLayers)
            } else {
                continue
            }
            appliedOps.add(op)
        }

        if (appliedOps.isEmpty()) return syncedProject to emptyList()
        return syncedProject.copy(
            frames = mutableFrames,
            updatedAt = System.currentTimeMillis()
        ) to appliedOps
    }

    private fun writeOpsAtomic(
        targetFile: File,
        roomId: String,
        peerId: String,
        ops: List<PendingLanStrokeOp>
    ) {
        try {
            val root = JSONObject().apply {
                put("roomId", roomId)
                put("peerId", peerId)
                put("updatedAt", System.currentTimeMillis())
                val arr = JSONArray()
                ops.forEach { op ->
                    arr.put(JSONObject().apply {
                        put("frameIndex", op.frameIndex)
                        put("layerIndex", op.layerIndex)
                        put("isLocalLayer", op.isLocalLayer)
                        put("createdAt", op.createdAtMs)
                        put("stroke", encodeStrokeJson(op.stroke))
                    })
                }
                put("ops", arr)
            }.toString()
            val zipBytes = NativeRustBridge.compressLanVaultZip(root)
            if (zipBytes.isEmpty()) return
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            tmp.writeBytes(zipBytes)
            if (!tmp.renameTo(targetFile)) {
                targetFile.writeBytes(zipBytes)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun parseOpsJson(json: String): List<PendingLanStrokeOp> {
        val obj = JSONObject(json)
        val arr = obj.optJSONArray("ops") ?: return emptyList()
        val out = ArrayList<PendingLanStrokeOp>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val sObj = item.optJSONObject("stroke") ?: continue
            out.add(
                PendingLanStrokeOp(
                    frameIndex = item.optInt("frameIndex", 0),
                    layerIndex = item.optInt("layerIndex", 0),
                    isLocalLayer = item.optBoolean("isLocalLayer", false),
                    stroke = decodeStrokeJson(sObj),
                    createdAtMs = item.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        return out
    }

    private fun encodeStrokeJson(stroke: DrawingStroke): JSONObject = JSONObject().apply {
        put("id", stroke.id)
        put("authorId", stroke.authorId)
        put("tool", stroke.tool.name)
        put("color", stroke.color)
        put("brushSize", stroke.brushSize.toDouble())
        put("opacity", stroke.opacity.toDouble())
        put("brushPresetId", stroke.brushPresetId)
        if (!stroke.customBrushParams.isNullOrBlank()) put("customBrushParams", stroke.customBrushParams)
        put("isFilled", stroke.isFilled)
        val pts = JSONArray()
        stroke.points.forEach { p ->
            pts.put(p.x.toDouble())
            pts.put(p.y.toDouble())
            pts.put(p.pressure.toDouble())
            pts.put(p.tiltX.toDouble())
            pts.put(p.orientationRad.toDouble())
        }
        put("pts5", pts)
    }

    private fun decodeStrokeJson(obj: JSONObject): DrawingStroke {
        val tool = runCatching { ToolType.valueOf(obj.optString("tool", "BRUSH")) }.getOrDefault(ToolType.BRUSH)
        val pts = ArrayList<StrokePoint>()
        val arr = obj.optJSONArray("pts5")
        if (arr != null) {
            var i = 0
            while (i + 4 < arr.length()) {
                pts.add(
                    StrokePoint(
                        x = arr.optDouble(i, 0.0).toFloat(),
                        y = arr.optDouble(i + 1, 0.0).toFloat(),
                        pressure = arr.optDouble(i + 2, 1.0).toFloat(),
                        tiltX = arr.optDouble(i + 3, 0.0).toFloat(),
                        orientationRad = arr.optDouble(i + 4, 0.0).toFloat()
                    )
                )
                i += 5
            }
        }
        return SelectionGeometryHelper.withRecomputedBounds(
            DrawingStroke(
                id = obj.optString("id", UUID.randomUUID().toString()),
                authorId = obj.optString("authorId", ""),
                tool = tool,
                color = obj.optLong("color", 0xFF00D2FFL),
                brushSize = obj.optDouble("brushSize", 8.0).toFloat(),
                opacity = obj.optDouble("opacity", 1.0).toFloat(),
                points = pts,
                isFilled = obj.optBoolean("isFilled", false),
                brushPresetId = obj.optInt("brushPresetId", 1),
                customBrushParams = obj.optString("customBrushParams", "").ifBlank { null }
            )
        )
    }
}
