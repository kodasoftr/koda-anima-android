package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BrushPreset
import com.example.model.KodanimaTheme
import com.example.model.LocalAppStrings
import com.example.model.KritaBrushEngineKind
import com.example.model.MangaBrushType
import com.example.model.ToolType
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import kotlin.math.sin

private val brushIconBitmapCache = object : LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(64) {}

/**
 * Draws a clean Procreate / Krita Bezier sine-curve preview for any [BrushPreset] engine.
 */
@Composable
fun KritaBrushStrokeWaveformPreview(
    preset: BrushPreset,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    val thumbBitmap = remember(preset.iconBase64) {
        val b64 = preset.iconBase64 ?: return@remember null
        brushIconBitmapCache.get(b64)?.let { return@remember it }
        try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.also {
                brushIconBitmapCache.put(b64, it)
            }
        } catch (_: Exception) {
            null
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (thumbBitmap != null) {
            Image(
                bitmap = thumbBitmap,
                contentDescription = preset.namePt,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, strokeColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            )
        }

        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val padX = 6f
            val spanW = (w - padX * 2f).coerceAtLeast(8f)
            val midY = h * 0.52f
            val amp = h * 0.28f

            val customStyle = preset.dynamicParams.customBrushStyle.trim().lowercase()
            val engine = preset.engineKind
            val steps = 28

            when (customStyle) {
                "lorico" -> {
                    for (i in 0..14 step 2) {
                        val t = i.toFloat() / 14f
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        rotate(degrees = (i * 11 - 22).toFloat(), pivot = Offset(x, y)) {
                            drawRect(
                                color = strokeColor.copy(alpha = 0.78f),
                                topLeft = Offset(x - 4.2f, y - 2.6f),
                                size = Size(8.4f, 5.2f)
                            )
                        }
                        drawCircle(Color.White.copy(alpha = 0.65f), radius = 1.1f, center = Offset(x + 1.5f, y - 1.2f))
                    }
                }
                "tratico" -> {
                    var prev = Offset(padX, midY)
                    for (i in 1..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        val taper = sin(t * Math.PI).toFloat().coerceIn(0.15f, 1.0f)
                        val cur = Offset(x, y)
                        drawLine(strokeColor, prev, cur, strokeWidth = 6.4f * taper * taper, cap = StrokeCap.Round)
                        prev = cur
                    }
                }
                "goiaba" -> {
                    val secCol = Color(preset.dynamicParams.secondaryColor)
                    for (i in 0..10 step 2) {
                        val t = i.toFloat() / 10f
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        drawCircle(secCol.copy(alpha = 0.85f), radius = 4.6f, center = Offset(x, y + 1.8f))
                        drawCircle(strokeColor.copy(alpha = 0.92f), radius = 4.6f, center = Offset(x, y - 1.6f))
                        drawCircle(Color.Black.copy(alpha = 0.25f), radius = 1.9f, center = Offset(x + 2.4f, y - 2.6f))
                    }
                }
                "araca" -> {
                    for (i in 0..16 step 2) {
                        val t = i.toFloat() / 16f
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        drawCircle(strokeColor.copy(alpha = 0.16f), radius = h * 0.36f, center = Offset(x, y))
                        drawCircle(strokeColor.copy(alpha = 0.34f), radius = h * 0.20f, center = Offset(x, y))
                        if (preset.dynamicParams.watercolorAutoDots && i % 4 == 0) {
                            drawCircle(strokeColor.copy(alpha = 0.72f), radius = 1.3f, center = Offset(x + 3.2f, y + 4.0f))
                        }
                    }
                }
                "troinha" -> {
                    val palette = preset.dynamicParams.multiColors.ifEmpty { listOf(0xFFFF3366L, 0xFFFFD700L, 0xFF00E5FFL) }
                    var prev = Offset(padX, midY)
                    for (i in 1..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        val cur = Offset(x, y)
                        val c = Color(palette[(i * palette.size / steps).coerceIn(0, palette.lastIndex)])
                        drawLine(c, prev, cur, strokeWidth = 4.8f, cap = StrokeCap.Round)
                        prev = cur
                    }
                }
                "bob" -> {
                    val secCol = Color(preset.dynamicParams.secondaryColor)
                    for (i in 0..12 step 2) {
                        val t = i.toFloat() / 12f
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        drawCircle(secCol.copy(alpha = 0.72f), radius = 4.4f, center = Offset(x - 1.5f, y + 1.2f))
                        drawCircle(strokeColor.copy(alpha = 0.88f), radius = 3.6f, center = Offset(x + 1.5f, y - 1.4f))
                        drawCircle(Color.White.copy(alpha = 0.65f), radius = 1.1f, center = Offset(x + 3.8f, y - 3.6f))
                    }
                }
                else -> when (engine) {
                KritaBrushEngineKind.AIRBRUSH_SOFT -> {
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        drawCircle(strokeColor.copy(alpha = 0.18f), radius = h * 0.34f, center = Offset(x, y))
                        drawCircle(strokeColor.copy(alpha = 0.32f), radius = h * 0.19f, center = Offset(x, y))
                    }
                }
                KritaBrushEngineKind.BRISTLE_DRY, KritaBrushEngineKind.BRISTLE_GLAZE -> {
                    for (offsetIdx in -1..1) {
                        val path = Path()
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val x = padX + spanW * t
                            val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp + offsetIdx * 3.5f
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = strokeColor.copy(alpha = if (offsetIdx == 0) 0.92f else 0.55f),
                            style = Stroke(width = if (engine == KritaBrushEngineKind.BRISTLE_GLAZE) 3.4f else 2.2f, cap = StrokeCap.Round)
                        )
                    }
                }
                KritaBrushEngineKind.PENCIL_GRAPHITE, KritaBrushEngineKind.CHARCOAL_SOFT, KritaBrushEngineKind.CHALK_GRAINY -> {
                    val path = Path()
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        val j = ((i * 37) % 7 - 3) * 1.4f
                        drawCircle(
                            color = strokeColor.copy(alpha = 0.65f),
                            radius = if (engine == KritaBrushEngineKind.PENCIL_GRAPHITE) 1.4f else 2.1f,
                            center = Offset(x, y + j)
                        )
                    }
                    drawPath(
                        path = path,
                        color = strokeColor.copy(alpha = 0.65f),
                        style = Stroke(width = if (engine == KritaBrushEngineKind.PENCIL_GRAPHITE) 2.2f else 4.2f, cap = StrokeCap.Round)
                    )
                }
                KritaBrushEngineKind.INK_GPEN -> {
                    var prev = Offset(padX, midY)
                    for (i in 1..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        val taper = sin(t * Math.PI).toFloat().coerceIn(0.18f, 1.0f)
                        val cur = Offset(x, y)
                        drawLine(strokeColor, prev, cur, strokeWidth = 5.4f * taper, cap = StrokeCap.Round)
                        prev = cur
                    }
                }
                KritaBrushEngineKind.MARKER_CHISEL -> {
                    val path = Path()
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor.copy(alpha = 0.65f),
                        style = Stroke(width = 7.5f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
                    )
                }
                else -> {
                    val path = Path()
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = padX + spanW * t
                        val y = midY - sin(t * Math.PI * 2.0).toFloat() * amp
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor.copy(alpha = if (engine == KritaBrushEngineKind.BLENDER_WET_SOFT) 0.55f else 0.95f),
                        style = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            }
        }
    }
}

/**
 * Procreate-style floating brush library drawer for Mobile mode.
 * Features curved Bezier Krita stroke previews, 3-wheels library toggle (12 Native <-> Imported .kpp/.bundle),
 * + Import Krita trigger, and inline Size & Opacity sliders.
 */
@Composable
fun ProcreateBrushPickerSheet(
    visible: Boolean,
    activePreset: BrushPreset,
    brushSize: Float,
    brushOpacity: Float,
    importedBrushes: List<BrushPreset>,
    theme: KodanimaTheme,
    onSelectPreset: (BrushPreset) -> Unit,
    onChangeSize: (Float) -> Unit,
    onChangeOpacity: (Float) -> Unit,
    onRequestImportKrita: () -> Unit,
    onDeleteImportedBrush: (Int) -> Unit,
    onDismiss: () -> Unit,
    onOpenBrushStudio: (() -> Unit)? = null,
    selectedTool: ToolType = ToolType.BRUSH,
    onSelectTool: ((ToolType) -> Unit)? = null,
    nativeBrushes: List<BrushPreset> = BrushPreset.ALL_NATIVE_PRESETS,
    isMultiplayerActive: Boolean = false,
    onShareActiveBrushLan: (() -> Unit)? = null,
    mangaBrushes: List<MangaBrushType>? = null,
    activeMangaBrush: MangaBrushType? = null,
    isUsingMangaInk: Boolean = false,
    onSelectMangaBrush: ((MangaBrushType) -> Unit)? = null,
    crispOneBitInk: Boolean? = null,
    onToggleCrispOneBitInk: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (visible) {
        BackHandler { onDismiss() }
    }
    val strings = LocalAppStrings.current
    val hasMangaTab = !mangaBrushes.isNullOrEmpty() && onSelectMangaBrush != null
    // 0 = Native, 1 = Imported (.kpp), 2 = Bundles (.bundle), 3 = Manga Ink/Tone
    var activeTab by remember(hasMangaTab) {
        mutableIntStateOf(if (hasMangaTab && isUsingMangaInk) 3 else 0)
    }
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showReadyShapesRow by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val panelColor = Color(theme.panel)
        val accentColor = Color(theme.accent)
        val secondaryAccent = Color(theme.secondaryAccent)
        val textColor = Color(theme.text)
        val bgColor = Color(theme.bg)

        val kppList = remember(importedBrushes) {
            importedBrushes.filter { !it.isBundleBrush && it.bundleName.isBlank() }
        }
        val bundleList = remember(importedBrushes) {
            importedBrushes.filter { it.isBundleBrush || it.bundleName.isNotBlank() }
        }
        val baseList = when (activeTab) {
            1 -> kppList
            2 -> bundleList
            else -> nativeBrushes
        }
        val displayList = remember(baseList, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) baseList else baseList.filter {
                it.namePt.contains(q, ignoreCase = true) ||
                    it.shortLabel.contains(q, ignoreCase = true) ||
                    it.textureNamePt.contains(q, ignoreCase = true) ||
                    it.bundleName.contains(q, ignoreCase = true)
            }
        }
        val displayMangaList = remember(mangaBrushes, searchQuery) {
            val list = mangaBrushes.orEmpty()
            val q = searchQuery.trim()
            if (q.isEmpty()) list else list.filter {
                it.labelPt.contains(q, ignoreCase = true) ||
                    it.presetName.contains(q, ignoreCase = true) ||
                    it.id.contains(q, ignoreCase = true)
            }
        }
        val readyShapeTools = listOf(
            Triple(ToolType.LINE, Icons.Default.HorizontalRule, "Linha"),
            Triple(ToolType.RECTANGLE, Icons.Default.CropSquare, "Retângulo"),
            Triple(ToolType.CIRCLE, Icons.Default.Circle, "Círculo")
        )
        val isShapeSelected = selectedTool in listOf(ToolType.LINE, ToolType.RECTANGLE, ToolType.CIRCLE)

        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 580.dp)
                .heightIn(max = 520.dp)
                .border(1.5.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .testTag("procreate_brush_picker"),
            color = panelColor.copy(alpha = 0.97f),
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 16.dp
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Title & Search Loupe + Close Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (activeTab) {
                                3 -> "Mangá HQ (${mangaBrushes?.size ?: 0})"
                                1 -> "${strings.brushesKppTab} (${kppList.size})"
                                2 -> "${strings.brushesBundlesTab} (${bundleList.size})"
                                else -> "${strings.brushesNativeTab} (${nativeBrushes.size})"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                        Text(
                            text = if (hasMangaTab && isUsingMangaInk && activeMangaBrush != null) {
                                activeMangaBrush.presetName
                            } else {
                                activePreset.namePt
                            },
                            fontSize = 10.sp,
                            color = if (hasMangaTab && isUsingMangaInk) OrangeAccent else accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            isSearchActive = !isSearchActive
                            if (!isSearchActive) searchQuery = ""
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .focusable()
                            .testTag("mobile_brush_search_toggle")
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = strings.searchBrushesHint,
                            tint = if (isSearchActive) accentColor else textColor.copy(alpha = 0.75f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).focusable()) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar Pincéis", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                    }
                }

                // Tab Switcher: optional [Mangá (9)] | Nativos | Importados (.kpp) | Pacotes (.bundle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val tabsList = buildList {
                        if (hasMangaTab) {
                            add(Triple(3, "Mangá (${mangaBrushes?.size ?: 0})", OrangeAccent))
                        }
                        add(Triple(0, "${strings.brushesNativeTab} (${nativeBrushes.size})", accentColor))
                        add(Triple(1, "${strings.brushesKppTab} (${kppList.size})", NeonPink))
                        add(Triple(2, "${strings.brushesBundlesTab} (${bundleList.size})", secondaryAccent))
                    }
                    tabsList.forEach { (tabIdx, tabLabel, tabAccent) ->
                        val isSel = activeTab == tabIdx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) tabAccent.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.45f))
                                .border(1.dp, if (isSel) tabAccent else textColor.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                .clickable { activeTab = tabIdx }
                                .padding(vertical = 5.dp, horizontal = 4.dp)
                                .testTag("mobile_brush_tab_$tabIdx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tabLabel,
                                fontSize = 9.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) tabAccent else textColor.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = isSearchActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgColor.copy(alpha = 0.85f))
                            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(strings.searchBrushesHint, fontSize = 11.sp, color = textColor.copy(alpha = 0.45f))
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = textColor, fontSize = 11.sp),
                                cursorBrush = SolidColor(accentColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("mobile_brush_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Limpar",
                                tint = textColor.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp).clickable { searchQuery = "" }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Action Row: [+ Importar] [Config. Brush] [Ferr. Prontas] [3 Rodas]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, secondaryAccent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .clickable { onRequestImportKrita() }
                            .testTag("mobile_import_krita_button"),
                        color = secondaryAccent.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Importar Krita", tint = secondaryAccent, modifier = Modifier.size(14.dp))
                            Text("Importar", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = secondaryAccent)
                        }
                    }

                    if (onOpenBrushStudio != null) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenBrushStudio()
                                }
                                .testTag("mobile_brush_studio_btn"),
                            color = accentColor.copy(alpha = 0.15f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = "Configuração de Brush", tint = accentColor, modifier = Modifier.size(14.dp))
                                Text("Config. Brush", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accentColor)
                            }
                        }
                    }

                    if (onSelectTool != null) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (showReadyShapesRow || isShapeSelected) accentColor else textColor.copy(alpha = 0.25f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { showReadyShapesRow = !showReadyShapesRow }
                                .testTag("mobile_ready_shapes_btn"),
                            color = if (showReadyShapesRow || isShapeSelected) accentColor.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Category, contentDescription = "Ferramentas Prontas", tint = if (isShapeSelected) accentColor else textColor, modifier = Modifier.size(14.dp))
                                Text("Ferr. Prontas", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isShapeSelected) accentColor else textColor)
                            }
                        }
                    }

                    // 3-Wheels quick cycle between Native (20), .kpp, and .bundle
                    Surface(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                1.2.dp,
                                if (activeTab != 0) NeonPink else accentColor,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { activeTab = (activeTab + 1) % 3 }
                            .focusable()
                            .testTag("mobile_three_wheels_brush_switch"),
                        color = if (activeTab != 0) NeonPink.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.7f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ThreeWheelsIcon(
                                tint = textColor,
                                accentColor = if (activeTab != 0) NeonPink else accentColor,
                                size = 18.dp
                            )
                        }
                    }

                    if (crispOneBitInk != null && onToggleCrispOneBitInk != null) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (crispOneBitInk) OrangeAccent else textColor.copy(alpha = 0.25f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onToggleCrispOneBitInk() }
                                .testTag("manga_onebit_toggle"),
                            color = if (crispOneBitInk) OrangeAccent.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (crispOneBitInk) "1-Bit ON" else "1-Bit OFF",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (crispOneBitInk) OrangeAccent else textColor
                                )
                            }
                        }
                    }

                    if (isMultiplayerActive && onShareActiveBrushLan != null) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, secondaryAccent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .clickable { onShareActiveBrushLan() }
                                .focusable()
                                .testTag("mobile_share_brush_lan_btn"),
                            color = secondaryAccent.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Enviar Pincel LAN", tint = secondaryAccent, modifier = Modifier.size(14.dp))
                                Text("Enviar LAN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = secondaryAccent)
                            }
                        }
                    }
                }

                if (showReadyShapesRow && onSelectTool != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        readyShapeTools.forEach { (shapeTool, shapeIcon, shapeLabel) ->
                            val isActiveShape = selectedTool == shapeTool
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        1.dp,
                                        if (isActiveShape) accentColor else textColor.copy(alpha = 0.18f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        onSelectTool(shapeTool)
                                        onDismiss()
                                    }
                                    .testTag("tool_${shapeTool.name.lowercase()}"),
                                color = if (isActiveShape) accentColor.copy(alpha = 0.24f) else Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(shapeIcon, contentDescription = shapeLabel, tint = if (isActiveShape) accentColor else textColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(shapeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isActiveShape) accentColor else textColor)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Procreate-style Inline Quick Size & Opacity Bars
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selectedTool == ToolType.ERASER) "Tam. Borracha: ${brushSize.toInt()}px" else "Tam: ${brushSize.toInt()}px",
                            fontSize = 9.sp,
                            color = textColor.copy(alpha = 0.8f)
                        )
                        Slider(
                            value = brushSize,
                            onValueChange = onChangeSize,
                            valueRange = 1f..80f,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Opac: ${(brushOpacity * 100).toInt()}%", fontSize = 9.sp, color = textColor.copy(alpha = 0.8f))
                        Slider(
                            value = brushOpacity,
                            onValueChange = onChangeOpacity,
                            valueRange = 0.05f..1.0f,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(thumbColor = secondaryAccent, activeTrackColor = secondaryAccent)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (activeTab == 3 && hasMangaTab) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(displayMangaList, key = { it.id }) { mBrush ->
                            val isSel = isUsingMangaInk && activeMangaBrush == mBrush
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSel) OrangeAccent.copy(alpha = 0.22f) else bgColor.copy(alpha = 0.65f))
                                    .border(
                                        width = if (isSel) 1.5.dp else 0.8.dp,
                                        color = if (isSel) OrangeAccent else textColor.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onSelectMangaBrush?.invoke(mBrush)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("manga_brush_${mBrush.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mBrush.labelPt,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSel) OrangeAccent else textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = mBrush.presetName,
                                        fontSize = 9.sp,
                                        color = textColor.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .width(74.dp)
                                        .height(22.dp)
                                ) {
                                    val c = when (mBrush) {
                                        MangaBrushType.NON_PHOTO_BLUE -> Color(0xFF3FA9F5)
                                        else -> if (isSel) OrangeAccent else textColor
                                    }
                                    val path = Path()
                                    for (s in 0..20) {
                                        val t = s / 20f
                                        val x = 4f + (size.width - 8f) * t
                                        val y = size.height * 0.5f - sin(t * Math.PI * 2.0).toFloat() * (size.height * 0.28f)
                                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                    }
                                    drawPath(
                                        path = path,
                                        color = c,
                                        style = Stroke(width = if (mBrush == MangaBrushType.MARU_PEN) 2.2f else 4.2f, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }
                    }
                } else if (displayList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgColor.copy(alpha = 0.45f))
                            .clickable { onRequestImportKrita() },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Nenhum brush Krita importado ainda",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                            Text(
                                text = "Toque em + Importar para carregar .kpp ou .bundle do Krita",
                                fontSize = 10.sp,
                                color = secondaryAccent
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(displayList, key = { it.id }) { preset ->
                            val isSelected = preset.id == activePreset.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) accentColor.copy(alpha = 0.24f) else bgColor.copy(alpha = 0.65f))
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.8.dp,
                                        color = if (isSelected) accentColor else textColor.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onSelectPreset(preset)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.namePt,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSelected) accentColor else textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = preset.textureNamePt,
                                        fontSize = 9.sp,
                                        color = textColor.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                KritaBrushStrokeWaveformPreview(
                                    preset = preset,
                                    strokeColor = if (isSelected) accentColor else textColor,
                                    modifier = Modifier
                                        .width(88.dp)
                                        .height(26.dp)
                                )

                                if (preset.isImportedKrita) {
                                    IconButton(
                                        onClick = { onDeleteImportedBrush(preset.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Remover Brush",
                                            tint = NeonPink,
                                            modifier = Modifier.size(18.dp)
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
