package com.example.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.MangaExportFormat
import com.example.engine.MangaExportScope
import com.example.engine.MangaExportShareEngine
import com.example.engine.MangaPreferencesStore
import com.example.model.KodanimaTheme
import com.example.model.KomaDrawTool
import com.example.model.MangaProject
import com.example.model.PanelTemplateKind
import com.example.model.VectorPanelFrame
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Save & Share Modal strictly for Manga Studio:
 * - Scope: Página Atual / Todas as Páginas
 * - Format: PNG / JPG / PDF / ZIP
 * - Save .khq Project, Save to User Folder (SAF / MediaStore), and Android Share Sheet (`FileProvider`).
 */
@Composable
fun MangaSaveAndShareModal(
    project: MangaProject,
    exportFolderUri: String?,
    theme: KodanimaTheme,
    onPickExportFolder: () -> Unit,
    onSaveKhqProject: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val panelBg = Color(theme.panel)
    val textCol = Color(theme.text)
    val accentCol = Color(theme.accent)

    var exportScope by remember { mutableStateOf(MangaExportScope.ACTIVE_PAGE) }
    var format by remember {
        val last = MangaPreferencesStore.getLastExportFormat(context)
        mutableStateOf(MangaExportFormat.entries.firstOrNull { it.id == last } ?: MangaExportFormat.PNG)
    }
    var isBusy by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg),
            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f)),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("manga_save_share_modal")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Salvar & Compartilhar", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textCol)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textCol.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
                    }
                }

                // Scope Selector
                Text("Escopo da Exportação", fontSize = 10.5.sp, color = textCol.copy(alpha = 0.75f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MangaExportScope.entries.forEach { sc ->
                        val sel = exportScope == sc
                        val label = if (sc == MangaExportScope.ALL_PAGES) "${sc.labelPt} (${project.pages.size})" else sc.labelPt
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { exportScope = sc }
                                .testTag("manga_export_scope_${sc.id}"),
                            color = if (sel) accentCol.copy(alpha = 0.22f) else textCol.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, if (sel) accentCol else textCol.copy(alpha = 0.2f))
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                                Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (sel) accentCol else textCol)
                            }
                        }
                    }
                }

                // Format Selector
                Text("Formato de Saída", fontSize = 10.5.sp, color = textCol.copy(alpha = 0.75f))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MangaExportFormat.entries.forEach { fmt ->
                        val sel = format == fmt
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    format = fmt
                                    MangaPreferencesStore.setLastExportFormat(context, fmt.id)
                                }
                                .testTag("manga_export_format_${fmt.id}"),
                            color = if (sel) OrangeAccent.copy(alpha = 0.22f) else textCol.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else textCol.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = fmt.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) OrangeAccent else textCol,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // Target folder selector
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = textCol.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, textCol.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pasta de Destino", fontSize = 9.5.sp, color = textCol.copy(alpha = 0.65f))
                            Text(
                                text = if (exportFolderUri.isNullOrBlank()) "Galeria / Downloads (Padrão)" else "Pasta SAF selecionada",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textCol
                            )
                        }
                        OutlinedButton(onClick = onPickExportFolder, modifier = Modifier.heightIn(min = 38.dp)) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pasta", fontSize = 10.sp)
                        }
                    }
                }

                HorizontalDivider(color = textCol.copy(alpha = 0.12f))

                if (isBusy) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accentCol)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Renderizando páginas...", fontSize = 11.sp, color = textCol)
                    }
                }

                // Save .khq Project
                OutlinedButton(
                    onClick = {
                        onSaveKhqProject()
                        onDismiss()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("manga_save_khq_button")
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Salvar Projeto (.khq)", fontWeight = FontWeight.Bold, color = NeonGreen)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            isBusy = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    MangaExportShareEngine.saveToUserFolder(
                                        context = context,
                                        project = project,
                                        scope = exportScope,
                                        format = format,
                                        folderTreeUri = exportFolderUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                    )
                                }
                                isBusy = false
                                Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                if (res.success) onDismiss()
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("manga_save_to_folder_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = accentCol, contentColor = Color(theme.bg))
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Salvar Pasta", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            isBusy = true
                            scope.launch {
                                val shared = withContext(Dispatchers.IO) {
                                    MangaExportShareEngine.exportToCacheForShare(
                                        context = context,
                                        project = project,
                                        scope = exportScope,
                                        format = format
                                    )
                                }
                                isBusy = false
                                if (shared != null) {
                                    val (uri, mime, _) = shared
                                    val chooser = MangaExportShareEngine.buildShareIntent(context, uri, mime, project.name)
                                    context.startActivity(chooser)
                                    onDismiss()
                                } else {
                                    Toast.makeText(context, "Falha ao gerar arquivo para compartilhar.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("manga_share_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = OrangeAccent, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Compartilhar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

internal val KOMA_BORDER_COLORS = listOf(0xFF101218L, 0xFF455A64L, 0xFFE53935L, 0xFF00D2FFL, 0xFFFFFFFFL)

/**
 * Combined Small UI Koma Panels Dialog:
 * - Freeform direct canvas draw tools (`RECT`, `OVAL`, `POLYGON`, `LASSO`)
 * - Default Window Border Thickness (1..32 px) & quick presets + Apply to All
 * - Quick Page Templates with configurable X/Y gutters
 * - Selected Koma inspector (border width/color, opaque backing, lock, "Desenhar Dentro", clear content, delete full).
 */
@Composable
fun MangaPanelsControlDialog(
    selectedPanel: VectorPanelFrame?,
    activeDrawTool: KomaDrawTool,
    theme: KodanimaTheme,
    onSelectDrawTool: (KomaDrawTool) -> Unit,
    onApplyTemplate: (PanelTemplateKind, Float, Float) -> Unit,
    onUpdatePanel: (VectorPanelFrame) -> Unit,
    onEnterPanelMaskMode: (String) -> Unit,
    onDeletePanel: (String) -> Unit,
    onDismiss: () -> Unit,
    onQuickSplitPanel: ((preset: String, gutterPx: Float) -> Unit)? = null,
    hasAnyPanels: Boolean = selectedPanel != null,
    defaultBorderWidth: Float = 5f,
    onChangeDefaultBorderWidth: ((Float) -> Unit)? = null,
    onApplyBorderToAll: ((Float, Long?) -> Unit)? = null,
    onClearPanelContent: ((String) -> Unit)? = null,
    onDeletePanelFull: ((String) -> Unit)? = null
) {
    val panelBg = Color(theme.panel)
    val textCol = Color(theme.text)
    val accentCol = Color(theme.accent)

    var gutterX by remember { mutableStateOf("24") }
    var gutterY by remember { mutableStateOf("28") }
    var splitGutterPx by remember { mutableFloatStateOf(24f) }
    var localDefaultBw by remember(defaultBorderWidth) { mutableFloatStateOf(defaultBorderWidth.coerceIn(1f, 32f)) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg),
            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f)),
            modifier = Modifier
                .widthIn(max = 430.dp)
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("manga_panels_control_dialog")
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quadros Vetoriais (Koma)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textCol)
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textCol.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                    }
                }

                // 1. Freeform Direct Draw Tools
                Text("Desenhar Koma Livre na Folha", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = OrangeAccent)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KomaDrawTool.entries.forEach { tool ->
                        val sel = activeDrawTool == tool
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectDrawTool(tool) }
                                .testTag("manga_koma_draw_${tool.id}"),
                            color = if (sel) OrangeAccent.copy(alpha = 0.22f) else textCol.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else textCol.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = tool.labelPt,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) OrangeAccent else textCol,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // 1b. Default Window Border Thickness for New & All Panels
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = textCol.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, textCol.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Grossura da Janela (Novos): ${localDefaultBw.roundToInt()} px",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textCol
                            )
                            if (onApplyBorderToAll != null && hasAnyPanels) {
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onApplyBorderToAll(localDefaultBw, selectedPanel?.borderColor)
                                        }
                                        .testTag("manga_dialog_apply_all_borders"),
                                    color = OrangeAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.65f))
                                ) {
                                    Text(
                                        text = "Aplicar Todos",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OrangeAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Slider(
                            value = localDefaultBw.coerceIn(1f, 32f),
                            onValueChange = { v ->
                                localDefaultBw = v
                                onChangeDefaultBorderWidth?.invoke(v)
                            },
                            valueRange = 1f..32f,
                            modifier = Modifier.testTag("manga_dialog_default_border_slider"),
                            colors = SliderDefaults.colors(thumbColor = accentCol, activeTrackColor = accentCol)
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(2f, 5f, 10f, 16f, 24f).forEach { px ->
                                val isSel = kotlin.math.abs(localDefaultBw - px) < 0.8f
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            localDefaultBw = px
                                            onChangeDefaultBorderWidth?.invoke(px)
                                        },
                                    color = if (isSel) accentCol.copy(alpha = 0.24f) else textCol.copy(alpha = 0.08f),
                                    border = BorderStroke(1.dp, if (isSel) accentCol else textCol.copy(alpha = 0.16f))
                                ) {
                                    Text(
                                        text = "${px.toInt()} px",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) accentCol else textCol,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Selected Koma Inspector
                if (selectedPanel != null) {
                    HorizontalDivider(color = textCol.copy(alpha = 0.12f))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accentCol.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, accentCol.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Selecionado: ${selectedPanel.name} (Z:${selectedPanel.zIndex})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = accentCol)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (selectedPanel.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = "Cadeado Koma",
                                        tint = if (selectedPanel.isLocked) OrangeAccent else textCol.copy(alpha = 0.6f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Switch(
                                        checked = selectedPanel.isLocked,
                                        onCheckedChange = { locked ->
                                            onUpdatePanel(selectedPanel.copy(isLocked = locked))
                                        }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Fundo Opaco (Bloqueia quadro abaixo)", fontSize = 10.sp, color = textCol.copy(alpha = 0.85f))
                                Switch(
                                    checked = selectedPanel.opaqueBackground,
                                    enabled = !selectedPanel.isLocked,
                                    onCheckedChange = { opaque ->
                                        onUpdatePanel(selectedPanel.copy(opaqueBackground = opaque))
                                    }
                                )
                            }

                            Text("Espessura Janela: ${selectedPanel.borderWidth.roundToInt()} px", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = textCol)
                            Slider(
                                value = selectedPanel.borderWidth.coerceIn(1f, 32f),
                                onValueChange = { bw ->
                                    if (!selectedPanel.isLocked) {
                                        onUpdatePanel(selectedPanel.copy(borderWidth = bw))
                                    }
                                },
                                valueRange = 1f..32f,
                                enabled = !selectedPanel.isLocked,
                                colors = SliderDefaults.colors(thumbColor = accentCol, activeTrackColor = accentCol)
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                KOMA_BORDER_COLORS.forEach { argb ->
                                    val sel = selectedPanel.borderColor == argb
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable(enabled = !selectedPanel.isLocked) {
                                                onUpdatePanel(selectedPanel.copy(borderColor = argb))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(if (sel) 2.5.dp else 1.dp, if (sel) accentCol else Color.Gray, CircleShape)
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onEnterPanelMaskMode(selectedPanel.id) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_enter_koma_mask_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = accentCol, contentColor = Color(theme.bg))
                                ) {
                                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Desenhar Dentro", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (!selectedPanel.isLocked) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (onClearPanelContent != null) {
                                        OutlinedButton(
                                            onClick = { onClearPanelContent(selectedPanel.id) },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_dialog_clear_koma_content"),
                                            border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.7f))
                                        ) {
                                            Text("Limpar Conteúdo", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = OrangeAccent)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { (onDeletePanelFull ?: onDeletePanel).invoke(selectedPanel.id) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_dialog_delete_koma_full"),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Excluir Quadro", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Excluir Quadro", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                if (onQuickSplitPanel != null && (selectedPanel != null || hasAnyPanels)) {
                    HorizontalDivider(color = textCol.copy(alpha = 0.12f))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = OrangeAccent.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Divisão Rápida Koma (Sutherland-Hodgman)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OrangeAccent
                            )
                            Text(
                                text = "Espaço (Gutter): ${splitGutterPx.roundToInt()} px",
                                fontSize = 10.sp,
                                color = textCol.copy(alpha = 0.8f)
                            )
                            Slider(
                                value = splitGutterPx.coerceIn(0f, 48f),
                                onValueChange = { splitGutterPx = it },
                                valueRange = 0f..48f,
                                modifier = Modifier.height(24.dp).testTag("manga_koma_split_gutter_slider"),
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onQuickSplitPanel("HORIZONTAL", splitGutterPx) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_koma_split_horizontal"),
                                    border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.65f))
                                ) {
                                    Text("Horizontal", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textCol)
                                }
                                OutlinedButton(
                                    onClick = { onQuickSplitPanel("VERTICAL", splitGutterPx) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_koma_split_vertical"),
                                    border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.65f))
                                ) {
                                    Text("Vertical", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textCol)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onQuickSplitPanel("DIAGONAL_TL_BR", splitGutterPx) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_koma_split_diag_tl"),
                                    border = BorderStroke(1.dp, accentCol.copy(alpha = 0.65f))
                                ) {
                                    Text("Diag ↘", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textCol)
                                }
                                OutlinedButton(
                                    onClick = { onQuickSplitPanel("DIAGONAL_BL_TR", splitGutterPx) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("manga_koma_split_diag_bl"),
                                    border = BorderStroke(1.dp, accentCol.copy(alpha = 0.65f))
                                ) {
                                    Text("Diag ↗", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textCol)
                                }
                            }
                        }
                    }
                }

                // 3. Quick Templates
                HorizontalDivider(color = textCol.copy(alpha = 0.12f))
                Text("Modelos Prontos", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = textCol.copy(alpha = 0.85f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gutterX,
                        onValueChange = { gutterX = it },
                        label = { Text("Espaço H", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gutterY,
                        onValueChange = { gutterY = it },
                        label = { Text("Espaço V", fontSize = 10.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                PanelTemplateKind.entries.forEach { kind ->
                    OutlinedButton(
                        onClick = {
                            onApplyTemplate(
                                kind,
                                gutterX.toFloatOrNull() ?: 24f,
                                gutterY.toFloatOrNull() ?: 28f
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp)
                    ) {
                        Text(kind.labelPt, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textCol)
                    }
                }
            }
        }
    }
}
