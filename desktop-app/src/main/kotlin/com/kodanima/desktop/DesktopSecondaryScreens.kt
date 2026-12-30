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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kodanima.shared.HardwareAccelerationProfile
import javax.imageio.ImageIO
import kotlin.math.max

@Composable
fun DesktopHomeScreen(
    workspace: SavedDesktopWorkspace,
    palette: ResolvedPalette,
    hw: HardwareAccelerationProfile,
    lanIp: String,
    isCoopActive: Boolean,
    peerCount: Int,
    onOpenAnim: (Int) -> Unit,
    onOpenManga: (Int) -> Unit,
    onCreateAnim: (String, Int, Int, Int) -> Unit,
    onCreateManga: (String) -> Unit,
    onDeleteAnim: (Int) -> Unit,
    onDeleteManga: (Int) -> Unit,
    onImportProject: () -> Unit,
    onNavigate: (AppScreen) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var showNewModal by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(palette.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text("K", color = palette.accentFg, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Kodanima 2D Studio", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = palette.text)
                    Text("Kotlin Compose Nativo • ${hw.platform} • ${hw.backend.name}", fontSize = 11.5.sp, color = palette.textDim)
                }
                OutlinedButton(onClick = { onNavigate(AppScreen.NETWORK_STUDIO) }) {
                    Icon(Icons.Default.Wifi, null, tint = if (isCoopActive) Color(0xFF00E676) else palette.text, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isCoopActive) "$lanIp ($peerCount)" else "LAN / Online", color = palette.text, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(palette.panelAlt).clickable { onNavigate(AppScreen.SETTINGS) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Settings, "Configurações", tint = palette.text, modifier = Modifier.size(20.dp))
                }
            }

            // Live LAN Banner
            Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (isCoopActive) Color(0xFF00E676) else palette.textDim))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Modo Online & Servidor Local (Compatível com Android)", fontWeight = FontWeight.SemiBold, color = palette.text, fontSize = 13.5.sp)
                        Text("IP: $lanIp • TCP 8765 / UDP 8766", fontSize = 11.5.sp, color = palette.textDim)
                    }
                    Button(
                        onClick = { onNavigate(AppScreen.NETWORK_STUDIO) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text(if (isCoopActive) "Abrir Sala" else "Conectar") }
                }
            }

            // Tabs + Search Bar
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val animSel = tab == 0
                Button(
                    onClick = { tab = 0 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (animSel) palette.accent else palette.panelAlt,
                        contentColor = if (animSel) palette.accentFg else palette.text
                    )
                ) { Text("Animação 2D (${workspace.animProjects.size})") }
                val mangaSel = tab == 1
                Button(
                    onClick = { tab = 1 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mangaSel) palette.accent else palette.panelAlt,
                        contentColor = if (mangaSel) palette.accentFg else palette.text
                    )
                ) { Text("Manga Studio (${workspace.mangaProjects.size})") }
                Spacer(Modifier.weight(1f))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Buscar projeto...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.width(240.dp)
                )
            }

            // Project Cards Grid
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val q = search.trim().lowercase()
                if (tab == 0) {
                    val items = workspace.animProjects.mapIndexed { idx, p -> idx to p }.filter { q.isEmpty() || it.second.name.lowercase().contains(q) }
                    for (row in items.chunked(3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { (idx, p) ->
                                Surface(
                                    color = palette.panel,
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                    modifier = Modifier.weight(1f).clickable { onOpenAnim(idx) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        p.frames.firstOrNull()?.let { f0 ->
                                            FrameThumbnailCanvas(p, f0, Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(8.dp)))
                                        }
                                        Text(p.name, fontWeight = FontWeight.Bold, color = palette.text, fontSize = 14.sp)
                                        Text("${p.width}×${p.height} • ${p.fps} FPS • ${p.frames.size} quadros", fontSize = 11.sp, color = palette.textDim)
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Button(onClick = { onOpenAnim(idx) }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) {
                                                Text("Abrir Estúdio", fontSize = 11.5.sp)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(20.dp).clickable { onDeleteAnim(idx) })
                                        }
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    val items = workspace.mangaProjects.mapIndexed { idx, p -> idx to p }.filter { q.isEmpty() || it.second.name.lowercase().contains(q) }
                    for (row in items.chunked(3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { (idx, mp) ->
                                Surface(
                                    color = palette.panel,
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                    modifier = Modifier.weight(1f).clickable { onOpenManga(idx) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(8.dp)).background(Color.White))
                                        Text(mp.name, fontWeight = FontWeight.Bold, color = palette.text, fontSize = 14.sp)
                                        Text("${mp.width}×${mp.height} • ${mp.dpi} DPI • ${mp.pages.size} págs", fontSize = 11.sp, color = palette.textDim)
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Button(onClick = { onOpenManga(idx) }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) {
                                                Text("Abrir Mangá", fontSize = 11.5.sp)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(20.dp).clickable { onDeleteManga(idx) })
                                        }
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        // Minimalist rounded-square FABs matching mobile Home
        Row(
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(palette.panelAlt).border(1.2.dp, palette.border, RoundedCornerShape(16.dp)).clickable(onClick = onImportProject),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.UploadFile, "Importar Projeto", tint = palette.text, modifier = Modifier.size(24.dp)) }
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(palette.accent).clickable { showNewModal = true },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Add, "Novo Projeto", tint = palette.accentFg, modifier = Modifier.size(26.dp)) }
        }
    }

    if (showNewModal) {
        var name by remember { mutableStateOf(if (tab == 0) "Animação ${workspace.animProjects.size + 1}" else "Mangá ${workspace.mangaProjects.size + 1}") }
        var fpsText by remember { mutableStateOf("12") }
        var resIdx by remember { mutableIntStateOf(0) }
        val resList = listOf(Triple("HD 1280×720", 1280, 720), Triple("FHD 1920×1080", 1920, 1080), Triple("1080×1080", 1080, 1080))
        Dialog(onDismissRequest = { showNewModal = false }) {
            Surface(color = palette.panel, shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent)) {
                Column(modifier = Modifier.padding(18.dp).width(340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (tab == 0) "Novo Projeto 2D" else "Novo Mangá (.khq)", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 15.sp)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (tab == 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            resList.forEachIndexed { idx, (lbl, _, _) ->
                                val sel = idx == resIdx
                                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { resIdx = idx }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                    Text(lbl, fontSize = 10.sp, color = if (sel) palette.accentFg else palette.text)
                                }
                            }
                        }
                        OutlinedTextField(value = fpsText, onValueChange = { fpsText = it }, label = { Text("FPS (1 a 120)") }, singleLine = true, modifier = Modifier.width(120.dp))
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showNewModal = false }) { Text("Cancelar") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val clean = name.trim().ifEmpty { "Sem título" }
                                if (tab == 0) {
                                    val (_, w, h) = resList[resIdx]
                                    val fps = fpsText.trim().toIntOrNull()?.coerceIn(1, 120) ?: 12
                                    onCreateAnim(clean, w, h, fps)
                                } else onCreateManga(clean)
                                showNewModal = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                        ) { Text("Criar") }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopMangaScreen(
    project: MangaProject,
    palette: ResolvedPalette,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    var pageIdx by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(ToolType.PEN) }
    var brushSize by remember { mutableStateOf(0.004f) }
    var status by remember { mutableStateOf("") }
    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val undoStack = remember { mutableStateListOf<List<DrawingStroke>>() }

    val page = project.pages.getOrElse(pageIdx) { project.pages.first() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(42.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Home", tint = palette.text, modifier = Modifier.size(20.dp).clickable { onSave(); onBack() })
                Text("MANGA STUDIO — ${project.name} (${project.width}×${project.height})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = palette.text)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        val file = DesktopStorage.chooseSaveFile("Exportar Página PNG", "${project.name}_p${pageIdx + 1}.png", "png")
                        if (file != null) {
                            val img = GeometryOps.renderMangaPageToBufferedImage(project, page)
                            ImageIO.write(img, "PNG", file)
                            status = "PNG salvo: ${file.name}"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Exportar PNG", fontSize = 11.5.sp)
                }
            }
        }
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(204.dp).fillMaxHeight()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ferramentas de Mangá", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.accent)
                    listOf(ToolType.PEN, ToolType.ERASER, ToolType.LASSO).forEach { t ->
                        val sel = tool == t
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { tool = t }.padding(8.dp)) {
                            Text(t.labelPt, fontSize = 11.5.sp, color = if (sel) palette.accentFg else palette.text)
                        }
                    }
                    Text("Espessura", fontSize = 11.sp, color = palette.textDim)
                    Slider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 0.002f..0.025f)
                    OutlinedButton(onClick = {
                        undoStack.removeLastOrNull()?.let { prev -> page.strokes.clear(); page.strokes.addAll(prev); tick++ }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Desfazer") }
                    OutlinedButton(onClick = {
                        page.panels.add(KomaPanel(x = 0.1f, y = 0.1f, w = 0.35f, h = 0.25f)); tick++
                    }, modifier = Modifier.fillMaxWidth()) { Text("+ Quadro Koma") }
                    OutlinedButton(onClick = {
                        page.balloons.add(SpeechBalloon(x = 0.35f, y = 0.35f, w = 0.26f, h = 0.14f, text = "Olá!")); tick++
                    }, modifier = Modifier.fillMaxWidth()) { Text("+ Balão de Fala") }
                    if (status.isNotBlank()) Text(status, fontSize = 10.5.sp, color = Color(0xFF00E676))
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight().background(palette.bg), contentAlignment = Alignment.Center) {
                val _t = tick
                var measured by remember { mutableStateOf(Size(600f, 840f)) }
                Canvas(
                    modifier = Modifier.fillMaxHeight(0.92f).width(540.dp).background(Color.White)
                        .pointerInput(page.id) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val nx = (start.x / max(1f, measured.width)).coerceIn(0f, 1f)
                                    val ny = (start.y / max(1f, measured.height)).coerceIn(0f, 1f)
                                    activeStroke = DrawingStroke(tool = tool.name, colorArgb = if (tool == ToolType.ERASER) 0xFFFF5E7E.toInt() else 0xFF000000.toInt(), brushSize = brushSize, points = mutableListOf(StrokePoint(nx, ny, 1f)))
                                },
                                onDrag = { ch, _ ->
                                    ch.consume()
                                    val cur = activeStroke ?: return@detectDragGestures
                                    val nx = (ch.position.x / max(1f, measured.width)).coerceIn(0f, 1f)
                                    val ny = (ch.position.y / max(1f, measured.height)).coerceIn(0f, 1f)
                                    activeStroke = cur.copy(points = (cur.points + StrokePoint(nx, ny, 1f)).toMutableList())
                                },
                                onDragEnd = {
                                    val ds = activeStroke ?: return@detectDragGestures
                                    activeStroke = null
                                    undoStack.add(page.strokes.map { it.deepCopy() })
                                    if (ds.tool == ToolType.ERASER.name) {
                                        val next = mutableListOf<DrawingStroke>()
                                        page.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByEraser(s, ds.points, max(0.015f, brushSize * 2f))) }
                                        page.strokes.clear(); page.strokes.addAll(next)
                                    } else if (ds.tool == ToolType.LASSO.name) {
                                        val next = mutableListOf<DrawingStroke>()
                                        page.strokes.forEach { s -> next.addAll(GeometryOps.splitStrokeByLasso(s, ds.points, false)) }
                                        page.strokes.clear(); page.strokes.addAll(next)
                                    } else {
                                        page.strokes.add(ds)
                                    }
                                    tick++
                                }
                            )
                        }
                ) {
                    measured = size
                    for (k in page.panels) {
                        if (k.screentoneEnabled) {
                            val step = 14f
                            var yy = k.y * size.height + step * 0.5f
                            while (yy < (k.y + k.h) * size.height) {
                                var xx = k.x * size.width + step * 0.5f
                                while (xx < (k.x + k.w) * size.width) {
                                    drawCircle(Color(0x55202028), 2f, Offset(xx, yy))
                                    xx += step
                                }
                                yy += step
                            }
                        }
                        drawRect(Color.Black, Offset(k.x * size.width, k.y * size.height), Size(k.w * size.width, k.h * size.height), style = Stroke(2.2f))
                    }
                    (page.strokes + listOfNotNull(activeStroke)).forEach { ds ->
                        if (ds.points.size >= 2) {
                            val p = Path()
                            p.moveTo(ds.points[0].x * size.width, ds.points[0].y * size.height)
                            for (i in 1 until ds.points.size) p.lineTo(ds.points[i].x * size.width, ds.points[i].y * size.height)
                            drawPath(p, Color(ds.colorArgb), style = Stroke(max(1.5f, ds.brushSize * size.width), cap = StrokeCap.Round))
                        }
                    }
                    for (b in page.balloons) {
                        drawOval(Color.White, Offset(b.x * size.width, b.y * size.height), Size(b.w * size.width, b.h * size.height))
                        drawOval(Color.Black, Offset(b.x * size.width, b.y * size.height), Size(b.w * size.width, b.h * size.height), style = Stroke(2f))
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopSettingsScreen(
    prefs: DesktopPreferences,
    palette: ResolvedPalette,
    hw: HardwareAccelerationProfile,
    onPrefsUpdated: () -> Unit,
    onBack: () -> Unit
) {
    var probe by remember { mutableStateOf(VideoExporterDesktop.probeFfmpeg()) }
    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(46.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = palette.text, modifier = Modifier.size(20.dp).clickable(onClick = onBack))
                Spacer(Modifier.width(10.dp))
                Text("Configurações — Kodanima Desktop", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.text)
            }
        }
        Column(modifier = Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Modo de Estúdio Padrão", fontWeight = FontWeight.Bold, color = palette.accent)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkspaceMode.entries.forEach { m ->
                            val sel = prefs.workspaceMode == m.name
                            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { prefs.workspaceMode = m.name; onPrefsUpdated() }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(m.labelPt, color = if (sel) palette.accentFg else palette.text, fontSize = 12.sp)
                            }
                        }
                    }
                    Text("Linha do Tempo (Heritage)", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimelineLayoutMode.entries.forEach { tl ->
                            val sel = prefs.timelineLayout == tl.name
                            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { prefs.timelineLayout = tl.name; onPrefsUpdated() }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(tl.labelPt, color = if (sel) palette.accentFg else palette.text, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("12 Temas de Cores (Koda Anima)", fontWeight = FontWeight.Bold, color = palette.accent)
                    for (row in KodanimaThemePreset.entries.chunked(4)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { kt ->
                                val sel = prefs.themeId == kt.id
                                Box(
                                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color(kt.panelHex))
                                        .border(if (sel) 2.dp else 1.dp, if (sel) Color(kt.accentHex) else palette.border, RoundedCornerShape(10.dp))
                                        .clickable { prefs.themeId = kt.id; prefs.customBgHex = null; prefs.customPanelHex = null; prefs.customAccentHex = null; onPrefsUpdated() }
                                        .padding(10.dp)
                                ) {
                                    Text(kt.namePt, color = Color(kt.textHex), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }

            Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Movie, null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Hardware & Exportação de Vídeo (Windows / Linux)", fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { probe = VideoExporterDesktop.probeFfmpeg(forceRefresh = true) }) { Text("Redetectar") }
                    }
                    Text("SO: ${hw.platform} • CPU: ${hw.cpuName} (${hw.cpuCores} threads)", fontSize = 12.sp, color = palette.text)
                    Text("GPU: ${hw.gpuName} [${hw.gpuVendor}] • Backend: ${hw.backend.name}", fontSize = 12.sp, color = palette.text)
                    Text("Direct3D: ${hw.direct3DAvailable} • Vulkan: ${hw.vulkanAvailable} • OpenGL: ${hw.openGlAvailable}", fontSize = 11.5.sp, color = palette.textDim)
                    HorizontalDivider(color = palette.border)
                    Text("FFmpeg: ${if (probe.isAvailable) probe.ffmpegPath else "Não encontrado (use GIF/PNG ou instale ffmpeg)"}", fontSize = 12.sp, color = if (probe.isAvailable) Color(0xFF00E676) else Color(0xFFFFB74D))
                    Text("Encoders disponíveis: ${probe.availableEncoders.joinToString(", ") { it.labelPt }}", fontSize = 11.sp, color = palette.textDim)
                }
            }
        }
    }
}

@Composable
fun DesktopNetworkScreen(
    coop: DesktopCoopNetwork,
    prefs: DesktopPreferences,
    project: AnimationProject?,
    discovered: List<DiscoveredRoom>,
    peers: List<ConnectedPeer>,
    logs: List<String>,
    palette: ResolvedPalette,
    onClearLogs: () -> Unit,
    onOpenEditor: () -> Unit,
    onBack: () -> Unit
) {
    val clip = LocalClipboardManager.current
    var roomName by remember { mutableStateOf("Sala Kodanima Desktop") }
    var ip by remember { mutableStateOf("192.168.0.10") }
    var portTxt by remember { mutableStateOf("${DesktopCoopNetwork.TCP_PORT}") }
    val localIp = remember { coop.localLanIp() }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(46.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = palette.text, modifier = Modifier.size(20.dp).clickable(onClick = onBack))
                Spacer(Modifier.width(10.dp))
                Text("Rede LAN / Online — Cooperação com Android", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                if (coop.isConnected || coop.isHosting) {
                    Button(onClick = onOpenEditor, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) { Text("Desenhar Juntos") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { coop.stopAll() }) { Text("Desconectar", color = palette.danger) }
                }
            }
        }
        Row(modifier = Modifier.fillMaxSize().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = palette.panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hospedar Sala (TCP 8765 / UDP 8766)", fontWeight = FontWeight.Bold, color = palette.text)
                        OutlinedTextField(value = roomName, onValueChange = { roomName = it }, label = { Text("Nome da Sala") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                coop.startHost(roomName, prefs.artistId, prefs.artistName, project?.fps ?: 12, project?.frames?.size ?: 1)
                            }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) { Text("Hospedar Sala") }
                            OutlinedButton(onClick = { clip.setText(AnnotatedString("$localIp:${DesktopCoopNetwork.TCP_PORT}")) }) {
                                Text("Copiar IP:Porta")
                            }
                        }
                        Text("Seu IP local: $localIp:${DesktopCoopNetwork.TCP_PORT}", fontSize = 11.5.sp, color = palette.secondary)
                    }
                }
                Surface(color = palette.panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Conectar por IP (LAN / Internet / Tailscale)", fontWeight = FontWeight.Bold, color = palette.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = portTxt, onValueChange = { portTxt = it }, label = { Text("Porta") }, singleLine = true, modifier = Modifier.width(90.dp))
                        }
                        Button(onClick = {
                            coop.joinRoom(ip.trim(), portTxt.trim().toIntOrNull() ?: DesktopCoopNetwork.TCP_PORT, prefs.artistName)
                        }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) { Text("Conectar") }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = palette.panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Salas Descobertas (${discovered.size})", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { coop.startDiscoveryListener() }) { Text("Atualizar", fontSize = 10.5.sp) }
                        }
                        if (discovered.isEmpty()) Text("Escutando beacons UDP 8766...", fontSize = 11.sp, color = palette.textDim)
                        discovered.forEach { r ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.roomName, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text("${r.hostName} • ${r.hostIp}:${r.hostPort}", color = palette.textDim, fontSize = 10.5.sp)
                                }
                                Button(onClick = { coop.joinRoom(r.hostIp, r.hostPort, prefs.artistName) }) { Text("Entrar", fontSize = 11.sp) }
                            }
                        }
                    }
                }
                Surface(color = palette.panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Log (${peers.size} conectados)", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = onClearLogs) { Text("Limpar", fontSize = 10.5.sp) }
                        }
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            logs.asReversed().take(50).forEach { line ->
                                Text(line, fontSize = 10.5.sp, color = palette.textDim)
                            }
                        }
                    }
                }
            }
        }
    }
}
