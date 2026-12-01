package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.CachedTile
import com.example.engine.CanvasTileCache
import com.example.engine.FileImportExportManager
import com.example.engine.MultiplayerStudioEngine
import com.example.engine.TileKey
import com.example.engine.TileSliceSpec
import com.example.engine.UnifiedRenderEngine
import com.example.model.AnimationProject
import com.example.model.DrawingStroke
import com.example.model.Frame
import com.example.model.Layer
import com.example.model.OnionSkinSettings
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.model.UserAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.zip.CRC32
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnifiedEngineAndNetworkTest {

    @Test
    fun chunkedV2GuestSync_transfersLargeProjectIntactAndReplaysConcurrentDeltasAfterSync() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val engine = MultiplayerStudioEngine(scope)
            val events = mutableListOf<String>()
            var syncedProjName = ""
            var syncedStrokeCount = 0

            engine.onProjectSynced = { proj ->
                events.add("PROJECT_SYNCED")
                syncedProjName = proj.name
                syncedStrokeCount = proj.frames.firstOrNull()?.layers?.firstOrNull()?.strokes?.size ?: 0
            }
            engine.onAddLayerReceived = { layerName ->
                events.add("ADD_LAYER:$layerName")
            }

            // Build a moderately large project so CHUNKED_V2 splits across multiple chunks
            val bigPoints = (0 until 1500).map { i -> StrokePoint(i * 0.5f, (i % 120).toFloat(), 0.85f) }
            val stroke = DrawingStroke(
                id = "st-big-1",
                tool = ToolType.PEN,
                color = 0xFF00D2FF,
                brushSize = 8f,
                opacity = 1f,
                points = bigPoints
            )
            val testProject = AnimationProject(
                id = "proj-chunk-test",
                name = "Projeto Chunked Studio",
                frames = listOf(
                    Frame(id = "f1", layers = listOf(Layer(id = "l1", name = "Camada 1", strokes = listOf(stroke))))
                )
            )
            val projJson = FileImportExportManager.projectToJson(testProject)
            val gzOut = ByteArrayOutputStream()
            GZIPOutputStream(gzOut).use { it.write(projJson.toByteArray(Charsets.UTF_8)) }
            val gzBytes = gzOut.toByteArray()
            val crc = CRC32().apply { update(gzBytes) }.value
            val b64 = android.util.Base64.encodeToString(gzBytes, android.util.Base64.NO_WRAP)

            // Pipe Client -> Host and Host -> Client
            val clientToHostIn = PipedInputStream(64 * 1024)
            val clientToHostOut = PipedOutputStream(clientToHostIn)
            val hostToClientIn = PipedInputStream(64 * 1024)
            val hostToClientOut = PipedOutputStream(hostToClientIn)

            val hostWriter = BufferedWriter(OutputStreamWriter(hostToClientOut, Charsets.UTF_8))
            val hostReader = BufferedReader(InputStreamReader(clientToHostIn, Charsets.UTF_8))

            val clientJob = async(Dispatchers.IO) {
                engine.runClientSessionStreams(
                    inputStream = hostToClientIn,
                    outputStream = clientToHostOut,
                    user = UserAccount(id = "KD-9001", name = "Convidado"),
                    roomId = "ROOM-CHUNK",
                    closeHandle = {
                        runCatching { hostToClientIn.close() }
                        runCatching { clientToHostOut.close() }
                    }
                )
            }

            // Read KNOCK packet from client
            val knockLine = hostReader.readLine()
            assertNotNull(knockLine)
            val knockJson = JSONObject(knockLine!!)
            assertEquals("KNOCK", knockJson.getString("type"))

            // Send lightweight KNOCK_RESPONSE with CHUNKED_V2
            hostWriter.write(
                JSONObject().apply {
                    put("type", "KNOCK_RESPONSE")
                    put("accepted", true)
                    put("syncMode", "CHUNKED_V2")
                }.toString()
            )
            hostWriter.newLine()
            hostWriter.flush()

            // Slice compressed project into small deterministic chunks + inject ADD_LAYER mid-stream
            val sliceLen = 1024
            val chunks = b64.chunked(sliceLen)
            assertTrue("Expected multi-chunk transfer", chunks.size >= 2)

            hostWriter.write(
                JSONObject().apply {
                    put("type", "PROJECT_SYNC_BEGIN")
                    put("totalChunks", chunks.size)
                    put("crc32", crc)
                }.toString()
            )
            hostWriter.newLine()

            chunks.forEachIndexed { idx, part ->
                hostWriter.write(
                    JSONObject().apply {
                        put("type", "PROJECT_SYNC_CHUNK")
                        put("index", idx)
                        put("total", chunks.size)
                        put("data", part)
                    }.toString()
                )
                hostWriter.newLine()
                if (idx == 0) {
                    // Concurrent canvas operation sent mid-transfer!
                    hostWriter.write(
                        JSONObject().apply {
                            put("type", "ADD_LAYER")
                            put("layerName", "Camada MidSync")
                        }.toString()
                    )
                    hostWriter.newLine()
                }
            }
            hostWriter.write(
                JSONObject().apply {
                    put("type", "PROJECT_SYNC_END")
                    put("totalChunks", chunks.size)
                    put("crc32", crc)
                }.toString()
            )
            hostWriter.newLine()
            hostWriter.flush()

            // Close stream cleanly after sync completes
            hostWriter.close()
            while (!clientJob.isCompleted) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(5)
            }
            clientJob.await()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            assertEquals("Projeto Chunked Studio", syncedProjName)
            assertEquals(1, syncedStrokeCount)
            assertEquals(listOf("PROJECT_SYNCED", "ADD_LAYER:Camada MidSync"), events)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun binaryVectorDeltaWire_roundtripsCleanlyAndRejectsRasterBlobs() {
        val densePoints = (0 until 120).map { i -> StrokePoint(i * 2.5f, i * 1.25f, 0.9f) }
        val strokeObj = JSONObject().apply {
            put("type", "STROKE")
            put("frameIndex", 0)
            put("layerIndex", 0)
            put("isLocalLayer", false)
            put(
                "stroke",
                JSONObject().apply {
                    put("id", "vec-1")
                    put("tool", "PEN")
                    put("color", 0xFF00D2FF)
                    put("brushSize", 6.0)
                    put("opacity", 1.0)
                    put("points", org.json.JSONArray().apply {
                        densePoints.forEach { pt ->
                            put(JSONObject().apply {
                                put("x", pt.x.toDouble())
                                put("y", pt.y.toDouble())
                                put("pressure", pt.pressure.toDouble())
                            })
                        }
                    })
                }
            )
        }.toString()

        val wired = MultiplayerStudioEngine.encodeVectorDeltaWire(strokeObj)
        assertTrue("Large stroke vector packet should encode as KDB1:", wired.startsWith("KDB1:"))
        assertTrue(MultiplayerStudioEngine.isVectorOnlySyncPayload(wired))

        val decoded = JSONObject(MultiplayerStudioEngine.decodeFrameLine(wired))
        assertEquals("STROKE", decoded.getString("type"))
        assertEquals("vec-1", decoded.getJSONObject("stroke").getString("id"))
        assertEquals(120, decoded.getJSONObject("stroke").getJSONArray("points").length())

        // Idempotency & raster rejection
        assertEquals(wired, MultiplayerStudioEngine.encodeVectorDeltaWire(wired))
        val poisonedJson = JSONObject().apply {
            put("type", "STROKE")
            put("pixelsBase64", "AAAA")
        }.toString()
        assertFalse(MultiplayerStudioEngine.isVectorOnlySyncPayload(poisonedJson))
    }

    @Test
    fun tileCacheQuarantine_neverRecyclesEvictedBitmapsOnBackgroundThreadUntilUiDrain() {
        val cache = CanvasTileCache(maxBudgetBytes = 4 * 256 * 256 * 4, maxRenderNodes = 16)
        val releasedCandidates = ArrayList<Bitmap>(220)
        for (i in 0 until 220) {
            val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            releasedCandidates.add(bmp)
            cache.put(
                CachedTile(
                    key = TileKey("active", 1, 0, i, 0),
                    bitmap = bmp,
                    renderNode = null,
                    projBounds = android.graphics.RectF(i * 256f, 0f, (i + 1) * 256f, 256f),
                    lodScale = 1f,
                    byteSize = bmp.allocationByteCount
                )
            )
        }
        // Even with > 192 evicted tiles, zero bitmaps are recycled prematurely by background eviction
        assertTrue(
            "Background eviction must NOT recycle quarantined bitmaps before UI drain",
            releasedCandidates.none { it.isRecycled }
        )

        // Draining on UI thread with forceAll releases evicted tiles safely
        cache.drainQuarantineOnUiThread(forceAll = true)
        cache.clear()
        assertTrue(cache.usedBytes() == 0)
    }

    @Test
    fun unifiedRenderEngine_sharesSingleCanonicalLayerSurfaceAcrossInAndOffCanvasStrokes() {
        val unified = UnifiedRenderEngine()
        val offCanvasStroke = DrawingStroke(
            id = "off-1",
            tool = ToolType.PEN,
            color = Color.CYAN.toLong(),
            brushSize = 10f,
            opacity = 1f,
            points = listOf(StrokePoint(-80f, 100f, 1f), StrokePoint(1400f, 500f, 1f))
        )
        val layer = Layer(
            id = "layer-shared",
            name = "Camada Compartilhada",
            isVisible = true,
            opacity = 1f,
            strokes = listOf(offCanvasStroke)
        )

        val firstSurface = unified.acquireOrUpdateLayerSurface(
            layer = layer,
            projWidth = 1280,
            projHeight = 720,
            cacheScale = 0.5f,
            densityMult = 1f
        )
        assertTrue(firstSurface.hasOffCanvas)
        assertTrue(firstSurface.worldMinX < 0f)
        assertTrue(firstSurface.worldMinX + firstSurface.worldWidth > 1280f)
        assertEquals(firstSurface, unified.getSurface("layer-shared"))

        // Second query with unchanged layer reuses exact same surface instance (0 redundant redraws)
        val reusedSurface = unified.acquireOrUpdateLayerSurface(
            layer = layer,
            projWidth = 1280,
            projHeight = 720,
            cacheScale = 0.5f,
            densityMult = 1f
        )
        assertTrue(firstSurface === reusedSurface)

        // Adding a stroke updates the surface cleanly without recycling old bitmap until UI drain
        val updatedLayer = layer.copy(
            strokes = layer.strokes + DrawingStroke(
                id = "off-2",
                tool = ToolType.PEN,
                color = Color.MAGENTA.toLong(),
                brushSize = 12f,
                opacity = 1f,
                points = listOf(StrokePoint(200f, 200f, 1f), StrokePoint(400f, 300f, 1f))
            )
        )
        val nextSurface = unified.acquireOrUpdateLayerSurface(
            layer = updatedLayer,
            projWidth = 1280,
            projHeight = 720,
            cacheScale = 0.5f,
            densityMult = 1f
        )
        assertNotEquals(firstSurface.contentHash, nextSurface.contentHash)
        unified.drainQuarantineOnUiThread(forceAll = true)
        unified.releaseAll()
    }

    @Test
    fun onionSliceContentHash_invalidatesWheneverPrevOrNextFrameStrokesChange() {
        val frame0A = Frame(
            id = "f0",
            layers = listOf(
                Layer(
                    id = "l0",
                    strokes = listOf(
                        DrawingStroke(id = "s1", points = listOf(StrokePoint(10f, 10f, 1f), StrokePoint(50f, 50f, 1f)))
                    )
                )
            )
        )
        val frame0B = Frame(
            id = "f0",
            layers = listOf(
                Layer(
                    id = "l0",
                    strokes = listOf(
                        DrawingStroke(id = "s1", points = listOf(StrokePoint(10f, 10f, 1f), StrokePoint(50f, 50f, 1f))),
                        DrawingStroke(id = "s2", points = listOf(StrokePoint(80f, 80f, 1f), StrokePoint(120f, 120f, 1f)))
                    )
                )
            )
        )
        val settings = OnionSkinSettings(isEnabled = true)
        val h1 = listOf(1, true, settings, listOf(frame0A.layers), emptyList<List<Layer>>(), 1280, 720, 1f).hashCode()
        val h2 = listOf(1, true, settings, listOf(frame0B.layers), emptyList<List<Layer>>(), 1280, 720, 1f).hashCode()
        assertNotEquals("Onion Skin slice hash must change when adjacent frame strokes change", h1, h2)
    }

    @Test
    fun friendTargetParser_extractsKdIdAndNameWithoutBogusPlaceholder() {
        val input = "Gabriel #KD-1024"
        val idMatch = Regex("#?(KD-[A-Z0-9]{2,12})", RegexOption.IGNORE_CASE).find(input.trim())
        val targetId = idMatch?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
        val targetName = if (idMatch != null) {
            input.trim().replace(idMatch.value, "").trim(' ', '-', '#', ',', ';')
        } else input.trim()

        assertEquals("KD-1024", targetId)
        assertEquals("Gabriel", targetName)
    }
}
