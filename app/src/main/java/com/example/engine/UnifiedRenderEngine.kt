package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import com.example.model.AnimationProject
import com.example.model.Layer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Bounding box in project world coordinates covering the paper canvas [0..projW, 0..projH]
 * plus any continuous off-canvas strokes on a layer so 2D and 3D renderers never duplicate planes.
 */
data class UnifiedLayerWorldBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val hasOffCanvas: Boolean
) {
    val width: Float get() = (maxX - minX).coerceAtLeast(1f)
    val height: Float get() = (maxY - minY).coerceAtLeast(1f)
}

/**
 * Shared GPU/pooled bitmap surface representing ONE layer in both 2D Canvas and 3D Stage space.
 * Eliminates duplicate per-mode bitmap maps (stage3DLayerBitmaps vs stage3DOffCanvasBitmaps).
 */
data class UnifiedLayerSurface(
    val layerId: String,
    val bitmap: Bitmap,
    val contentHash: Int,
    val worldMinX: Float,
    val worldMinY: Float,
    val worldWidth: Float,
    val worldHeight: Float,
    val projWidth: Float,
    val projHeight: Float,
    val hasOffCanvas: Boolean
) {
    val byteSize: Int get() = if (bitmap.isRecycled) 0 else bitmap.allocationByteCount
}

/**
 * Unified 2D + 3D Scene/Layer Surface Engine.
 *
 * - Maintains ONE canonical [UnifiedLayerSurface] per visible layer shared across 3D Stage planes,
 *   camera projections, and 2D inspection/compositing fallbacks.
 * - Uses strict UI-thread quarantine for recycled/evicted pooled Bitmaps so HWUI RenderThread
 *   never draws a cleared pooled bitmap mid-frame (zero flickering).
 */
class UnifiedRenderEngine(
    private val maxBudgetBytes: Int = defaultBudgetBytes()
) {
    private val surfaces = LinkedHashMap<String, UnifiedLayerSurface>(16, 0.75f, true)
    private val quarantinedBitmaps = ArrayDeque<Pair<Long, Bitmap>>(64)
    private var currentBytes: Int = 0

    @Synchronized
    fun getSurface(layerId: String): UnifiedLayerSurface? {
        val entry = surfaces[layerId] ?: return null
        if (entry.bitmap.isRecycled) {
            surfaces.remove(layerId)
            currentBytes = (currentBytes - entry.byteSize).coerceAtLeast(0)
            return null
        }
        return entry
    }

    @Synchronized
    fun snapshotSurfaces(): Map<String, UnifiedLayerSurface> {
        return LinkedHashMap(surfaces)
    }

    @Synchronized
    fun snapshotLayerBitmaps(): Map<String, Bitmap> {
        val out = LinkedHashMap<String, Bitmap>(surfaces.size)
        for ((id, s) in surfaces) {
            if (!s.bitmap.isRecycled) out[id] = s.bitmap
        }
        return out
    }

    /**
     * Acquires or updates the canonical layer surface bitmap covering both in-canvas and
     * off-canvas bounds for [layer] in a single unified coordinate system.
     */
    fun acquireOrUpdateLayerSurface(
        layer: Layer,
        projWidth: Int,
        projHeight: Int,
        cacheScale: Float,
        densityMult: Float
    ): UnifiedLayerSurface {
        val projWf = projWidth.toFloat().coerceAtLeast(1f)
        val projHf = projHeight.toFloat().coerceAtLeast(1f)
        val uBounds = computeUnifiedLayerWorldBounds(layer, projWf, projHf)
        val targetW = (uBounds.width * cacheScale).roundToInt().coerceIn(2, 2048)
        val targetH = (uBounds.height * cacheScale).roundToInt().coerceIn(2, 2048)
        val contentHash = listOf(layer, targetW, targetH, densityMult, projWidth, projHeight).hashCode()

        val existing = getSurface(layer.id)
        if (existing != null &&
            existing.contentHash == contentHash &&
            !existing.bitmap.isRecycled &&
            existing.bitmap.width == targetW &&
            existing.bitmap.height == targetH &&
            abs(existing.worldMinX - uBounds.minX) <= 0.5f &&
            abs(existing.worldMinY - uBounds.minY) <= 0.5f &&
            abs(existing.worldWidth - uBounds.width) <= 0.5f &&
            abs(existing.worldHeight - uBounds.height) <= 0.5f
        ) {
            return existing
        }

        val bmp = KodanimaBitmapPool.acquire(targetW, targetH, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        if (layer.isVisible && layer.opacity > 0f) {
            val sx = targetW.toFloat() / uBounds.width.coerceAtLeast(1f)
            val sy = targetH.toFloat() / uBounds.height.coerceAtLeast(1f)
            val c = Canvas(bmp)
            c.scale(sx, sy)
            c.translate(-uBounds.minX, -uBounds.minY)
            KodanimaGraphicsEngine.drawLayerToCanvas(
                layer = layer,
                canvas = c,
                targetWidth = projWidth,
                targetHeight = projHeight,
                alphaMultiplier = 1.0f,
                colorFilterOverride = null,
                visibleBounds = RectF(uBounds.minX - 8f, uBounds.minY - 8f, uBounds.maxX + 8f, uBounds.maxY + 8f),
                extraStrokes = null,
                densityMultiplier = densityMult,
                allowOutOfBounds = true
            )
        }

        val next = UnifiedLayerSurface(
            layerId = layer.id,
            bitmap = bmp,
            contentHash = contentHash,
            worldMinX = uBounds.minX,
            worldMinY = uBounds.minY,
            worldWidth = uBounds.width,
            worldHeight = uBounds.height,
            projWidth = projWf,
            projHeight = projHf,
            hasOffCanvas = uBounds.hasOffCanvas
        )

        synchronized(this) {
            surfaces.put(layer.id, next)?.let { old ->
                currentBytes = (currentBytes - old.byteSize).coerceAtLeast(0)
                if (old.bitmap !== bmp && !old.bitmap.isRecycled) {
                    quarantinedBitmaps.addLast(safeUptimeMs() to old.bitmap)
                }
            }
            currentBytes += next.byteSize
            trimToBudgetLocked()
        }
        return next
    }

    @Synchronized
    fun pruneExcept(validLayerIds: Set<String>) {
        val iter = surfaces.entries.iterator()
        val now = safeUptimeMs()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.key !in validLayerIds) {
                iter.remove()
                currentBytes = (currentBytes - entry.value.byteSize).coerceAtLeast(0)
                if (!entry.value.bitmap.isRecycled) {
                    quarantinedBitmaps.addLast(now to entry.value.bitmap)
                }
            }
        }
    }

    /**
     * Releases quarantined bitmaps ONLY on the UI thread after HWUI RenderThread
     * finishes prior frame draws.
     */
    @Synchronized
    fun drainQuarantineOnUiThread(nowMs: Long = safeUptimeMs(), forceAll: Boolean = false) {
        while (quarantinedBitmaps.isNotEmpty()) {
            val head = quarantinedBitmaps.first()
            if (!forceAll && (nowMs - head.first) < QUARANTINE_MS && quarantinedBitmaps.size <= 32) break
            quarantinedBitmaps.removeFirst()
            KodanimaBitmapPool.release(head.second)
        }
    }

    @Synchronized
    fun releaseAll() {
        for (s in surfaces.values) {
            if (!s.bitmap.isRecycled) {
                quarantinedBitmaps.addLast(0L to s.bitmap)
            }
        }
        surfaces.clear()
        currentBytes = 0
        drainQuarantineOnUiThread(forceAll = true)
    }

    private fun trimToBudgetLocked() {
        val now = safeUptimeMs()
        val iter = surfaces.entries.iterator()
        while (currentBytes > maxBudgetBytes && iter.hasNext()) {
            val entry = iter.next()
            iter.remove()
            currentBytes = (currentBytes - entry.value.byteSize).coerceAtLeast(0)
            if (!entry.value.bitmap.isRecycled) {
                quarantinedBitmaps.addLast(now to entry.value.bitmap)
            }
        }
    }

    private fun safeUptimeMs(): Long {
        return try {
            SystemClock.uptimeMillis()
        } catch (_: Throwable) {
            System.currentTimeMillis()
        }
    }

    companion object {
        private const val QUARANTINE_MS = 550L

        fun defaultBudgetBytes(): Int {
            val poolCap = HardwareCapabilitiesEngine.currentProfile.bitmapPoolMaxBytes
            return (poolCap * 0.45f).roundToInt().coerceIn(8 * 1024 * 1024, 36 * 1024 * 1024)
        }

        /**
         * Computes ONE seamless bounding rectangle in project coordinates covering `[0..projW, 0..projH]`
         * plus any continuous off-canvas strokes on [layer], eliminating dual overlapping planes.
         */
        fun computeUnifiedLayerWorldBounds(
            layer: Layer,
            projW: Float,
            projH: Float
        ): UnifiedLayerWorldBounds {
            val safeW = projW.coerceAtLeast(1f)
            val safeH = projH.coerceAtLeast(1f)
            var minX = 0f
            var minY = 0f
            var maxX = safeW
            var maxY = safeH
            var hasOff = false
            if (layer.isVisible && layer.opacity > 0f) {
                val clampMinX = -safeW * 0.85f
                val clampMinY = -safeH * 0.85f
                val clampMaxX = safeW * 1.85f
                val clampMaxY = safeH * 1.85f
                for (st in layer.strokes) {
                    if (st.points.isEmpty()) continue
                    val pad = (st.brushSize * 1.5f + 12f).coerceAtLeast(8f)
                    var sMinX = st.minX
                    var sMinY = st.minY
                    var sMaxX = st.maxX
                    var sMaxY = st.maxY
                    if (sMinX > sMaxX || sMinY > sMaxY) {
                        sMinX = Float.MAX_VALUE; sMinY = Float.MAX_VALUE
                        sMaxX = -Float.MAX_VALUE; sMaxY = -Float.MAX_VALUE
                        for (pt in st.points) {
                            if (pt.x < sMinX) sMinX = pt.x
                            if (pt.y < sMinY) sMinY = pt.y
                            if (pt.x > sMaxX) sMaxX = pt.x
                            if (pt.y > sMaxY) sMaxY = pt.y
                        }
                    }
                    val eMinX = (sMinX - pad).coerceAtLeast(clampMinX)
                    val eMinY = (sMinY - pad).coerceAtLeast(clampMinY)
                    val eMaxX = (sMaxX + pad).coerceAtMost(clampMaxX)
                    val eMaxY = (sMaxY + pad).coerceAtMost(clampMaxY)
                    if (eMinX < -2f || eMinY < -2f || eMaxX > safeW + 2f || eMaxY > safeH + 2f) {
                        hasOff = true
                        if (eMinX < minX) minX = eMinX
                        if (eMinY < minY) minY = eMinY
                        if (eMaxX > maxX) maxX = eMaxX
                        if (eMaxY > maxY) maxY = eMaxY
                    }
                }
            }
            return UnifiedLayerWorldBounds(minX, minY, maxX, maxY, hasOff)
        }

        fun computeUnifiedSymbolsWorldBounds(
            project: AnimationProject,
            projW: Float,
            projH: Float
        ): UnifiedLayerWorldBounds {
            val safeW = projW.coerceAtLeast(1f)
            val safeH = projH.coerceAtLeast(1f)
            var minX = 0f
            var minY = 0f
            var maxX = safeW
            var maxY = safeH
            var hasOff = false
            if (project.symbolInstances.isEmpty() || project.symbols.isEmpty()) {
                return UnifiedLayerWorldBounds(minX, minY, maxX, maxY, false)
            }
            val clampMinX = -safeW * 0.85f
            val clampMinY = -safeH * 0.85f
            val clampMaxX = safeW * 1.85f
            val clampMaxY = safeH * 1.85f
            val symById = project.symbols.associateBy { it.id }

            for (inst in project.symbolInstances) {
                if (!inst.isVisible) continue
                val sym = symById[inst.symbolId]
                var sMinX = 0f
                var sMinY = 0f
                var sMaxX = safeW
                var sMaxY = safeH
                if (sym != null && sym.internalFrames.isNotEmpty()) {
                    var foundPt = false
                    var lMinX = Float.MAX_VALUE
                    var lMinY = Float.MAX_VALUE
                    var lMaxX = -Float.MAX_VALUE
                    var lMaxY = -Float.MAX_VALUE
                    for (fr in sym.internalFrames) {
                        for (ly in fr.layers) {
                            for (st in ly.strokes) {
                                if (st.points.isEmpty()) continue
                                foundPt = true
                                val pad = (st.brushSize * 1.5f + 12f).coerceAtLeast(8f)
                                val sx0 = if (st.minX <= st.maxX) st.minX else st.points.minOf { it.x }
                                val sy0 = if (st.minY <= st.maxY) st.minY else st.points.minOf { it.y }
                                val sx1 = if (st.minX <= st.maxX) st.maxX else st.points.maxOf { it.x }
                                val sy1 = if (st.minY <= st.maxY) st.maxY else st.points.maxOf { it.y }
                                if (sx0 - pad < lMinX) lMinX = sx0 - pad
                                if (sy0 - pad < lMinY) lMinY = sy0 - pad
                                if (sx1 + pad > lMaxX) lMaxX = sx1 + pad
                                if (sy1 + pad > lMaxY) lMaxY = sy1 + pad
                            }
                        }
                    }
                    if (foundPt) {
                        sMinX = lMinX
                        sMinY = lMinY
                        sMaxX = lMaxX
                        sMaxY = lMaxY
                    }
                }
                val halfSpan = max(
                    max(abs(sMinX - safeW * 0.5f), abs(sMaxX - safeW * 0.5f)),
                    max(abs(sMinY - safeH * 0.5f), abs(sMaxY - safeH * 0.5f))
                ) * 1.45f
                val kfs = inst.keyframes
                if (kfs.isEmpty()) continue
                for (kf in kfs) {
                    val sc = max(abs(kf.scaleX), abs(kf.scaleY)).coerceIn(0.1f, 4f)
                    val r = halfSpan * sc + 16f
                    val eMinX = (safeW * 0.5f + kf.x - r).coerceAtLeast(clampMinX)
                    val eMinY = (safeH * 0.5f + kf.y - r).coerceAtLeast(clampMinY)
                    val eMaxX = (safeW * 0.5f + kf.x + r).coerceAtMost(clampMaxX)
                    val eMaxY = (safeH * 0.5f + kf.y + r).coerceAtMost(clampMaxY)
                    if (eMinX < -2f || eMinY < -2f || eMaxX > safeW + 2f || eMaxY > safeH + 2f) {
                        hasOff = true
                        if (eMinX < minX) minX = eMinX
                        if (eMinY < minY) minY = eMinY
                        if (eMaxX > maxX) maxX = eMaxX
                        if (eMaxY > maxY) maxY = eMaxY
                    }
                }
            }
            return UnifiedLayerWorldBounds(minX, minY, maxX, maxY, hasOff)
        }
    }
}
