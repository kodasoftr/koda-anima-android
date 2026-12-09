package com.example

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import com.example.engine.CachedTile
import com.example.engine.CanvasTileCache
import com.example.engine.CanvasTileEngine
import com.example.engine.KodanimaBitmapPool
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.Studio3DPaintEngine
import com.example.engine.TileKey
import com.example.model.DrawingStroke
import com.example.model.Estudio3DPaintTool
import com.example.model.Layer
import com.example.model.ObjectTexturePaintLayer
import com.example.model.SceneObject3D
import com.example.model.StrokePoint
import com.example.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PerformanceOptimizationTest {

    @Test
    fun computeLayersContentHash_isStableAndDetectsStrokeAndLayerMutations() {
        val basePoints = (0..120).map { idx ->
            StrokePoint(idx * 2f, (idx % 15) * 3f, 0.75f)
        }
        val strokeA = DrawingStroke(
            id = "s-1",
            tool = ToolType.BRUSH,
            color = 0xFFFF2244L,
            brushSize = 14f,
            opacity = 0.85f,
            points = basePoints
        )
        val layerA = Layer(
            id = "layer-1",
            name = "Base",
            isVisible = true,
            opacity = 1.0f,
            strokes = listOf(strokeA)
        )
        val layerCopy = Layer(
            id = "layer-1",
            name = "Base",
            isVisible = true,
            opacity = 1.0f,
            strokes = listOf(strokeA.copy(points = basePoints.toList()))
        )

        val h1 = KodanimaGraphicsEngine.computeLayersContentHash(listOf(layerA))
        val h2 = KodanimaGraphicsEngine.computeLayersContentHash(listOf(layerCopy))
        assertEquals("Identical layer & stroke content must yield identical hash", h1, h2)

        val mutatedPoint = strokeA.copy(
            points = basePoints.dropLast(1) + StrokePoint(999f, 999f, 1.0f)
        )
        val hPointChanged = KodanimaGraphicsEngine.computeLayersContentHash(
            listOf(layerA.copy(strokes = listOf(mutatedPoint)))
        )
        assertNotEquals("Stroke endpoint change must invalidate layer hash", h1, hPointChanged)

        val hHidden = KodanimaGraphicsEngine.computeLayersContentHash(
            listOf(layerA.copy(isVisible = false))
        )
        assertNotEquals("Layer visibility toggle must invalidate layer hash", h1, hHidden)

        val hOpacity = KodanimaGraphicsEngine.computeLayersContentHash(
            listOf(layerA.copy(opacity = 0.5f))
        )
        assertNotEquals("Layer opacity change must invalidate layer hash", h1, hOpacity)
    }

    @Test
    fun evictCompositeCacheForObject_removesOnlyTargetObjectEntries() {
        Studio3DPaintEngine.clearCaches()
        val paintedLayer = Studio3DPaintEngine.paintStrokeSegmentOnLayer(
            layer = ObjectTexturePaintLayer(id = "pl-1", name = "Paint", texWidth = 64, texHeight = 64),
            u0 = 0.2f,
            v0 = 0.5f,
            u1 = 0.8f,
            v1 = 0.5f,
            tool = Estudio3DPaintTool.PINCEL,
            colorArgb = 0xFF00AAFFL,
            brushSizePx = 10f,
            opacity = 1.0f,
            brushPresetId = 1
        )
        val objA = SceneObject3D(id = "obj-cache-A", paintLayers = listOf(paintedLayer))
        val objB = SceneObject3D(id = "obj-cache-B", paintLayers = listOf(paintedLayer))

        assertNotNull(Studio3DPaintEngine.resolveCompositeObjectTexture(objA, null, 0, 0, 0xFFFFFFFF.toInt()))
        assertNotNull(Studio3DPaintEngine.resolveCompositeObjectTexture(objB, null, 0, 0, 0xFFFFFFFF.toInt()))
        assertTrue(Studio3DPaintEngine.hasCompositeCacheForObject("obj-cache-A"))
        assertTrue(Studio3DPaintEngine.hasCompositeCacheForObject("obj-cache-B"))

        Studio3DPaintEngine.evictCompositeCacheForObject("obj-cache-A")

        assertFalse("Target object must be evicted", Studio3DPaintEngine.hasCompositeCacheForObject("obj-cache-A"))
        assertTrue("Unrelated object cache entry must survive eviction", Studio3DPaintEngine.hasCompositeCacheForObject("obj-cache-B"))
        Studio3DPaintEngine.clearCaches()
    }

    @Test
    fun computeTilePlan_withUpdateActiveFrustumFalse_preservesCacheFrustumAndProducesDeterministicCoords() {
        val cache = CanvasTileCache(maxBudgetBytes = 512, maxRenderNodes = 16)
        cache.setActiveFrustum(RectF(0f, 0f, 32f, 32f))

        val insideKey = TileKey("main", 1, 0, 0, 0)
        val outsideKey = TileKey("main", 1, 0, 4, 4)
        cache.put(
            CachedTile(
                key = insideKey,
                bitmap = KodanimaBitmapPool.acquire(8, 8),
                projBounds = RectF(0f, 0f, 32f, 32f),
                lodScale = 1f,
                byteSize = 256
            )
        )
        cache.put(
            CachedTile(
                key = outsideKey,
                bitmap = KodanimaBitmapPool.acquire(8, 8),
                projBounds = RectF(500f, 500f, 532f, 532f),
                lodScale = 1f,
                byteSize = 256
            )
        )

        val engine = CanvasTileEngine(tileCache = cache)
        val viewAwayFromOrigin = Matrix().apply { setTranslate(-500f, -500f) }
        val plan = engine.computeTilePlan(
            projToScreenMatrix = viewAwayFromOrigin,
            containerWidth = 128f,
            containerHeight = 128f,
            screenPxPerProjPx = 1f,
            nowMs = 100L,
            invokeNativePlanner = false,
            updateActiveFrustum = false
        )
        assertNotNull(plan)
        assertTrue("Plan must contain visible tiles around 500..628", plan!!.orderedCoords.any { it.onScreen })

        // Trigger trimToBudget (256 * 3 > 512): because updateActiveFrustum=false preserved [0..32],
        // outsideKey at 500..532 is evicted first while insideKey at 0..32 stays intact.
        val anotherInsideKey = TileKey("main", 1, 0, 0, 1)
        cache.put(
            CachedTile(
                key = anotherInsideKey,
                bitmap = KodanimaBitmapPool.acquire(8, 8),
                projBounds = RectF(0f, 16f, 32f, 32f),
                lodScale = 1f,
                byteSize = 256
            )
        )

        assertNotNull("Original active frustum tile must remain protected", cache.get(insideKey))
        assertNull("Off-frustum tile must be evicted when updateActiveFrustum=false", cache.get(outsideKey))
        cache.clear()
    }
}
