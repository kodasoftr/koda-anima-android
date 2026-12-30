package com.kodanima.desktop

import com.google.gson.GsonBuilder
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedPoint2D
import com.kodanima.shared.canvas.SharedToolKind
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object GeometryOps {

    private fun StrokePoint.toShared(): SharedPoint2D = SharedPoint2D(x, y, pressure)
    private fun SharedPoint2D.toDesktop(): StrokePoint = StrokePoint(x, y, pressure)
    private fun List<StrokePoint>.toShared(): List<SharedPoint2D> = map { it.toShared() }

    fun constrainShapePoint(start: StrokePoint, end: StrokePoint, tool: ToolType): StrokePoint =
        SharedCanvasGeometry.constrainShapePoint(
            tool = SharedToolKind.fromId(tool.name),
            start = start.toShared(),
            end = end.toShared(),
            shiftHeld = true
        ).toDesktop()

    fun pointInPolygon(px: Float, py: Float, poly: List<StrokePoint>): Boolean =
        SharedCanvasGeometry.isPointInPolygon(px, py, poly.toShared())

    fun splitStrokeByEraser(stroke: DrawingStroke, eraserPts: List<StrokePoint>, radius: Float): List<DrawingStroke> {
        if (stroke.points.isEmpty() || eraserPts.isEmpty()) return listOf(stroke)
        if (stroke.tool == ToolType.TEXT.name) {
            val p = stroke.points.first()
            val erased = eraserPts.any { ep -> hypot(p.x - ep.x, p.y - ep.y) <= radius }
            return if (erased) emptyList() else listOf(stroke)
        }
        var currentRuns: List<List<SharedPoint2D>> = listOf(stroke.points.toShared())
        for (ep in eraserPts) {
            val nextRuns = ArrayList<List<SharedPoint2D>>(currentRuns.size)
            for (run in currentRuns) {
                nextRuns.addAll(SharedCanvasGeometry.splitPolylineByEraser(run, ep.x, ep.y, radius))
            }
            currentRuns = nextRuns
            if (currentRuns.isEmpty()) return emptyList()
        }
        return currentRuns.map { run ->
            stroke.copy(
                id = java.util.UUID.randomUUID().toString(),
                points = run.map { it.toDesktop() }.toMutableList()
            )
        }
    }

    fun splitStrokeByLasso(stroke: DrawingStroke, poly: List<StrokePoint>, eraseOutside: Boolean): List<DrawingStroke> {
        if (stroke.points.isEmpty() || poly.size < 3) return listOf(stroke)
        val sharedPoly = poly.toShared()
        if (stroke.tool == ToolType.TEXT.name) {
            val p = stroke.points.first()
            val inside = SharedCanvasGeometry.isPointInPolygon(p.x, p.y, sharedPoly)
            val erase = if (eraseOutside) !inside else inside
            return if (erase) emptyList() else listOf(stroke)
        }
        val sourcePts = when (stroke.tool) {
            ToolType.LINE.name, ToolType.RECTANGLE.name, ToolType.CIRCLE.name ->
                SharedCanvasGeometry.expandShapeOutlineToPolyline(SharedToolKind.fromId(stroke.tool), stroke.points.toShared())
            else -> stroke.points.toShared()
        }
        val split = SharedCanvasGeometry.clipPolylineByPolygon(sourcePts, sharedPoly)
        val keptRuns = if (eraseOutside) split.insideRuns else split.outsideRuns
        val effectiveTool = when (stroke.tool) {
            ToolType.LINE.name, ToolType.RECTANGLE.name, ToolType.CIRCLE.name -> ToolType.PEN.name
            else -> stroke.tool
        }
        return keptRuns.map { run ->
            stroke.copy(
                id = java.util.UUID.randomUUID().toString(),
                tool = effectiveTool,
                points = run.map { it.toDesktop() }.toMutableList()
            )
        }
    }

    fun renderFrameToBufferedImage(project: AnimationProject, frame: AnimationFrame, outW: Int, outH: Int): BufferedImage {
        val img = BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_CONTROL_PURE)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        g.color = AwtColor(project.backgroundArgb, true)
        g.fillRect(0, 0, outW, outH)

        val sx = outW.toFloat() / max(1, project.width)
        val sy = outH.toFloat() / max(1, project.height)
        for (layer in frame.layers) {
            if (!layer.visible || layer.isFolder || layer.opacity <= 0.01f) continue
            for (ds in layer.strokes) {
                drawStrokeAwt(g, ds, sx, sy, layer.opacity)
            }
        }
        g.dispose()
        return img
    }

    fun renderMangaPageToBufferedImage(project: MangaProject, page: MangaPage): BufferedImage {
        val w = project.width.coerceIn(400, 4096)
        val h = project.height.coerceIn(400, 4096)
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        g.color = AwtColor(project.paperArgb, true)
        g.fillRect(0, 0, w, h)

        for (k in page.panels) {
            val rx = k.x * w
            val ry = k.y * h
            val rw = k.w * w
            val rh = k.h * h
            if (k.screentoneEnabled) {
                val pat = com.kodanima.shared.manga.SharedMangaTonePattern.fromId(k.tonePattern)
                val step = max(10f, 24f - k.screentoneDensity * 16f)
                val oldClip = g.clip
                g.clip(Rectangle2D.Float(rx, ry, rw, rh))
                when (pat) {
                    com.kodanima.shared.manga.SharedMangaTonePattern.HORIZONTAL_LINES -> {
                        g.color = AwtColor(30, 30, 36, 95)
                        g.stroke = BasicStroke(max(1f, w * 0.0012f))
                        var yy = ry + step * 0.5f
                        while (yy < ry + rh) { g.draw(Line2D.Float(rx, yy, rx + rw, yy)); yy += step * 0.7f }
                    }
                    com.kodanima.shared.manga.SharedMangaTonePattern.DIAGONAL_LINES -> {
                        g.color = AwtColor(30, 30, 36, 95)
                        g.stroke = BasicStroke(max(1f, w * 0.0012f))
                        var d = -rh
                        while (d < rw + rh) { g.draw(Line2D.Float(rx + d, ry, rx + d - rh, ry + rh)); d += step * 0.85f }
                    }
                    com.kodanima.shared.manga.SharedMangaTonePattern.CROSSHATCH -> {
                        g.color = AwtColor(30, 30, 36, 80)
                        g.stroke = BasicStroke(max(1f, w * 0.001f))
                        var d = -rh
                        while (d < rw + rh) {
                            g.draw(Line2D.Float(rx + d, ry, rx + d - rh, ry + rh))
                            g.draw(Line2D.Float(rx + d - rh, ry, rx + d, ry + rh))
                            d += step
                        }
                    }
                    com.kodanima.shared.manga.SharedMangaTonePattern.SPEED_LINES -> {
                        g.color = AwtColor(20, 20, 28, 175)
                        g.stroke = BasicStroke(max(1.2f, w * 0.0018f))
                        com.kodanima.shared.manga.SharedMangaEngine.computeSpeedLineSegments(k.x, k.y, k.w, k.h, k.screentoneDensity).forEach { seg ->
                            g.draw(Line2D.Float(seg[0] * w, seg[1] * h, seg[2] * w, seg[3] * h))
                        }
                    }
                    else -> {
                        g.color = AwtColor(30, 30, 36, 95)
                        var yy = ry + step * 0.5f
                        while (yy < ry + rh) {
                            var xx = rx + step * 0.5f
                            while (xx < rx + rw) {
                                g.fill(Ellipse2D.Float(xx - 2.2f, yy - 2.2f, 4.4f, 4.4f))
                                xx += step
                            }
                            yy += step
                        }
                    }
                }
                g.clip = oldClip
            }
            g.color = AwtColor.BLACK
            g.stroke = BasicStroke(max(2f, w * 0.003f))
            g.draw(Rectangle2D.Float(rx, ry, rw, rh))
        }

        // Optional radial focus lines (Shuchusen)
        if (page.focusLinesEnabled) {
            g.color = AwtColor(16, 16, 24, 155)
            g.stroke = BasicStroke(max(1.2f, w * 0.0018f))
            com.kodanima.shared.manga.SharedMangaExtras.computeRadialFocusLines(0.5f, 0.5f, page.focusLinesCount).forEach { seg ->
                g.draw(Line2D.Float(seg[0] * w, seg[1] * h, seg[2] * w, seg[3] * h))
            }
        }

        // Draw layered strokes (plus any legacy flat page.strokes)
        for (layer in page.layers) {
            if (!layer.visible || layer.opacity <= 0.01f) continue
            for (ds in layer.strokes) {
                drawStrokeAwt(g, ds, w.toFloat(), h.toFloat(), layer.opacity, normalizedCoords = true)
            }
        }
        for (ds in page.strokes) {
            drawStrokeAwt(g, ds, w.toFloat(), h.toFloat(), 1f, normalizedCoords = true)
        }

        for (b in page.balloons) {
            val bx = b.x * w
            val by = b.y * h
            val bw = b.w * w
            val bh = b.h * h
            val strokeW = max(2f, w * 0.0025f)
            when (com.kodanima.shared.manga.SharedMangaBalloonStyle.fromId(b.style)) {
                com.kodanima.shared.manga.SharedMangaBalloonStyle.RECT -> {
                    g.color = AwtColor.WHITE; g.fill(Rectangle2D.Float(bx, by, bw, bh))
                    g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW); g.draw(Rectangle2D.Float(bx, by, bw, bh))
                }
                com.kodanima.shared.manga.SharedMangaBalloonStyle.BURST -> {
                    val pts = com.kodanima.shared.manga.SharedMangaEngine.computeBurstBalloonPoints(bx + bw * 0.5f, by + bh * 0.5f, bw * 0.56f, bh * 0.56f)
                    val poly = java.awt.Polygon(pts.map { it.first.toInt() }.toIntArray(), pts.map { it.second.toInt() }.toIntArray(), pts.size)
                    g.color = AwtColor.WHITE; g.fillPolygon(poly)
                    g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW); g.drawPolygon(poly)
                }
                com.kodanima.shared.manga.SharedMangaBalloonStyle.DASHED -> {
                    g.color = AwtColor.WHITE; g.fill(Ellipse2D.Float(bx, by, bw, bh))
                    g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f, floatArrayOf(12f, 8f), 0f); g.draw(Ellipse2D.Float(bx, by, bw, bh))
                }
                com.kodanima.shared.manga.SharedMangaBalloonStyle.CLOUD -> {
                    g.color = AwtColor.WHITE; g.fill(Ellipse2D.Float(bx, by, bw, bh))
                    g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW); g.draw(Ellipse2D.Float(bx, by, bw, bh))
                    g.color = AwtColor.WHITE; g.fill(Ellipse2D.Float(bx + bw * 0.25f - 8f, by + bh + 4f, 16f, 16f))
                    g.color = AwtColor.BLACK; g.draw(Ellipse2D.Float(bx + bw * 0.25f - 8f, by + bh + 4f, 16f, 16f))
                }
                else -> {
                    g.color = AwtColor.WHITE; g.fill(Ellipse2D.Float(bx, by, bw, bh))
                    g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW); g.draw(Ellipse2D.Float(bx, by, bw, bh))
                }
            }
            val tailPts = com.kodanima.shared.manga.SharedMangaExtras.computeBalloonTailPoints(bx, by, bw, bh, b.tailDir)
            if (tailPts.size == 3) {
                val tailPoly = java.awt.Polygon(tailPts.map { it.first.toInt() }.toIntArray(), tailPts.map { it.second.toInt() }.toIntArray(), 3)
                g.color = AwtColor.WHITE; g.fillPolygon(tailPoly)
                g.color = AwtColor.BLACK; g.stroke = BasicStroke(strokeW); g.drawPolygon(tailPoly)
            }
            val fontSize = max(14, (w * 0.022f * b.fontSizeScale.coerceIn(0.6f, 2f)).toInt())
            g.font = Font(b.fontFamily.ifBlank { "SansSerif" }, Font.BOLD, fontSize)
            val fm = g.fontMetrics
            val tx = bx + (bw - fm.stringWidth(b.text)) * 0.5f
            val ty = by + (bh + fm.ascent - fm.descent) * 0.5f
            g.drawString(b.text, tx, ty)
        }

        g.dispose()
        return img
    }

    private fun drawStrokeAwt(
        g: Graphics2D,
        ds: DrawingStroke,
        sx: Float,
        sy: Float,
        layerOpacity: Float,
        normalizedCoords: Boolean = false
    ) {
        if (ds.points.isEmpty()) return
        val baseColor = AwtColor(ds.colorArgb, true)
        val alpha = (baseColor.alpha / 255f * ds.opacity * layerOpacity).coerceIn(0f, 1f)
        g.color = AwtColor(baseColor.red, baseColor.green, baseColor.blue, (alpha * 255f).toInt())
        val baseW = if (normalizedCoords && ds.brushSize < 0.25f) ds.brushSize * sx else ds.brushSize * sx
        g.stroke = BasicStroke(max(1f, baseW), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)

        when (ds.tool) {
            ToolType.TEXT.name -> {
                val txt = ds.text ?: return
                val p = ds.points.first()
                g.font = Font("SansSerif", Font.BOLD, max(12, (max(10f, ds.brushSize * 2.4f) * sx).toInt()))
                g.drawString(txt, p.x * sx, p.y * sy)
            }
            ToolType.LINE.name -> if (ds.points.size >= 2) {
                val a = ds.points.first()
                val z = ds.points.last()
                g.draw(Line2D.Float(a.x * sx, a.y * sy, z.x * sx, z.y * sy))
            }
            ToolType.RECTANGLE.name -> if (ds.points.size >= 2) {
                val a = ds.points.first()
                val z = ds.points.last()
                val rx = min(a.x, z.x) * sx
                val ry = min(a.y, z.y) * sy
                g.draw(Rectangle2D.Float(rx, ry, abs(z.x - a.x) * sx, abs(z.y - a.y) * sy))
            }
            ToolType.CIRCLE.name -> if (ds.points.size >= 2) {
                val a = ds.points.first()
                val z = ds.points.last()
                val rad = hypot((z.x - a.x) * sx, (z.y - a.y) * sy)
                g.draw(Ellipse2D.Float(a.x * sx - rad, a.y * sy - rad, rad * 2f, rad * 2f))
            }
            else -> {
                if (ds.points.size == 1) {
                    val p = ds.points.first()
                    val r = max(1f, baseW * p.pressure * 0.5f)
                    g.fill(Ellipse2D.Float(p.x * sx - r, p.y * sy - r, r * 2f, r * 2f))
                } else {
                    val path = Path2D.Float()
                    path.moveTo((ds.points[0].x * sx).toDouble(), (ds.points[0].y * sy).toDouble())
                    for (i in 1 until ds.points.size) {
                        path.lineTo((ds.points[i].x * sx).toDouble(), (ds.points[i].y * sy).toDouble())
                    }
                    g.draw(path)
                }
            }
        }
    }
}

object DesktopStorage {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun configFile(): File {
        val os = System.getProperty("os.name").lowercase()
        val base = when {
            os.contains("win") -> System.getenv("APPDATA")?.let { File(it) }
            else -> System.getenv("XDG_CONFIG_HOME")?.let { File(it) }
                ?: System.getProperty("user.home")?.let { File(it, ".config") }
        } ?: File(".")
        val dir = File(base, "Kodanima2D")
        dir.mkdirs()
        return File(dir, "workspace.json")
    }

    fun load(): SavedDesktopWorkspace {
        val file = configFile()
        if (file.exists()) {
            runCatching {
                val parsed = gson.fromJson(file.readText(Charsets.UTF_8), SavedDesktopWorkspace::class.java)
                if (parsed != null) return parsed
            }
        }
        return SavedDesktopWorkspace()
    }

    fun save(ws: SavedDesktopWorkspace) {
        runCatching {
            configFile().writeText(gson.toJson(ws), Charsets.UTF_8)
        }
    }

    fun toJson(obj: Any): String = gson.toJson(obj)
    fun <T> fromJson(json: String, clazz: Class<T>): T? = runCatching { gson.fromJson(json, clazz) }.getOrNull()

    fun chooseSaveFile(title: String, defaultName: String, ext: String): File? {
        val chooser = JFileChooser()
        chooser.dialogTitle = title
        chooser.selectedFile = File(defaultName)
        chooser.fileFilter = FileNameExtensionFilter("*.$ext", ext)
        return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
            val f = chooser.selectedFile
            if (f.name.lowercase().endsWith(".$ext")) f else File(f.parentFile, "${f.name}.$ext")
        } else null
    }

    fun chooseDirectory(title: String): File? {
        val chooser = JFileChooser()
        chooser.dialogTitle = title
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    fun chooseOpenFile(title: String, vararg exts: String): File? {
        val chooser = JFileChooser()
        chooser.dialogTitle = title
        if (exts.isNotEmpty()) {
            chooser.fileFilter = FileNameExtensionFilter(exts.joinToString(", ") { "*.$it" }, *exts)
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }
}
