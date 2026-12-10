package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.util.LinkedHashMap
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Sparse 256x256 ARGB_8888 page key indexed by layer/page, logical grid coordinates,
 * content revision hash, and mipmap LOD level (0 = 256px, 1 = 128px, 2 = 64px).
 */
data class SparsePageKey(
    val layerId: String,
    val pageX: Int,
    val pageY: Int,
    val mipLevel: Int,
    val revision: Int = 0
)

data class SparsePageEntry(
    val key: SparsePageKey,
    val bitmap: Bitmap,
    val worldBounds: RectF,
    val byteSize: Int,
    var dirty: Boolean = false
)

/**
 * Sparse 256x256 Paged Canvas 2D Pool with:
 * - Zero preallocation of empty/off-content pages (strictly sparse)
 * - Global LRU RAM budget controlled by [RamBudgetManager]
 * - 1/2x and 1/4x Mipmap LOD generation for distant zoom rendering
 * - Dirty-rect page invalidation (`invalidateDirtyRect`)
 * - Dedicated ephemeral active-stroke overlay buffer (`acquireActiveStrokeOverlay`)
 */
object SparsePagePool {
    const val PAGE_SIZE_PX = 256

    @Volatile
    var maxPoolBytes: Int = 32 * 1024 * 1024
        private set

    private var currentBytes: Int = 0
    private val pages = LinkedHashMap<SparsePageKey, SparsePageEntry>(256, 0.75f, true)
    private var activeOverlayBitmap: Bitmap? = null
    private val downsamplePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    @Synchronized
    fun configureMaxBytes(bytes: Int) {
        maxPoolBytes = bytes.coerceIn(8 * 1024 * 1024, 160 * 1024 * 1024)
        trimToBudgetLocked(maxPoolBytes)
    }

    @Synchronized
    fun usedBytes(): Int = currentBytes

    @Synchronized
    fun pageCount(): Int = pages.size

    fun selectMipLevelForZoom(zoomScale: Float): Int {
        return when {
            zoomScale < 0.32f -> 2 // 64x64 (1/4x)
            zoomScale < 0.62f -> 1 // 128x128 (1/2x)
            else -> 0              // 256x256 (1x)
        }
    }

    fun mipDimensionForLevel(mipLevel: Int): Int {
        return when (mipLevel.coerceIn(0, 2)) {
            2 -> PAGE_SIZE_PX / 4
            1 -> PAGE_SIZE_PX / 2
            else -> PAGE_SIZE_PX
        }
    }

    @Synchronized
    fun get(key: SparsePageKey): SparsePageEntry? {
        val entry = pages[key] ?: return null
        if (entry.bitmap.isRecycled) {
            pages.remove(key)
            currentBytes = (currentBytes - entry.byteSize).coerceAtLeast(0)
            return null
        }
        return entry
    }

    @Synchronized
    fun put(
        key: SparsePageKey,
        bitmap: Bitmap,
        worldBounds: RectF = RectF(
            key.pageX * PAGE_SIZE_PX.toFloat(),
            key.pageY * PAGE_SIZE_PX.toFloat(),
            (key.pageX + 1) * PAGE_SIZE_PX.toFloat(),
            (key.pageY + 1) * PAGE_SIZE_PX.toFloat()
        )
    ): SparsePageEntry {
        pages.remove(key)?.let { old ->
            currentBytes = (currentBytes - old.byteSize).coerceAtLeast(0)
            if (old.bitmap != bitmap && !old.bitmap.isRecycled) {
                KodanimaBitmapPool.release(old.bitmap)
            }
        }
        val byteSize = bitmap.allocationByteCount.coerceAtLeast(1)
        val entry = SparsePageEntry(key, bitmap, worldBounds, byteSize, dirty = false)
        pages[key] = entry
        currentBytes += byteSize
        trimToBudgetLocked(maxPoolBytes)
        return entry
    }

    /**
     * Generates and caches a 1/2x or 1/4x mipmap bitmap from a level-0 sparse page.
     */
    @Synchronized
    fun getOrCreateMipPage(layerId: String, pageX: Int, pageY: Int, mipLevel: Int, revision: Int = 0): SparsePageEntry? {
        val clampedMip = mipLevel.coerceIn(0, 2)
        val targetKey = SparsePageKey(layerId, pageX, pageY, clampedMip, revision)
        get(targetKey)?.let { return it }
        if (clampedMip == 0) return null

        val base = get(SparsePageKey(layerId, pageX, pageY, 0, revision)) ?: return null
        val dim = mipDimensionForLevel(clampedMip)
        val mipBmp = KodanimaBitmapPool.acquire(dim, dim, Bitmap.Config.ARGB_8888, Color.TRANSPARENT)
        val c = Canvas(mipBmp)
        c.drawBitmap(base.bitmap, null, Rect(0, 0, dim, dim), downsamplePaint)
        return put(targetKey, mipBmp, RectF(base.worldBounds))
    }

    /**
     * Invalidates ONLY pages overlapping [dirtyWorldRect] for [layerId], preserving untouched pages.
     * Returns the number of pages invalidated.
     */
    @Synchronized
    fun invalidateDirtyRect(layerId: String, dirtyWorldRect: RectF): Int {
        if (dirtyWorldRect.isEmpty) return 0
        val minPx = floor(dirtyWorldRect.left / PAGE_SIZE_PX).toInt()
        val maxPx = floor((dirtyWorldRect.right - 0.001f) / PAGE_SIZE_PX).toInt().coerceAtLeast(minPx)
        val minPy = floor(dirtyWorldRect.top / PAGE_SIZE_PX).toInt()
        val maxPy = floor((dirtyWorldRect.bottom - 0.001f) / PAGE_SIZE_PX).toInt().coerceAtLeast(minPy)

        var removed = 0
        val iter = pages.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            val k = e.key
            if (k.layerId == layerId && k.pageX in minPx..maxPx && k.pageY in minPy..maxPy) {
                iter.remove()
                currentBytes = (currentBytes - e.value.byteSize).coerceAtLeast(0)
                if (!e.value.bitmap.isRecycled) {
                    KodanimaBitmapPool.release(e.value.bitmap)
                }
                removed++
            }
        }
        return removed
    }

    @Synchronized
    fun invalidateLayer(layerId: String): Int {
        var removed = 0
        val iter = pages.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key.layerId == layerId) {
                iter.remove()
                currentBytes = (currentBytes - e.value.byteSize).coerceAtLeast(0)
                if (!e.value.bitmap.isRecycled) {
                    KodanimaBitmapPool.release(e.value.bitmap)
                }
                removed++
            }
        }
        return removed
    }

    /**
     * Dedicated ephemeral overlay buffer for the currently drawn active stroke,
     * cleared to transparent before reuse instead of forcing full-layer re-renders on every touch move.
     */
    @Synchronized
    fun acquireActiveStrokeOverlay(width: Int, height: Int): Bitmap {
        val safeW = width.coerceIn(1, 2048)
        val safeH = height.coerceIn(1, 2048)
        val existing = activeOverlayBitmap
        if (existing != null && !existing.isRecycled && existing.isMutable &&
            existing.width == safeW && existing.height == safeH
        ) {
            existing.eraseColor(Color.TRANSPARENT)
            return existing
        }
        if (existing != null && !existing.isRecycled) {
            KodanimaBitmapPool.release(existing)
        }
        return KodanimaBitmapPool.acquire(safeW, safeH, Bitmap.Config.ARGB_8888, Color.TRANSPARENT).also {
            activeOverlayBitmap = it
        }
    }

    @Synchronized
    fun releaseActiveStrokeOverlay() {
        val existing = activeOverlayBitmap ?: return
        activeOverlayBitmap = null
        if (!existing.isRecycled) {
            KodanimaBitmapPool.release(existing)
        }
    }

    @Synchronized
    fun trimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                clear()
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                trimToBudgetLocked(maxPoolBytes / 2)
            }
        }
    }

    @Synchronized
    fun clear() {
        val iter = pages.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (!e.value.bitmap.isRecycled) {
                KodanimaBitmapPool.release(e.value.bitmap)
            }
            iter.remove()
        }
        currentBytes = 0
        releaseActiveStrokeOverlay()
    }

    private fun trimToBudgetLocked(targetBytes: Int) {
        if (currentBytes <= targetBytes) return
        val iter = pages.entries.iterator()
        while (currentBytes > targetBytes && iter.hasNext()) {
            val e = iter.next()
            iter.remove()
            currentBytes = (currentBytes - e.value.byteSize).coerceAtLeast(0)
            if (!e.value.bitmap.isRecycled) {
                KodanimaBitmapPool.release(e.value.bitmap)
            }
        }
    }
}
