package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.model.CanvasBackgroundSettings
import com.example.model.CanvasBackgroundStyle
import com.example.model.LocalAppStrings
import com.example.model.MangaGuides
import com.example.model.MangaOrientation
import com.example.model.MangaPage
import com.example.model.MangaPageMode
import com.example.model.MangaPaperStyle
import com.example.model.MangaPreset
import com.example.model.MangaProject
import com.example.model.MangaReadingDirection
import com.example.model.MangaUnit
import com.example.model.ProjectResolution
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import java.util.Locale

/**
 * Unified, minimalist 2-tab New Project Creator replacing the separate selector/animation/manga dialogs:
 * - Tab 0: Animação 2D (`.koda2d`) with presets, custom resolutions, FPS, and inline Paper/Background config
 * - Tab 1: Manga Studio (`.khq`) with HQ/Mangá/One-shot/Manhwa presets, DPI, px/mm/cm, guides, and inline Paper/Background config.
 */
@Composable
fun NewProjectCreatorModal(
    initialTab: Int = 0,
    savedCustomResolutions: List<ProjectResolution>,
    savedCustomMangaPresets: List<MangaPreset>,
    onSaveCustomResolution: (name: String, width: Int, height: Int) -> ProjectResolution,
    onDeleteCustomResolution: (ProjectResolution) -> Unit,
    onSaveMangaPreset: (MangaPreset) -> Unit,
    onDeleteMangaPreset: (String) -> Unit,
    onCreateAnimationProject: (name: String, res: ProjectResolution, fps: Int, background: CanvasBackgroundSettings) -> Unit,
    onCreateMangaProject: (MangaProject) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Shared Paper / Background settings per tab
    var animBackground by remember { mutableStateOf(CanvasBackgroundSettings()) }
    var mangaBackground by remember { mutableStateOf(CanvasBackgroundSettings(style = CanvasBackgroundStyle.SOLIDO, primaryColor = 0xFFFFFFFFL)) }
    var showPaperConfig by remember { mutableStateOf(false) }

    // Animation 2D state
    var animName by remember { mutableStateOf("Minha Animação 2D") }
    var animRes by remember {
        mutableStateOf(savedCustomResolutions.firstOrNull() ?: ProjectResolution.PRESETS[0])
    }
    var fps by remember { mutableIntStateOf(12) }
    var fpsText by remember { mutableStateOf("12") }

    // Manga Studio state
    var mangaName by remember { mutableStateOf("Meu Mangá 01") }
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

    fun applyMangaPreset(p: MangaPreset) {
        unit = p.unit
        widthStr = if (p.widthValue % 1f == 0f) p.widthValue.toInt().toString() else String.format(Locale.US, "%.1f", p.widthValue)
        heightStr = if (p.heightValue % 1f == 0f) p.heightValue.toInt().toString() else String.format(Locale.US, "%.1f", p.heightValue)
        dpi = p.dpi
        customDpiStr = p.dpi.toString()
        orientation = p.orientation
        pageMode = p.pageMode
        readingDirection = p.readingDirection
        paperStyle = p.paperStyle
        mangaBackground = mangaBackground.copy(
            style = CanvasBackgroundStyle.SOLIDO,
            primaryColor = p.paperStyle.paperArgb
        )
        trimMarginStr = p.trimMarginPx.toString()
        bleedMarginStr = p.bleedMarginPx.toString()
        safeMarginStr = p.safeMarginPx.toString()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("unified_new_project_modal"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 660.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.createNewProjectTitle,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (activeTab == 0) {
                                "${animRes.width}×${animRes.height} px • $fps FPS"
                            } else {
                                "${resolvedW}×${resolvedH} px @ $dpi DPI"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeTab == 0) MaterialTheme.colorScheme.primary else OrangeAccent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("unified_creator_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = strings.close)
                    }
                }

                // Segmented 2-Tab Selector: Animação 2D | Manga Studio
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val animSelected = activeTab == 0
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { activeTab = 0 }
                                .testTag("creator_tab_animation"),
                            color = if (animSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(11.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = if (animSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.tabAnimation2D,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (animSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val mangaSelected = activeTab == 1
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { activeTab = 1 }
                                .testTag("creator_tab_manga"),
                            color = if (mangaSelected) OrangeAccent else Color.Transparent,
                            shape = RoundedCornerShape(11.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.EditNote,
                                    contentDescription = null,
                                    tint = if (mangaSelected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.tabMangaStudio,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (mangaSelected) Color.Black else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Animated Tab Body
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "creatorTabBody"
                ) { tab ->
                    if (tab == 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = animName,
                                onValueChange = { animName = it },
                                label = { Text(strings.projectNameLabel, fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_project_name_input")
                            )

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                    ResolutionSelectorSection(
                                        selectedResolution = animRes,
                                        savedCustomResolutions = savedCustomResolutions,
                                        onSelectResolution = { animRes = it },
                                        onSaveCustomResolution = { customName, w, h ->
                                            val created = onSaveCustomResolution(customName, w, h)
                                            animRes = created
                                            created
                                        },
                                        onDeleteCustomResolution = { deleted ->
                                            if (animRes.width == deleted.width && animRes.height == deleted.height && animRes.name == deleted.name) {
                                                animRes = ProjectResolution.PRESETS[0]
                                            }
                                            onDeleteCustomResolution(deleted)
                                        }
                                    )
                                }
                            }

                            // Frame Rate Section
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = strings.frameRateFpsLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val next = (fps - 1).coerceIn(1, 120)
                                                fps = next
                                                fpsText = next.toString()
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                                .testTag("create_project_fps_minus")
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Diminuir FPS", modifier = Modifier.size(18.dp))
                                        }
                                        OutlinedTextField(
                                            value = fpsText,
                                            onValueChange = { raw ->
                                                val digitsOnly = raw.filter { it.isDigit() }.take(3)
                                                fpsText = digitsOnly
                                                digitsOnly.toIntOrNull()?.let { fps = it.coerceIn(1, 120) }
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            suffix = { Text("FPS", fontSize = 11.sp) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("create_project_fps_input")
                                        )
                                        IconButton(
                                            onClick = {
                                                val next = (fps + 1).coerceIn(1, 120)
                                                fps = next
                                                fpsText = next.toString()
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                                .testTag("create_project_fps_plus")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Aumentar FPS", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(8, 12, 24, 30, 60).forEach { f ->
                                            val isChosen = fps == f
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 40.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                                                    .border(
                                                        1.dp,
                                                        if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                        RoundedCornerShape(999.dp)
                                                    )
                                                    .clickable {
                                                        fps = f
                                                        fpsText = f.toString()
                                                    }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "$f",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = mangaName,
                                onValueChange = { mangaName = it },
                                label = { Text(strings.mangaWorkNameLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manga_project_name_input")
                            )

                            // Presets strip
                            Text(strings.mangaPresetsLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (MangaPreset.BUILT_IN_PRESETS + savedCustomMangaPresets).forEach { preset ->
                                    Surface(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { applyMangaPreset(preset) }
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
                                                Text(preset.name, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "${preset.widthValue.toInt()}×${preset.heightValue.toInt()}${preset.unit.label} • ${preset.dpi}DPI",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (!preset.isBuiltIn) {
                                                IconButton(
                                                    onClick = { onDeleteMangaPreset(preset.id) },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Structure (Multi-page vs Continuous)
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
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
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

                            // Units + Dimensions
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
                                                    widthStr = if (u == MangaUnit.PX) nw.toInt().toString() else String.format(Locale.US, "%.1f", nw)
                                                    heightStr = if (u == MangaUnit.PX) nh.toInt().toString() else String.format(Locale.US, "%.1f", nh)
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
                                    label = { Text("${strings.widthLabel} (${unit.label})") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = heightStr,
                                    onValueChange = { heightStr = it },
                                    label = { Text("${strings.heightLabel} (${unit.label})") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // DPI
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
                                        Text("$presetDpi", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

                            // Orientation & Reading Direction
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

                            // Guides
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.mangaPrintGuidesToggle, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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

                            // Save Preset Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = presetSaveName,
                                    onValueChange = { presetSaveName = it },
                                    label = { Text(strings.saveAsPresetLabel) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        val title = presetSaveName.trim().ifBlank { "Meu Preset ${dpi}DPI" }
                                        onSaveMangaPreset(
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
                                    Text(strings.save, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Expandable Inline Paper / Background Texture Section (Shared for both Animation & Manga!)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showPaperConfig = !showPaperConfig }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("creator_paper_bg_accordion"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Texture, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(18.dp))
                                Column {
                                    Text(
                                        text = strings.paperBackgroundTitle,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val curBg = if (activeTab == 0) animBackground else mangaBackground
                                    Text(
                                        text = curBg.style.labelPt,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showPaperConfig) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = showPaperConfig) {
                            Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                                PaperBackgroundConfigContent(
                                    background = if (activeTab == 0) animBackground else mangaBackground,
                                    onChange = { updated ->
                                        if (activeTab == 0) animBackground = updated
                                        else mangaBackground = updated
                                    },
                                    compactPreview = true
                                )
                            }
                        }
                    }
                }

                // Bottom Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(0.8f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(strings.cancel, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            if (activeTab == 0) {
                                onCreateAnimationProject(
                                    animName.ifBlank { "Sem Título" },
                                    animRes,
                                    fps,
                                    animBackground
                                )
                            } else {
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
                                    name = mangaName.trim().ifBlank { "Mangá 01" },
                                    pageMode = pageMode,
                                    unit = unit,
                                    dpi = dpi,
                                    orientation = orientation,
                                    readingDirection = readingDirection,
                                    paperStyle = paperStyle,
                                    paperBackground = mangaBackground,
                                    guides = guides,
                                    pages = listOf(firstPage)
                                )
                                onCreateMangaProject(project)
                            }
                        },
                        modifier = Modifier
                            .weight(1.5f)
                            .heightIn(min = 48.dp)
                            .testTag("create_project_confirm_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == 0) MaterialTheme.colorScheme.primary else OrangeAccent,
                            contentColor = if (activeTab == 0) MaterialTheme.colorScheme.onPrimary else Color.Black
                        )
                    ) {
                        Text(
                            text = strings.createAndOpen,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}
