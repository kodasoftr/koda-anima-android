package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.NativeRustBridge
import com.example.model.AnimationProject
import com.example.model.BrushPreset
import com.example.model.Layer
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import com.example.engine.KodanimaBitmapPool
import com.example.model.RustThemeTokens
import com.example.model.WorkspaceUiTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ----------------------------------------------------------------------------
// SHARED RUST-BACKED DESKTOP STUDIO STATE
// ----------------------------------------------------------------------------

val DESKTOP_BLEND_MODES = listOf(
    0 to "Normal",
    1 to "Multiply",
    2 to "Screen",
    3 to "Overlay",
    4 to "Add",
    5 to "Darken",
    6 to "Lighten"
)

data class DesktopStudioParams(
    val stabilization: Int = 18,       // 0..100 (Rust stroke stabilizer)
    val antiAliasingLevel: Int = 2,    // 0=None, 1=Weak, 2=Medium, 3=Strong
    val postCorrection: Int = 2,       // 0..10 (Rust post-correction)
    val secondaryColor: Long = 0xFFFFFFFFL,
    val layerBlendModes: Map<Int, Int> = emptyMap(),
    val showCommandBar: Boolean = true,
    val showSubTool: Boolean = true,
    val showToolProperty: Boolean = true,
    val showColorWheel: Boolean = true,
    val showNavigator: Boolean = true,
    val showLayers: Boolean = true,
    val showTimeline: Boolean = true,
    val touchDensity: Boolean = false
)

data class DesktopMenuItemSpec(
    val label: String,
    val shortcut: String = "",
    val checked: Boolean? = null,
    val isDivider: Boolean = false,
    val isSectionHeader: Boolean = false,
    val enabled: Boolean = true,
    val icon: ImageVector? = null,
    val onClick: () -> Unit = {}
)

data class DesktopMenuSpec(
    val title: String,
    val items: List<DesktopMenuItemSpec>
)

private fun formatPctTenths(value: Float): String {
    val tenths = (value.coerceIn(1f, 3200f) * 10f).roundToInt()
    return "${tenths / 10}.${tenths % 10}%"
}

private fun formatDegTenths(value: Float): String {
    val tenths = (value * 10f).roundToInt()
    val absT = kotlin.math.abs(tenths)
    val sign = if (tenths < 0) "-" else ""
    return "$sign${absT / 10}.${absT % 10}°"
}

internal fun contrastOnAccent(accent: Color): Color {
    val lum = 0.2126f * accent.red + 0.7152f * accent.green + 0.0722f * accent.blue
    return if (lum > 0.56f) Color(0xFF101216) else Color.White
}

// ----------------------------------------------------------------------------
// 1. CLASSIC WINDOWS TITLE BAR (e.g., "BASE COL* (1920 x 1080px 192dpi 44.1%)")
// ----------------------------------------------------------------------------

@Composable
fun DesktopDocumentTitleBar(
    projectName: String,
    widthPx: Int,
    heightPx: Int,
    zoom: Float,
    modeBadge: String,
    palette: WorkspacePalette,
    onBack: () -> Unit,
    onSwitchLayout: () -> Unit,
    onSwitchColorTheme: () -> Unit,
    onOpenThreeWheels: (() -> Unit)? = null,
    workspaceMode: WorkspaceUiTheme? = null,
    isTouchDensity: Boolean = false,
    onToggleTouchDensity: (() -> Unit)? = null
) {
    val zoomPct = formatPctTenths(zoom * 100f)
    val barH = if (isTouchDensity) 32.dp else 24.dp
    val btnSize = if (isTouchDensity) 28.dp else 21.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(barH)
            .background(palette.header)
            .border(0.4.dp, palette.border)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(btnSize)
                .clip(RoundedCornerShape(3.dp))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = palette.text, modifier = Modifier.size(13.dp))
        }
        if (workspaceMode != null) {
            Spacer(Modifier.width(3.dp))
            WorkspaceModeIcon(mode = workspaceMode, size = if (isTouchDensity) 20.dp else 16.dp)
        }
        Text(
            text = "$modeBadge  —  $projectName* (${widthPx}×${heightPx}px $zoomPct)",
            color = palette.text,
            fontSize = if (isTouchDensity) 9.8.sp else 8.8.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onToggleTouchDensity != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isTouchDensity) palette.accent.copy(alpha = 0.22f) else palette.panelAlt)
                        .border(0.5.dp, if (isTouchDensity) palette.accent else palette.border, RoundedCornerShape(3.dp))
                        .clickable(onClick = onToggleTouchDensity)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .testTag("ws_title_density_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        if (isTouchDensity) Icons.Default.TouchApp else Icons.Default.DesktopWindows,
                        contentDescription = "Alternar Densidade PC/Toque",
                        tint = if (isTouchDensity) palette.accent else palette.textDim,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        if (isTouchDensity) "Toque" else "PC",
                        color = if (isTouchDensity) palette.accent else palette.textDim,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (onOpenThreeWheels != null) {
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .clickable(onClick = onOpenThreeWheels)
                        .testTag("ws_title_three_wheels_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    ThreeWheelsIcon(tint = palette.text, accentColor = palette.accent, size = 14.dp)
                }
            }
            Box(
                modifier = Modifier
                    .size(btnSize)
                    .clickable(onClick = onSwitchColorTheme)
                    .testTag("ws_title_color_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Palette, contentDescription = "Tema de Cores / 3 Rodas", tint = palette.accent, modifier = Modifier.size(13.dp))
            }
            Box(
                modifier = Modifier
                    .size(btnSize)
                    .clickable(onClick = onSwitchLayout)
                    .testTag("ws_title_layout_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.DashboardCustomize, contentDescription = "Layout", tint = palette.textDim, modifier = Modifier.size(13.dp))
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 2. CLASSIC WINDOWS MENU BAR (File | Edit | Story(P) | Animation | Layer | ...)
// ----------------------------------------------------------------------------

@Composable
fun DesktopWindowsMenuBar(
    menus: List<DesktopMenuSpec>,
    palette: WorkspacePalette,
    isTouchDensity: Boolean = false,
    onOpenCommandPalette: (() -> Unit)? = null,
    onCommandInvoked: ((DesktopMenuItemSpec) -> Unit)? = null
) {
    var openIndex by remember { mutableIntStateOf(-1) }
    val scrollState = rememberScrollState()
    val barH = if (isTouchDensity) 34.dp else 24.dp
    val hPad = if (isTouchDensity) 10.dp else 7.5.dp
    val textSize = if (isTouchDensity) 11.sp else 9.2.sp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(barH)
            .background(palette.panel)
            .border(0.4.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onOpenCommandPalette != null) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(palette.panelAlt)
                        .clickable(onClick = onOpenCommandPalette)
                        .padding(horizontal = if (isTouchDensity) 8.dp else 6.dp)
                        .testTag("ws_menu_command_palette_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Buscar comando (Ctrl+K)",
                        tint = palette.accent,
                        modifier = Modifier.size(if (isTouchDensity) 14.dp else 12.dp)
                    )
                    if (!isTouchDensity) {
                        Text("K", color = palette.textDim, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(scrollState)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                menus.forEachIndexed { idx, menu ->
                    val isOpen = openIndex == idx
                    Box(modifier = Modifier.fillMaxHeight()) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .background(if (isOpen) palette.accent.copy(alpha = 0.28f) else Color.Transparent)
                                .pointerInput(idx) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            // Classic PC behavior: hovering across headers switches open menu seamlessly
                                            if (event.type == PointerEventType.Enter && openIndex >= 0 && openIndex != idx) {
                                                openIndex = idx
                                            }
                                        }
                                    }
                                }
                                .clickable { openIndex = if (isOpen) -1 else idx }
                                .padding(horizontal = hPad)
                                .testTag("ws_menu_${menu.title.lowercase().replace("(", "").replace(")", "")}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = menu.title,
                                color = if (isOpen) palette.accent else palette.text,
                                fontSize = textSize,
                                fontWeight = if (isOpen) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = isOpen,
                            onDismissRequest = { openIndex = -1 },
                            modifier = Modifier.background(palette.panel).border(0.8.dp, palette.border)
                        ) {
                            menu.items.forEach { item ->
                                when {
                                    item.isDivider -> {
                                        HorizontalDivider(thickness = 0.6.dp, color = palette.border)
                                    }
                                    item.isSectionHeader -> {
                                        Text(
                                            text = item.label.uppercase(),
                                            color = palette.accent,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(palette.header.copy(alpha = 0.65f))
                                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                    else -> {
                                        DropdownMenuItem(
                                            enabled = item.enabled,
                                            onClick = {
                                                openIndex = -1
                                                onCommandInvoked?.invoke(item)
                                                item.onClick()
                                            },
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(modifier = Modifier.width(15.dp), contentAlignment = Alignment.Center) {
                                                        when {
                                                            item.checked == true -> Icon(
                                                                Icons.Default.Check,
                                                                contentDescription = null,
                                                                tint = palette.accent,
                                                                modifier = Modifier.size(12.dp)
                                                            )
                                                            item.icon != null -> Icon(
                                                                item.icon,
                                                                contentDescription = null,
                                                                tint = if (item.enabled) palette.text else palette.textDim.copy(alpha = 0.4f),
                                                                modifier = Modifier.size(12.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = item.label,
                                                        color = if (item.enabled) palette.text else palette.textDim.copy(alpha = 0.42f),
                                                        fontSize = if (isTouchDensity) 11.5.sp else 10.2.sp,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (item.shortcut.isNotEmpty()) {
                                                        Spacer(Modifier.width(10.dp))
                                                        Text(
                                                            item.shortcut,
                                                            color = if (item.enabled) palette.textDim else palette.textDim.copy(alpha = 0.35f),
                                                            fontSize = 8.5.sp
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Subtle overflow cue so narrow screens clearly indicate hidden right-hand menus
            if (scrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(palette.header)
                        .border(0.4.dp, palette.border)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = "Mais menus",
                        tint = palette.accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 3. CLASSIC CSP / HARMONY COMMAND ICON BAR
// ----------------------------------------------------------------------------

@Composable
fun DesktopCommandBar(
    canUndo: Boolean,
    canRedo: Boolean,
    onionSkinEnabled: Boolean,
    lightTableEnabled: Boolean,
    mirrorHorizontal: Boolean,
    palette: WorkspacePalette,
    onNewFrame: () -> Unit,
    onSave: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleLightTable: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleFlipH: () -> Unit,
    onOpenProStudio: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenColorTheme: () -> Unit,
    onOpenLayoutSwitcher: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(25.dp)
            .background(palette.panelAlt)
            .border(0.4.dp, palette.border)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        CmdBarIcon(Icons.Default.NoteAdd, "Novo quadro", palette.text, false, palette, onNewFrame)
        CmdBarIcon(Icons.Default.Save, "Salvar", palette.text, false, palette, onSave)
        CmdDivider(palette)
        CmdBarIcon(Icons.AutoMirrored.Filled.Undo, "Desfazer", if (canUndo) palette.text else palette.textDim.copy(0.35f), false, palette, onUndo)
        CmdBarIcon(Icons.AutoMirrored.Filled.Redo, "Refazer", if (canRedo) palette.text else palette.textDim.copy(0.35f), false, palette, onRedo)
        CmdDivider(palette)
        CmdBarIcon(Icons.Default.SelectAll, "Limpar seleção", palette.text, false, palette, onClearSelection)
        CmdBarIcon(Icons.Default.Visibility, "Onion Skin", if (onionSkinEnabled) palette.accent else palette.textDim, onionSkinEnabled, palette, onToggleOnion)
        CmdBarIcon(Icons.Default.Lightbulb, "Light Table", if (lightTableEnabled) palette.accent else palette.textDim, lightTableEnabled, palette, onToggleLightTable)
        CmdDivider(palette)
        CmdBarIcon(Icons.Default.CenterFocusStrong, "Resetar zoom", palette.text, false, palette, onResetZoom)
        CmdBarIcon(Icons.Default.Flip, "Espelhar H", if (mirrorHorizontal) palette.accent else palette.text, mirrorHorizontal, palette, onToggleFlipH)
        CmdDivider(palette)
        CmdBarIcon(Icons.Default.Palette, "Tema de Cores", palette.accent, false, palette, onOpenColorTheme)
        Box(
            modifier = Modifier
                .size(21.dp)
                .clip(RoundedCornerShape(2.dp))
                .clickable(onClick = onOpenProStudio)
                .testTag("ws_cmd_pro_3wheels"),
            contentAlignment = Alignment.Center
        ) { ThreeWheelsIcon(tint = palette.text, accentColor = palette.accent, size = 14.dp) }
        CmdBarIcon(Icons.Default.DashboardCustomize, "Layout", palette.text, false, palette, onOpenLayoutSwitcher)
        CmdBarIcon(Icons.Default.IosShare, "Exportar", palette.accent, false, palette, onOpenExport)
    }
}

@Composable
private fun CmdBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color,
    active: Boolean,
    palette: WorkspacePalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(21.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(if (active) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
            .border(if (active) 0.7.dp else 0.dp, palette.accent, RoundedCornerShape(2.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(13.dp))
    }
}

@Composable
private fun CmdDivider(palette: WorkspacePalette) {
    Box(Modifier.padding(horizontal = 2.dp).width(1.dp).height(14.dp).background(palette.border))
}

// ----------------------------------------------------------------------------
// 4. REAL RUST-COMPUTED SUB-TOOL WAVEFORM PREVIEW
// ----------------------------------------------------------------------------

@Composable
fun CspStrokeWaveformPreview(
    preset: BrushPreset,
    brushSize: Float,
    stabilization: Int,
    antiAliasLevel: Int,
    inkColor: Color,
    modifier: Modifier = Modifier
) {
    val wave = remember(preset.id, brushSize, stabilization, antiAliasLevel) {
        NativeRustBridge.computeCspStrokeWaveform(
            brushSize = brushSize.coerceAtLeast(3f),
            hardness = preset.dynamicParams.hardness,
            stabilization = stabilization,
            antiAliasLevel = antiAliasLevel,
            taperStrength = 0.78f,
            aspectRatio = 1.0f,
            samples = 28
        )
    }
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val count = wave.size / 3
        if (count < 2) return@Canvas
        path.reset()
        for (i in 0 until count) {
            val x = wave[i * 3] * size.width
            val y = (wave[i * 3 + 1] - wave[i * 3 + 2]) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in count - 1 downTo 0) {
            val x = wave[i * 3] * size.width
            val y = (wave[i * 3 + 1] + wave[i * 3 + 2]) * size.height
            path.lineTo(x, y)
        }
        path.close()
        drawPath(path = path, color = inkColor)
    }
}

// ----------------------------------------------------------------------------
// 5. AUTHENTIC CSP COLOR WHEEL (HSV Ring + Inner SV Box, Rust HSV math)
// ----------------------------------------------------------------------------

@Composable
fun CspColorWheelWidget(
    primaryColorArgb: Long,
    secondaryColorArgb: Long,
    palette: WorkspacePalette,
    onSelectPrimaryColor: (Long) -> Unit,
    onSwapColors: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialHsv = remember(primaryColorArgb) {
        NativeRustBridge.argbToHsv(primaryColorArgb.toInt())
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var valF by remember { mutableFloatStateOf(initialHsv[2]) }

    // Keep synced when external eyedropper/swatch picks a new color
    val currentFromHsv = remember(hue, sat, valF) {
        NativeRustBridge.hsvToArgb(hue, sat, valF, 255).toLong() and 0xFFFFFFFFL
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val outerR = min(cx, cy)
                        val innerR = outerR * 0.72f
                        val dx = pos.x - cx
                        val dy = pos.y - cy
                        val dist = sqrt(dx * dx + dy * dy)
                        if (dist >= innerR * 0.96f) {
                            hue = (((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f)
                        } else {
                            val boxHalf = innerR * 0.68f
                            sat = ((pos.x - (cx - boxHalf)) / (boxHalf * 2f)).coerceIn(0f, 1f)
                            valF = (1f - (pos.y - (cy - boxHalf)) / (boxHalf * 2f)).coerceIn(0f, 1f)
                        }
                        val next = NativeRustBridge.hsvToArgb(hue, sat, valF, 255).toLong() and 0xFFFFFFFFL
                        onSelectPrimaryColor(next)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val pos = change.position
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val outerR = min(cx, cy)
                        val innerR = outerR * 0.72f
                        val dx = pos.x - cx
                        val dy = pos.y - cy
                        val dist = sqrt(dx * dx + dy * dy)
                        if (dist >= innerR * 0.96f) {
                            hue = (((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f)
                        } else {
                            val boxHalf = innerR * 0.68f
                            sat = ((pos.x - (cx - boxHalf)) / (boxHalf * 2f)).coerceIn(0f, 1f)
                            valF = (1f - (pos.y - (cy - boxHalf)) / (boxHalf * 2f)).coerceIn(0f, 1f)
                        }
                        val next = NativeRustBridge.hsvToArgb(hue, sat, valF, 255).toLong() and 0xFFFFFFFFL
                        onSelectPrimaryColor(next)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val outerR = min(cx, cy)
                val innerR = outerR * 0.72f
                val ringW = outerR - innerR

                val hueColors = (0..12).map { i ->
                    Color(NativeRustBridge.hsvToArgb((i * 30f) % 360f, 1f, 1f, 255))
                }
                drawCircle(
                    brush = Brush.sweepGradient(hueColors, Offset(cx, cy)),
                    radius = innerR + ringW * 0.5f,
                    center = Offset(cx, cy),
                    style = Stroke(width = ringW)
                )

                // SV square inside wheel
                val boxHalf = innerR * 0.68f
                val left = cx - boxHalf
                val top = cy - boxHalf
                val sqSize = boxHalf * 2f
                val pureHue = Color(NativeRustBridge.hsvToArgb(hue, 1f, 1f, 255))
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.White, pureHue), startX = left, endX = left + sqSize),
                    topLeft = Offset(left, top),
                    size = Size(sqSize, sqSize)
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = top, endY = top + sqSize),
                    topLeft = Offset(left, top),
                    size = Size(sqSize, sqSize)
                )
                drawRect(
                    color = palette.border,
                    topLeft = Offset(left, top),
                    size = Size(sqSize, sqSize),
                    style = Stroke(width = 1f)
                )

                // Hue ring cursor
                val rad = hue * PI.toFloat() / 180f
                val hr = innerR + ringW * 0.5f
                drawCircle(
                    color = Color.White,
                    radius = max(3f, ringW * 0.34f),
                    center = Offset(cx + cos(rad) * hr, cy + sin(rad) * hr),
                    style = Stroke(width = 1.8f)
                )
                // SV cursor
                drawCircle(
                    color = if (valF > 0.5f && sat < 0.4f) Color.Black else Color.White,
                    radius = 4f,
                    center = Offset(left + sat * sqSize, top + (1f - valF) * sqSize),
                    style = Stroke(width = 1.6f)
                )
            }
        }

        // Classic FG / BG / Transparent chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(18.dp)
                    .clickable(onClick = onSwapColors)
            ) {
                Box(
                    Modifier
                        .size(13.dp)
                        .align(Alignment.BottomEnd)
                        .background(Color(secondaryColorArgb))
                        .border(0.8.dp, palette.border)
                )
                Box(
                    Modifier
                        .size(13.dp)
                        .align(Alignment.TopStart)
                        .background(Color(currentFromHsv))
                        .border(1.dp, Color.White.copy(alpha = 0.85f))
                )
            }
            Text(
                text = "H:${hue.toInt()}° S:${(sat * 100).toInt()} V:${(valF * 100).toInt()}",
                color = palette.textDim,
                fontSize = 7.5.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ----------------------------------------------------------------------------
// 6. AUTHENTIC CSP NAVIGATOR (Live Mini Thumbnail + Rust Viewport Box + Controls)
// ----------------------------------------------------------------------------

@Composable
fun CspNavigatorWidget(
    project: AnimationProject,
    currentFrameIndex: Int,
    zoom: Float,
    panX: Float,
    panY: Float,
    rotation: Float,
    palette: WorkspacePalette,
    onSetZoom: (Float) -> Unit,
    onSetRotation: (Float) -> Unit,
    onFlipHorizontal: () -> Unit,
    onResetView: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val vpRect = remember(zoom, panX, panY, project.resolution.width, project.resolution.height) {
        NativeRustBridge.computeNavigatorViewportRect(
            zoom = zoom,
            panX = panX,
            panY = panY,
            projectW = project.resolution.width.toFloat(),
            projectH = project.resolution.height.toFloat()
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(0.5.dp, palette.border)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("NAVIGATOR", color = palette.textDim, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Text("${(zoom * 100f).toInt()}%", color = palette.accent, fontSize = 7.8.sp, fontWeight = FontWeight.Bold)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(palette.canvasBackdrop)
                .border(0.6.dp, palette.border)
                .clip(RoundedCornerShape(1.dp))
        ) {
            if (activeFrame != null) {
                FrameMiniThumbnail(
                    frame = activeFrame,
                    projectWidth = project.resolution.width,
                    projectHeight = project.resolution.height,
                    paperColor = Color.White,
                    modifier = Modifier.fillMaxSize().padding(3.dp)
                )
            }
            Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                val l = vpRect[0] * size.width
                val t = vpRect[1] * size.height
                val r = vpRect[2] * size.width
                val b = vpRect[3] * size.height
                drawRoundRect(
                    color = palette.accent,
                    topLeft = Offset(l, t),
                    size = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                    cornerRadius = CornerRadius(1f, 1f),
                    style = Stroke(width = 1.6f)
                )
            }
        }

        // Zoom + Rotate compact controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("-", color = palette.text, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onSetZoom((zoom / 1.2f).coerceIn(0.25f, 10f)) }.padding(horizontal = 3.dp))
            Slider(
                value = zoom.coerceIn(0.25f, 8f),
                onValueChange = onSetZoom,
                valueRange = 0.25f..8f,
                modifier = Modifier.weight(1f).height(14.dp),
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
            )
            Text("+", color = palette.text, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onSetZoom((zoom * 1.2f).coerceIn(0.25f, 10f)) }.padding(horizontal = 3.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${"%.0f".format(rotation)}°", color = palette.textDim, fontSize = 7.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.panelAlt)
                        .border(0.5.dp, palette.border, RoundedCornerShape(2.dp))
                        .clickable { onSetRotation(((rotation + 15f) % 360f)) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) { Text("↻", color = palette.text, fontSize = 8.sp) }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.panelAlt)
                        .border(0.5.dp, palette.border, RoundedCornerShape(2.dp))
                        .clickable(onClick = onFlipHorizontal)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) { Icon(Icons.Default.Flip, contentDescription = "Espelhar", tint = palette.text, modifier = Modifier.size(10.dp)) }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.panelAlt)
                        .border(0.5.dp, palette.border, RoundedCornerShape(2.dp))
                        .clickable(onClick = onResetView)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) { Text("100%", color = palette.accent, fontSize = 7.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// 7. CSP EX SUB TOOL (waveforms!) + TOOL PROPERTY (Rust Stab/AA) + COLOR WHEEL
// ----------------------------------------------------------------------------

@Composable
fun CspAuthenticLeftDock(
    brushSize: Float,
    brushOpacity: Float,
    activePresetId: Int,
    currentColor: Long,
    studioParams: DesktopStudioParams,
    palette: WorkspacePalette,
    onSelectBrushPreset: (Int) -> Unit,
    onChangeBrushSize: (Float) -> Unit,
    onChangeBrushOpacity: (Float) -> Unit,
    onUpdateStudioParams: (DesktopStudioParams) -> Unit,
    onSelectColor: (Long) -> Unit,
    onSwapColors: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.panel)
            .verticalScroll(rememberScrollState())
            .padding(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (studioParams.showSubTool) {
            SectionCaption("Sub Tool [Pen]", palette)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.bg.copy(alpha = 0.5f))
                    .border(0.5.dp, palette.border)
                    .padding(2.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                BrushPreset.ALL_NATIVE_PRESETS.take(6).forEach { preset ->
                    val sel = preset.id == activePresetId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .background(if (sel) palette.accent.copy(alpha = 0.34f) else Color.Transparent)
                            .clickable { onSelectBrushPreset(preset.id) }
                            .padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CspStrokeWaveformPreview(
                            preset = preset,
                            brushSize = preset.defaultSize.coerceIn(4f, 18f),
                            stabilization = studioParams.stabilization,
                            antiAliasLevel = studioParams.antiAliasingLevel,
                            inkColor = if (sel) palette.accent else palette.text,
                            modifier = Modifier.width(34.dp).height(16.dp)
                        )
                        Text(
                            preset.shortLabel,
                            color = if (sel) palette.accent else palette.text,
                            fontSize = 8.2.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (studioParams.showToolProperty) {
            SectionCaption("Tool Property", palette)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.bg.copy(alpha = 0.4f))
                    .border(0.5.dp, palette.border)
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PropSliderRow("Brush size", "${brushSize.toInt()} px", brushSize.coerceIn(1f, 120f), 1f..120f, palette, onChangeBrushSize)
                PropSliderRow("Opacity", "${(brushOpacity * 100).toInt()}%", brushOpacity.coerceIn(0.05f, 1f), 0.05f..1f, palette, onChangeBrushOpacity)
                PropSliderRow(
                    label = "Stabilization",
                    valueText = "${studioParams.stabilization}",
                    value = studioParams.stabilization.toFloat(),
                    range = 0f..100f,
                    palette = palette,
                    onChange = { onUpdateStudioParams(studioParams.copy(stabilization = it.toInt())) }
                )
                PropSliderRow(
                    label = "Post correction",
                    valueText = "${studioParams.postCorrection}",
                    value = studioParams.postCorrection.toFloat(),
                    range = 0f..10f,
                    palette = palette,
                    onChange = { onUpdateStudioParams(studioParams.copy(postCorrection = it.toInt())) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Anti-aliasing", color = palette.textDim, fontSize = 7.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("∅", "W", "M", "S").forEachIndexed { lvl, sym ->
                            val sel = studioParams.antiAliasingLevel == lvl
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (sel) palette.accent else palette.panelAlt)
                                    .border(0.5.dp, if (sel) palette.accent else palette.border, RoundedCornerShape(2.dp))
                                    .clickable { onUpdateStudioParams(studioParams.copy(antiAliasingLevel = lvl)) },
                                contentAlignment = Alignment.Center
                            ) { Text(sym, color = if (sel) contrastOnAccent(palette.accent) else palette.text, fontSize = 7.5.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }

        if (studioParams.showColorWheel) {
            SectionCaption("Color Wheel", palette)
            CspColorWheelWidget(
                primaryColorArgb = currentColor,
                secondaryColorArgb = studioParams.secondaryColor,
                palette = palette,
                onSelectPrimaryColor = onSelectColor,
                onSwapColors = onSwapColors
            )
        }
    }
}

@Composable
private fun PropSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    palette: WorkspacePalette,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.textDim, fontSize = 7.5.sp)
            Text(valueText, color = palette.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.height(14.dp),
            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
        )
    }
}

// ----------------------------------------------------------------------------
// 8. AUTHENTIC CSP EX LAYER INSPECTOR (Blend Mode + Opacity + Mini Previews)
// ----------------------------------------------------------------------------

@Composable
fun CspLayerInspectorDock(
    project: AnimationProject,
    currentFrameIndex: Int,
    activeLayerIndex: Int,
    studioParams: DesktopStudioParams,
    palette: WorkspacePalette,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onDeleteLayer: () -> Unit,
    onToggleVisibility: (Int) -> Unit,
    onToggleLock: (Int) -> Unit,
    onChangeOpacity: (Int, Float) -> Unit,
    onChangeBlendMode: (Int, Int) -> Unit,
    onOpenFullLayers: () -> Unit,
    modifier: Modifier = Modifier,
    tokens: RustThemeTokens? = null
) {
    val activeFrame = project.frames.getOrNull(currentFrameIndex)
    val layers = activeFrame?.layers ?: emptyList()
    val activeLayer = layers.getOrNull(activeLayerIndex)
    val activeBlendId = studioParams.layerBlendModes[activeLayerIndex] ?: 0
    val activeBlendLabel = DESKTOP_BLEND_MODES.firstOrNull { it.first == activeBlendId }?.second ?: "Normal"
    var blendMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(0.5.dp, palette.border)
            .padding(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        SectionCaption("Layer", palette)

        // Blend Mode Dropdown + Opacity Slider (exact CSP EX bar!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.panelAlt)
                        .border(0.6.dp, palette.border, RoundedCornerShape(2.dp))
                        .clickable { blendMenuOpen = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(activeBlendLabel, color = palette.text, fontSize = 8.sp, maxLines = 1)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = palette.textDim, modifier = Modifier.size(12.dp))
                }
                DropdownMenu(
                    expanded = blendMenuOpen,
                    onDismissRequest = { blendMenuOpen = false },
                    modifier = Modifier.background(palette.panel).border(0.7.dp, palette.border)
                ) {
                    DESKTOP_BLEND_MODES.forEach { (id, lbl) ->
                        DropdownMenuItem(
                            onClick = {
                                blendMenuOpen = false
                                onChangeBlendMode(activeLayerIndex, id)
                            },
                            text = {
                                Text(lbl, color = if (id == activeBlendId) palette.accent else palette.text, fontSize = 9.5.sp)
                            }
                        )
                    }
                }
            }
            if (activeLayer != null) {
                Slider(
                    value = activeLayer.opacity.coerceIn(0.05f, 1f),
                    onValueChange = { onChangeOpacity(activeLayerIndex, it) },
                    valueRange = 0.05f..1f,
                    modifier = Modifier.weight(1f).height(14.dp),
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                )
                Text("${(activeLayer.opacity * 100).toInt()}%", color = palette.accent, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Virtualized layer stack with cached miniature Bitmap thumbnails
        val warningTint = tokens?.warningColor ?: Color(0xFFFFD166)
        val dangerTint = tokens?.dangerColor ?: Color(0xFFFF6B6B)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(palette.bg.copy(alpha = 0.55f))
                .border(0.5.dp, palette.border)
                .padding(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(layers, key = { idx, layer -> "${layer.id}_$idx" }) { idx, layer ->
                val sel = idx == activeLayerIndex
                val bLabel = DESKTOP_BLEND_MODES.firstOrNull { it.first == (studioParams.layerBlendModes[idx] ?: 0) }?.second ?: "Normal"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .background(if (sel) palette.accent.copy(alpha = 0.28f) else palette.panelAlt.copy(alpha = 0.55f))
                        .border(if (sel) 0.8.dp else 0.3.dp, if (sel) palette.accent else palette.border)
                        .clickable { onSelectLayer(idx) }
                        .padding(horizontal = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = "Visibilidade",
                        tint = if (layer.isVisible) palette.text else palette.textDim,
                        modifier = Modifier.size(12.dp).clickable { onToggleVisibility(idx) }
                    )
                    // Cached miniature single-layer bitmap preview
                    LayerMiniPreviewBox(
                        layer = layer,
                        projectWidth = project.resolution.width,
                        projectHeight = project.resolution.height,
                        backdropColor = palette.panelAlt,
                        modifier = Modifier.width(26.dp).height(20.dp).border(0.5.dp, palette.border)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(layer.name, color = palette.text, fontSize = 8.2.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${(layer.opacity * 100).toInt()}% $bLabel", color = palette.textDim, fontSize = 6.8.sp, maxLines = 1)
                    }
                    Icon(
                        if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Bloquear",
                        tint = if (layer.isLocked) warningTint else palette.textDim,
                        modifier = Modifier.size(10.dp).clickable { onToggleLock(idx) }
                    )
                }
            }
        }

        // CSP EX compact footer icons
        Row(
            modifier = Modifier.fillMaxWidth().height(21.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TinyLayerBtn(Icons.Default.Add, "Nova", palette.accent, palette, Modifier.weight(1f), onAddLayer)
            TinyLayerBtn(Icons.Default.ContentCopy, "Duplicar", palette.text, palette, Modifier.weight(1f)) { onDuplicateLayer(activeLayerIndex) }
            TinyLayerBtn(Icons.Default.Layers, "Opções", palette.text, palette, Modifier.weight(1f), onOpenFullLayers)
            TinyLayerBtn(Icons.Default.Delete, "Excluir", dangerTint, palette, Modifier.weight(1f), onDeleteLayer)
        }
    }
}

@Composable
private fun LayerMiniPreviewBox(
    layer: Layer,
    projectWidth: Int,
    projectHeight: Int,
    backdropColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val sig = remember(layer.id, layer.strokes.size, layer.strokes.lastOrNull()?.points?.size) {
        var h = layer.id.hashCode() * 31 + layer.strokes.size
        layer.strokes.take(24).forEach { st ->
            h = h * 31 + st.points.size
            h = h * 31 + st.color.hashCode()
        }
        h
    }
    val thumbBitmap = remember(sig, projectWidth, projectHeight) {
        val tw = 52
        val th = 40
        val bmp = android.graphics.Bitmap.createBitmap(tw, th, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        val path = android.graphics.Path()
        val sx = tw / projectWidth.coerceAtLeast(1).toFloat()
        val sy = th / projectHeight.coerceAtLeast(1).toFloat()
        val scale = min(sx, sy)
        val ox = (tw - projectWidth * scale) * 0.5f
        val oy = (th - projectHeight * scale) * 0.5f
        layer.strokes.take(24).forEach { st ->
            if (st.points.size < 2) return@forEach
            path.reset()
            st.points.forEachIndexed { i, pt ->
                val x = ox + pt.x * scale
                val y = oy + pt.y * scale
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            p.color = st.color.toInt()
            p.alpha = 230
            p.strokeWidth = max(1.0f, st.brushSize * scale * 1.4f)
            c.drawPath(path, p)
        }
        bmp
    }
    Box(modifier = modifier.background(backdropColor)) {
        Image(
            bitmap = thumbBitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun TinyLayerBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color,
    palette: WorkspacePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(2.dp))
            .background(palette.panelAlt)
            .border(0.5.dp, palette.border, RoundedCornerShape(2.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(12.dp))
    }
}

// ----------------------------------------------------------------------------
// 9. CANVAS STAGE STATUS FOOTER (Zoom % | Rotation ° | Flip H | Grid | Onion)
// ----------------------------------------------------------------------------

@Composable
fun DesktopCanvasStatusBar(
    zoom: Float,
    rotation: Float,
    onionSkinEnabled: Boolean,
    mirrorHorizontal: Boolean,
    stabilization: Int,
    palette: WorkspacePalette,
    onResetView: () -> Unit,
    onToggleFlipH: () -> Unit,
    onToggleOnion: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(19.dp)
            .background(palette.header)
            .border(0.4.dp, palette.border)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatPctTenths(zoom * 100f),
            color = palette.accent,
            fontSize = 7.8.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onResetView)
        )
        Text(formatDegTenths(rotation), color = palette.textDim, fontSize = 7.8.sp)
        Text("Stab:$stabilization", color = palette.textDim, fontSize = 7.8.sp)
        Spacer(Modifier.weight(1f))
        Text(
            "Flip H",
            color = if (mirrorHorizontal) palette.accent else palette.textDim,
            fontSize = 7.5.sp,
            fontWeight = if (mirrorHorizontal) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.clickable(onClick = onToggleFlipH)
        )
        Text(
            "Onion",
            color = if (onionSkinEnabled) palette.accent else palette.textDim,
            fontSize = 7.5.sp,
            fontWeight = if (onionSkinEnabled) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.clickable(onClick = onToggleOnion)
        )
        Icon(Icons.Default.GridOn, contentDescription = null, tint = palette.textDim, modifier = Modifier.size(10.dp))
    }
}

@Composable
private fun SectionCaption(title: String, palette: WorkspacePalette) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.header)
            .border(0.4.dp, palette.border)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = palette.text, fontSize = 7.8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
