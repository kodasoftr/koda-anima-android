package com.kodanima.desktop

import com.google.gson.GsonBuilder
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

    fun constrainShapePoint(start: StrokePoint, end: StrokePoint, tool: ToolType): StrokePoint {
        val dx = end.x - start.x
        val dy = end.y - start.y
        return when (tool) {
            ToolType.LINE -> {
                val adx = abs(dx)
                val ady = abs(dy)
                when {
                    ady < adx * 0.42f -> end.copy(y = start.y)
                    adx < ady * 0.42f -> end.copy(x = start.x)
                    else -> {
                        val s = max(adx, ady)
                        end.copy(
                            x = start.x + if (dx >= 0f) s else -s,
                            y = start.y + if (dy >= 0f) s else -s
                        )
                    }
                }
            }
            ToolType.RECTANGLE, ToolType.CIRCLE -> {
                val s = max(abs(dx), abs(dy))
                end.copy(
                    x = start.x + if (dx >= 0f) s else -s,
                    y = start.y + if (dy >= 0f) s else -s
                )
            }
            else -> end
        }
    }

    fun pointInPolygon(px: Float, py: Float, poly: List<StrokePoint>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val xi = poly[i].x
            val yi = poly[i].y
            val xj = poly[j].x
            val yj = poly[j].y
            val intersect = ((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / ((yj - yi).let { if (abs(it) < 1e-6f) 1e-6f else it }) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    private fun pointToSegmentDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val vx = bx - ax
        val vy = by - ay
        val lenSq = vx * vx + vy * vy
        if (lenSq < 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * vx + (py - ay) * vy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + vx * t), py - (ay + vy * t))
    }

    fun splitStrokeByEraser(stroke: DrawingStroke, eraserPts: List<StrokePoint>, radius: Float): List<DrawingStroke> {
        if (stroke.points.isEmpty() || eraserPts.isEmpty()) return listOf(stroke)
        val kept = mutableListOf<DrawingStroke>()
        var current = mutableListOf<StrokePoint>()
        for (pt in stroke.points) {
            var hit = false
            for (i in eraserPts.indices) {
                val a = eraserPts[i]
                val b = if (i + 1 < eraserPts.size) eraserPts[i + 1] else a
                if (pointToSegmentDist(pt.x, pt.y, a.x, a.y, b.x, b.y) <= radius) {
                    hit = true
                    break
                }
            }
            if (hit) {
                if (current.size >= 2) kept.add(stroke.copy(id = java.util.UUID.randomUUID().toString(), points = current))
                current = mutableListOf()
            } else {
                current.add(pt.copy())
            }
        }
        if (current.size >= 2) kept.add(stroke.copy(id = java.util.UUID.randomUUID().toString(), points = current))
        return kept
    }

    fun splitStrokeByLasso(stroke: DrawingStroke, poly: List<StrokePoint>, eraseOutside: Boolean): List<DrawingStroke> {
        if (stroke.points.isEmpty() || poly.size < 3) return listOf(stroke)
        if (stroke.tool == ToolType.TEXT.name) {
            val p = stroke.points.first()
            val inside = pointInPolygon(p.x, p.y, poly)
            val erase = if (eraseOutside) !inside else inside
            return if (erase) emptyList() else listOf(stroke)
        }
        val kept = mutableListOf<DrawingStroke>()
        var current = mutableListOf<StrokePoint>()
        for (pt in stroke.points) {
            val inside = pointInPolygon(pt.x, pt.y, poly)
            val erase = if (eraseOutside) !inside else inside
            if (erase) {
                if (current.size >= 2) kept.add(stroke.copy(id = java.util.UUID.randomUUID().toString(), points = current))
                current = mutableListOf()
            } else {
                current.add(pt.copy())
            }
        }
        if (current.size >= 2) kept.add(stroke.copy(id = java.util.UUID.randomUUID().toString(), points = current))
        return kept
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

        g.color = AwtColor.WHITE
        g.fillRect(0, 0, w, h)

        for (k in page.panels) {
            val rx = k.x * w
            val ry = k.y * h
            val rw = k.w * w
            val rh = k.h * h
            if (k.screentoneEnabled) {
                g.color = AwtColor(30, 30, 36, 90)
                val step = max(10f, 24f - k.screentoneDensity * 16f)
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
            g.color = AwtColor.BLACK
            g.stroke = BasicStroke(max(2f, w * 0.003f))
            g.draw(Rectangle2D.Float(rx, ry, rw, rh))
        }

        for (ds in page.strokes) {
            drawStrokeAwt(g, ds, w.toFloat(), h.toFloat(), 1f, normalizedCoords = true)
        }

        for (b in page.balloons) {
            val bx = b.x * w
            val by = b.y * h
            val bw = b.w * w
            val bh = b.h * h
            g.color = AwtColor.WHITE
            g.fill(Ellipse2D.Float(bx, by, bw, bh))
            g.color = AwtColor.BLACK
            g.stroke = BasicStroke(max(2f, w * 0.0025f))
            g.draw(Ellipse2D.Float(bx, by, bw, bh))
            g.font = Font("SansSerif", Font.BOLD, max(16, (w * 0.022f).toInt()))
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
