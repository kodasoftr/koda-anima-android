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
    onOpen3D: (Int) -> Unit = {},
    onCreateAnim: (String, Int, Int, Int) -> Unit,
    onCreateManga: (String) -> Unit,
    onCreate3D: (String) -> Unit = {},
    onDeleteAnim: (Int) -> Unit,
    onDeleteManga: (Int) -> Unit,
    onDelete3D: (Int) -> Unit = {},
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
                val s3dSel = tab == 2
                Button(
                    onClick = { tab = 2 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (s3dSel) palette.accent else palette.panelAlt,
                        contentColor = if (s3dSel) palette.accentFg else palette.text
                    )
                ) { Text("Studio 3D (${workspace.scene3dProjects.size})") }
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
                } else if (tab == 1) {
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
                                        Box(Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(8.dp)).background(Color(mp.paperArgb)))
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
                } else {
                    val items = workspace.scene3dProjects.mapIndexed { idx, p -> idx to p }.filter { q.isEmpty() || it.second.name.lowercase().contains(q) }
                    for (row in items.chunked(3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { (idx, sp) ->
                                Surface(
                                    color = palette.panel,
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                    modifier = Modifier.weight(1f).clickable { onOpen3D(idx) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF10131C)), contentAlignment = Alignment.Center) {
                                            Text("3D", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = palette.secondary)
                                        }
                                        Text(sp.name, fontWeight = FontWeight.Bold, color = palette.text, fontSize = 14.sp)
                                        Text("${sp.objects.size} objetos 3D • Malhas OBJ / UV", fontSize = 11.sp, color = palette.textDim)
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Button(onClick = { onOpen3D(idx) }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) {
                                                Text("Abrir 3D", fontSize = 11.5.sp)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(20.dp).clickable { onDelete3D(idx) })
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
        var modalMode by remember { mutableIntStateOf(tab) }
        var name by remember(modalMode) {
            mutableStateOf(
                when (modalMode) {
                    0 -> "Animação ${workspace.animProjects.size + 1}"
                    1 -> "Mangá ${workspace.mangaProjects.size + 1}"
                    else -> "Cena 3D ${workspace.scene3dProjects.size + 1}"
                }
            )
        }
        var fpsText by remember { mutableStateOf("12") }
        var resIdx by remember { mutableIntStateOf(0) }
        var useCustomRes by remember { mutableStateOf(false) }
        var customW by remember { mutableStateOf("1280") }
        var customH by remember { mutableStateOf("720") }
        val resList = listOf(
            Triple("HD 720p (16:9)", 1280, 720),
            Triple("Full HD 1080p (16:9)", 1920, 1080),
            Triple("Instagram Post (1:1)", 1080, 1080),
            Triple("Stories / TikTok (9:16)", 1080, 1920),
            Triple("Clássico 4:3", 1024, 768),
            Triple("Rápido / Leve (16:9)", 640, 360),
            Triple("Pixel Art (1:1)", 320, 320)
        )
        val selW = if (useCustomRes) customW.toIntOrNull()?.coerceIn(64, 4096) ?: 1280 else resList[resIdx].second
        val selH = if (useCustomRes) customH.toIntOrNull()?.coerceIn(64, 4096) ?: 720 else resList[resIdx].third
        val selFps = fpsText.trim().toIntOrNull()?.coerceIn(1, 120) ?: 12

        Dialog(onDismissRequest = { showNewModal = false }) {
            Surface(
                color = palette.panel,
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.85f))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp).width(400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Criar Novo Projeto", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 16.sp)
                            Text(
                                when (modalMode) {
                                    0 -> "${selW}×${selH} px • $selFps FPS"
                                    1 -> "Mangá / HQ (.khq) • 300 DPI"
                                    else -> "Cena Studio 3D • OBJ / STL / PLY / UV"
                                },
                                fontSize = 11.sp,
                                color = palette.accent
                            )
                        }
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(palette.panelAlt).clickable { showNewModal = false },
                            contentAlignment = Alignment.Center
                        ) { Text("✕", fontSize = 12.sp, color = palette.textDim) }
                    }

                    // Mode toggle segmented bar (matching Android Create New Project modal!)
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.bg).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf("2D Animation" to 0, "Manga Studio" to 1, "Studio 3D" to 2).forEach { (lbl, idx) ->
                            val sel = modalMode == idx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accent else Color.Transparent)
                                    .clickable { modalMode = idx }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) palette.accentFg else palette.textDim)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nome do Projeto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (modalMode == 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Resolução", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.text, modifier = Modifier.weight(1f))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (useCustomRes) palette.accent.copy(alpha = 0.25f) else palette.panelAlt)
                                    .border(1.dp, if (useCustomRes) palette.accent else palette.border, RoundedCornerShape(8.dp))
                                    .clickable { useCustomRes = !useCustomRes }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("+ Personalizada", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (useCustomRes) palette.accent else palette.text)
                            }
                        }

                        if (useCustomRes) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(value = customW, onValueChange = { customW = it }, label = { Text("Largura (px)") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = customH, onValueChange = { customH = it }, label = { Text("Altura (px)") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                resList.forEachIndexed { idx, (lbl, rw, rh) ->
                                    val sel = idx == resIdx
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (sel) palette.accent else palette.panelAlt)
                                            .border(1.dp, if (sel) palette.accent else palette.border.copy(alpha = 0.6f), RoundedCornerShape(9.dp))
                                            .clickable { resIdx = idx }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(lbl, fontSize = 11.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) palette.accentFg else palette.text, modifier = Modifier.weight(1f))
                                        Text("${rw}×${rh}", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = if (sel) palette.accentFg.copy(alpha = 0.9f) else palette.textDim)
                                    }
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = fpsText,
                                onValueChange = { fpsText = it },
                                label = { Text("FPS") },
                                singleLine = true,
                                modifier = Modifier.width(82.dp)
                            )
                            Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(6, 8, 12, 15, 24, 30, 60).forEach { pf ->
                                    val sel = selFps == pf
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (sel) palette.accent else palette.panelAlt)
                                            .clickable { fpsText = pf.toString() }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Text("$pf", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (sel) palette.accentFg else palette.text)
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showNewModal = false }) { Text("Cancelar") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val clean = name.trim().ifEmpty { "Sem título" }
                                when (modalMode) {
                                    0 -> onCreateAnim(clean, selW, selH, selFps)
                                    1 -> onCreateManga(clean)
                                    else -> onCreate3D(clean)
                                }
                                showNewModal = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                        ) { Text("Criar Projeto") }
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
    var threeWheelOpen by remember { mutableStateOf(false) }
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
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("12 Temas de Cores (Koda Anima)", fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { threeWheelOpen = true }) { Text("Editor 3 Rodas", fontSize = 11.sp) }
                    }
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
                    HorizontalDivider(color = palette.border)
                    Text("Idioma (Cross-Platform)", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.kodanima.shared.canvas.SharedAppLanguage.entries.forEach { lang ->
                            val sel = prefs.languageCode == lang.code
                            Box(
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accent else palette.panelAlt)
                                    .clickable { prefs.languageCode = lang.code; onPrefsUpdated() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(lang.label, color = if (sel) palette.accentFg else palette.text, fontSize = 11.sp)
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

            val caps = remember { com.kodanima.shared.detectPlatformCapabilities() }
            Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("APIs Nativas Portadas (${caps.platform.uppercase()})", fontWeight = FontWeight.Bold, color = palette.accent)
                    Text(
                        "Microfone WAV: ${if (caps.liveMicRecording) "OK" else "Sem mic"} • Playback Áudio: ${if (caps.audioPlayback) "OK" else "Indisponível"} • Onda Real WAV: ${if (caps.realWaveformExtraction) "OK" else "Não"}",
                        fontSize = 11.5.sp, color = palette.text
                    )
                    Text(
                        "Arquivo .KHQ (ZIP Atômico): OK • Exportação TIFF: OK • Anti-Aliasing FXAA/SMAA/TAA: OK • Interpolação: OK",
                        fontSize = 11.5.sp, color = palette.text
                    )
                    Text(
                        "Diálogos Nativos: ${if (caps.nativeFileDialogs) "OK" else "Swing"} • Clipboard: ${if (caps.systemClipboard) "OK" else "Não"} • Abrir Pasta: ${if (caps.fileManagerReveal) "OK" else "Não"} • LAN TCP/UDP: OK",
                        fontSize = 11.5.sp, color = palette.textDim
                    )
                }
            }
        }
    }
    if (threeWheelOpen) {
        ThreeWheelThemeDialog(
            palette = palette,
            onApply = { bg, pnl, acc ->
                prefs.customBgHex = bg
                prefs.customPanelHex = pnl
                prefs.customAccentHex = acc
                onPrefsUpdated()
                threeWheelOpen = false
            },
            onResetPreset = {
                prefs.customBgHex = null
                prefs.customPanelHex = null
                prefs.customAccentHex = null
                onPrefsUpdated()
                threeWheelOpen = false
            },
            onDismiss = { threeWheelOpen = false }
        )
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
