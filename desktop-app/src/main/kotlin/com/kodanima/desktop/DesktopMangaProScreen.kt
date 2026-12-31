package com.kodanima.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kodanima.shared.animation.SharedPaperTextureKind
import com.kodanima.shared.canvas.SharedCanvasGeometry
import com.kodanima.shared.canvas.SharedPoint2D
import com.kodanima.shared.manga.SharedKomaRect
import com.kodanima.shared.manga.SharedMangaBalloonStyle
import com.kodanima.shared.manga.SharedMangaEngine
import com.kodanima.shared.manga.SharedMangaExtras
import com.kodanima.shared.manga.SharedMangaFontKind
import com.kodanima.shared.manga.SharedMangaKomaTemplate
import com.kodanima.shared.manga.SharedMangaPagePreset
import com.kodanima.shared.manga.SharedMangaTonePattern
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-featured Cross-Platform Manga Studio Editor powered by [SharedMangaEngine] and [SharedCanvasGeometry]:
 * - Multiple layers per page (Rascunho, Arte-Final, Retícula, Cor) with opacity, visibility & lock
 * - 6 Koma panel layout templates + Horizontal/Vertical panel split
 * - 6 procedural Screentone patterns (Dots, Horizontal, Diagonal, Crosshatch, Speed Lines)
 * - 5 Speech Balloon styles (Oval, Cloud, Burst/Shout, Narration Rect, Whisper Dashed) with text editing
 * - 1-bit Ink mode, stabilizer, lasso erase inside/outside, Undo, multi-page manager, B4/A4/A5/Webtoon presets
 * - Export current page PNG, Export ALL pages PNG sequence, and Export `.khq` JSON
 */
@Composable
fun DesktopMangaProScreen(
    project: MangaProject,
    palette: ResolvedPalette,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    var pageIdx by remember { mutableIntStateOf(0) }
    var activeLayerIdx by remember { mutableIntStateOf(0) }
    var selectedPanelIdx by remember { mutableIntStateOf(0) }
    var selectedBalloonIdx by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(ToolType.PEN) }
    var inkColorArgb by remember { mutableIntStateOf(0xFF000000.toInt()) }
    var brushSize by remember { mutableFloatStateOf(0.0045f) }
    var stabilizer by remember { mutableFloatStateOf(0.30f) }
    var oneBitInk by remember { mutableStateOf(false) }
    var eraseOutsideLasso by remember { mutableStateOf(false) }
    var balloonDraft by remember { mutableStateOf("Olá!") }
    var balloonStyle by remember { mutableStateOf(SharedMangaBalloonStyle.OVAL) }
    var status by remember { mutableStateOf("") }
    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val undoStack = remember { mutableStateListOf<List<DrawingStroke>>() }

    val page = project.pages.getOrElse(pageIdx) { project.pages.first() }
    if (page.layers.isEmpty()) {
        page.layers.add(Layer(name = "Rascunho", opacity = 0.6f))
        page.layers.add(Layer(name = "Arte-Final", opacity = 1f))
    }
    // Migrate legacy flat page.strokes into top layer once
    if (page.strokes.isNotEmpty()) {
        page.layers.last().strokes.addAll(page.strokes)
        page.strokes.clear()
    }
    val safeLayerIdx = activeLayerIdx.coerceIn(0, page.layers.lastIndex)
    val activeLayer = page.layers[safeLayerIdx]

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        // Top header bar
        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(42.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Home", tint = palette.text, modifier = Modifier.size(20.dp).clickable { onSave(); onBack() })
                Text("MANGA STUDIO PRO — ${project.name} (${project.width}×${project.height} • ${project.dpi} DPI)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.text)
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = {
                    DesktopStorage.chooseOpenFile("Abrir Projeto .khq", "khq")?.let { f ->
                        val imported = DesktopKhqArchive.loadProjectFromFile(f)
                        if (imported != null) {
                            project.name = imported.name
                            project.width = imported.width
                            project.height = imported.height
                            project.dpi = imported.dpi
                            project.paperArgb = imported.paperArgb
                            project.paperTextureKind = imported.paperTextureKind
                            project.pages.clear()
                            project.pages.addAll(imported.pages)
                            pageIdx = 0
                            tick++
                            onSave()
                            status = "KHQ importado: ${f.name}"
                        } else {
                            status = "Falha ao abrir KHQ."
                        }
                    }
                }) { Text("Abrir .khq", fontSize = 10.5.sp) }
                OutlinedButton(onClick = {
                    DesktopStorage.chooseSaveFile("Exportar Projeto .khq (ZIP Atômico)", "${project.name}.khq", "khq")?.let { f ->
                        DesktopKhqArchive.saveProjectAtomic(project, f)
                            .onSuccess {
                                status = "KHQ ZIP salvo: ${f.name}"
                                DesktopImageExportPort.revealInFileManager(f)
                            }
                            .onFailure { status = "Falha ao salvar KHQ." }
                    }
                }) { Text("Salvar .khq", fontSize = 10.5.sp) }
                OutlinedButton(onClick = {
                    DesktopStorage.chooseSaveFile("Exportar Página TIFF", "${project.name}_p${pageIdx + 1}.tiff", "tiff")?.let { f ->
                        val img = GeometryOps.renderMangaPageToBufferedImage(project, page)
                        if (DesktopImageExportPort.writeTiff(img, f)) {
                            status = "TIFF salvo: ${f.name}"
                            DesktopImageExportPort.revealInFileManager(f)
                        } else status = "Falha ao salvar TIFF."
                    }
                }) { Text("TIFF", fontSize = 10.5.sp) }
                OutlinedButton(onClick = {
                    DesktopStorage.chooseDirectory("Exportar Todas as Páginas PNG")?.let { dir ->
                        project.pages.forEachIndexed { i, p ->
                            val img = GeometryOps.renderMangaPageToBufferedImage(project, p)
                            ImageIO.write(img, "PNG", File(dir, "${project.name}_p${(i + 1).toString().padStart(2, '0')}.png"))
                        }
                        status = "${project.pages.size} páginas exportadas!"
                        DesktopImageExportPort.revealInFileManager(dir)
                    }
                }) { Text("Todas PNG", fontSize = 10.5.sp) }
                OutlinedButton(onClick = {
                    DesktopStorage.chooseSaveFile("Exportar Página PNG", "${project.name}_p${pageIdx + 1}.png", "png")?.let { f ->
                        val img = GeometryOps.renderMangaPageToBufferedImage(project, page)
                        ImageIO.write(img, "PNG", f)
                        status = "PNG salvo: ${f.name}"
                        DesktopImageExportPort.revealInFileManager(f)
                    }
                }) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PNG", fontSize = 10.5.sp)
                }
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left tools, templates, screentones, and balloons
            Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(232.dp).fillMaxHeight()) {
                Column(modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Ferramentas", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = palette.accent)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        listOf(ToolType.PEN, ToolType.ERASER, ToolType.LASSO, ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE).forEach { t ->
                            val sel = tool == t
                            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { tool = t }.padding(horizontal = 7.dp, vertical = 5.dp)) {
                                Text(t.shortcut, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (sel) palette.accentFg else palette.text)
                            }
                        }
                    }
                    Text("Espessura: ${(brushSize * 1000).roundToInt()}", fontSize = 10.sp, color = palette.textDim)
                    Slider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 0.0015f..0.025f)
                    Text("Estabilizador: ${(stabilizer * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                    Slider(value = stabilizer, onValueChange = { stabilizer = it }, valueRange = 0f..0.9f)
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(oneBitInk, { oneBitInk = it }); Text("Tinta 1-bit (P&B)", fontSize = 10.5.sp, color = palette.text) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(eraseOutsideLasso, { eraseOutsideLasso = it }); Text("Laço apaga FORA", fontSize = 10.5.sp, color = palette.text) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Cor:", fontSize = 10.sp, color = palette.textDim)
                        listOf(0xFF000000.toInt(), 0xFF1E88E5.toInt(), 0xFFE53935.toInt(), 0xFF607D8B.toInt(), 0xFFFFFFFF.toInt()).forEach { c ->
                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(c)).border(if (inkColorArgb == c) 2.dp else 1.dp, if (inkColorArgb == c) palette.accent else palette.border, CircleShape).clickable { inkColorArgb = c })
                        }
                    }
                    OutlinedButton(onClick = {
                        undoStack.removeLastOrNull()?.let { prev -> activeLayer.strokes.clear(); activeLayer.strokes.addAll(prev); tick++ }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Desfazer na Camada", fontSize = 10.5.sp) }

                    HorizontalDivider(color = palette.border)
                    Text("Templates de Quadros (Koma)", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = palette.accent)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        SharedMangaKomaTemplate.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { tpl ->
                                    Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(palette.panelAlt).clickable {
                                        page.panels.clear()
                                        SharedMangaEngine.generateKomaTemplate(tpl).forEach { r ->
                                            page.panels.add(KomaPanel(x = r.x, y = r.y, w = r.w, h = r.h, screentoneEnabled = r.tonePattern != SharedMangaTonePattern.NONE.id, screentoneDensity = r.toneDensity, tonePattern = r.tonePattern))
                                        }
                                        selectedPanelIdx = 0; tick++
                                    }.padding(horizontal = 5.dp, vertical = 4.dp)) {
                                        Text(tpl.labelPt, fontSize = 9.5.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    page.panels.getOrNull(selectedPanelIdx)?.let { selP ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = {
                                val (a, b) = SharedMangaEngine.splitPanelHorizontally(SharedKomaRect(selP.x, selP.y, selP.w, selP.h, selP.tonePattern, selP.screentoneDensity))
                                page.panels[selectedPanelIdx] = selP.copy(x = a.x, y = a.y, w = a.w, h = a.h)
                                page.panels.add(selectedPanelIdx + 1, KomaPanel(x = b.x, y = b.y, w = b.w, h = b.h, screentoneEnabled = selP.screentoneEnabled, tonePattern = selP.tonePattern))
                                tick++
                            }, modifier = Modifier.weight(1f)) { Text("Dividir H", fontSize = 9.5.sp) }
                            OutlinedButton(onClick = {
                                val (a, b) = SharedMangaEngine.splitPanelVertically(SharedKomaRect(selP.x, selP.y, selP.w, selP.h, selP.tonePattern, selP.screentoneDensity))
                                page.panels[selectedPanelIdx] = selP.copy(x = a.x, y = a.y, w = a.w, h = a.h)
                                page.panels.add(selectedPanelIdx + 1, KomaPanel(x = b.x, y = b.y, w = b.w, h = b.h, screentoneEnabled = selP.screentoneEnabled, tonePattern = selP.tonePattern))
                                tick++
                            }, modifier = Modifier.weight(1f)) { Text("Dividir V", fontSize = 9.5.sp) }
                        }
                        Text("Retícula (Quadro ${selectedPanelIdx + 1})", fontSize = 10.sp, color = palette.textDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            SharedMangaTonePattern.entries.forEach { tp ->
                                val active = selP.tonePattern == tp.id && (tp != SharedMangaTonePattern.NONE)
                                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (active) palette.accent else palette.panelAlt).clickable {
                                    selP.tonePattern = tp.id
                                    selP.screentoneEnabled = tp != SharedMangaTonePattern.NONE
                                    tick++
                                }.padding(horizontal = 5.dp, vertical = 3.dp)) {
                                    Text(tp.labelPt, fontSize = 9.sp, color = if (active) palette.accentFg else palette.text)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = palette.border)
                    Text("Balões de Fala", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = palette.accent)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        SharedMangaBalloonStyle.entries.forEach { st ->
                            val sel = balloonStyle == st
                            Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { balloonStyle = st }.padding(horizontal = 5.dp, vertical = 3.dp)) {
                                Text(st.labelPt, fontSize = 9.sp, color = if (sel) palette.accentFg else palette.text)
                            }
                        }
                    }
                    OutlinedTextField(value = balloonDraft, onValueChange = { balloonDraft = it }, singleLine = true, label = { Text("Texto", fontSize = 10.sp) }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = {
                        page.balloons.add(SpeechBalloon(x = 0.25f, y = 0.15f + (page.balloons.size % 4) * 0.12f, w = 0.30f, h = 0.14f, text = balloonDraft.ifBlank { "..." }, style = balloonStyle.id))
                        selectedBalloonIdx = page.balloons.lastIndex; tick++
                    }, modifier = Modifier.fillMaxWidth()) { Text("+ Inserir Balão", fontSize = 10.5.sp) }
                    page.balloons.getOrNull(selectedBalloonIdx)?.let { selB ->
                        Text("Balão ${selectedBalloonIdx + 1} selecionado", fontSize = 10.sp, color = palette.textDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("Esq" to -1, "Sem" to 0, "Dir" to 1).forEach { (lbl, dir) ->
                                val active = selB.tailDir == dir
                                Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(if (active) palette.accent else palette.panelAlt).clickable {
                                    selB.tailDir = dir; tick++
                                }.padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                                    Text("Cauda $lbl", fontSize = 8.5.sp, color = if (active) palette.accentFg else palette.text)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                            SharedMangaFontKind.entries.forEach { fk ->
                                val active = selB.fontFamily == fk.id
                                Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(if (active) palette.accent else palette.panelAlt).clickable {
                                    selB.fontFamily = fk.id; tick++
                                }.padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                                    Text(fk.name, fontSize = 8.5.sp, color = if (active) palette.accentFg else palette.text)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = {
                                selB.text = balloonDraft.ifBlank { selB.text }; tick++
                            }, modifier = Modifier.weight(1f)) { Text("Aplicar Texto", fontSize = 9.sp) }
                            OutlinedButton(onClick = {
                                page.balloons.removeAt(selectedBalloonIdx)
                                selectedBalloonIdx = (selectedBalloonIdx - 1).coerceAtLeast(0)
                                tick++
                            }) { Text("Excluir", fontSize = 9.sp, color = palette.danger) }
                        }
                    }
                    OutlinedButton(onClick = {
                        page.focusLinesEnabled = !page.focusLinesEnabled; tick++
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (page.focusLinesEnabled) "Linhas de Foco: ON" else "Linhas de Foco: OFF", fontSize = 10.sp)
                    }

                    if (status.isNotBlank()) Text(status, fontSize = 10.sp, color = Color(0xFF00E676))
                }
            }

            // Center Manga Page Canvas
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(palette.bg), contentAlignment = Alignment.Center) {
                val _t = tick
                var measured by remember { mutableStateOf(Size(560f, 790f)) }
                val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
                Canvas(
                    modifier = Modifier.fillMaxHeight(0.92f).width((if (aspect < 0.55f) 340f else 540f).dp)
                        .background(Color(project.paperArgb))
                        .pointerInput(page.id, safeLayerIdx, tool, oneBitInk, inkColorArgb, brushSize, stabilizer, eraseOutsideLasso) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val nx = (start.x / max(1f, measured.width)).coerceIn(0f, 1f)
                                    val ny = (start.y / max(1f, measured.height)).coerceIn(0f, 1f)
                                    // Select clicked panel or speech balloon automatically
                                    page.panels.indexOfFirst { nx in it.x..(it.x + it.w) && ny in it.y..(it.y + it.h) }.takeIf { it >= 0 }?.let { selectedPanelIdx = it }
                                    page.balloons.indexOfLast { nx in it.x..(it.x + it.w) && ny in it.y..(it.y + it.h) }.takeIf { it >= 0 }?.let { bi ->
                                        selectedBalloonIdx = bi
                                        balloonDraft = page.balloons[bi].text
                                    }
                                    if (!activeLayer.visible || activeLayer.locked) return@detectDragGestures
                                    val col = if (tool == ToolType.ERASER) 0xFFFF5E7E.toInt() else if (oneBitInk) SharedMangaEngine.threshold1BitInk(inkColorArgb) else inkColorArgb
                                    activeStroke = DrawingStroke(tool = tool.name, colorArgb = col, brushSize = brushSize, points = mutableListOf(StrokePoint(nx, ny, 1f)))
                                },
                                onDrag = { ch, _ ->
                                    ch.consume()
                                    val cur = activeStroke ?: return@detectDragGestures
                                    val nx = (ch.position.x / max(1f, measured.width)).coerceIn(0f, 1f)
                                    val ny = (ch.position.y / max(1f, measured.height)).coerceIn(0f, 1f)
                                    val nextPts = cur.points.toMutableList()
                                    when (tool) {
                                        ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE -> {
                                            val endPt = StrokePoint(nx, ny, 1f)
                                            if (nextPts.size >= 2) nextPts[1] = endPt else nextPts.add(endPt)
                                        }
                                        else -> {
                                            val last = nextPts.lastOrNull()
                                            val pt = if (last != null && tool != ToolType.ERASER && tool != ToolType.LASSO) {
                                                val s = SharedCanvasGeometry.stabilizePoint(SharedPoint2D(last.x, last.y, 1f), SharedPoint2D(nx, ny, 1f), stabilizer)
                                                StrokePoint(s.x, s.y, 1f)
                                            } else StrokePoint(nx, ny, 1f)
                                            nextPts.add(pt)
                                        }
                                    }
                                    activeStroke = cur.copy(points = nextPts)
                                },
                                onDragEnd = {
                                    val ds = activeStroke ?: return@detectDragGestures
                                    activeStroke = null
                                    undoStack.add(activeLayer.strokes.map { it.deepCopy() })
                                    when (ds.tool) {
                                        ToolType.ERASER.name -> {
                                            val next = mutableListOf<DrawingStroke>()
                                            activeLayer.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByEraser(s, ds.points, max(0.015f, brushSize * 2.2f))) }
                                            activeLayer.strokes.clear(); activeLayer.strokes.addAll(next)
                                        }
                                        ToolType.LASSO.name -> {
                                            val next = mutableListOf<DrawingStroke>()
                                            activeLayer.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByLasso(s, ds.points, eraseOutsideLasso)) }
                                            activeLayer.strokes.clear(); activeLayer.strokes.addAll(next)
                                        }
                                        else -> activeLayer.strokes.add(ds)
                                    }
                                    tick++
                                }
                            )
                        }
                ) {
                    measured = size
                    // Paper texture overlay matching PNG export
                    val paperTex = SharedPaperTextureKind.fromId(project.paperTextureKind)
                    if (paperTex != SharedPaperTextureKind.NONE) {
                        val step = max(12f, size.width / 36f)
                        when (paperTex) {
                            SharedPaperTextureKind.GRID_BLUE -> {
                                val gCol = Color(0x204285F4)
                                var xx = 0f; while (xx < size.width) { drawLine(gCol, Offset(xx, 0f), Offset(xx, size.height), 0.8f); xx += step }
                                var yy = 0f; while (yy < size.height) { drawLine(gCol, Offset(0f, yy), Offset(size.width, yy), 0.8f); yy += step }
                            }
                            SharedPaperTextureKind.RULED_NOTE -> {
                                var yy = step; while (yy < size.height) { drawLine(Color(0x1C282434), Offset(0f, yy), Offset(size.width, yy), 0.8f); yy += step }
                            }
                            else -> {
                                var yy = step * 0.5f
                                while (yy < size.height) {
                                    var xx = step * 0.5f
                                    while (xx < size.width) { drawCircle(Color(0x16282434), 0.9f, Offset(xx, yy)); xx += step }
                                    yy += step
                                }
                            }
                        }
                    }
                    // Panels + procedural screentone patterns
                    page.panels.forEachIndexed { pi, k ->
                        val rx = k.x * size.width; val ry = k.y * size.height
                        val rw = k.w * size.width; val rh = k.h * size.height
                        if (k.screentoneEnabled) {
                            val pat = SharedMangaTonePattern.fromId(k.tonePattern)
                            clipRect(rx, ry, rx + rw, ry + rh) {
                                val step = max(7f, 18f - k.screentoneDensity * 12f)
                                when (pat) {
                                    SharedMangaTonePattern.DOTS -> {
                                        var yy = ry + step * 0.5f
                                        while (yy < ry + rh) {
                                            var xx = rx + step * 0.5f
                                            while (xx < rx + rw) { drawCircle(Color(0x661C1C24), 1.8f, Offset(xx, yy)); xx += step }
                                            yy += step
                                        }
                                    }
                                    SharedMangaTonePattern.HORIZONTAL_LINES -> {
                                        var yy = ry + step * 0.5f
                                        while (yy < ry + rh) { drawLine(Color(0x551C1C24), Offset(rx, yy), Offset(rx + rw, yy), 1f); yy += step * 0.7f }
                                    }
                                    SharedMangaTonePattern.DIAGONAL_LINES -> {
                                        var d = -rh
                                        while (d < rw + rh) { drawLine(Color(0x551C1C24), Offset(rx + d, ry), Offset(rx + d - rh, ry + rh), 1f); d += step * 0.85f }
                                    }
                                    SharedMangaTonePattern.CROSSHATCH -> {
                                        var d = -rh
                                        while (d < rw + rh) {
                                            drawLine(Color(0x441C1C24), Offset(rx + d, ry), Offset(rx + d - rh, ry + rh), 0.9f)
                                            drawLine(Color(0x441C1C24), Offset(rx + d - rh, ry), Offset(rx + d, ry + rh), 0.9f)
                                            d += step
                                        }
                                    }
                                    SharedMangaTonePattern.SPEED_LINES -> {
                                        SharedMangaEngine.computeSpeedLineSegments(k.x, k.y, k.w, k.h, k.screentoneDensity).forEach { seg ->
                                            drawLine(Color(0xAA111118), Offset(seg[0] * size.width, seg[1] * size.height), Offset(seg[2] * size.width, seg[3] * size.height), 1.2f)
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                        val borderCol = if (pi == selectedPanelIdx) palette.accent else Color.Black
                        drawRect(borderCol, Offset(rx, ry), Size(rw, rh), style = Stroke(if (pi == selectedPanelIdx) 2.8f else 2.2f))
                    }

                    // Optional radial focus lines (Shuchusen)
                    if (page.focusLinesEnabled) {
                        com.kodanima.shared.manga.SharedMangaExtras.computeRadialFocusLines(0.5f, 0.5f, page.focusLinesCount).forEach { seg ->
                            drawLine(Color(0x99101018), Offset(seg[0] * size.width, seg[1] * size.height), Offset(seg[2] * size.width, seg[3] * size.height), 1.3f)
                        }
                    }

                    // All visible page layers + live stroke
                    page.layers.forEach { layer ->
                        if (!layer.visible || layer.opacity <= 0.01f) return@forEach
                        val liveStroke = activeStroke
                        val strokes = if (layer === activeLayer && liveStroke != null) layer.strokes + liveStroke else layer.strokes
                        strokes.forEach { ds ->
                            if (ds.points.isEmpty()) return@forEach
                            val col = Color(ds.colorArgb).copy(alpha = (ds.opacity * layer.opacity).coerceIn(0f, 1f))
                            val sw = max(1.4f, ds.brushSize * size.width)
                            when (ds.tool) {
                                ToolType.LINE.name -> if (ds.points.size >= 2) drawLine(col, Offset(ds.points.first().x * size.width, ds.points.first().y * size.height), Offset(ds.points.last().x * size.width, ds.points.last().y * size.height), sw, StrokeCap.Round)
                                ToolType.RECTANGLE.name -> if (ds.points.size >= 2) {
                                    val a = ds.points.first(); val z = ds.points.last()
                                    drawRect(col, Offset(min(a.x, z.x) * size.width, min(a.y, z.y) * size.height), Size(kotlin.math.abs(z.x - a.x) * size.width, kotlin.math.abs(z.y - a.y) * size.height), style = Stroke(sw))
                                }
                                ToolType.CIRCLE.name -> if (ds.points.size >= 2) {
                                    val a = ds.points.first(); val z = ds.points.last()
                                    drawOval(col, Offset(min(a.x, z.x) * size.width, min(a.y, z.y) * size.height), Size(kotlin.math.abs(z.x - a.x) * size.width, kotlin.math.abs(z.y - a.y) * size.height), style = Stroke(sw))
                                }
                                else -> if (ds.points.size >= 2) {
                                    val p = Path()
                                    p.moveTo(ds.points[0].x * size.width, ds.points[0].y * size.height)
                                    for (i in 1 until ds.points.size) p.lineTo(ds.points[i].x * size.width, ds.points[i].y * size.height)
                                    drawPath(p, col, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                    }

                    // Speech balloons (5 styles + tail geometry + font family)
                    page.balloons.forEachIndexed { bi, b ->
                        val bx = b.x * size.width; val by = b.y * size.height
                        val bw = b.w * size.width; val bh = b.h * size.height
                        val borderColor = if (bi == selectedBalloonIdx) palette.accent else Color.Black
                        val borderWidth = if (bi == selectedBalloonIdx) 2.6f else 2f
                        when (SharedMangaBalloonStyle.fromId(b.style)) {
                            SharedMangaBalloonStyle.RECT -> {
                                drawRect(Color.White, Offset(bx, by), Size(bw, bh))
                                drawRect(borderColor, Offset(bx, by), Size(bw, bh), style = Stroke(borderWidth))
                            }
                            SharedMangaBalloonStyle.DASHED -> {
                                drawOval(Color.White, Offset(bx, by), Size(bw, bh))
                                drawOval(borderColor, Offset(bx, by), Size(bw, bh), style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                            }
                            SharedMangaBalloonStyle.BURST -> {
                                val pts = SharedMangaEngine.computeBurstBalloonPoints(bx + bw * 0.5f, by + bh * 0.5f, bw * 0.56f, bh * 0.56f)
                                val p = Path().apply {
                                    moveTo(pts[0].first, pts[0].second)
                                    for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
                                    close()
                                }
                                drawPath(p, Color.White)
                                drawPath(p, borderColor, style = Stroke(borderWidth))
                            }
                            SharedMangaBalloonStyle.CLOUD -> {
                                drawOval(Color.White, Offset(bx, by), Size(bw, bh))
                                drawOval(borderColor, Offset(bx, by), Size(bw, bh), style = Stroke(borderWidth))
                                drawCircle(Color.White, 6f, Offset(bx + bw * 0.25f, by + bh + 8f))
                                drawCircle(borderColor, 6f, Offset(bx + bw * 0.25f, by + bh + 8f), style = Stroke(1.5f))
                            }
                            else -> {
                                drawOval(Color.White, Offset(bx, by), Size(bw, bh))
                                drawOval(borderColor, Offset(bx, by), Size(bw, bh), style = Stroke(borderWidth))
                            }
                        }
                        val tailPts = SharedMangaExtras.computeBalloonTailPoints(bx, by, bw, bh, b.tailDir)
                        if (tailPts.size == 3) {
                            val tailPath = Path().apply {
                                moveTo(tailPts[0].first, tailPts[0].second)
                                lineTo(tailPts[1].first, tailPts[1].second)
                                lineTo(tailPts[2].first, tailPts[2].second)
                                close()
                            }
                            drawPath(tailPath, Color.White)
                            drawPath(tailPath, borderColor, style = Stroke(borderWidth))
                        }
                        val fontFam = when (b.fontFamily) {
                            SharedMangaFontKind.SERIF.id -> FontFamily.Serif
                            SharedMangaFontKind.MONO.id -> FontFamily.Monospace
                            else -> FontFamily.SansSerif
                        }
                        val scaledSp = (11f * b.fontSizeScale.coerceIn(0.6f, 2f)).sp
                        val layout = textMeasurer.measure(b.text, style = TextStyle(color = Color.Black, fontSize = scaledSp, fontWeight = FontWeight.Bold, fontFamily = fontFam))
                        drawText(layout, topLeft = Offset(bx + (bw - layout.size.width) * 0.5f, by + (bh - layout.size.height) * 0.5f))
                    }
                }
            }

            // Right Pages + Layers + Page Presets
            Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(214.dp).fillMaxHeight()) {
                Column(modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Camadas (${page.layers.size})", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = palette.accent, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Add, "Nova camada", tint = palette.accent, modifier = Modifier.size(18.dp).clickable {
                            page.layers.add(Layer(name = "Camada ${page.layers.size + 1}"))
                            activeLayerIdx = page.layers.lastIndex; tick++
                        })
                    }
                    Slider(value = activeLayer.opacity, onValueChange = { activeLayer.opacity = it; tick++ }, valueRange = 0f..1f)
                    page.layers.indices.reversed().forEach { li ->
                        val l = page.layers[li]
                        val sel = li == safeLayerIdx
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .background(if (sel) palette.accent.copy(alpha = 0.28f) else palette.panelAlt)
                                .clickable { activeLayerIdx = li; tick++ }.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(if (l.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = palette.text, modifier = Modifier.size(14.dp).clickable { l.visible = !l.visible; tick++ })
                            Text(l.name, fontSize = 10.5.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(if (l.locked) Icons.Default.Lock else Icons.Default.LockOpen, null, tint = palette.textDim, modifier = Modifier.size(13.dp).clickable { l.locked = !l.locked; tick++ })
                            if (page.layers.size > 1) {
                                Icon(Icons.Default.Delete, null, tint = palette.danger, modifier = Modifier.size(13.dp).clickable {
                                    page.layers.removeAt(li); activeLayerIdx = 0; tick++
                                })
                            }
                        }
                    }

                    HorizontalDivider(color = palette.border)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Páginas (${project.pages.size})", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = palette.text, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Add, "Nova Página", tint = palette.accent, modifier = Modifier.size(18.dp).clickable {
                            project.pages.add(MangaPage(title = "Página ${project.pages.size + 1}"))
                            pageIdx = project.pages.lastIndex; tick++
                        })
                    }
                    project.pages.forEachIndexed { pi, p ->
                        val sel = pi == pageIdx
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .background(if (sel) palette.accent else palette.panelAlt)
                                .clickable { pageIdx = pi; activeLayerIdx = 0; tick++ }.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.title, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ContentCopy, null, tint = if (sel) palette.accentFg else palette.textDim, modifier = Modifier.size(13.dp).clickable {
                                project.pages.add(pi + 1, MangaPage(title = "${p.title} Cópia", panels = p.panels.map { it.copy() }.toMutableList(), balloons = p.balloons.map { it.copy() }.toMutableList(), layers = p.layers.map { it.deepCopy() }.toMutableList()))
                                tick++
                            })
                        }
                    }

                    HorizontalDivider(color = palette.border)
                    Text("Formato da Página", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.textDim)
                    SharedMangaPagePreset.entries.forEach { pr ->
                        Text("${pr.labelPt} (${pr.widthPx}×${pr.heightPx})", fontSize = 9.5.sp, color = palette.accent, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(palette.panelAlt).clickable {
                            project.width = pr.widthPx; project.height = pr.heightPx; project.dpi = pr.dpi; tick++
                            status = "Formato: ${pr.labelPt}"
                        }.padding(horizontal = 6.dp, vertical = 4.dp))
                    }
                }
            }
        }
    }
}
