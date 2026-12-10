package com.example.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.MangaGuides
import com.example.model.MangaOrientation
import com.example.model.MangaPage
import com.example.model.MangaPageMode
import com.example.model.MangaPaperStyle
import com.example.model.MangaPreset
import com.example.model.MangaProject
import com.example.model.MangaReadingDirection
import com.example.model.MangaUnit
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent

/**
 * Full Clip Studio-inspired Manga / Comic / Webtoon Project Creator Dialog:
 * - Page Mode (Multi-page vs Continuous Manhwa/Webtoon)
 * - Unit conversion (`px`, `mm`, `cm`) via DPI (`150`, `300`, `600`, or custom)
 * - Orientation (Portrait / Landscape)
 * - Paper Style & Reading Direction (`LTR` vs `RTL_MANGA`)
 * - Trim, Bleed & Safe Margin guides
 * - Savable custom JSON presets (`HQ`, `Mangá`, `One-shot`, `Manhwa`, etc.)
 */
@Composable
fun MangaCreatorDialog(
    savedCustomPresets: List<MangaPreset>,
    onSavePreset: (MangaPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onCreateProject: (MangaProject) -> Unit,
    onDismiss: () -> Unit
) {
    var projectName by remember { mutableStateOf("Meu Mangá 01") }
    var unit by remember { mutableStateOf(MangaUnit.MM) }
    var widthStr by remember { mutableStateOf("210") }
    var heightStr by remember { mutableStateOf("297") }
    var dpi by remember { mutableIntStateOf(300) }
    var customDpiStr by remember { mutableStateOf("300") }
    var orientation by remember { mutableStateOf(MangaOrientation.PORTRAIT) }
    var pageMode by remember { mutableStateOf(MangaPageMode.MULTI_PAGE) }
    var readingDirection by remember { mutableStateOf(MangaReadingDirection.RTL_MANGA) }
    var paperStyle by remember { mutableStateOf(MangaPaperStyle.PURE_WHITE) }
    var trimMarginStr by remember { mutableStateOf("110") }
    var bleedMarginStr by remember { mutableStateOf("42") }
    var safeMarginStr by remember { mutableStateOf("180") }
    var showGuides by remember { mutableStateOf(true) }
    var presetSaveName by remember { mutableStateOf("") }

    val widthVal = widthStr.toFloatOrNull()?.coerceAtLeast(1f) ?: 210f
    val heightVal = heightStr.toFloatOrNull()?.coerceAtLeast(1f) ?: 297f
    val rawW = unit.toPixels(widthVal, dpi)
    val rawH = unit.toPixels(heightVal, dpi)
    val resolvedW = if (orientation == MangaOrientation.LANDSCAPE) maxOf(rawW, rawH) else minOf(rawW, rawH)
    val resolvedH = if (orientation == MangaOrientation.LANDSCAPE) minOf(rawW, rawH) else maxOf(rawW, rawH)

    fun applyPreset(p: MangaPreset) {
        unit = p.unit
        widthStr = if (p.widthValue % 1f == 0f) p.widthValue.toInt().toString() else String.format(java.util.Locale.US, "%.1f", p.widthValue)
        heightStr = if (p.heightValue % 1f == 0f) p.heightValue.toInt().toString() else String.format(java.util.Locale.US, "%.1f", p.heightValue)
        dpi = p.dpi
        customDpiStr = p.dpi.toString()
        orientation = p.orientation
        pageMode = p.pageMode
        readingDirection = p.readingDirection
        paperStyle = p.paperStyle
        trimMarginStr = p.trimMarginPx.toString()
        bleedMarginStr = p.bleedMarginPx.toString()
        safeMarginStr = p.safeMarginPx.toString()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .testTag("manga_creator_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Estúdio Mangá / HQ (.khq)",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Resolução calculada: ${resolvedW} × ${resolvedH} px @ $dpi DPI",
                            fontSize = 11.sp,
                            color = OrangeAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("manga_creator_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar")
                    }
                }

                // Project Name
                OutlinedTextField(
                    value = projectName,
                    onValueChange = { projectName = it },
                    label = { Text("Nome da Obra / Capítulo") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manga_project_name_input")
                )

                // Built-in & Custom Saved Presets
                Text("Presets Prontos & Salvos", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (MangaPreset.BUILT_IN_PRESETS + savedCustomPresets).forEach { preset ->
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { applyPreset(preset) }
                                .testTag("manga_preset_${preset.id}"),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = preset.name,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${preset.widthValue.toInt()}×${preset.heightValue.toInt()}${preset.unit.label} • ${preset.dpi}DPI",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!preset.isBuiltIn) {
                                    IconButton(
                                        onClick = { onDeletePreset(preset.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Remover preset",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Page Mode (Multi-page vs Continuous Manhwa)
                Text("Estrutura da Obra", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaPageMode.entries.forEach { mode ->
                        val selected = pageMode == mode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { pageMode = mode }
                                .testTag("manga_mode_${mode.id}"),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Text(
                                    text = mode.labelPt,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Units + Dimensions + Orientation + DPI
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaUnit.entries.forEach { u ->
                        val sel = unit == u
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (unit != u) {
                                        val pxW = unit.toPixels(widthVal, dpi)
                                        val pxH = unit.toPixels(heightVal, dpi)
                                        unit = u
                                        val nw = u.fromPixels(pxW, dpi)
                                        val nh = u.fromPixels(pxH, dpi)
                                        widthStr = if (u == MangaUnit.PX) nw.toInt().toString() else String.format(java.util.Locale.US, "%.1f", nw)
                                        heightStr = if (u == MangaUnit.PX) nh.toInt().toString() else String.format(java.util.Locale.US, "%.1f", nh)
                                    }
                                }
                                .testTag("manga_unit_${u.id}"),
                            color = if (sel) OrangeAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(u.label.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = widthStr,
                        onValueChange = { widthStr = it },
                        label = { Text("Largura (${unit.label})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightStr,
                        onValueChange = { heightStr = it },
                        label = { Text("Altura (${unit.label})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // DPI Pills + Custom DPI
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(150, 300, 600).forEach { presetDpi ->
                        val sel = dpi == presetDpi
                        OutlinedButton(
                            onClick = {
                                dpi = presetDpi
                                customDpiStr = presetDpi.toString()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text("$presetDpi DPI", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedTextField(
                        value = customDpiStr,
                        onValueChange = { raw ->
                            customDpiStr = raw
                            raw.toIntOrNull()?.takeIf { it in 72..1200 }?.let { dpi = it }
                        },
                        label = { Text("DPI") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Orientation + Reading Direction
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaOrientation.entries.forEach { ori ->
                        val sel = orientation == ori
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { orientation = ori },
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                Text(ori.labelPt, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaReadingDirection.entries.forEach { dir ->
                        val sel = readingDirection == dir
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { readingDirection = dir },
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                Text(dir.labelPt, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Paper Style
                Text("Papel & Fundo da Página", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaPaperStyle.entries.forEach { style ->
                        val sel = paperStyle == style
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { paperStyle = style },
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) NeonGreen else MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(style.paperArgb))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                )
                                Text(style.labelPt, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Guides (Trim, Bleed, Safe)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Guias de Impressão (Corte / Sangria / Segura)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = showGuides, onCheckedChange = { showGuides = it })
                }
                if (showGuides) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = trimMarginStr,
                            onValueChange = { trimMarginStr = it },
                            label = { Text("Corte (px)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = bleedMarginStr,
                            onValueChange = { bleedMarginStr = it },
                            label = { Text("Sangria (px)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = safeMarginStr,
                            onValueChange = { safeMarginStr = it },
                            label = { Text("Segura (px)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Save Custom Preset JSON Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = presetSaveName,
                        onValueChange = { presetSaveName = it },
                        label = { Text("Salvar como preset...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val title = presetSaveName.trim().ifBlank { "Meu Preset ${dpi}DPI" }
                            onSavePreset(
                                MangaPreset(
                                    name = title,
                                    unit = unit,
                                    widthValue = widthVal,
                                    heightValue = heightVal,
                                    dpi = dpi,
                                    orientation = orientation,
                                    pageMode = pageMode,
                                    readingDirection = readingDirection,
                                    paperStyle = paperStyle,
                                    trimMarginPx = trimMarginStr.toIntOrNull() ?: 90,
                                    bleedMarginPx = bleedMarginStr.toIntOrNull() ?: 36,
                                    safeMarginPx = safeMarginStr.toIntOrNull() ?: 150,
                                    isBuiltIn = false
                                )
                            )
                            presetSaveName = ""
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.BookmarkAdded, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Salvar", fontSize = 11.sp)
                    }
                }

                Button(
                    onClick = {
                        val guides = MangaGuides(
                            showGuides = showGuides,
                            trimMarginPx = (trimMarginStr.toIntOrNull() ?: 90).coerceAtLeast(0),
                            bleedMarginPx = (bleedMarginStr.toIntOrNull() ?: 36).coerceAtLeast(0),
                            safeMarginPx = (safeMarginStr.toIntOrNull() ?: 150).coerceAtLeast(0)
                        )
                        val firstPage = MangaPage(
                            pageNumber = 1,
                            widthPx = resolvedW,
                            heightPx = resolvedH
                        )
                        val project = MangaProject(
                            name = projectName.trim().ifBlank { "Mangá 01" },
                            pageMode = pageMode,
                            unit = unit,
                            dpi = dpi,
                            orientation = orientation,
                            readingDirection = readingDirection,
                            paperStyle = paperStyle,
                            guides = guides,
                            pages = listOf(firstPage)
                        )
                        onCreateProject(project)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("manga_create_confirm_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OrangeAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Criar Projeto Mangá / HQ (.khq)", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            }
        }
    }
}
