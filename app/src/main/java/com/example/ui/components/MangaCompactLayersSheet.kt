package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.MangaBrushEngine
import com.example.model.KodanimaTheme
import com.example.model.Layer
import com.example.model.MangaBlendMode
import com.example.model.MangaBrushType
import com.example.model.MangaKvmMode
import com.example.model.MangaLayerExtras
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

/**
 * Compact "Small UI" Manga Layers Sheet supporting:
 * - Hierarchical Layer Folders (create, expand/collapse, move in/out of folder)
 * - All 26 Clip Studio Paint Blend Modes (`MangaBlendMode`)
 * - KVM 3-state selector (`NORMAL`, `MASK` alpha clip below, `BLUR` Gaussian blur + radius)
 * - HSL Tonal Adjustments (`Hue -180..+180`, `Saturation -100..+100`, `Luminosity -100..+100`)
 * - Koma Mask ownership badge, Visibility, Lock, Reorder, Rename, Delete.
 */
@Composable
fun MangaCompactLayersSheet(
    page: MangaPage,
    project: MangaProject,
    theme: KodanimaTheme,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: (parentFolderId: String?) -> Unit,
    onCreateFolder: () -> Unit,
    onToggleFolderExpanded: (String) -> Unit,
    onAssignParentFolder: (layerId: String, folderId: String?) -> Unit,
    onToggleVisibility: (Int) -> Unit,
    onToggleLock: (Int) -> Unit,
    onChangeOpacity: (Int, Float) -> Unit,
    onChangeMangaBlend: (String, MangaBlendMode) -> Unit,
    onChangeKvm: (String, MangaKvmMode, Float?) -> Unit,
    onChangeHsl: (String, Float, Float, Float) -> Unit,
    onRenameLayer: (String, String) -> Unit,
    onMoveLayer: (Int, Int) -> Unit,
    onDeleteLayer: (Int) -> Unit,
    onOpenPaperBackground: (() -> Unit)? = null,
    onToggleBucketReference: ((Int) -> Unit)? = null,
    onAddBucketLayer: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val panelBg = Color(theme.panel)
    val textCol = Color(theme.text)
    val accentCol = Color(theme.accent)

    val activeIdx = page.activeLayerIndex.coerceIn(0, (page.layers.size - 1).coerceAtLeast(0))
    val activeLayer = page.layers.getOrNull(activeIdx)
    val activeExtras = activeLayer?.let { page.extrasFor(it.id) }

    var showBlendMenu by remember { mutableStateOf(false) }
    var showHslInspector by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var folderMenuLayerId by remember { mutableStateOf<String?>(null) }

    val folders = remember(page.layers, page.layerExtras) {
        page.layers.filter { page.extrasFor(it.id).isFolder }
    }
    val folderById = remember(folders) { folders.associateBy { it.id } }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg),
            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f)),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("manga_compact_layers_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header: Compact Small UI Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Camadas (${page.layers.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textCol
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onOpenPaperBackground != null) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onOpenPaperBackground()
                                    }
                                    .testTag("manga_layers_paper_bg_button"),
                                color = NeonGreen.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = "Papel",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (onAddBucketLayer != null) {
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAddBucketLayer() }
                                    .testTag("manga_add_bucket_layer_button"),
                                color = accentCol.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accentCol.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = "+ Balde",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentCol,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onCreateFolder() }
                                .testTag("manga_create_folder_button"),
                            color = OrangeAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Pasta", tint = OrangeAccent, modifier = Modifier.size(14.dp))
                                Text("Pasta", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = OrangeAccent)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val parentFolder = if (activeExtras?.isFolder == true) activeLayer.id else activeExtras?.parentFolderId
                                    onAddLayer(parentFolder)
                                }
                                .testTag("manga_add_layer_button"),
                            color = accentCol.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Nova Camada", tint = accentCol, modifier = Modifier.size(14.dp))
                                Text("Camada", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accentCol)
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textCol.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Active Layer Inspector: Opacity + 26 Blend Modes + KVM + HSL
                if (activeLayer != null && activeExtras != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = textCol.copy(alpha = 0.06f),
                        border = BorderStroke(1.dp, textCol.copy(alpha = 0.14f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 26 CSP Blend Modes Dropdown Pill
                                Box {
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showBlendMenu = true }
                                            .testTag("manga_blend_mode_selector"),
                                        color = accentCol.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = activeExtras.blendMode.labelPt,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentCol,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Icon(Icons.Default.ExpandMore, contentDescription = "Mesclagem", tint = accentCol, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = showBlendMenu,
                                        onDismissRequest = { showBlendMenu = false },
                                        modifier = Modifier.heightIn(max = 320.dp)
                                    ) {
                                        MangaBlendMode.entries.forEach { mode ->
                                            val sel = mode == activeExtras.blendMode
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = mode.labelPt,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (sel) OrangeAccent else MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    onChangeMangaBlend(activeLayer.id, mode)
                                                    showBlendMenu = false
                                                },
                                                modifier = Modifier.testTag("manga_blend_${mode.id}")
                                            )
                                        }
                                    }
                                }

                                // KVM 3-state selector: Normal (N) / Mask (M) / Blur (B)
                                if (!activeExtras.isFolder) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        MangaKvmMode.entries.forEach { kvm ->
                                            val sel = activeExtras.kvmMode == kvm
                                            Surface(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .clickable { onChangeKvm(activeLayer.id, kvm, null) }
                                                    .testTag("manga_kvm_${kvm.id}"),
                                                color = if (sel) OrangeAccent else textCol.copy(alpha = 0.08f),
                                                border = BorderStroke(1.dp, if (sel) OrangeAccent else textCol.copy(alpha = 0.2f))
                                            ) {
                                                Text(
                                                    text = kvm.shortLabel,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (sel) Color.Black else textCol,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }

                                    // HSL Tonal Toggle
                                    val hslActive = activeExtras.hueDeg != 0f || activeExtras.satDelta != 0f || activeExtras.lumDelta != 0f
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable { showHslInspector = !showHslInspector }
                                            .testTag("manga_hsl_toggle"),
                                        color = if (showHslInspector || hslActive) NeonGreen.copy(alpha = 0.22f) else textCol.copy(alpha = 0.08f),
                                        border = BorderStroke(1.dp, if (showHslInspector || hslActive) NeonGreen else textCol.copy(alpha = 0.2f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(Icons.Default.Tune, contentDescription = "HSL", tint = if (showHslInspector || hslActive) NeonGreen else textCol, modifier = Modifier.size(12.dp))
                                            Text("HSL", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = if (showHslInspector || hslActive) NeonGreen else textCol)
                                        }
                                    }
                                }
                            }

                            // Opacity compact row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Opac. ${(activeLayer.opacity * 100f).roundToInt()}%", fontSize = 10.sp, color = textCol.copy(alpha = 0.8f), modifier = Modifier.width(66.dp))
                                Slider(
                                    value = activeLayer.opacity,
                                    onValueChange = { onChangeOpacity(activeIdx, it) },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.weight(1f).height(24.dp),
                                    colors = SliderDefaults.colors(thumbColor = accentCol, activeTrackColor = accentCol)
                                )
                            }

                            // KVM Blur radius slider when BLUR is selected
                            if (!activeExtras.isFolder && activeExtras.kvmMode == MangaKvmMode.BLUR) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Blur ${activeExtras.blurRadiusPx.roundToInt()}px", fontSize = 10.sp, color = OrangeAccent, modifier = Modifier.width(66.dp))
                                    Slider(
                                        value = activeExtras.blurRadiusPx.coerceIn(1f, 32f),
                                        onValueChange = { onChangeKvm(activeLayer.id, MangaKvmMode.BLUR, it) },
                                        valueRange = 1f..32f,
                                        modifier = Modifier.weight(1f).height(24.dp),
                                        colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                                    )
                                }
                            }

                            // Inline HSL Tonal Sliders
                            if (showHslInspector && !activeExtras.isFolder) {
                                HorizontalDivider(color = textCol.copy(alpha = 0.12f))
                                CompactHslSliderRow("Matiz", "${activeExtras.hueDeg.roundToInt()}°", activeExtras.hueDeg, -180f..180f, NeonGreen, textCol) {
                                    onChangeHsl(activeLayer.id, it, activeExtras.satDelta, activeExtras.lumDelta)
                                }
                                CompactHslSliderRow("Sat.", "${activeExtras.satDelta.roundToInt()}", activeExtras.satDelta, -100f..100f, OrangeAccent, textCol) {
                                    onChangeHsl(activeLayer.id, activeExtras.hueDeg, it, activeExtras.lumDelta)
                                }
                                CompactHslSliderRow("Lum.", "${activeExtras.lumDelta.roundToInt()}", activeExtras.lumDelta, -100f..100f, accentCol, textCol) {
                                    onChangeHsl(activeLayer.id, activeExtras.hueDeg, activeExtras.satDelta, it)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(
                                        onClick = { onChangeHsl(activeLayer.id, 0f, 0f, 0f) },
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("Zerar HSL", fontSize = 10.sp, color = OrangeAccent)
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact Scrollable Layer Tree
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    page.layers.forEachIndexed { idx, layer ->
                        val extras = page.extrasFor(layer.id)
                        val parentFolder = extras.parentFolderId?.let { folderById[it] }
                        val parentExtras = parentFolder?.let { page.extrasFor(it.id) }
                        if (parentFolder != null && parentExtras?.isExpanded == false) {
                            return@forEachIndexed
                        }

                        val isSel = idx == activeIdx
                        val indentDp = if (parentFolder != null) 18.dp else 0.dp
                        val thumb = remember(
                            layer.id,
                            layer.strokes.size,
                            layer.strokes.lastOrNull()?.id,
                            extras.isFolder,
                            page.widthPx,
                            page.heightPx
                        ) {
                            if (extras.isFolder) null else buildCompactLayerThumb(layer, page, project)
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = indentDp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { onSelectLayer(idx) }
                                .testTag("manga_layer_row_$idx"),
                            color = when {
                                isSel -> accentCol.copy(alpha = 0.22f)
                                extras.isFolder -> OrangeAccent.copy(alpha = 0.10f)
                                else -> textCol.copy(alpha = 0.05f)
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isSel -> accentCol
                                    extras.isFolder -> OrangeAccent.copy(alpha = 0.35f)
                                    else -> textCol.copy(alpha = 0.12f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (extras.isFolder) {
                                    IconButton(
                                        onClick = { onToggleFolderExpanded(layer.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            if (extras.isExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                            contentDescription = "Expandir Pasta",
                                            tint = OrangeAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Icon(
                                        if (extras.isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                                        contentDescription = "Pasta",
                                        tint = OrangeAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else if (thumb != null) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = layer.name,
                                        modifier = Modifier
                                            .size(width = 30.dp, height = 38.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color.White)
                                            .border(0.8.dp, textCol.copy(alpha = 0.25f), RoundedCornerShape(5.dp))
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = layer.name,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            color = textCol,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (extras.kvmMode != MangaKvmMode.NORMAL) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = OrangeAccent.copy(alpha = 0.22f)
                                            ) {
                                                Text(
                                                    text = extras.kvmMode.shortLabel,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = OrangeAccent,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        if (extras.ownerPanelId != null) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = accentCol.copy(alpha = 0.22f)
                                            ) {
                                                Text(
                                                    text = "Koma",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = accentCol,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    val sub = buildString {
                                        if (extras.isFolder) {
                                            val count = page.layers.count { page.extrasFor(it.id).parentFolderId == layer.id }
                                            append("$count itens")
                                        } else {
                                            append("${layer.strokes.size} traços")
                                        }
                                        append(" • ${extras.blendMode.labelPt}")
                                    }
                                    Text(
                                        text = sub,
                                        fontSize = 9.sp,
                                        color = textCol.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (!extras.isFolder && onToggleBucketReference != null) {
                                    Surface(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable { onToggleBucketReference(idx) }
                                            .testTag("manga_layer_bucket_ref_$idx"),
                                        color = if (layer.isBucketReference) NeonGreen.copy(alpha = 0.24f) else textCol.copy(alpha = 0.08f),
                                        border = BorderStroke(1.dp, if (layer.isBucketReference) NeonGreen else textCol.copy(alpha = 0.18f))
                                    ) {
                                        Text(
                                            text = "Ref",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (layer.isBucketReference) NeonGreen else textCol.copy(alpha = 0.6f),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { renameTarget = layer.id to layer.name },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Renomear", tint = textCol.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                                }

                                if (!extras.isFolder && folders.isNotEmpty()) {
                                    Box {
                                        IconButton(
                                            onClick = { folderMenuLayerId = layer.id },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.DriveFileMove, contentDescription = "Mover para Pasta", tint = OrangeAccent, modifier = Modifier.size(14.dp))
                                        }
                                        DropdownMenu(
                                            expanded = folderMenuLayerId == layer.id,
                                            onDismissRequest = { folderMenuLayerId = null }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Sem Pasta (Raiz)", fontSize = 11.sp) },
                                                onClick = {
                                                    onAssignParentFolder(layer.id, null)
                                                    folderMenuLayerId = null
                                                }
                                            )
                                            folders.forEach { fld ->
                                                DropdownMenuItem(
                                                    text = { Text("Pasta: ${fld.name}", fontSize = 11.sp) },
                                                    onClick = {
                                                        onAssignParentFolder(layer.id, fld.id)
                                                        folderMenuLayerId = null
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                if (idx > 0) {
                                    IconButton(onClick = { onMoveLayer(idx, idx - 1) }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = "Subir", tint = textCol.copy(alpha = 0.7f), modifier = Modifier.size(13.dp))
                                    }
                                }
                                if (idx < page.layers.lastIndex) {
                                    IconButton(onClick = { onMoveLayer(idx, idx + 1) }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = "Descer", tint = textCol.copy(alpha = 0.7f), modifier = Modifier.size(13.dp))
                                    }
                                }

                                IconButton(onClick = { onToggleVisibility(idx) }, modifier = Modifier.size(26.dp)) {
                                    Icon(
                                        if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = "Visibilidade",
                                        tint = if (layer.isVisible) accentCol else textCol.copy(alpha = 0.4f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(onClick = { onToggleLock(idx) }, modifier = Modifier.size(26.dp)) {
                                    Icon(
                                        if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = "Travar",
                                        tint = if (layer.isLocked) OrangeAccent else textCol.copy(alpha = 0.45f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                if (page.layers.size > 1) {
                                    IconButton(onClick = { onDeleteLayer(idx) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { (targetId, curName) ->
        var editedName by remember(targetId) { mutableStateOf(curName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Renomear Camada", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    singleLine = true,
                    label = { Text("Nome") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameLayer(targetId, editedName)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentCol)
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renameTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun CompactHslSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tint: Color,
    textColor: Color,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "$label $valueLabel",
            fontSize = 9.5.sp,
            color = textColor.copy(alpha = 0.8f),
            modifier = Modifier.width(66.dp),
            maxLines = 1
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f).height(22.dp),
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint)
        )
    }
}

private fun buildCompactLayerThumb(layer: Layer, page: MangaPage, project: MangaProject): Bitmap {
    val bmp = Bitmap.createBitmap(48, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.TRANSPARENT)
    val c = AndroidCanvas(bmp)
    val sx = 48f / page.widthPx.toFloat().coerceAtLeast(1f)
    val sy = 64f / page.heightPx.toFloat().coerceAtLeast(1f)
    c.scale(sx, sy)
    for (st in layer.strokes.takeLast(45)) {
        val raw = st.customBrushParams
        if (raw != null && raw.startsWith("manga:")) {
            val brushType = MangaBrushType.fromId(raw.split(':').getOrNull(1))
            MangaBrushEngine.renderMangaStroke(
                canvas = c,
                points = st.points,
                brush = brushType,
                baseColorArgb = st.color,
                brushSizePx = st.brushSize.coerceAtLeast(10f),
                opacity = st.opacity,
                oneBitInk = project.crispOneBitInk,
                halftoneLpi = project.halftoneLpi,
                pageDpi = project.dpi,
                stabilizerLevel = project.stabilizerLevel
            )
        } else {
            KodanimaGraphicsEngine.drawStrokeToCanvas(st, c)
        }
    }
    return bmp
}
