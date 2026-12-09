package com.example.engine

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Base64
import android.util.LruCache
import com.example.model.DrawingStroke
import com.example.model.Estudio3DPaintTool
import com.example.model.ObjectTexturePaintLayer
import com.example.model.ObjectUVMapSlot
import com.example.model.SceneObject3D
import com.example.model.StrokePoint
import com.example.model.Symmetry3DAxis
import com.example.model.ToolType
import com.example.model.UvUnwrapProjection
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class TrianglePickResult(
    val hit: Boolean,
    val u: Float,
    val v: Float,
    val subMeshIndex: Int,
    val depth: Float,
    val objectId: String,
    val worldX: Float = 0f,
    val worldY: Float = 0f,
    val worldZ: Float = 0f,
    val triIndex: Int = -1
)

data class DecodedTextureBuffer(
    val pixels: IntArray,
    val width: Int,
    val height: Int
)

data class LivePaintStepOutcome(
    val updatedObject: SceneObject3D,
    val pickedColorArgb: Int? = null,
    val requiresImmediateFlush: Boolean = false
)

/**
 * Native 3D Texture Painting, UV Projection, Layer Compositing & Ray-Triangle Picking Engine
 * for Kodanima Estúdio 3D ("3 Rodas").
 *
 * Upgraded with:
 * - Persistent mutable live paint session buffer (zero per-move PNG encode/decode overhead)
 * - 256x256 Dirty-Tile Undo/Redo patches (memory-safe even at 2048px textures)
 * - Texture-Space 3D Spherical Projection Painting + X/Y/Z Symmetry across UV seams
 * - UV Seam Padding (island border dilation) & 3D UV Bucket Fill via Rust Core
 * - ThreadLocal scratch buffers for zero-GC ray-triangle picking
 */
object Studio3DPaintEngine {

    private const val UNDO_TILE_SIZE = 256

    private data class DecodedTexCacheKey(
        val length: Int,
        val fullHash: Int,
        val edgeHash: Int
    )

    private data class CompositeTexCacheKey(
        val objectId: String,
        val contentHash: Int
    )

    private fun buildDecodedTexKey(base64: String): DecodedTexCacheKey {
        val len = base64.length
        var edge = len
        val prefixEnd = min(64, len)
        for (i in 0 until prefixEnd) {
            edge = edge * 31 + base64[i].code
        }
        val suffixStart = max(prefixEnd, len - 64)
        for (i in suffixStart until len) {
            edge = edge * 31 + base64[i].code
        }
        return DecodedTexCacheKey(length = len, fullHash = base64.hashCode(), edgeHash = edge)
    }

    private val decodedTexCache = object : LruCache<DecodedTexCacheKey, DecodedTextureBuffer>(36) {}
    private val compositeTexCache = object : LruCache<CompositeTexCacheKey, DecodedTextureBuffer>(20) {}

    private class PickScratchBuffers {
        var projX = FloatArray(0)
        var projY = FloatArray(0)
        var invZ = FloatArray(0)
        var clipZ = FloatArray(0)

        fun ensureCapacity(vCount: Int) {
            if (projX.size < vCount) {
                val cap = max(vCount, (vCount * 5) / 4)
                projX = FloatArray(cap)
                projY = FloatArray(cap)
                invZ = FloatArray(cap)
                clipZ = FloatArray(cap)
            }
        }
    }

    private val pickScratchLocal = ThreadLocal<PickScratchBuffers>()

    private data class DirtyTilePatch(
        val tileX: Int,
        val tileY: Int,
        val tileW: Int,
        val tileH: Int,
        val beforePixels: IntArray,
        val afterPixels: IntArray
    )

    private data class TileUndoEntry(
        val objectId: String,
        val layerId: String,
        val texWidth: Int,
        val texHeight: Int,
        val tiles: List<DirtyTilePatch>
    )

    private class LivePaintSession(
        val objectId: String,
        val layerId: String,
        val width: Int,
        val height: Int,
        val bitmap: Bitmap,
        val pixels: IntArray,
        val canvas: Canvas
    ) {
        var dirty: Boolean = false
        var strokeBeforePixels: IntArray? = null
        var minDirtyX: Int = Int.MAX_VALUE
        var minDirtyY: Int = Int.MAX_VALUE
        var maxDirtyX: Int = -1
        var maxDirtyY: Int = -1
        var lastWorldHit: FloatArray? = null
        var lastHitSubMeshIdx: Int = -1

        fun markDirtyBounds(x0: Int, y0: Int, x1: Int, y1: Int) {
            val cx0 = x0.coerceIn(0, width - 1)
            val cy0 = y0.coerceIn(0, height - 1)
            val cx1 = x1.coerceIn(0, width - 1)
            val cy1 = y1.coerceIn(0, height - 1)
            if (cx0 < minDirtyX) minDirtyX = cx0
            if (cy0 < minDirtyY) minDirtyY = cy0
            if (cx1 > maxDirtyX) maxDirtyX = cx1
            if (cy1 > maxDirtyY) maxDirtyY = cy1
            dirty = true
        }

        fun markFullDirty() {
            minDirtyX = 0
            minDirtyY = 0
            maxDirtyX = width - 1
            maxDirtyY = height - 1
            dirty = true
        }

        fun resetDirtyBounds() {
            minDirtyX = Int.MAX_VALUE
            minDirtyY = Int.MAX_VALUE
            maxDirtyX = -1
            maxDirtyY = -1
        }
    }

    private val sessionLock = Any()
    @Volatile
    private var activeSession: LivePaintSession? = null
    private val liveRevisionCounter = AtomicInteger(0)

    private val paintUndoStacks = ConcurrentHashMap<String, MutableList<TileUndoEntry>>()
    private val paintRedoStacks = ConcurrentHashMap<String, MutableList<TileUndoEntry>>()
    private val lastPickByObject = ConcurrentHashMap<String, TrianglePickResult>()

    fun clearCaches() {
        decodedTexCache.evictAll()
        compositeTexCache.evictAll()
    }

    fun evictCompositeCacheForObject(objectId: String) {
        val snapshot = compositeTexCache.snapshot()
        for (k in snapshot.keys) {
            if (k.objectId == objectId) {
                compositeTexCache.remove(k)
            }
        }
    }

    fun hasCompositeCacheForObject(objectId: String): Boolean {
        val snapshot = compositeTexCache.snapshot()
        return snapshot.keys.any { it.objectId == objectId }
    }

    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                clearCaches()
                paintUndoStacks.clear()
                paintRedoStacks.clear()
                releaseActiveSessionIfIdle()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> {
                decodedTexCache.trimToSize(12)
                compositeTexCache.trimToSize(6)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                compositeTexCache.trimToSize(10)
            }
        }
    }

    private fun releaseActiveSessionIfIdle() {
        synchronized(sessionLock) {
            val sess = activeSession
            if (sess != null && !sess.dirty) {
                if (!sess.bitmap.isRecycled) sess.bitmap.recycle()
                activeSession = null
            }
        }
    }

    fun hasPaintUndoFor(objectId: String): Boolean {
        return !paintUndoStacks[objectId].isNullOrEmpty()
    }

    fun hasPaintRedoFor(objectId: String): Boolean {
        return !paintRedoStacks[objectId].isNullOrEmpty()
    }

    /**
     * Decodes a Base64-encoded PNG/JPG texture into cached ARGB IntArray pixels.
     */
    fun decodePixelsFromBase64(base64: String?): DecodedTextureBuffer? {
        if (base64.isNullOrBlank()) return null
        val key = buildDecodedTexKey(base64)
        decodedTexCache.get(key)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val w = bmp.width.coerceAtLeast(1)
            val h = bmp.height.coerceAtLeast(1)
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            if (!bmp.isRecycled) bmp.recycle()
            DecodedTextureBuffer(px, w, h).also { decodedTexCache.put(key, it) }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBitmapFromBase64(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val opts = BitmapFactory.Options().apply {
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    fun encodeBitmapToPngBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * Generates effective UV coordinates for a submesh given an ObjectUVMapSlot projection, tiling, or custom edited UVs.
     */
    fun generateUVsForProjection(
        vertices: FloatArray,
        existingUvs: FloatArray,
        slot: ObjectUVMapSlot,
        vertexOffset: Int = 0
    ): FloatArray {
        val vCount = vertices.size / 3
        if (vCount <= 0) return FloatArray(0)
        val startFlat = vertexOffset.coerceAtLeast(0) * 2
        if (slot.customUvs.size >= startFlat + vCount * 2) {
            return FloatArray(vCount * 2) { idx -> slot.customUvs[startFlat + idx] }
        }
        val out = FloatArray(vCount * 2)

        if (slot.projection == UvUnwrapProjection.ORIGINAL) {
            val hasOrig = existingUvs.size >= vCount * 2
            for (i in 0 until vCount) {
                val u0 = if (hasOrig) existingUvs[i * 2] else 0.5f
                val v0 = if (hasOrig) existingUvs[i * 2 + 1] else 0.5f
                out[i * 2] = u0 * slot.scaleU + slot.offsetU
                out[i * 2 + 1] = v0 * slot.scaleV + slot.offsetV
            }
            return out
        }

        // Compute normalized local bounds for projection unwrap
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (i in 0 until vCount) {
            val x = vertices[i * 3]
            val y = vertices[i * 3 + 1]
            val z = vertices[i * 3 + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val spanX = (maxX - minX).coerceAtLeast(1e-4f)
        val spanY = (maxY - minY).coerceAtLeast(1e-4f)
        val spanZ = (maxZ - minZ).coerceAtLeast(1e-4f)
        val maxSpan = max(spanX, max(spanY, spanZ)).coerceAtLeast(1e-4f)

        for (i in 0 until vCount) {
            val x = vertices[i * 3]
            val y = vertices[i * 3 + 1]
            val z = vertices[i * 3 + 2]
            val nx = (x - cx) / maxSpan
            val ny = (y - cy) / maxSpan
            val nz = (z - cz) / maxSpan

            var u = 0f
            var v = 0f
            when (slot.projection) {
                UvUnwrapProjection.PLANAR -> {
                    u = (x - minX) / spanX
                    v = (y - minY) / spanY
                }
                UvUnwrapProjection.BOX -> {
                    val ax = abs(nx)
                    val ay = abs(ny)
                    val az = abs(nz)
                    when {
                        ax >= ay && ax >= az -> {
                            u = (z - minZ) / spanZ
                            v = (y - minY) / spanY
                        }
                        ay >= ax && ay >= az -> {
                            u = (x - minX) / spanX
                            v = (z - minZ) / spanZ
                        }
                        else -> {
                            u = (x - minX) / spanX
                            v = (y - minY) / spanY
                        }
                    }
                }
                UvUnwrapProjection.ESFERICO -> {
                    val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                    val ux = nx / len
                    val uy = ny / len
                    val uz = nz / len
                    u = 0.5f + atan2(uz.toDouble(), ux.toDouble()).toFloat() / (2f * PI.toFloat())
                    v = 0.5f + kotlin.math.asin(uy.coerceIn(-1f, 1f).toDouble()).toFloat() / PI.toFloat()
                }
                UvUnwrapProjection.CILINDRICO -> {
                    u = 0.5f + atan2(nz.toDouble(), nx.toDouble()).toFloat() / (2f * PI.toFloat())
                    v = (y - minY) / spanY
                }
                UvUnwrapProjection.ORIGINAL -> Unit
            }
            out[i * 2] = u * slot.scaleU + slot.offsetU
            out[i * 2 + 1] = v * slot.scaleV + slot.offsetV
        }
        return out
    }

    /**
     * Exact ray / screen-point triangle intersection against a SceneObject3D using the same
     * vertex transform and camera projection pipeline as Camera3DEngine.renderSceneObjectsSoftware3D.
     * Reuses thread-local scratch arrays and returns object-local 3D hit coordinates for Spherical Projection Painting.
     */
    fun pickObjectTriangleUV(
        obj: SceneObject3D,
        frameIndex: Int,
        autoInterpolate: Boolean,
        screenX: Float,
        screenY: Float,
        camYawDeg: Float,
        camPitchDeg: Float,
        camRollDeg: Float,
        camPanX: Float,
        camPanY: Float,
        focalPx: Float,
        vpCx: Float,
        vpCy: Float,
        worldUnitScale: Float,
        tickFloat: Float = frameIndex.toFloat(),
        animTimeSec: Float = 0f
    ): TrianglePickResult? {
        if (!obj.isVisible || obj.meshAssetPath.isBlank()) return null
        val meshData = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath) ?: return null
        val objTf = Camera3DEngine.evaluateObjectTransformAtTick(obj.keyframes, tickFloat, autoInterpolate)
        if (objTf.opacity <= 0.01f) return null

        val oxRad = Math.toRadians(objTf.rotX.toDouble())
        val oyRad = Math.toRadians(objTf.rotY.toDouble())
        val ozRad = Math.toRadians(objTf.rotZ.toDouble())
        val cox = cos(oxRad).toFloat(); val sox = sin(oxRad).toFloat()
        val coy = cos(oyRad).toFloat(); val soy = sin(oyRad).toFloat()
        val coz = cos(ozRad).toFloat(); val soz = sin(ozRad).toFloat()

        val posX = objTf.x * worldUnitScale
        val posY = objTf.y * worldUnitScale
        val posZ = objTf.z * worldUnitScale
        val sx = objTf.scaleX * worldUnitScale
        val sy = objTf.scaleY * worldUnitScale
        val sz = objTf.scaleZ * worldUnitScale

        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val rollRad = Math.toRadians(camRollDeg.toDouble())
        val cosY = cos(yawRad).toFloat(); val sinY = sin(yawRad).toFloat()
        val cosP = cos(pitchRad).toFloat(); val sinP = sin(pitchRad).toFloat()
        val cosR = cos(rollRad).toFloat(); val sinR = sin(rollRad).toFloat()
        val camDist = focalPx.coerceAtLeast(240f)

        val activeSlot = obj.uvSlots.getOrNull(obj.activeUvSlotIndex) ?: obj.uvSlots.firstOrNull() ?: ObjectUVMapSlot()
        val activeSubMeshes = Mesh3DImporter.evaluateSceneAtTime(meshData, animTimeSec)

        val scratch = pickScratchLocal.get() ?: PickScratchBuffers().also { pickScratchLocal.set(it) }

        var bestDepth = Float.MAX_VALUE
        var bestResult: TrianglePickResult? = null
        var vertOffset = 0

        for (smIdx in activeSubMeshes.indices) {
            val sm = activeSubMeshes[smIdx]
            val vCount = sm.vertices.size / 3
            if (vCount < 3 || sm.indices.size < 3) {
                vertOffset += vCount
                continue
            }
            val verts = sm.vertices
            scratch.ensureCapacity(vCount)
            val projX = scratch.projX
            val projY = scratch.projY
            val invZ = scratch.invZ
            val clipZ = scratch.clipZ

            for (vi in 0 until vCount) {
                val off = vi * 3
                val vx0 = verts[off] * sx
                val vy0 = verts[off + 1] * sy
                val vz0 = verts[off + 2] * sz

                val vy1 = vy0 * cox - vz0 * sox
                val vz1 = vy0 * sox + vz0 * cox
                val vx2 = vx0 * coy + vz1 * soy
                val vz2 = -vx0 * soy + vz1 * coy
                val vx3 = vx2 * coz - vy1 * soz
                val vy3 = vx2 * soz + vy1 * coz

                val wx = vx3 + posX - camPanX
                val wy = vy3 + posY - camPanY
                val wz = vz2 + posZ

                val rx = wx * cosY - wz * sinY
                val rz = wx * sinY + wz * cosY
                val ry = wy * cosP - rz * sinP
                val rz2 = wy * sinP + rz * cosP

                val cz = camDist + rz2
                clipZ[vi] = cz
                val depth = cz.coerceAtLeast(24f)
                val iz = 1f / depth
                val pScale = camDist * iz
                val sx2d = rx * pScale
                val sy2d = ry * pScale
                projX[vi] = vpCx + (sx2d * cosR - sy2d * sinR)
                projY[vi] = vpCy + (sx2d * sinR + sy2d * cosR)
                invZ[vi] = iz
            }

            val effUvs = generateUVsForProjection(verts, sm.uvs, activeSlot, vertOffset)
            vertOffset += vCount
            val indices = sm.indices
            var tri = 0
            while (tri + 2 < indices.size) {
                val triIndex = tri / 3
                val i0 = indices[tri]
                val i1 = indices[tri + 1]
                val i2 = indices[tri + 2]
                tri += 3
                if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
                if (clipZ[i0] < 24f || clipZ[i1] < 24f || clipZ[i2] < 24f) continue

                val x0 = projX[i0]; val y0 = projY[i0]
                val x1 = projX[i1]; val y1 = projY[i1]
                val x2 = projX[i2]; val y2 = projY[i2]

                val minX = min(x0, min(x1, x2))
                val maxX = max(x0, max(x1, x2))
                if (screenX < minX || screenX > maxX) continue
                val minY = min(y0, min(y1, y2))
                val maxY = max(y0, max(y1, y2))
                if (screenY < minY || screenY > maxY) continue

                val area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
                if (abs(area) < 0.25f) continue
                val sgn = if (area < 0f) -1f else 1f
                val w0 = ((x1 - screenX) * (y2 - screenY) - (y1 - screenY) * (x2 - screenX)) * sgn
                val w1 = ((x2 - screenX) * (y0 - screenY) - (y2 - screenY) * (x0 - screenX)) * sgn
                val w2 = ((x0 - screenX) * (y1 - screenY) - (y0 - screenY) * (x1 - screenX)) * sgn
                if (w0 >= 0f && w1 >= 0f && w2 >= 0f) {
                    val absInv = 1f / abs(area)
                    val b0 = w0 * absInv
                    val b1 = w1 * absInv
                    val b2 = w2 * absInv
                    val iz = b0 * invZ[i0] + b1 * invZ[i1] + b2 * invZ[i2]
                    if (iz > 1e-6f) {
                        val depth = 1f / iz
                        if (depth < bestDepth) {
                            val u0 = effUvs[i0 * 2] * invZ[i0]
                            val v0 = effUvs[i0 * 2 + 1] * invZ[i0]
                            val u1 = effUvs[i1 * 2] * invZ[i1]
                            val v1 = effUvs[i1 * 2 + 1] * invZ[i1]
                            val u2 = effUvs[i2 * 2] * invZ[i2]
                            val v2 = effUvs[i2 * 2 + 1] * invZ[i2]
                            val rawU = (b0 * u0 + b1 * u1 + b2 * u2) * depth
                            val rawV = (b0 * v0 + b1 * v1 + b2 * v2) * depth
                            var wu = rawU - floor(rawU)
                            var wv = rawV - floor(rawV)
                            if (wu < 0f) wu += 1f
                            if (wv < 0f) wv += 1f

                            val wxLocal = (b0 * verts[i0 * 3] * invZ[i0] +
                                b1 * verts[i1 * 3] * invZ[i1] +
                                b2 * verts[i2 * 3] * invZ[i2]) * depth
                            val wyLocal = (b0 * verts[i0 * 3 + 1] * invZ[i0] +
                                b1 * verts[i1 * 3 + 1] * invZ[i1] +
                                b2 * verts[i2 * 3 + 1] * invZ[i2]) * depth
                            val wzLocal = (b0 * verts[i0 * 3 + 2] * invZ[i0] +
                                b1 * verts[i1 * 3 + 2] * invZ[i1] +
                                b2 * verts[i2 * 3 + 2] * invZ[i2]) * depth

                            bestDepth = depth
                            bestResult = TrianglePickResult(
                                hit = true,
                                u = wu.coerceIn(0f, 1f),
                                v = wv.coerceIn(0f, 1f),
                                subMeshIndex = smIdx,
                                depth = depth,
                                objectId = obj.id,
                                worldX = wxLocal,
                                worldY = wyLocal,
                                worldZ = wzLocal,
                                triIndex = triIndex
                            )
                        }
                    }
                }
            }
        }
        if (bestResult != null) {
            lastPickByObject[obj.id] = bestResult
        }
        return bestResult
    }

    private fun resolveTierMaxPaintTex(): Int {
        return HardwareCapabilitiesEngine.currentProfile.max3DPaintTexturePx.coerceIn(256, 2048)
    }

    private fun ensureLiveSessionLocked(
        obj: SceneObject3D,
        layer: ObjectTexturePaintLayer
    ): LivePaintSession {
        val maxTex = resolveTierMaxPaintTex()
        val targetW = layer.texWidth.coerceIn(64, maxTex)
        val targetH = layer.texHeight.coerceIn(64, maxTex)

        val cur = activeSession
        if (cur != null &&
            cur.objectId == obj.id &&
            cur.layerId == layer.id &&
            cur.width == targetW &&
            cur.height == targetH &&
            !cur.bitmap.isRecycled
        ) {
            if (cur.strokeBeforePixels == null) {
                cur.strokeBeforePixels = cur.pixels.copyOf()
                cur.resetDirtyBounds()
            }
            return cur
        }

        // Release previous unused session if different object/layer
        if (cur != null && !cur.bitmap.isRecycled) {
            cur.bitmap.recycle()
        }

        val bmp = decodeBitmapFromBase64(layer.pixelsBase64)?.let { decoded ->
            if (decoded.width == targetW && decoded.height == targetH && decoded.isMutable) {
                decoded
            } else {
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                    .copy(Bitmap.Config.ARGB_8888, true).also {
                        if (!decoded.isRecycled) decoded.recycle()
                    }
            }
        } ?: Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

        val px = IntArray(targetW * targetH)
        bmp.getPixels(px, 0, targetW, 0, 0, targetW, targetH)
        val newSess = LivePaintSession(
            objectId = obj.id,
            layerId = layer.id,
            width = targetW,
            height = targetH,
            bitmap = bmp,
            pixels = px,
            canvas = Canvas(bmp)
        ).apply {
            strokeBeforePixels = px.copyOf()
        }
        activeSession = newSess
        return newSess
    }

    private fun estimateMeshWorldSpan(vertices: FloatArray): Float {
        if (vertices.size < 3) return 2.0f
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        var i = 0
        while (i + 2 < vertices.size) {
            val x = vertices[i]; val y = vertices[i + 1]; val z = vertices[i + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
            i += 3
        }
        return max(maxX - minX, max(maxY - minY, maxZ - minZ)).coerceAtLeast(0.1f)
    }

    /**
     * High-performance live 3D paint step operating in RAM (`LivePaintSession`) with ZERO per-move PNG encoding:
     * - Uses Texture-Space 3D Spherical Projection (`NativeRustBridge.paint3DSphericalArgb`) for smooth
     *   cross-seam strokes & X/Y/Z symmetry when 3D world hit info is available.
     * - Supports Krita textured brushes via canvas rasterization + seam wrap.
     * - Supports `BALDE` (3D UV bucket fill) & `CONTAGOTAS` (composite color sampling).
     */
    fun paintStrokeLive(
        obj: SceneObject3D,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        tool: Estudio3DPaintTool,
        colorArgb: Long,
        brushSizePx: Float,
        opacity: Float,
        brushPresetId: Int = 1,
        customBrushParams: String? = null,
        symmetryAxis: Symmetry3DAxis = Symmetry3DAxis.NONE,
        hitWorldX: Float? = null,
        hitWorldY: Float? = null,
        hitWorldZ: Float? = null,
        hitSubMeshIndex: Int = -1
    ): LivePaintStepOutcome {
        if (tool == Estudio3DPaintTool.CONTAGOTAS) {
            val mesh = if (obj.meshAssetPath.isNotBlank()) Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath) else null
            val picked = sampleColorAtUV(obj, u1, v1, mesh?.subMeshes?.firstOrNull())
            return LivePaintStepOutcome(updatedObject = obj, pickedColorArgb = picked)
        }

        val baseLayers = obj.paintLayers.ifEmpty {
            listOf(ObjectTexturePaintLayer(name = "Camada 1", texWidth = resolveTierMaxPaintTex().coerceAtMost(512), texHeight = resolveTierMaxPaintTex().coerceAtMost(512)))
        }
        val targetIdx = obj.activePaintLayerIndex.coerceIn(0, baseLayers.lastIndex)
        val targetLayer = baseLayers[targetIdx]

        // Resolve 3D world hit either from explicit args or matching recent viewport pick
        val recentPick = lastPickByObject[obj.id]
        val hasMatchedPick = hitWorldX != null && hitWorldY != null && hitWorldZ != null ||
            (recentPick != null && abs(recentPick.u - u1) < 0.002f && abs(recentPick.v - v1) < 0.002f)

        val worldX = hitWorldX ?: if (hasMatchedPick) recentPick?.worldX else null
        val worldY = hitWorldY ?: if (hasMatchedPick) recentPick?.worldY else null
        val worldZ = hitWorldZ ?: if (hasMatchedPick) recentPick?.worldZ else null
        val smIdx = if (hitSubMeshIndex >= 0) hitSubMeshIndex else (recentPick?.subMeshIndex ?: 0)

        var requiresFlush = false

        synchronized(sessionLock) {
            val sess = ensureLiveSessionLocked(obj, targetLayer)
            val w = sess.width
            val h = sess.height

            when (tool) {
                Estudio3DPaintTool.BALDE -> {
                    val sx = (u1.coerceIn(0f, 1f) * (w - 1)).roundToInt().coerceIn(0, w - 1)
                    val sy = (v1.coerceIn(0f, 1f) * (h - 1)).roundToInt().coerceIn(0, h - 1)
                    val changed = NativeRustBridge.bucketFillUvArgb(
                        targetArgb = sess.pixels,
                        width = w,
                        height = h,
                        seedX = sx,
                        seedY = sy,
                        fillArgb = colorArgb.toInt(),
                        tolerance = 36
                    )
                    if (changed) {
                        sess.bitmap.setPixels(sess.pixels, 0, w, 0, 0, w, h)
                        sess.markFullDirty()
                        requiresFlush = true
                    }
                }
                Estudio3DPaintTool.MOLHADOR -> {
                    val x0 = u0.coerceIn(0f, 1f) * (w - 1)
                    val y0 = v0.coerceIn(0f, 1f) * (h - 1)
                    val x1 = u1.coerceIn(0f, 1f) * (w - 1)
                    val y1 = v1.coerceIn(0f, 1f) * (h - 1)
                    applyWetSmudgeOnPixels(
                        pixels = sess.pixels,
                        w = w,
                        h = h,
                        x0 = x0,
                        y0 = y0,
                        x1 = x1,
                        y1 = y1,
                        radiusPx = (brushSizePx * 0.65f).coerceIn(3f, 52f),
                        strength = (opacity * 0.82f).coerceIn(0.15f, 0.92f)
                    )
                    sess.bitmap.setPixels(sess.pixels, 0, w, 0, 0, w, h)
                    val rPad = (brushSizePx * 0.8f).roundToInt().coerceAtLeast(4)
                    sess.markDirtyBounds(
                        min(x0, x1).toInt() - rPad,
                        min(y0, y1).toInt() - rPad,
                        max(x0, x1).toInt() + rPad,
                        max(y0, y1).toInt() + rPad
                    )
                }
                Estudio3DPaintTool.PINCEL, Estudio3DPaintTool.BORRACHA -> {
                    val useSpherical = (worldX != null && worldY != null && worldZ != null) &&
                        (symmetryAxis != Symmetry3DAxis.NONE || (brushPresetId == 1 && customBrushParams.isNullOrBlank()))

                    var paintedSpherical = false
                    if (useSpherical && worldX != null && worldY != null && worldZ != null) {
                        val mesh = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath)
                        val sm = mesh?.subMeshes?.getOrNull(smIdx.coerceIn(0, (mesh.subMeshes.size - 1).coerceAtLeast(0)))
                        if (sm != null && sm.vertices.size >= 9 && sm.indices.size >= 3) {
                            val activeSlot = obj.uvSlots.getOrNull(obj.activeUvSlotIndex)
                                ?: obj.uvSlots.firstOrNull() ?: ObjectUVMapSlot()
                            var vertOffset = 0
                            for (i in 0 until smIdx.coerceAtMost(mesh.subMeshes.size)) {
                                vertOffset += mesh.subMeshes[i].vertices.size / 3
                            }
                            val effUvs = generateUVsForProjection(sm.vertices, sm.uvs, activeSlot, vertOffset)
                            val meshSpan = estimateMeshWorldSpan(sm.vertices)
                            val radius3d = (meshSpan * (brushSizePx / max(w.toFloat(), 256f)) * 0.55f)
                                .coerceIn(0.008f, 1.5f)
                            val isEraser = (tool == Estudio3DPaintTool.BORRACHA)

                            val prevW = sess.lastWorldHit
                            val p0x = if (prevW != null && sess.lastHitSubMeshIdx == smIdx) prevW[0] else worldX
                            val p0y = if (prevW != null && sess.lastHitSubMeshIdx == smIdx) prevW[1] else worldY
                            val p0z = if (prevW != null && sess.lastHitSubMeshIdx == smIdx) prevW[2] else worldZ
                            val d3d = sqrt((worldX - p0x) * (worldX - p0x) + (worldY - p0y) * (worldY - p0y) + (worldZ - p0z) * (worldZ - p0z))
                            val stepLimit = if (d3d > radius3d * 1.4f && d3d < meshSpan * 0.45f) {
                                max(1, (d3d / (radius3d * 0.4f)).roundToInt().coerceAtMost(10))
                            } else 1

                            var anyModified = false
                            val dirtyRect = IntArray(4) { -1 }
                            for (step in 1..stepLimit) {
                                val t = step.toFloat() / stepLimit.toFloat()
                                val hx = p0x + (worldX - p0x) * t
                                val hy = p0y + (worldY - p0y) * t
                                val hz = p0z + (worldZ - p0z) * t
                                dirtyRect[0] = -1; dirtyRect[1] = -1; dirtyRect[2] = -1; dirtyRect[3] = -1
                                val modified = NativeRustBridge.paint3DSphericalArgb(
                                    targetArgb = sess.pixels,
                                    texW = w,
                                    texH = h,
                                    vertices = sm.vertices,
                                    uvs = effUvs,
                                    indices = sm.indices,
                                    hitX = hx,
                                    hitY = hy,
                                    hitZ = hz,
                                    worldRadius = radius3d,
                                    argbColor = colorArgb.toInt(),
                                    opacity = opacity,
                                    hardness = 0.72f,
                                    isEraser = isEraser,
                                    symMask = symmetryAxis.bitMask,
                                    outDirtyRect = dirtyRect
                                )
                                if (modified) {
                                    if (dirtyRect[2] >= dirtyRect[0] && dirtyRect[3] >= dirtyRect[1]) {
                                        sess.markDirtyBounds(dirtyRect[0], dirtyRect[1], dirtyRect[2], dirtyRect[3])
                                    } else {
                                        sess.markFullDirty()
                                    }
                                    anyModified = true
                                }
                            }
                            if (anyModified) {
                                sess.bitmap.setPixels(sess.pixels, 0, w, 0, 0, w, h)
                            }
                            sess.lastWorldHit = floatArrayOf(worldX, worldY, worldZ)
                            sess.lastHitSubMeshIdx = smIdx
                            paintedSpherical = true
                        }
                    }

                    if (!paintedSpherical) {
                        val x0 = u0.coerceIn(0f, 1f) * (w - 1)
                        val y0 = v0.coerceIn(0f, 1f) * (h - 1)
                        val x1 = u1.coerceIn(0f, 1f) * (w - 1)
                        val y1 = v1.coerceIn(0f, 1f) * (h - 1)
                        val toolType = if (tool == Estudio3DPaintTool.BORRACHA) ToolType.ERASER else ToolType.BRUSH
                        val isUWrap = abs(u1 - u0) > 0.72f && ((u0 < 0.15f && u1 > 0.85f) || (u0 > 0.85f && u1 < 0.15f))
                        val isVWrap = abs(v1 - v0) > 0.72f && ((v0 < 0.15f && v1 > 0.85f) || (v0 > 0.85f && v1 < 0.15f))
                        val isSeamJump = isUWrap || isVWrap
                        val pts = if (isSeamJump) {
                            listOf(StrokePoint(x1, y1, 1.0f))
                        } else {
                            listOf(StrokePoint(x0, y0, 1.0f), StrokePoint(x1, y1, 1.0f))
                        }
                        val stroke = DrawingStroke(
                            tool = toolType,
                            color = colorArgb,
                            brushSize = brushSizePx.coerceIn(2f, 96f),
                            opacity = opacity.coerceIn(0.05f, 1f),
                            points = pts,
                            brushPresetId = brushPresetId,
                            customBrushParams = customBrushParams
                        )
                        KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, sess.canvas, 1.0f, null, 1.0f)
                        if (u1 < 0.06f || u1 > 0.94f) {
                            val shift = if (u1 < 0.06f) w.toFloat() else -w.toFloat()
                            sess.canvas.save()
                            sess.canvas.translate(shift, 0f)
                            KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, sess.canvas, 1.0f, null, 1.0f)
                            sess.canvas.restore()
                        }
                        sess.bitmap.getPixels(sess.pixels, 0, w, 0, 0, w, h)
                        val rPad = (brushSizePx * 0.75f).roundToInt().coerceAtLeast(4)
                        sess.markDirtyBounds(
                            min(x0, x1).toInt() - rPad,
                            min(y0, y1).toInt() - rPad,
                            max(x0, x1).toInt() + rPad,
                            max(y0, y1).toInt() + rPad
                        )
                    }
                }
                Estudio3DPaintTool.CONTAGOTAS -> Unit
            }

            liveRevisionCounter.incrementAndGet()
            // Evict composite cache for this object only so software 3D / GL preview refreshes immediately
            evictCompositeCacheForObject(obj.id)
        }

        val updatedLayers = if (obj.paintLayers.isEmpty()) {
            baseLayers
        } else null
        val updatedObj = if (updatedLayers != null) {
            obj.copy(paintLayers = updatedLayers, activePaintLayerIndex = targetIdx)
        } else obj

        val finalObj = if (requiresFlush) {
            flushActivePaintSession(updatedObj)
        } else updatedObj

        return LivePaintStepOutcome(
            updatedObject = finalObj,
            pickedColorArgb = null,
            requiresImmediateFlush = requiresFlush
        )
    }

    /**
     * Commits pending pixels in the active mutable `LivePaintSession` back to Base64 PNG ONCE
     * (on pointer release `ACTION_UP`), recording a compact 256x256 Dirty-Tile Undo entry.
     */
    fun flushActivePaintSession(obj: SceneObject3D): SceneObject3D {
        val sessSnapshot: LivePaintSession
        val encodedB64: String
        synchronized(sessionLock) {
            val sess = activeSession ?: return obj
            if (sess.objectId != obj.id || !sess.dirty || sess.bitmap.isRecycled) {
                sess.lastWorldHit = null
                sess.lastHitSubMeshIdx = -1
                return obj
            }
            sessSnapshot = sess
            val before = sess.strokeBeforePixels
            if (before != null && sess.maxDirtyX >= sess.minDirtyX && sess.maxDirtyY >= sess.minDirtyY) {
                val patches = buildDirtyTilePatches(
                    before = before,
                    after = sess.pixels,
                    texW = sess.width,
                    texH = sess.height,
                    minX = sess.minDirtyX,
                    minY = sess.minDirtyY,
                    maxX = sess.maxDirtyX,
                    maxY = sess.maxDirtyY
                )
                if (patches.isNotEmpty()) {
                    val stack = paintUndoStacks.getOrPut(obj.id) { mutableListOf() }
                    stack.add(
                        TileUndoEntry(
                            objectId = obj.id,
                            layerId = sess.layerId,
                            texWidth = sess.width,
                            texHeight = sess.height,
                            tiles = patches
                        )
                    )
                    val maxUndo = HardwareCapabilitiesEngine.currentProfile.maxUndoHistory.coerceIn(6, 24)
                    while (stack.size > maxUndo) {
                        stack.removeAt(0)
                    }
                    paintRedoStacks[obj.id]?.clear()
                }
            }
            encodedB64 = encodeBitmapToPngBase64(sess.bitmap)
            sess.dirty = false
            sess.strokeBeforePixels = sess.pixels.copyOf()
            sess.resetDirtyBounds()
            sess.lastWorldHit = null
            sess.lastHitSubMeshIdx = -1
        }

        val layers = obj.paintLayers.ifEmpty {
            listOf(ObjectTexturePaintLayer(id = sessSnapshot.layerId, name = "Camada 1"))
        }
        val targetIdx = layers.indexOfFirst { it.id == sessSnapshot.layerId }
            .let { if (it >= 0) it else obj.activePaintLayerIndex.coerceIn(0, layers.lastIndex) }
        val updatedLayers = layers.toMutableList()
        updatedLayers[targetIdx] = updatedLayers[targetIdx].copy(
            pixelsBase64 = encodedB64,
            texWidth = sessSnapshot.width,
            texHeight = sessSnapshot.height
        )
        evictCompositeCacheForObject(obj.id)
        return obj.copy(
            paintLayers = updatedLayers,
            activePaintLayerIndex = targetIdx
        )
    }

    private fun buildDirtyTilePatches(
        before: IntArray,
        after: IntArray,
        texW: Int,
        texH: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int
    ): List<DirtyTilePatch> {
        if (before.size != texW * texH || after.size != texW * texH) return emptyList()
        val startTx = (minX.coerceIn(0, texW - 1)) / UNDO_TILE_SIZE
        val endTx = (maxX.coerceIn(0, texW - 1)) / UNDO_TILE_SIZE
        val startTy = (minY.coerceIn(0, texH - 1)) / UNDO_TILE_SIZE
        val endTy = (maxY.coerceIn(0, texH - 1)) / UNDO_TILE_SIZE

        val patches = ArrayList<DirtyTilePatch>()
        for (ty in startTy..endTy) {
            val py0 = ty * UNDO_TILE_SIZE
            val tileH = min(UNDO_TILE_SIZE, texH - py0)
            for (tx in startTx..endTx) {
                val px0 = tx * UNDO_TILE_SIZE
                val tileW = min(UNDO_TILE_SIZE, texW - px0)
                val bTile = IntArray(tileW * tileH)
                val aTile = IntArray(tileW * tileH)
                var changed = false
                for (row in 0 until tileH) {
                    val srcOff = (py0 + row) * texW + px0
                    val dstOff = row * tileW
                    for (col in 0 until tileW) {
                        val bVal = before[srcOff + col]
                        val aVal = after[srcOff + col]
                        bTile[dstOff + col] = bVal
                        aTile[dstOff + col] = aVal
                        if (bVal != aVal) changed = true
                    }
                }
                if (changed) {
                    patches.add(DirtyTilePatch(px0, py0, tileW, tileH, bTile, aTile))
                }
            }
        }
        return patches
    }

    fun undoPaintTile(obj: SceneObject3D): SceneObject3D? {
        val stack = paintUndoStacks[obj.id] ?: return null
        if (stack.isEmpty()) return null
        val entry = stack.removeAt(stack.lastIndex)
        val redo = paintRedoStacks.getOrPut(obj.id) { mutableListOf() }
        redo.add(entry)
        return applyTilePatchEntry(obj, entry, applyBefore = true)
    }

    fun redoPaintTile(obj: SceneObject3D): SceneObject3D? {
        val stack = paintRedoStacks[obj.id] ?: return null
        if (stack.isEmpty()) return null
        val entry = stack.removeAt(stack.lastIndex)
        val undo = paintUndoStacks.getOrPut(obj.id) { mutableListOf() }
        undo.add(entry)
        return applyTilePatchEntry(obj, entry, applyBefore = false)
    }

    private fun applyTilePatchEntry(
        obj: SceneObject3D,
        entry: TileUndoEntry,
        applyBefore: Boolean
    ): SceneObject3D? {
        val idx = obj.paintLayers.indexOfFirst { it.id == entry.layerId }
        if (idx !in obj.paintLayers.indices) return null
        val layer = obj.paintLayers[idx]
        val w = entry.texWidth.coerceAtLeast(1)
        val h = entry.texHeight.coerceAtLeast(1)
        val bmp = decodeBitmapFromBase64(layer.pixelsBase64)?.let { decoded ->
            if (decoded.width == w && decoded.height == h && decoded.isMutable) decoded
            else Bitmap.createScaledBitmap(decoded, w, h, true).copy(Bitmap.Config.ARGB_8888, true).also {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        for (tile in entry.tiles) {
            val src = if (applyBefore) tile.beforePixels else tile.afterPixels
            for (row in 0 until tile.tileH) {
                val py = tile.tileY + row
                if (py !in 0 until h) continue
                val dstOff = py * w + tile.tileX
                val srcOff = row * tile.tileW
                val copyW = min(tile.tileW, w - tile.tileX)
                if (copyW > 0) {
                    System.arraycopy(src, srcOff, px, dstOff, copyW)
                }
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        val b64 = encodeBitmapToPngBase64(bmp)
        if (!bmp.isRecycled) bmp.recycle()

        synchronized(sessionLock) {
            val cur = activeSession
            if (cur != null && cur.objectId == obj.id && cur.layerId == layer.id &&
                cur.width == w && cur.height == h && !cur.bitmap.isRecycled
            ) {
                System.arraycopy(px, 0, cur.pixels, 0, px.size)
                cur.bitmap.setPixels(cur.pixels, 0, w, 0, 0, w, h)
                cur.strokeBeforePixels = px.copyOf()
                cur.dirty = false
                cur.resetDirtyBounds()
            }
        }

        val updatedLayers = obj.paintLayers.toMutableList()
        updatedLayers[idx] = layer.copy(pixelsBase64 = b64, texWidth = w, texHeight = h)
        evictCompositeCacheForObject(obj.id)
        liveRevisionCounter.incrementAndGet()
        return obj.copy(paintLayers = updatedLayers, activePaintLayerIndex = idx)
    }

    /**
     * Dilates UV island border texels outward by [radiusPx] to eliminate mipmap/seam bleeding artifacts.
     */
    fun applyUvSeamPaddingToLayer(
        layer: ObjectTexturePaintLayer,
        radiusPx: Int = 4,
        objectId: String? = null
    ): ObjectTexturePaintLayer {
        if (layer.pixelsBase64.isNullOrBlank()) return layer
        val maxTex = resolveTierMaxPaintTex()
        val w = layer.texWidth.coerceIn(64, maxTex)
        val h = layer.texHeight.coerceIn(64, maxTex)
        val bmp = decodeBitmapFromBase64(layer.pixelsBase64)?.let { decoded ->
            if (decoded.width == w && decoded.height == h && decoded.isMutable) decoded
            else Bitmap.createScaledBitmap(decoded, w, h, true).copy(Bitmap.Config.ARGB_8888, true).also {
                if (!decoded.isRecycled) decoded.recycle()
            }
        } ?: return layer

        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        NativeRustBridge.applyUvSeamPaddingArgb(px, w, h, radiusPx.coerceIn(1, 16))
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        val outB64 = encodeBitmapToPngBase64(bmp)
        if (!bmp.isRecycled) bmp.recycle()
        synchronized(sessionLock) {
            val cur = activeSession
            if (cur != null && cur.layerId == layer.id && cur.width == w && cur.height == h && !cur.bitmap.isRecycled) {
                System.arraycopy(px, 0, cur.pixels, 0, px.size)
                cur.bitmap.setPixels(cur.pixels, 0, w, 0, 0, w, h)
                cur.strokeBeforePixels = px.copyOf()
                cur.dirty = false
            }
        }
        if (objectId != null) {
            evictCompositeCacheForObject(objectId)
        } else {
            compositeTexCache.evictAll()
        }
        liveRevisionCounter.incrementAndGet()
        return layer.copy(pixelsBase64 = outB64, texWidth = w, texHeight = h)
    }

    /**
     * Samples the composited surface ARGB color at normalized UV coordinates for `CONTAGOTAS`.
     */
    fun sampleColorAtUV(
        obj: SceneObject3D,
        u: Float,
        v: Float,
        baseSubMesh: Mesh3DSubMesh? = null
    ): Int {
        val comp = resolveCompositeObjectTexture(
            obj = obj,
            basePixels = baseSubMesh?.texturePixels,
            baseW = baseSubMesh?.textureWidth ?: 0,
            baseH = baseSubMesh?.textureHeight ?: 0,
            baseColorArgb = baseSubMesh?.baseColorArgb ?: obj.colorTint.toInt()
        )
        if (comp != null && comp.width > 0 && comp.height > 0 && comp.pixels.isNotEmpty()) {
            val px = (u.coerceIn(0f, 1f) * (comp.width - 1)).roundToInt().coerceIn(0, comp.width - 1)
            val py = (v.coerceIn(0f, 1f) * (comp.height - 1)).roundToInt().coerceIn(0, comp.height - 1)
            val c = comp.pixels[py * comp.width + px]
            if (((c ushr 24) and 0xFF) > 0) {
                return (0xFF shl 24) or (c and 0x00FFFFFF)
            }
        }
        if (baseSubMesh?.texturePixels != null && baseSubMesh.textureWidth > 0 && baseSubMesh.textureHeight > 0) {
            val px = (u.coerceIn(0f, 1f) * (baseSubMesh.textureWidth - 1)).roundToInt().coerceIn(0, baseSubMesh.textureWidth - 1)
            val py = (v.coerceIn(0f, 1f) * (baseSubMesh.textureHeight - 1)).roundToInt().coerceIn(0, baseSubMesh.textureHeight - 1)
            val c = baseSubMesh.texturePixels[py * baseSubMesh.textureWidth + px]
            return (0xFF shl 24) or (c and 0x00FFFFFF)
        }
        val base = baseSubMesh?.baseColorArgb ?: obj.colorTint.toInt()
        return (0xFF shl 24) or (base and 0x00FFFFFF)
    }

    /**
     * Paints a brush, eraser, wet-smudge (Molhador), or bucket stroke segment onto [layer] in normalized [0..1] UV space.
     * Kept compatible for standalone/test callers while honoring tier texture resolution up to 2048px.
     */
    fun paintStrokeSegmentOnLayer(
        layer: ObjectTexturePaintLayer,
        u0: Float,
        v0: Float,
        u1: Float,
        v1: Float,
        tool: Estudio3DPaintTool,
        colorArgb: Long,
        brushSizePx: Float,
        opacity: Float,
        brushPresetId: Int = 1,
        customBrushParams: String? = null
    ): ObjectTexturePaintLayer {
        if (tool == Estudio3DPaintTool.CONTAGOTAS) return layer
        val maxTex = resolveTierMaxPaintTex()
        val w = layer.texWidth.coerceIn(64, maxTex)
        val h = layer.texHeight.coerceIn(64, maxTex)
        val bmp = decodeBitmapFromBase64(layer.pixelsBase64)?.let { decoded ->
            if (decoded.width == w && decoded.height == h && decoded.isMutable) {
                decoded
            } else {
                Bitmap.createScaledBitmap(decoded, w, h, true).copy(Bitmap.Config.ARGB_8888, true).also {
                    if (!decoded.isRecycled) decoded.recycle()
                }
            }
        } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val x0 = u0.coerceIn(0f, 1f) * (w - 1)
        val y0 = v0.coerceIn(0f, 1f) * (h - 1)
        val x1 = u1.coerceIn(0f, 1f) * (w - 1)
        val y1 = v1.coerceIn(0f, 1f) * (h - 1)

        when (tool) {
            Estudio3DPaintTool.BALDE -> {
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                val sx = x1.roundToInt().coerceIn(0, w - 1)
                val sy = y1.roundToInt().coerceIn(0, h - 1)
                NativeRustBridge.bucketFillUvArgb(px, w, h, sx, sy, colorArgb.toInt(), 36)
                bmp.setPixels(px, 0, w, 0, 0, w, h)
            }
            Estudio3DPaintTool.MOLHADOR -> {
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                applyWetSmudgeOnPixels(
                    pixels = px,
                    w = w,
                    h = h,
                    x0 = x0,
                    y0 = y0,
                    x1 = x1,
                    y1 = y1,
                    radiusPx = (brushSizePx * 0.65f).coerceIn(3f, 52f),
                    strength = (opacity * 0.82f).coerceIn(0.15f, 0.92f)
                )
                bmp.setPixels(px, 0, w, 0, 0, w, h)
            }
            Estudio3DPaintTool.PINCEL, Estudio3DPaintTool.BORRACHA -> {
                val canvas = Canvas(bmp)
                val toolType = if (tool == Estudio3DPaintTool.BORRACHA) ToolType.ERASER else ToolType.BRUSH
                val isUWrap = abs(u1 - u0) > 0.72f && ((u0 < 0.15f && u1 > 0.85f) || (u0 > 0.85f && u1 < 0.15f))
                val isVWrap = abs(v1 - v0) > 0.72f && ((v0 < 0.15f && v1 > 0.85f) || (v0 > 0.85f && v1 < 0.15f))
                val isSeamJump = isUWrap || isVWrap
                val pts = if (isSeamJump) {
                    listOf(StrokePoint(x1, y1, 1.0f))
                } else {
                    listOf(StrokePoint(x0, y0, 1.0f), StrokePoint(x1, y1, 1.0f))
                }
                val stroke = DrawingStroke(
                    tool = toolType,
                    color = colorArgb,
                    brushSize = brushSizePx.coerceIn(2f, 96f),
                    opacity = opacity.coerceIn(0.05f, 1f),
                    points = pts,
                    brushPresetId = brushPresetId,
                    customBrushParams = customBrushParams
                )
                KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, canvas, 1.0f, null, 1.0f)

                if (u1 < 0.06f || u1 > 0.94f) {
                    val shift = if (u1 < 0.06f) w.toFloat() else -w.toFloat()
                    canvas.save()
                    canvas.translate(shift, 0f)
                    KodanimaGraphicsEngine.drawStrokeToCanvas(stroke, canvas, 1.0f, null, 1.0f)
                    canvas.restore()
                }
            }
            Estudio3DPaintTool.CONTAGOTAS -> Unit
        }

        val updatedB64 = encodeBitmapToPngBase64(bmp)
        if (!bmp.isRecycled) bmp.recycle()
        return layer.copy(pixelsBase64 = updatedB64, texWidth = w, texHeight = h)
    }

    /**
     * Wet smudge / blend tool ("Molhador"): drags and softens surrounding pigment along the stroke vector.
     */
    private fun applyWetSmudgeOnPixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        radiusPx: Float,
        strength: Float
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)
        val steps = max(1, (dist / max(1.5f, radiusPx * 0.35f)).roundToInt().coerceAtMost(24))
        val dirX = if (dist > 0.1f) dx / dist else 0f
        val dirY = if (dist > 0.1f) dy / dist else 0f
        val pullDist = max(2f, radiusPx * 0.45f)
        val rInt = radiusPx.roundToInt().coerceIn(2, 48)
        val rSq = radiusPx * radiusPx

        val work = pixels.clone()
        for (s in 0..steps) {
            val t = if (steps == 0) 1f else s.toFloat() / steps.toFloat()
            val cx = x0 + dx * t
            val cy = y0 + dy * t
            val minX = max(0, (cx - rInt).toInt())
            val maxX = min(w - 1, (cx + rInt).toInt())
            val minY = max(0, (cy - rInt).toInt())
            val maxY = min(h - 1, (cy + rInt).toInt())
            val sampleBaseX = cx - dirX * pullDist
            val sampleBaseY = cy - dirY * pullDist

            for (py in minY..maxY) {
                val oy = py - cy
                val oy2 = oy * oy
                val rowOff = py * w
                for (px in minX..maxX) {
                    val ox = px - cx
                    val d2 = ox * ox + oy2
                    if (d2 > rSq) continue
                    val falloff = (1f - sqrt(d2) / radiusPx).coerceIn(0f, 1f)
                    val mix = (falloff * falloff * strength).coerceIn(0f, 0.90f)
                    if (mix <= 0.01f) continue

                    val sx = (sampleBaseX + ox * 0.85f).roundToInt().coerceIn(0, w - 1)
                    val sy = (sampleBaseY + oy * 0.85f).roundToInt().coerceIn(0, h - 1)
                    val c0 = work[sy * w + sx]
                    val c1 = work[sy * w + min(w - 1, sx + 1)]
                    val c2 = work[min(h - 1, sy + 1) * w + sx]
                    val cDst = work[rowOff + px]

                    val sA = (((c0 ushr 24) and 0xFF) * 2 + ((c1 ushr 24) and 0xFF) + ((c2 ushr 24) and 0xFF)) / 4f
                    val sR = (((c0 ushr 16) and 0xFF) * 2 + ((c1 ushr 16) and 0xFF) + ((c2 ushr 16) and 0xFF)) / 4f
                    val sG = (((c0 ushr 8) and 0xFF) * 2 + ((c1 ushr 8) and 0xFF) + ((c2 ushr 8) and 0xFF)) / 4f
                    val sB = ((c0 and 0xFF) * 2 + (c1 and 0xFF) + (c2 and 0xFF)) / 4f

                    val dA = ((cDst ushr 24) and 0xFF).toFloat()
                    val dR = ((cDst ushr 16) and 0xFF).toFloat()
                    val dG = ((cDst ushr 8) and 0xFF).toFloat()
                    val dB = (cDst and 0xFF).toFloat()

                    val outA = (dA + (sA - dA) * mix).roundToInt().coerceIn(0, 255)
                    val outR = (dR + (sR - dR) * mix).roundToInt().coerceIn(0, 255)
                    val outG = (dG + (sG - dG) * mix).roundToInt().coerceIn(0, 255)
                    val outB = (dB + (sB - dB) * mix).roundToInt().coerceIn(0, 255)
                    work[rowOff + px] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }
        System.arraycopy(work, 0, pixels, 0, pixels.size)
    }

    /**
     * Merges base UV texture/color + baked UV + all visible paint layers (honoring opacity & blendEffect)
     * into a single flattened PNG Base64 texture ("Mesclar camadas em um UV só").
     */
    fun mergePaintLayersIntoSingleUv(
        obj: SceneObject3D,
        baseSubMesh: Mesh3DSubMesh? = null,
        texSize: Int = HardwareCapabilitiesEngine.currentProfile.max3DPaintTexturePx
    ): String {
        val flushedObj = flushActivePaintSession(obj)
        val outSize = texSize.coerceIn(128, resolveTierMaxPaintTex())
        val outBmp = KodanimaBitmapPool.acquire(outSize, outSize, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        val dstRect = Rect(0, 0, outSize, outSize)
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        try {
            val canvas = Canvas(outBmp)
            val baseColor = baseSubMesh?.baseColorArgb ?: flushedObj.colorTint.toInt()
            val activeSlot = flushedObj.uvSlots.getOrNull(flushedObj.activeUvSlotIndex) ?: flushedObj.uvSlots.firstOrNull()
            val bakedBuf = decodePixelsFromBase64(flushedObj.bakedTextureBase64)
            val slotBuf = decodePixelsFromBase64(activeSlot?.textureBase64)

            when {
                bakedBuf != null -> {
                    val bBmp = KodanimaBitmapPool.acquire(bakedBuf.width, bakedBuf.height, Bitmap.Config.ARGB_8888, null)
                    try {
                        bBmp.setPixels(bakedBuf.pixels, 0, bakedBuf.width, 0, 0, bakedBuf.width, bakedBuf.height)
                        canvas.drawBitmap(bBmp, null, dstRect, drawPaint)
                    } finally {
                        KodanimaBitmapPool.release(bBmp)
                    }
                }
                slotBuf != null -> {
                    val sBmp = KodanimaBitmapPool.acquire(slotBuf.width, slotBuf.height, Bitmap.Config.ARGB_8888, null)
                    try {
                        sBmp.setPixels(slotBuf.pixels, 0, slotBuf.width, 0, 0, slotBuf.width, slotBuf.height)
                        canvas.drawBitmap(sBmp, null, dstRect, drawPaint)
                    } finally {
                        KodanimaBitmapPool.release(sBmp)
                    }
                }
                baseSubMesh?.texturePixels != null && baseSubMesh.textureWidth > 0 && baseSubMesh.textureHeight > 0 -> {
                    val bBmp = KodanimaBitmapPool.acquire(baseSubMesh.textureWidth, baseSubMesh.textureHeight, Bitmap.Config.ARGB_8888, null)
                    try {
                        bBmp.setPixels(baseSubMesh.texturePixels, 0, baseSubMesh.textureWidth, 0, 0, baseSubMesh.textureWidth, baseSubMesh.textureHeight)
                        canvas.drawBitmap(bBmp, null, dstRect, drawPaint)
                    } finally {
                        KodanimaBitmapPool.release(bBmp)
                    }
                }
                else -> {
                    canvas.drawColor(baseColor)
                }
            }

            val layerPaint = drawPaint
            for (layer in flushedObj.paintLayers) {
                if (!layer.isVisible || layer.opacity <= 0.01f || layer.pixelsBase64.isNullOrBlank()) continue
                val buf = decodePixelsFromBase64(layer.pixelsBase64) ?: continue
                val lBmp = KodanimaBitmapPool.acquire(buf.width, buf.height, Bitmap.Config.ARGB_8888, null)
                try {
                    lBmp.setPixels(buf.pixels, 0, buf.width, 0, 0, buf.width, buf.height)
                    layerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    KodanimaGraphicsEngine.applyLayerBlendMode(layerPaint, layer.blendEffect)
                    canvas.drawBitmap(lBmp, null, dstRect, layerPaint)
                    layerPaint.xfermode = null
                    if (android.os.Build.VERSION.SDK_INT >= 29) layerPaint.blendMode = null
                } finally {
                    KodanimaBitmapPool.release(lBmp)
                }
            }

            val b64 = encodeBitmapToPngBase64(outBmp)
            evictCompositeCacheForObject(obj.id)
            return b64
        } finally {
            KodanimaBitmapPool.release(outBmp)
        }
    }

    /**
     * Resolves a fast cached composite texture pixel buffer for software 3D rasterization
     * combining base mesh texture/color, active UV slot custom texture, baked merged UV,
     * saved paint layers, and any live dirty `LivePaintSession` overlay (zero-latency strokes!).
     */
    fun resolveCompositeObjectTexture(
        obj: SceneObject3D,
        basePixels: IntArray?,
        baseW: Int,
        baseH: Int,
        baseColorArgb: Int
    ): DecodedTextureBuffer? {
        val liveSnapshot: DecodedTextureBuffer?
        val liveLayerId: String?
        synchronized(sessionLock) {
            val s = activeSession?.takeIf { it.objectId == obj.id && it.dirty && !it.bitmap.isRecycled }
            if (s != null) {
                liveSnapshot = DecodedTextureBuffer(s.pixels.copyOf(), s.width, s.height)
                liveLayerId = s.layerId
            } else {
                liveSnapshot = null
                liveLayerId = null
            }
        }
        val activeSlot = obj.uvSlots.getOrNull(obj.activeUvSlotIndex) ?: obj.uvSlots.firstOrNull()
        val hasSlotTex = !activeSlot?.textureBase64.isNullOrBlank()
        val hasBaked = !obj.bakedTextureBase64.isNullOrBlank()
        val hasVisiblePaint = liveSnapshot != null ||
            obj.paintLayers.any { it.isVisible && it.opacity > 0.01f && !it.pixelsBase64.isNullOrBlank() }

        if (!hasSlotTex && !hasBaked && !hasVisiblePaint) {
            return null
        }

        var contentHash = obj.id.hashCode()
        contentHash = contentHash * 31 + (obj.bakedTextureBase64?.hashCode() ?: 0)
        contentHash = contentHash * 31 + (activeSlot?.textureBase64?.hashCode() ?: 0)
        contentHash = contentHash * 31 + baseColorArgb
        contentHash = contentHash * 31 + (basePixels?.size ?: 0)
        if (liveSnapshot != null) {
            contentHash = contentHash * 31 + liveRevisionCounter.get()
        }
        for (layer in obj.paintLayers) {
            if (!layer.isVisible || layer.opacity <= 0.01f) continue
            contentHash = contentHash * 31 + (layer.pixelsBase64?.hashCode() ?: 0)
            contentHash = contentHash * 31 + layer.blendEffect.ordinal
            contentHash = contentHash * 31 + (layer.opacity * 100f).roundToInt()
        }
        val cacheKey = CompositeTexCacheKey(objectId = obj.id, contentHash = contentHash)

        if (liveSnapshot == null) {
            compositeTexCache.get(cacheKey)?.let { return it }
        }

        val maxTex = resolveTierMaxPaintTex()
        val slotBuf = decodePixelsFromBase64(activeSlot?.textureBase64)
        val bakedBuf = decodePixelsFromBase64(obj.bakedTextureBase64)
        val outW = liveSnapshot?.width ?: bakedBuf?.width ?: slotBuf?.width ?: (if (basePixels != null && baseW > 0) baseW else 256)
        val outH = liveSnapshot?.height ?: bakedBuf?.height ?: slotBuf?.height ?: (if (basePixels != null && baseH > 0) baseH else 256)
        val targetW = outW.coerceIn(64, maxTex)
        val targetH = outH.coerceIn(64, maxTex)

        val compBmp = KodanimaBitmapPool.acquire(targetW, targetH, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        val dstRect = Rect(0, 0, targetW, targetH)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val outPixels = IntArray(targetW * targetH)
        try {
            val canvas = Canvas(compBmp)
            when {
                bakedBuf != null -> {
                    val bBmp = KodanimaBitmapPool.acquire(bakedBuf.width, bakedBuf.height, Bitmap.Config.ARGB_8888, null)
                    try {
                        bBmp.setPixels(bakedBuf.pixels, 0, bakedBuf.width, 0, 0, bakedBuf.width, bakedBuf.height)
                        canvas.drawBitmap(bBmp, null, dstRect, paint)
                    } finally {
                        KodanimaBitmapPool.release(bBmp)
                    }
                }
                slotBuf != null -> {
                    val sBmp = KodanimaBitmapPool.acquire(slotBuf.width, slotBuf.height, Bitmap.Config.ARGB_8888, null)
                    try {
                        sBmp.setPixels(slotBuf.pixels, 0, slotBuf.width, 0, 0, slotBuf.width, slotBuf.height)
                        canvas.drawBitmap(sBmp, null, dstRect, paint)
                    } finally {
                        KodanimaBitmapPool.release(sBmp)
                    }
                }
                basePixels != null && baseW > 0 && baseH > 0 -> {
                    val bBmp = KodanimaBitmapPool.acquire(baseW, baseH, Bitmap.Config.ARGB_8888, null)
                    try {
                        bBmp.setPixels(basePixels, 0, baseW, 0, 0, baseW, baseH)
                        canvas.drawBitmap(bBmp, null, dstRect, paint)
                    } finally {
                        KodanimaBitmapPool.release(bBmp)
                    }
                }
                else -> {
                    val r = (baseColorArgb ushr 16) and 0xFF
                    val g = (baseColorArgb ushr 8) and 0xFF
                    val b = baseColorArgb and 0xFF
                    canvas.drawColor(Color.argb(255, r, g, b))
                }
            }

            val layerPaint = paint
            for (layer in obj.paintLayers) {
                if (!layer.isVisible || layer.opacity <= 0.01f) continue
                if (liveSnapshot != null && layer.id == liveLayerId) {
                    val liveBmp = KodanimaBitmapPool.acquire(liveSnapshot.width, liveSnapshot.height, Bitmap.Config.ARGB_8888, null)
                    try {
                        liveBmp.setPixels(liveSnapshot.pixels, 0, liveSnapshot.width, 0, 0, liveSnapshot.width, liveSnapshot.height)
                        layerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                        KodanimaGraphicsEngine.applyLayerBlendMode(layerPaint, layer.blendEffect)
                        canvas.drawBitmap(liveBmp, null, dstRect, layerPaint)
                        layerPaint.xfermode = null
                        if (android.os.Build.VERSION.SDK_INT >= 29) layerPaint.blendMode = null
                    } finally {
                        KodanimaBitmapPool.release(liveBmp)
                    }
                    continue
                }
                if (layer.pixelsBase64.isNullOrBlank()) continue
                val lBuf = decodePixelsFromBase64(layer.pixelsBase64) ?: continue
                val lBmp = KodanimaBitmapPool.acquire(lBuf.width, lBuf.height, Bitmap.Config.ARGB_8888, null)
                try {
                    lBmp.setPixels(lBuf.pixels, 0, lBuf.width, 0, 0, lBuf.width, lBuf.height)
                    layerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                    KodanimaGraphicsEngine.applyLayerBlendMode(layerPaint, layer.blendEffect)
                    canvas.drawBitmap(lBmp, null, dstRect, layerPaint)
                    layerPaint.xfermode = null
                    if (android.os.Build.VERSION.SDK_INT >= 29) layerPaint.blendMode = null
                } finally {
                    KodanimaBitmapPool.release(lBmp)
                }
            }

            compBmp.getPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
        } finally {
            KodanimaBitmapPool.release(compBmp)
        }

        return DecodedTextureBuffer(outPixels, targetW, targetH).also {
            if (liveSnapshot == null) {
                compositeTexCache.put(cacheKey, it)
            }
        }
    }
}
