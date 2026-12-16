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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.MangaBalloonEngine
import com.example.model.BalloonShape
import com.example.model.BalloonTextDirection
import com.example.model.KodanimaTheme
import com.example.model.MangaFontAsset
import com.example.model.MangaLooseText
import com.example.model.SpeechBalloon
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

private val MANGA_TEXT_SWATCHES = listOf(
    0xFF101218L,
    0xFFFFFFFFL,
    0xFFE53935L,
    0xFF00D2FFL,
    0xFFFF7A00L
)

/**
 * Unified Small UI modal for Speech Balloons, Loose SFX Texts (360° rotate + oval/arch warp + double outlines),
 * and the dedicated "Fontes" tab (SAF custom fonts folder + real font preview + SHA-256 LAN sync badge).
 */
@Composable
fun MangaTextAndFontsDialog(
    initialBalloon: SpeechBalloon? = null,
    initialLooseText: MangaLooseText? = null,
    defaultCenterX: Float,
    defaultCenterY: Float,
    availableFonts: List<MangaFontAsset>,
    embeddedFonts: List<MangaFontAsset>,
    fontsFolderUri: String?,
    theme: KodanimaTheme,
    onPickFontFile: () -> Unit,
    onPickFontsFolder: () -> Unit,
    onResetDefaultFontsFolder: () -> Unit,
    onSaveBalloon: (SpeechBalloon) -> Unit,
    onSaveLooseText: (MangaLooseText) -> Unit,
    onDeleteExisting: (() -> Unit)? = null,
    defaultLooseTextMode: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val panelBg = Color(theme.panel)
    val textCol = Color(theme.text)
    val accentCol = Color(theme.accent)

    val isEditingExisting = initialBalloon != null || initialLooseText != null
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Editor, 1 = Fontes
    var isLooseTextMode by remember {
        mutableStateOf(
            if (initialBalloon != null) false
            else if (initialLooseText != null) true
            else defaultLooseTextMode
        )
    }

    var textValue by remember {
        mutableStateOf(
            initialBalloon?.text ?: initialLooseText?.text ?: if (isLooseTextMode) "Texto" else "Olha isso!"
        )
    }
    var shape by remember { mutableStateOf(initialBalloon?.shape ?: BalloonShape.OVAL) }
    var direction by remember {
        mutableStateOf(initialBalloon?.textDirection ?: initialLooseText?.textDirection ?: BalloonTextDirection.HORIZONTAL)
    }
    var fontSizeSp by remember {
        mutableFloatStateOf(initialBalloon?.fontSizeSp ?: initialLooseText?.fontSizeSp ?: 34f)
    }
    var rotationDeg by remember {
        mutableFloatStateOf(initialBalloon?.rotationDeg ?: initialLooseText?.rotationDeg ?: 0f)
    }
    var warpCurvature by remember {
        mutableFloatStateOf(initialBalloon?.textWarpCurvature ?: initialLooseText?.warpCurvature ?: 0f)
    }
    var hasTail by remember { mutableStateOf(initialBalloon?.hasTail ?: true) }
    var tailCurveFactor by remember { mutableFloatStateOf(initialBalloon?.tailCurveFactor ?: 0f) }

    var textColor by remember {
        mutableLongStateOf(initialBalloon?.textColor ?: initialLooseText?.textColor ?: 0xFF101218L)
    }
    var fillColor by remember { mutableLongStateOf(initialBalloon?.fillColor ?: 0xFFFFFFFFL) }
    var borderColor by remember { mutableLongStateOf(initialBalloon?.borderColor ?: 0xFF101218L) }
    var outlineWidth by remember {
        mutableFloatStateOf(initialBalloon?.textOutlineWidth ?: initialLooseText?.outlineWidth ?: 3f)
    }
    var outlineColor by remember {
        mutableLongStateOf(initialBalloon?.textOutlineColor ?: initialLooseText?.outlineColor ?: 0xFFFFFFFFL)
    }
    var outerOutlineWidth by remember {
        mutableFloatStateOf(initialLooseText?.outerOutlineWidth ?: 0f)
    }
    var outerOutlineColor by remember {
        mutableLongStateOf(initialLooseText?.outerOutlineColor ?: 0xFF101218L)
    }
    var isLocked by remember {
        mutableStateOf(initialBalloon?.isLocked ?: initialLooseText?.isLocked ?: false)
    }

    var selectedFontPath by remember {
        mutableStateOf(initialBalloon?.fontAssetPath ?: initialLooseText?.fontAssetPath ?: "")
    }
    var selectedFontHash by remember {
        mutableStateOf(initialBalloon?.fontHashSha256 ?: initialLooseText?.fontHashSha256 ?: "")
    }
    var selectedFontName by remember {
        mutableStateOf(initialBalloon?.fontName ?: initialLooseText?.fontName ?: "Padrão Sistema")
    }
    var fontSearchQuery by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg),
            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.45f)),
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("manga_text_and_fonts_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header + Segmented Tabs ("Editor" / "Fontes")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Editor" to "manga_tab_text_editor", "Fontes" to "manga_tab_fonts").forEachIndexed { idx, (label, tag) ->
                            val sel = activeTab == idx
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { activeTab = idx }
                                    .testTag(tag),
                                color = if (sel) accentCol else textCol.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, if (sel) accentCol else textCol.copy(alpha = 0.18f))
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color(theme.bg) else textCol,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textCol.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
                    }
                }

                if (activeTab == 0) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isEditingExisting) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(true to "Texto Livre", false to "Balão de Fala").forEach { (loose, label) ->
                                    val sel = isLooseTextMode == loose
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                isLooseTextMode = loose
                                                if (loose && textValue == "Olha isso!") textValue = "Texto"
                                                if (!loose && textValue == "Texto") textValue = "Olha isso!"
                                            }
                                            .testTag(if (loose) "manga_mode_loose_text" else "manga_mode_balloon"),
                                        color = if (sel) OrangeAccent.copy(alpha = 0.22f) else textCol.copy(alpha = 0.06f),
                                        border = BorderStroke(1.dp, if (sel) OrangeAccent else textCol.copy(alpha = 0.2f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) OrangeAccent else textCol)
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = textValue,
                            onValueChange = { textValue = it },
                            label = { Text(if (isLooseTextMode) "Texto" else "Texto do Balão") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth().testTag("manga_text_input")
                        )

                        // Active font summary chip -> jumps to Fontes tab
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeTab = 1 },
                            color = textCol.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, accentCol.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.FontDownload, contentDescription = "Fonte", tint = accentCol, modifier = Modifier.size(16.dp))
                                    Text("Fonte: $selectedFontName", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textCol)
                                }
                                Text("Trocar >", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accentCol)
                            }
                        }

                        if (!isLooseTextMode) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                BalloonShape.entries.forEach { sh ->
                                    val sel = shape == sh
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(9.dp))
                                            .clickable { shape = sh },
                                        color = if (sel) OrangeAccent.copy(alpha = 0.22f) else textCol.copy(alpha = 0.06f),
                                        border = BorderStroke(1.dp, if (sel) OrangeAccent else textCol.copy(alpha = 0.18f))
                                    ) {
                                        Text(sh.labelPt, fontSize = 10.sp, color = if (sel) OrangeAccent else textCol, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BalloonTextDirection.entries.forEach { d ->
                                val sel = direction == d
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .clickable { direction = d },
                                    color = if (sel) accentCol.copy(alpha = 0.2f) else textCol.copy(alpha = 0.06f),
                                    border = BorderStroke(1.dp, if (sel) accentCol else textCol.copy(alpha = 0.18f))
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
                                        Text(d.labelPt, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (sel) accentCol else textCol)
                                    }
                                }
                            }
                        }

                        // Geometry Sliders: Size, 360° Rotate, Oval/Arch Warp
                        Text("Tamanho: ${fontSizeSp.roundToInt()} sp", fontSize = 10.5.sp, color = textCol)
                        Slider(value = fontSizeSp, onValueChange = { fontSizeSp = it }, valueRange = 14f..120f, modifier = Modifier.height(24.dp))

                        Text("Rotação 360°: ${rotationDeg.roundToInt()}°", fontSize = 10.5.sp, color = textCol)
                        Slider(
                            value = rotationDeg,
                            onValueChange = { rotationDeg = it },
                            valueRange = -180f..180f,
                            modifier = Modifier.height(24.dp).testTag("manga_text_rotation_slider")
                        )

                        Text("Deformação Oval/Arco: ${(warpCurvature * 100f).roundToInt()}%", fontSize = 10.5.sp, color = textCol)
                        Slider(
                            value = warpCurvature,
                            onValueChange = { warpCurvature = it },
                            valueRange = -1f..1f,
                            modifier = Modifier.height(24.dp).testTag("manga_text_warp_slider")
                        )

                        if (!isLooseTextMode && shape != BalloonShape.NARRATION_BOX && shape != BalloonShape.BORDERLESS) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Cauda do Balão", fontSize = 11.sp, color = textCol)
                                Switch(checked = hasTail, onCheckedChange = { hasTail = it })
                            }
                            if (hasTail) {
                                Text("Curvatura da Cauda: ${(tailCurveFactor * 100f).roundToInt()}%", fontSize = 10.sp, color = textCol.copy(alpha = 0.8f))
                                Slider(value = tailCurveFactor, onValueChange = { tailCurveFactor = it }, valueRange = -1f..1f, modifier = Modifier.height(24.dp))
                            }
                        }

                        // Color & Outline Controls
                        Text("Cor do Texto", fontSize = 10.sp, color = textCol.copy(alpha = 0.8f))
                        ColorSwatchStrip(selected = textColor, swatches = MANGA_TEXT_SWATCHES, borderTint = accentCol) { textColor = it }

                        Text("Contorno Interno: ${outlineWidth.roundToInt()} px", fontSize = 10.sp, color = textCol.copy(alpha = 0.8f))
                        Slider(value = outlineWidth, onValueChange = { outlineWidth = it }, valueRange = 0f..12f, modifier = Modifier.height(24.dp))
                        if (outlineWidth > 0.2f) {
                            ColorSwatchStrip(selected = outlineColor, swatches = MANGA_TEXT_SWATCHES, borderTint = accentCol) { outlineColor = it }
                        }

                        if (isLooseTextMode) {
                            Text("Contorno Externo (Duplo): ${outerOutlineWidth.roundToInt()} px", fontSize = 10.sp, color = OrangeAccent)
                            Slider(
                                value = outerOutlineWidth,
                                onValueChange = { outerOutlineWidth = it },
                                valueRange = 0f..12f,
                                modifier = Modifier.height(24.dp),
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                            )
                            if (outerOutlineWidth > 0.2f) {
                                ColorSwatchStrip(selected = outerOutlineColor, swatches = MANGA_TEXT_SWATCHES, borderTint = OrangeAccent) { outerOutlineColor = it }
                            }
                        } else {
                            Text("Preenchimento do Balão", fontSize = 10.sp, color = textCol.copy(alpha = 0.8f))
                            ColorSwatchStrip(selected = fillColor, swatches = listOf(0xFFFFFFFFL, 0xFF101218L, 0xFFFCF8EEL, 0xFFFFE082L, 0xFFB3E5FCL), borderTint = accentCol) { fillColor = it }
                        }

                        // Individual Padlock
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = null, tint = if (isLocked) OrangeAccent else textCol, modifier = Modifier.size(16.dp))
                                Text("Cadeado Individual", fontSize = 11.sp, color = textCol)
                            }
                            Switch(checked = isLocked, onCheckedChange = { isLocked = it })
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onDeleteExisting != null && !isLocked) {
                            OutlinedButton(
                                onClick = onDeleteExisting,
                                modifier = Modifier.heightIn(min = 44.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                            Text("Cancelar", fontSize = 11.sp)
                        }
                        Button(
                            onClick = {
                                if (isLooseTextMode) {
                                    val base = initialLooseText ?: MangaLooseText(x = defaultCenterX, y = defaultCenterY)
                                    onSaveLooseText(
                                        base.copy(
                                            text = textValue,
                                            textDirection = direction,
                                            fontName = selectedFontName,
                                            fontAssetPath = selectedFontPath,
                                            fontHashSha256 = selectedFontHash,
                                            fontSizeSp = fontSizeSp,
                                            rotationDeg = rotationDeg,
                                            warpCurvature = warpCurvature,
                                            textColor = textColor,
                                            outlineWidth = outlineWidth,
                                            outlineColor = outlineColor,
                                            outerOutlineWidth = outerOutlineWidth,
                                            outerOutlineColor = outerOutlineColor,
                                            isLocked = isLocked
                                        )
                                    )
                                } else {
                                    val base = initialBalloon ?: SpeechBalloon(centerX = defaultCenterX, centerY = defaultCenterY)
                                    onSaveBalloon(
                                        base.copy(
                                            text = textValue,
                                            shape = shape,
                                            textDirection = direction,
                                            fontName = selectedFontName,
                                            fontAssetPath = selectedFontPath,
                                            fontHashSha256 = selectedFontHash,
                                            fontSizeSp = fontSizeSp,
                                            rotationDeg = rotationDeg,
                                            textWarpCurvature = warpCurvature,
                                            hasTail = hasTail,
                                            tailCurveFactor = tailCurveFactor,
                                            textColor = textColor,
                                            fillColor = fillColor,
                                            borderColor = borderColor,
                                            textOutlineWidth = outlineWidth,
                                            textOutlineColor = outlineColor,
                                            isLocked = isLocked
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.weight(1.2f).heightIn(min = 44.dp).testTag("manga_save_text_item_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = OrangeAccent, contentColor = Color.Black)
                        ) {
                            Text(if (isEditingExisting) "Aplicar" else "Adicionar", fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                        }
                    }
                } else {
                    // TAB 2: Dedicated "Fontes" Tab
                    Column(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = fontSearchQuery,
                            onValueChange = { fontSearchQuery = it },
                            placeholder = { Text("Buscar fonte...", fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("manga_font_search_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = onPickFontsFolder,
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("manga_pick_fonts_folder_button")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pasta SAF", fontSize = 10.5.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onPickFontFile,
                                modifier = Modifier.weight(1f).heightIn(min = 42.dp).testTag("manga_import_font_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(".ttf / .otf", fontSize = 10.5.sp, maxLines = 1)
                            }
                        }

                        if (!fontsFolderUri.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Pasta personalizada ativa", fontSize = 9.5.sp, color = NeonGreen)
                                Text(
                                    "Usar padrão",
                                    fontSize = 9.5.sp,
                                    color = accentCol,
                                    modifier = Modifier.clickable { onResetDefaultFontsFolder() }
                                )
                            }
                        }

                        HorizontalDivider(color = textCol.copy(alpha = 0.12f))

                        val mergedFonts = remember(availableFonts, embeddedFonts, fontSearchQuery) {
                            val combined = LinkedHashMap<String, MangaFontAsset>()
                            (availableFonts + embeddedFonts).forEach { f ->
                                val key = f.sha256.ifBlank { f.entryName.ifBlank { f.name } }
                                combined[key] = f
                            }
                            combined.values.filter {
                                fontSearchQuery.isBlank() || it.name.contains(fontSearchQuery, ignoreCase = true)
                            }.sortedBy { it.name.lowercase() }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Built-in default option
                            val sysSel = selectedFontPath.isBlank() && selectedFontHash.isBlank()
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedFontPath = ""
                                        selectedFontHash = ""
                                        selectedFontName = "Padrão Sistema"
                                        activeTab = 0
                                    },
                                color = if (sysSel) accentCol.copy(alpha = 0.18f) else textCol.copy(alpha = 0.05f),
                                border = BorderStroke(1.dp, if (sysSel) accentCol else textCol.copy(alpha = 0.12f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Padrão Sistema (Sans-Serif Bold)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = textCol)
                                    Text("AaBbCc • Mangá Exemplo!", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textCol.copy(alpha = 0.8f))
                                }
                            }

                            mergedFonts.forEach { font ->
                                val isSel = (font.sha256.isNotBlank() && font.sha256 == selectedFontHash) ||
                                    (font.entryName.isNotBlank() && font.entryName == selectedFontPath)
                                val tf = remember(font.entryName, font.sha256) {
                                    MangaBalloonEngine.resolveTypeface(
                                        context = context,
                                        fontAssetPath = font.entryName,
                                        embeddedFonts = embeddedFonts,
                                        fontHashSha256 = font.sha256
                                    )
                                }
                                val previewFamily = remember(tf) { FontFamily(tf) }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedFontPath = font.entryName
                                            selectedFontHash = font.sha256
                                            selectedFontName = font.name
                                            activeTab = 0
                                        }
                                        .testTag("manga_font_item_${font.name}"),
                                    color = if (isSel) accentCol.copy(alpha = 0.2f) else textCol.copy(alpha = 0.05f),
                                    border = BorderStroke(1.dp, if (isSel) accentCol else textCol.copy(alpha = 0.12f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = font.name,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = textCol,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "AaBbCc • Grito SFX!",
                                                fontSize = 14.sp,
                                                fontFamily = previewFamily,
                                                color = textCol.copy(alpha = 0.9f),
                                                maxLines = 1
                                            )
                                        }
                                        if (font.sha256.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = NeonGreen.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "LAN",
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = NeonGreen,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchStrip(
    selected: Long,
    swatches: List<Long>,
    borderTint: Color,
    onSelect: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        swatches.forEach { argb ->
            val sel = selected == argb
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (sel) 2.5.dp else 1.dp,
                        color = if (sel) borderTint else Color.Gray.copy(alpha = 0.5f),
                        shape = CircleShape
                    )
                    .clickable { onSelect(argb) }
            )
        }
    }
}
