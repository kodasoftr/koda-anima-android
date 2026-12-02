package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.engine.FileImportExportManager
import com.example.engine.KodanimaBitmapPool
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.NativeRustBridge
import com.example.engine.PreferencesStorageManager
import com.example.engine.RenderEnhancementEngine
import com.example.engine.UniversalTextureDecoder
import com.example.model.AnimationProject
import com.example.model.AntiAliasingMode
import com.example.model.DrawingStroke
import com.example.model.ExportDestinationMode
import com.example.model.Frame
import com.example.model.Layer
import com.example.model.ProjectResolution
import com.example.model.RenderEnhancementSettings
import com.example.model.StrokePoint
import com.example.model.ToolType
import com.example.viewmodel.KodanimaViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioAuditAndExportTest {

    @After
    fun tearDown() {
        KodanimaBitmapPool.clear()
    }

    @Test
    fun `canvas accepts strokes on unallocated cel, off-canvas bounds, and missing-base clipping mask`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)
        vm.loadNewEmptyProject("Teste Traco", ProjectResolution.PRESETS[0], 12)

        // Default active layer is 0
        assertEquals(0, vm.uiState.value.activeLayerIndex)

        // Draw outside and across canvas edges (-120f -> 1400f) on an unallocated/hidden layer
        vm.toggleLayerVisibility(0)
        assertFalse(vm.uiState.value.project.frames[0].layers[0].isVisible)

        val offCanvasStroke = DrawingStroke(
            id = "stroke-off-1",
            tool = ToolType.PEN,
            color = 0xFF00D2FFL,
            brushSize = 8f,
            points = listOf(
                StrokePoint(-120f, -40f, 1f),
                StrokePoint(640f, 360f, 1f),
                StrokePoint(1400f, 800f, 1f)
            ),
            minX = -120f,
            minY = -40f,
            maxX = 1400f,
            maxY = 800f
        )
        vm.addStrokeToCurrentLayer(offCanvasStroke)

        val updatedLayer = vm.uiState.value.project.frames[0].layers[0]
        assertEquals(1, updatedLayer.strokes.size)
        assertTrue("Drawing on hidden active layer should auto-promote visibility", updatedLayer.isVisible)

        // Missing-base clipping mask (layer 0 itself flagged as clipping mask) still renders visible stroke
        val orphanClipFrame = Frame(
            layers = listOf(
                Layer(
                    name = "Clip Orfao",
                    isVisible = true,
                    isClippingMask = true,
                    strokes = listOf(
                        DrawingStroke(
                            tool = ToolType.PEN,
                            color = 0xFFFF3366L,
                            brushSize = 14f,
                            points = listOf(StrokePoint(30f, 30f, 1f), StrokePoint(70f, 70f, 1f)),
                            minX = 30f,
                            minY = 30f,
                            maxX = 70f,
                            maxY = 70f
                        )
                    )
                )
            )
        )
        val bmp = KodanimaGraphicsEngine.renderFrameToBitmap(
            frame = orphanClipFrame,
            width = 100,
            height = 100,
            backgroundColor = Color.WHITE
        )
        val centerPx = bmp.getPixel(50, 50)
        assertTrue("Orphan clipping mask must not render invisible", centerPx != Color.WHITE)
        bmp.recycle()
    }

    @Test
    fun `native rust bridge normalizes windows paths and falls back safely in JVM`() {
        assertFalse(NativeRustBridge.isNativeAvailable())
        val normalized = NativeRustBridge.normalizeArchivePath("C:\\Users\\Artist\\textures\\hero_albedo.tif")
        assertEquals("hero_albedo.tif", normalized)
        assertEquals("metal.png", NativeRustBridge.normalizeArchivePath("file://./SubFolder\\metal.png"))
    }

    @Test
    fun `universal texture decoder supports TIFF uncompressed, PackBits, LZW, TGA, BMP, HDR, and DDS DXT1`() {
        val red = Color.argb(255, 220, 40, 30)
        val blue = Color.argb(255, 30, 80, 230)
        val samplePixels = intArrayOf(red, blue, blue, red)

        // 1. Uncompressed RGBA TIFF
        val rawTiff = RenderEnhancementEngine.encodeArgbToTiffBytes(samplePixels, 2, 2)
        val decRawTiff = UniversalTextureDecoder.decodeToRgba8(rawTiff, "albedo.tif")
        assertNotNull("Uncompressed TIFF must decode", decRawTiff)
        assertEquals(2, decRawTiff!!.width)
        assertEquals(2, decRawTiff.height)
        assertEquals(red, decRawTiff.pixels[0])

        // 2. PackBits TIFF (2x2 RGBA)
        val packBitsTiff = buildSingleStripTiff(
            w = 2,
            h = 2,
            compression = 32773,
            payload = encodePackBitsLiteral(rgbaBytes(samplePixels))
        )
        val decPackTiff = UniversalTextureDecoder.decodeToRgba8(packBitsTiff, "pack.tiff")
        assertNotNull("PackBits TIFF must decode", decPackTiff)
        assertEquals(blue, decPackTiff!!.pixels[1])

        // 3. LZW TIFF (2x2 RGBA)
        val lzwTiff = buildSingleStripTiff(
            w = 2,
            h = 2,
            compression = 5,
            payload = encodeTiffLzw(rgbaBytes(samplePixels))
        )
        val decLzwTiff = UniversalTextureDecoder.decodeToRgba8(lzwTiff, "lzw.tif")
        assertNotNull("LZW TIFF must decode", decLzwTiff)
        assertEquals(red, decLzwTiff!!.pixels[3])

        // 4. TGA 32-bit BGRA uncompressed
        val tga = ByteArray(18 + 16).apply {
            this[2] = 2 // uncompressed true-color
            this[12] = 2; this[13] = 0 // w = 2
            this[14] = 2; this[15] = 0 // h = 2
            this[16] = 32 // 32-bit
            this[17] = 0x28 // top-left origin + 8-bit alpha
            // pixel 0 (top-left): BGRA for red
            this[18] = 30; this[19] = 40; this[20] = 220.toByte(); this[21] = 255.toByte()
        }
        val decTga = UniversalTextureDecoder.decodeToRgba8(tga, "diffuse.tga")
        assertNotNull("TGA must decode", decTga)
        assertEquals(2, decTga!!.width)
        assertEquals(red, decTga.pixels[0])

        // 5. BMP 24-bit 2x2
        val rowStride = 8 // (2*3 + 3)/4 * 4 = 8
        val bmpSize = 54 + rowStride * 2
        val bmp = ByteBuffer.allocate(bmpSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put('B'.code.toByte()).put('M'.code.toByte())
            putInt(bmpSize)
            putInt(0)
            putInt(54)
            putInt(40)
            putInt(2)
            putInt(-2) // top-down
            putShort(1)
            putShort(24)
            putInt(0)
            putInt(rowStride * 2)
            putInt(2835); putInt(2835); putInt(0); putInt(0)
            // row 0: px0=red (B,G,R), px1=blue (B,G,R), pad=2
            put(30).put(40).put(220.toByte())
            put(230.toByte()).put(80).put(30)
            putShort(0)
        }.array()
        val decBmp = UniversalTextureDecoder.decodeToRgba8(bmp, "mask.bmp")
        assertNotNull("BMP must decode", decBmp)
        assertEquals(2, decBmp!!.width)
        assertEquals(red, decBmp.pixels[0])

        // 6. HDR Radiance RGBE (2x2 uncompressed scanlines)
        val hdrHeader = "#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 2 +X 2\n".toByteArray(Charsets.US_ASCII)
        val hdrPixels = byteArrayOf(
            128.toByte(), 64, 32, 128.toByte(),
            64, 128.toByte(), 32, 128.toByte(),
            32, 64, 128.toByte(), 128.toByte(),
            120, 120, 120, 128.toByte()
        )
        val decHdr = UniversalTextureDecoder.decodeToRgba8(hdrHeader + hdrPixels, "env.hdr")
        assertNotNull("HDR RGBE must decode", decHdr)
        assertEquals(2, decHdr!!.width)
        assertEquals(2, decHdr.height)

        // 7. DDS DXT1 (4x4 block)
        val dds = ByteBuffer.allocate(128 + 8).order(ByteOrder.LITTLE_ENDIAN).apply {
            put('D'.code.toByte()).put('D'.code.toByte()).put('S'.code.toByte()).put(' '.code.toByte())
            putInt(124) // dwSize
            putInt(0x1007)
            putInt(4) // h
            putInt(4) // w
            putInt(8)
            putInt(0); putInt(1)
            repeat(11) { putInt(0) }
            putInt(32) // pfSize
            putInt(0x4) // DDPF_FOURCC
            put('D'.code.toByte()).put('X'.code.toByte()).put('T'.code.toByte()).put('1'.code.toByte())
            repeat(5) { putInt(0) }
            repeat(5) { putInt(0) }
            // DXT1 block: c0=0xF800 (red), c1=0x001F (blue), indices=0
            putShort(0xF800.toShort())
            putShort(0x001F.toShort())
            putInt(0)
        }.array()
        val decDds = UniversalTextureDecoder.decodeToRgba8(dds, "spec.dds")
        assertNotNull("DDS DXT1 must decode", decDds)
        assertEquals(4, decDds!!.width)
        assertEquals(4, decDds.height)
        assertTrue(Color.red(decDds.pixels[0]) > 200)
    }

    @Test
    fun `render enhancement engine preserves dims for AA, blends interpolated frames, and round-trips TIFF`() {
        val w = 16
        val h = 16
        val b0 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val b1 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        // Paint high-contrast diagonal edge on b1
        for (i in 0 until w) b1.setPixel(i, i, Color.RED)

        val prevPixels = IntArray(w * h)
        b0.getPixels(prevPixels, 0, w, 0, 0, w, h)

        for (mode in listOf(AntiAliasingMode.FXAA, AntiAliasingMode.SMAA, AntiAliasingMode.TAA)) {
            val out = RenderEnhancementEngine.applyAntiAliasing(b1, prevPixels, mode)
            assertEquals(w, out.width)
            assertEquals(h, out.height)
            out.recycle()
        }

        val mid = RenderEnhancementEngine.interpolateFrames(b0, b1, 0.5f)
        assertEquals(w, mid.width)
        assertEquals(h, mid.height)
        val midPx = mid.getPixel(10, 2)
        assertTrue("Interpolated pixel should blend ~128 gray", Color.green(midPx) in 120..136)

        val tiffBytes = RenderEnhancementEngine.bitmapToTiffBytes(mid)
        val decoded = UniversalTextureDecoder.decodeToRgba8(tiffBytes, "frame.tif")
        assertNotNull(decoded)
        assertEquals(w, decoded!!.width)
        assertEquals(h, decoded.height)

        b0.recycle()
        b1.recycle()
        mid.recycle()
    }

    @Test
    fun `universal and project export directories persist independently without overwriting each other`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = KodanimaViewModel()
        vm.initializeWithContext(context)

        val universalUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMovies%2FKodanimaUniversal")
        val projectUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FProjetoAlpha")

        vm.setUniversalExportDirectoryUri(context, universalUri)
        vm.setProjectExportDirectoryUri(context, projectUri)
        vm.setExportDestinationMode(ExportDestinationMode.PROJECT)

        val state = vm.uiState.value
        assertEquals(universalUri.toString(), state.preferences.universalExportTreeUri)
        assertEquals(projectUri.toString(), state.project.exportDirectoryUri)
        assertEquals(ExportDestinationMode.PROJECT, state.exportDestinationMode)

        // Reload preferences from disk
        val reloadedPrefs = PreferencesStorageManager.loadPreferences(context)
        assertEquals(universalUri.toString(), reloadedPrefs.universalExportTreeUri)

        // Apply and reset Render Enhancement settings
        vm.applyRenderEnhancement(1920, 1080, AntiAliasingMode.TAA, true)
        assertEquals(RenderEnhancementSettings(1920, 1080, AntiAliasingMode.TAA, true, 24), vm.uiState.value.project.renderEnhancement)

        // JSON project round-trip keeps project exportDirectoryUri and renderEnhancement intact
        val json = FileImportExportManager.projectToJson(vm.uiState.value.project)
        val parsed = FileImportExportManager.projectFromJson(json)
        assertEquals(projectUri.toString(), parsed.exportDirectoryUri)
        assertEquals(1920, parsed.renderEnhancement.width)
        assertEquals(1080, parsed.renderEnhancement.height)
        assertEquals(AntiAliasingMode.TAA, parsed.renderEnhancement.antiAliasing)
        assertTrue(parsed.renderEnhancement.fpsInterpolationEnabled)

        vm.resetRenderEnhancement()
        assertEquals(vm.uiState.value.project.resolution.width, vm.uiState.value.project.renderEnhancement.width)
        assertFalse(vm.uiState.value.project.renderEnhancement.fpsInterpolationEnabled)
    }

    private fun rgbaBytes(pixels: IntArray): ByteArray {
        val out = ByteArray(pixels.size * 4)
        for (i in pixels.indices) {
            val px = pixels[i]
            out[i * 4] = ((px ushr 16) and 0xFF).toByte()
            out[i * 4 + 1] = ((px ushr 8) and 0xFF).toByte()
            out[i * 4 + 2] = (px and 0xFF).toByte()
            out[i * 4 + 3] = ((px ushr 24) and 0xFF).toByte()
        }
        return out
    }

    private fun encodePackBitsLiteral(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(raw.size - 1)
        out.write(raw)
        return out.toByteArray()
    }

    private fun encodeTiffLzw(raw: ByteArray): ByteArray {
        // Minimal MSB-first TIFF LZW stream: Clear(256), literal 9-bit bytes, EOI(257)
        var bitBuf = 0
        var bitCount = 0
        val out = ByteArrayOutputStream()
        fun emit(code: Int) {
            bitBuf = (bitBuf shl 9) or (code and 0x1FF)
            bitCount += 9
            while (bitCount >= 8) {
                bitCount -= 8
                out.write((bitBuf ushr bitCount) and 0xFF)
            }
        }
        emit(256)
        for (b in raw) emit(b.toInt() and 0xFF)
        emit(257)
        if (bitCount > 0) {
            out.write((bitBuf shl (8 - bitCount)) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun buildSingleStripTiff(w: Int, h: Int, compression: Int, payload: ByteArray): ByteArray {
        val ifdOffset = 8
        val entryCount = 11
        val ifdSize = 2 + entryCount * 12 + 4
        val bpsOffset = ifdOffset + ifdSize
        val pixelOffset = bpsOffset + 8
        val bb = ByteBuffer.allocate(pixelOffset + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put('I'.code.toByte()).put('I'.code.toByte()).putShort(42.toShort()).putInt(ifdOffset)
        fun putTag(tag: Int, type: Int, count: Int, valOrOff: Int) {
            bb.putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(valOrOff)
        }
        bb.position(ifdOffset)
        bb.putShort(entryCount.toShort())
        putTag(256, 4, 1, w)
        putTag(257, 4, 1, h)
        putTag(258, 3, 4, bpsOffset)
        putTag(259, 3, 1, compression)
        putTag(262, 3, 1, 2)
        putTag(273, 4, 1, pixelOffset)
        putTag(277, 3, 1, 4)
        putTag(278, 4, 1, h)
        putTag(279, 4, 1, payload.size)
        putTag(284, 3, 1, 1)
        putTag(338, 3, 1, 2)
        bb.putInt(0)
        bb.position(bpsOffset)
        repeat(4) { bb.putShort(8.toShort()) }
        bb.position(pixelOffset)
        bb.put(payload)
        return bb.array()
    }
}
