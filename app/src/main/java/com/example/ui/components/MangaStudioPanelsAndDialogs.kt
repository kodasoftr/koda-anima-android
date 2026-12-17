package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BorderOuter
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.KodanimaGraphicsEngine
import com.example.engine.MangaBrushEngine
import com.example.model.BalloonShape
import com.example.model.BalloonTextDirection
import com.example.model.CanvasAnchor9
import com.example.model.KodanimaTheme
import com.example.model.Layer
import com.example.model.LayerBlendEffect
import com.example.model.MangaBrushType
import com.example.model.MangaFontAsset
import com.example.model.MangaPage
import com.example.model.MangaProject
import com.example.model.MangaReadingDirection
import com.example.model.MangaScreentoneType
import com.example.model.PanelTemplateKind
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

/**
 * Compact floating popover for Brush Size, Opacity & 1-Bit Ink toggle.
 */
@Composable
fun MangaQuickSizePopover(
    visible: Boolean,
    isEraser: Boolean,
    sizePx: Float,
    opacity: Float,
    oneBitInk: Boolean,
    stabilizerLevel: Int = 4,
    theme: KodanimaTheme,
    onChangeSize: (Float) -> Unit,
    onChangeOpacity: (Float) -> Unit,
    onChangeStabilizer: (Int) -> Unit = {},
    onToggleOneBit: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier
    ) {
        val panelColor = Color(theme.panel)
        val accentColor = Color(theme.accent)
        val textColor = Color(theme.text)
        Surface(
            modifier = Modifier
                .width(214.dp)
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = panelColor.copy(alpha = 0.96f)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEraser) "Borracha • ${sizePx.roundToInt()}px" else "Traço • ${sizePx.roundToInt()}px",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                    }
                }
                Slider(
                    value = sizePx.coerceIn(1f, 80f),
                    onValueChange = onChangeSize,
                    valueRange = 1f..80f,
                    modifier = Modifier.height(26.dp),
                    colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                )
                Text(
                    text = "Opacidade • ${(opacity * 100f).roundToInt()}%",
                    fontSize = 10.sp,
                    color = textColor.copy(alpha = 0.78f)
                )
                Slider(
                    value = opacity.coerceIn(0.05f, 1f),
                    onValueChange = onChangeOpacity,
                    valueRange = 0.05f..1f,
                    modifier = Modifier.height(26.dp),
                    colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                )
                Text(
                    text = "Estabilizador • $stabilizerLevel",
                    fontSize = 10.sp,
                    color = textColor.copy(alpha = 0.78f)
                )
                Slider(
                    value = stabilizerLevel.coerceIn(0, 10).toFloat(),
                    onValueChange = { onChangeStabilizer(it.roundToInt()) },
                    valueRange = 0f..10f,
                    steps = 9,
                    modifier = Modifier.height(26.dp).testTag("manga_stabilizer_slider"),
                    colors = SliderDefaults.colors(thumbColor = NeonGreen, activeTrackColor = NeonGreen)
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleOneBit() }
                        .testTag("manga_onebit_toggle"),
                    color = if (oneBitInk) OrangeAccent.copy(alpha = 0.22f) else textColor.copy(alpha = 0.07f),
                    border = BorderStroke(1.dp, if (oneBitInk) OrangeAccent else textColor.copy(alpha = 0.2f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tinta 1-Bit Nítida",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (oneBitInk) OrangeAccent else textColor
                        )
                        Text(
                            text = if (oneBitInk) "ON" else "OFF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (oneBitInk) OrangeAccent else textColor.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact floating Pages carousel popover replacing the heavy top strip.
 */
@Composable
fun MangaPagesPopover(
    visible: Boolean,
    project: MangaProject,
    theme: KodanimaTheme,
    onSelectPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onDuplicatePage: () -> Unit,
    onDeletePage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier = modifier
    ) {
        val panelColor = Color(theme.panel)
        val accentColor = Color(theme.accent)
        val textColor = Color(theme.text)
        Surface(
            modifier = Modifier
                .widthIn(min = 240.dp, max = 330.dp)
                .shadow(14.dp, RoundedCornerShape(16.dp))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .testTag("manga_pages_popover"),
            shape = RoundedCornerShape(16.dp),
            color = panelColor.copy(alpha = 0.96f)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dirLabel = if (project.readingDirection == MangaReadingDirection.RTL_MANGA) "Mangá RTL" else "HQ LTR"
                    Column {
                        Text(project.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${project.activePage.widthPx}×${project.activePage.heightPx}px • ${project.dpi}DPI • $dirLabel",
                            fontSize = 9.5.sp,
                            color = textColor.copy(alpha = 0.68f)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar Páginas", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    project.pages.forEachIndexed { idx, p ->
                        val isActive = idx == project.activePageIndex
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectPage(idx)
                                    onDismiss()
                                }
                                .testTag("manga_page_tab_$idx"),
                            color = if (isActive) accentColor else textColor.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, if (isActive) accentColor else textColor.copy(alpha = 0.2f))
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = "Pág ${p.pageNumber}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActive) Color(theme.bg) else textColor
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onAddPage() }
                            .testTag("manga_add_page_button"),
                        color = NeonGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Nova Página", tint = NeonGreen, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Nova", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = NeonGreen)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onDuplicatePage() }
                            .testTag("manga_duplicate_page_button"),
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicar", tint = accentColor, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Duplicar", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accentColor)
                        }
                    }
                    if (project.pages.size > 1) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDeletePage() }
                                .testTag("manga_delete_page_button"),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir Página", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Three-Wheels floating menu housing advanced Manga tools cleanly off-canvas.
 */
@Composable
fun MangaExtraToolsMenu(
    visible: Boolean,
    project: MangaProject,
    guidesVisible: Boolean,
    gridRulerEnabled: Boolean,
    isQuickPaletteOpen: Boolean,
    isFlipHorizontal: Boolean = false,
    theme: KodanimaTheme,
    onOpenBrushStudio: () -> Unit,
    onToggleGuides: () -> Unit,
    onChangeHalftoneLpi: (Float) -> Unit,
    onOpenResizeCanvas: () -> Unit,
    onToggleGridRuler: () -> Unit,
    onToggleQuickPalette: () -> Unit,
    onActivateEyedropper: () -> Unit = {},
    onToggleFlipHorizontal: () -> Unit = {},
    onClearActiveLayer: () -> Unit = {},
    onOpenTouchGestures: () -> Unit,
    onResetView: () -> Unit,
    onToggleZenMode: () -> Unit,
    onClearPanels: () -> Unit,
    onSaveProject: () -> Unit,
    onOpenSaveShare: () -> Unit = onSaveProject,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onChangeScreentoneType: ((MangaScreentoneType) -> Unit)? = null,
    onChangeScreentoneDensity: ((Float) -> Unit)? = null,
    onChangeScreentoneAngle: ((Float) -> Unit)? = null,
    onChangeScreentoneIntensity: ((Float) -> Unit)? = null,
    onChangeSpeedLineCount: ((Int) -> Unit)? = null,
    onChangeSpeedLineThickness: ((Float) -> Unit)? = null,
    onChangeSpeedLineIntensity: ((Float) -> Unit)? = null
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier
    ) {
        val panelColor = Color(theme.panel)
        val accentColor = Color(theme.accent)
        val textColor = Color(theme.text)

        Surface(
            modifier = Modifier
                .width(244.dp)
                .heightIn(max = 460.dp)
                .shadow(14.dp, RoundedCornerShape(16.dp))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .testTag("manga_extra_tools_menu"),
            shape = RoundedCornerShape(16.dp),
            color = panelColor.copy(alpha = 0.96f)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Estúdio & Ajustes", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = accentColor)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                    }
                }

                MangaMenuItem(Icons.Default.Tune, "Config. Brush (Krita)", textColor, accentColor) {
                    onDismiss()
                    onOpenBrushStudio()
                }
                MangaMenuItem(
                    icon = Icons.Default.BorderOuter,
                    label = if (guidesVisible) "Guias Impressão: ON" else "Guias Impressão: OFF",
                    textColor = textColor,
                    accentColor = OrangeAccent,
                    active = guidesVisible
                ) { onToggleGuides() }

                // Compact Halftone LPI Control
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(
                        text = "Retícula (LPI): ${project.halftoneLpi.roundToInt()} LPI",
                        fontSize = 10.sp,
                        color = textColor.copy(alpha = 0.8f)
                    )
                    Slider(
                        value = project.halftoneLpi.coerceIn(15f, 120f),
                        onValueChange = onChangeHalftoneLpi,
                        valueRange = 15f..120f,
                        modifier = Modifier.height(24.dp),
                        colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                    )
                }

                if (onChangeScreentoneType != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Retículas & Hachuras",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MangaScreentoneType.entries.forEach { stType ->
                                val sel = project.screentoneType == stType
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onChangeScreentoneType(stType) }
                                        .testTag("manga_screentone_type_${stType.id.lowercase()}"),
                                    color = if (sel) OrangeAccent.copy(alpha = 0.24f) else textColor.copy(alpha = 0.08f),
                                    border = BorderStroke(1.dp, if (sel) OrangeAccent else textColor.copy(alpha = 0.2f))
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                        Text(
                                            text = stType.labelPt,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (sel) OrangeAccent else textColor
                                        )
                                    }
                                }
                            }
                        }
                        onChangeScreentoneDensity?.let { onDensity ->
                            Text(
                                text = "Densidade: ${(project.screentoneDensity * 100f).roundToInt()}%",
                                fontSize = 9.5.sp,
                                color = textColor.copy(alpha = 0.78f)
                            )
                            Slider(
                                value = project.screentoneDensity.coerceIn(0.05f, 0.95f),
                                onValueChange = onDensity,
                                valueRange = 0.05f..0.95f,
                                modifier = Modifier.height(22.dp).testTag("manga_screentone_density_slider"),
                                colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                            )
                        }
                        onChangeScreentoneAngle?.let { onAngle ->
                            Text(
                                text = "Ângulo: ${project.screentoneAngleDeg.roundToInt()}°",
                                fontSize = 9.5.sp,
                                color = textColor.copy(alpha = 0.78f)
                            )
                            Slider(
                                value = project.screentoneAngleDeg.coerceIn(0f, 180f),
                                onValueChange = onAngle,
                                valueRange = 0f..180f,
                                modifier = Modifier.height(22.dp).testTag("manga_screentone_angle_slider"),
                                colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                            )
                        }
                        onChangeScreentoneIntensity?.let { onIntensity ->
                            Text(
                                text = "Intensidade Retícula: ${(project.screentoneIntensity * 100f).roundToInt()}%",
                                fontSize = 9.5.sp,
                                color = textColor.copy(alpha = 0.78f)
                            )
                            Slider(
                                value = project.screentoneIntensity.coerceIn(0.05f, 1f),
                                onValueChange = onIntensity,
                                valueRange = 0.05f..1f,
                                modifier = Modifier.height(22.dp).testTag("manga_screentone_intensity_slider"),
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                            )
                        }
                    }
                }

                if (onChangeSpeedLineCount != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Linhas de Velocidade",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonGreen
                        )
                        Text(
                            text = "Quantidade: ${project.speedLineCount}",
                            fontSize = 9.5.sp,
                            color = textColor.copy(alpha = 0.78f)
                        )
                        Slider(
                            value = project.speedLineCount.coerceIn(8, 180).toFloat(),
                            onValueChange = { onChangeSpeedLineCount(it.roundToInt()) },
                            valueRange = 8f..180f,
                            modifier = Modifier.height(22.dp).testTag("manga_speedline_count_slider"),
                            colors = SliderDefaults.colors(thumbColor = NeonGreen, activeTrackColor = NeonGreen)
                        )
                        onChangeSpeedLineThickness?.let { onThick ->
                            Text(
                                text = "Espessura: ${String.format(java.util.Locale.US, "%.1f", project.speedLineThicknessPx)}px",
                                fontSize = 9.5.sp,
                                color = textColor.copy(alpha = 0.78f)
                            )
                            Slider(
                                value = project.speedLineThicknessPx.coerceIn(0.8f, 16f),
                                onValueChange = onThick,
                                valueRange = 0.8f..16f,
                                modifier = Modifier.height(22.dp).testTag("manga_speedline_thickness_slider"),
                                colors = SliderDefaults.colors(thumbColor = NeonGreen, activeTrackColor = NeonGreen)
                            )
                        }
                        onChangeSpeedLineIntensity?.let { onSpInt ->
                            Text(
                                text = "Intensidade Velocidade: ${(project.speedLineIntensity * 100f).roundToInt()}%",
                                fontSize = 9.5.sp,
                                color = textColor.copy(alpha = 0.78f)
                            )
                            Slider(
                                value = project.speedLineIntensity.coerceIn(0.1f, 1f),
                                onValueChange = onSpInt,
                                valueRange = 0.1f..1f,
                                modifier = Modifier.height(22.dp).testTag("manga_speedline_intensity_slider"),
                                colors = SliderDefaults.colors(thumbColor = OrangeAccent, activeTrackColor = OrangeAccent)
                            )
                        }
                    }
                }

                MangaMenuItem(
                    icon = Icons.Default.AspectRatio,
                    label = "Redimensionar Folha",
                    textColor = textColor,
                    accentColor = accentColor,
                    testTag = "manga_resize_canvas_button"
                ) {
                    onDismiss()
                    onOpenResizeCanvas()
                }
                MangaMenuItem(
                    icon = Icons.Default.Grid4x4,
                    label = if (gridRulerEnabled) "Régua Grade: ON" else "Régua Grade",
                    textColor = textColor,
                    accentColor = accentColor,
                    active = gridRulerEnabled
                ) { onToggleGridRuler() }
                MangaMenuItem(
                    icon = Icons.Default.Palette,
                    label = if (isQuickPaletteOpen) "Palheta Rápida: ON" else "Palheta Rápida",
                    textColor = textColor,
                    accentColor = accentColor,
                    active = isQuickPaletteOpen
                ) {
                    onDismiss()
                    onToggleQuickPalette()
                }
                MangaMenuItem(
                    icon = Icons.Default.Colorize,
                    label = "Conta-gotas (Cor)",
                    textColor = textColor,
                    accentColor = accentColor,
                    testTag = "manga_menu_eyedropper"
                ) {
                    onDismiss()
                    onActivateEyedropper()
                }
                MangaMenuItem(
                    icon = Icons.Default.Flip,
                    label = if (isFlipHorizontal) "Espelhar Tela (H): ON" else "Espelhar Tela (H)",
                    textColor = textColor,
                    accentColor = OrangeAccent,
                    active = isFlipHorizontal,
                    testTag = "manga_menu_flip_h"
                ) {
                    onToggleFlipHorizontal()
                }
                MangaMenuItem(Icons.Default.TouchApp, "Gestos (2/3/4 Dedos)", textColor, accentColor) {
                    onDismiss()
                    onOpenTouchGestures()
                }
                MangaMenuItem(Icons.Default.RestartAlt, "Resetar Zoom & Giro", textColor, accentColor) {
                    onDismiss()
                    onResetView()
                }
                MangaMenuItem(Icons.Default.Fullscreen, "Modo Foco (Zen)", textColor, accentColor) {
                    onDismiss()
                    onToggleZenMode()
                }
                MangaMenuItem(
                    icon = Icons.Default.Delete,
                    label = "Limpar Camada Ativa",
                    textColor = MaterialTheme.colorScheme.error,
                    accentColor = MaterialTheme.colorScheme.error,
                    testTag = "manga_menu_clear_layer"
                ) {
                    onDismiss()
                    onClearActiveLayer()
                }
                if (project.activePage.panels.isNotEmpty()) {
                    MangaMenuItem(Icons.Default.Delete, "Limpar Quadros Koma", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.error) {
                        onDismiss()
                        onClearPanels()
                    }
                }
                HorizontalDivider(color = textColor.copy(alpha = 0.12f), modifier = Modifier.padding(vertical = 2.dp))
                MangaMenuItem(Icons.Default.Save, "Exportar & Compartilhar", accentColor, accentColor) {
                    onDismiss()
                    onOpenSaveShare()
                }
                MangaMenuItem(Icons.Default.Save, "Salvar Projeto (.khq)", NeonGreen, NeonGreen) {
                    onDismiss()
                    onSaveProject()
                }
            }
        }
    }
}

@Composable
private fun MangaMenuItem(
    icon: ImageVector,
    label: String,
    textColor: Color,
    accentColor: Color,
    active: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accentColor.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (active) accentColor else textColor.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) accentColor else textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MangaPanelsTemplateDialog(
    onApplyTemplate: (PanelTemplateKind, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    var gutterX by remember { mutableStateOf("24") }
    var gutterY by remember { mutableStateOf("28") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Quadros Vetoriais (Koma)", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gutterX,
                        onValueChange = { gutterX = it },
                        label = { Text("Espaço Horizontal") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gutterY,
                        onValueChange = { gutterY = it },
                        label = { Text("Espaço Vertical") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                PanelTemplateKind.entries.forEach { kind ->
                    Button(
                        onClick = {
                            onApplyTemplate(
                                kind,
                                gutterX.toFloatOrNull() ?: 24f,
                                gutterY.toFloatOrNull() ?: 28f
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(kind.labelPt, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Fechar")
                }
            }
        }
    }
}

@Composable
fun MangaBalloonDialog(
    embeddedFonts: List<MangaFontAsset>,
    onPickFont: () -> Unit,
    onAddBalloon: (BalloonShape, String, BalloonTextDirection, String, Float) -> Unit,
    onDismiss: () -> Unit
) {
    var shape by remember { mutableStateOf(BalloonShape.OVAL) }
    var text by remember { mutableStateOf("Olha isso!") }
    var dir by remember { mutableStateOf(BalloonTextDirection.HORIZONTAL) }
    var selectedFontPath by remember { mutableStateOf(embeddedFonts.firstOrNull()?.entryName ?: "") }
    var outlineWidth by remember { mutableFloatStateOf(0f) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Balão de Fala & Tipografia", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Texto do Balão") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BalloonShape.entries.forEach { sh ->
                        val sel = shape == sh
                        OutlinedButton(
                            onClick = { shape = sh },
                            modifier = Modifier.heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(sh.labelPt, fontSize = 11.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BalloonTextDirection.entries.forEach { d ->
                        val sel = dir == d
                        OutlinedButton(
                            onClick = { dir = d },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, if (sel) OrangeAccent else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(d.labelPt, fontSize = 11.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedFontPath.isBlank()) "Fonte padrão (Sistema)" else "Fonte: ${selectedFontPath.substringAfterLast('/')}",
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onPickFont, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Importar .ttf/.otf", fontSize = 11.sp)
                    }
                }
                Text("Contorno do Texto: ${outlineWidth.roundToInt()} px", fontSize = 11.sp)
                Slider(value = outlineWidth, onValueChange = { outlineWidth = it }, valueRange = 0f..8f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = { onAddBalloon(shape, text, dir, selectedFontPath, outlineWidth) },
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrangeAccent, contentColor = Color.Black)
                    ) {
                        Text("Adicionar Balão", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun MangaResizeCanvasDialog(
    currentPage: MangaPage,
    onConfirmResize: (Int, Int, CanvasAnchor9) -> Unit,
    onDismiss: () -> Unit
) {
    var widthStr by remember { mutableStateOf(currentPage.widthPx.toString()) }
    var heightStr by remember { mutableStateOf(currentPage.heightPx.toString()) }
    var anchor by remember { mutableStateOf(CanvasAnchor9.CENTER) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Redimensionar Folha & Âncora (9 Pontos)", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthStr,
                        onValueChange = { widthStr = it },
                        label = { Text("Largura (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightStr,
                        onValueChange = { heightStr = it },
                        label = { Text("Altura (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                for (row in 0..2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (col in 0..2) {
                            val item = CanvasAnchor9.entries.first { it.row == row && it.col == col }
                            val sel = anchor == item
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { anchor = item },
                                color = if (sel) OrangeAccent.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, if (sel) OrangeAccent else MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(item.labelPt, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val w = widthStr.toIntOrNull()?.coerceIn(256, 8192) ?: currentPage.widthPx
                            val h = heightStr.toIntOrNull()?.coerceIn(256, 16384) ?: currentPage.heightPx
                            onConfirmResize(w, h, anchor)
                        },
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrangeAccent, contentColor = Color.Black)
                    ) {
                        Text("Aplicar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun SketchBookLayersSheet(
    page: MangaPage,
    project: MangaProject,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onToggleVisibility: (Int) -> Unit,
    onToggleLock: (Int) -> Unit,
    onChangeOpacity: (Int, Float) -> Unit,
    onChangeBlend: (Int, LayerBlendEffect) -> Unit,
    onMoveLayer: (Int, Int) -> Unit,
    onDeleteLayer: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("manga_sketchbook_layers_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Camadas (Estilo SketchBook)", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = onAddLayer, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Nova", fontSize = 11.sp)
                    }
                }

                page.layers.forEachIndexed { idx, layer ->
                    val isSel = idx == page.activeLayerIndex
                    val thumb = remember(layer.id, layer.strokes.size, layer.strokes.lastOrNull()?.id, page.widthPx, page.heightPx) {
                        buildMangaLayerThumbnail(layer, page, project)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectLayer(idx) },
                        color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.2.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = layer.name,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(layer.name, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${layer.strokes.size} traços • ${layer.blendEffect.name}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onToggleVisibility(idx) }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = "Visibilidade",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(onClick = { onToggleLock(idx) }, modifier = Modifier.size(48.dp)) {
                                    Icon(
                                        if (layer.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                        contentDescription = "Travar Camada",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Slider(
                                value = layer.opacity,
                                onValueChange = { onChangeOpacity(idx, it) },
                                valueRange = 0f..1f
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    LayerBlendEffect.NORMAL to "Normal",
                                    LayerBlendEffect.MULTIPLY to "Multiplicar",
                                    LayerBlendEffect.SCREEN to "Tela",
                                    LayerBlendEffect.ADD to "Luz"
                                ).forEach { (effect, label) ->
                                    val selBlend = layer.blendEffect == effect
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onChangeBlend(idx, effect) },
                                        color = if (selBlend) OrangeAccent else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selBlend) Color.Black else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (idx > 0) {
                                        OutlinedButton(onClick = { onMoveLayer(idx, idx - 1) }) {
                                            Text("Subir", fontSize = 10.sp)
                                        }
                                    }
                                    if (idx < page.layers.lastIndex) {
                                        OutlinedButton(onClick = { onMoveLayer(idx, idx + 1) }) {
                                            Text("Descer", fontSize = 10.sp)
                                        }
                                    }
                                }
                                if (page.layers.size > 1) {
                                    OutlinedButton(onClick = { onDeleteLayer(idx) }) {
                                        Text("Excluir", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Fechar Camadas")
                }
            }
        }
    }
}

private fun buildMangaLayerThumbnail(layer: Layer, page: MangaPage, project: MangaProject): Bitmap {
    val bmp = Bitmap.createBitmap(64, 88, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(AndroidColor.TRANSPARENT)
    val c = AndroidCanvas(bmp)
    val sx = 64f / page.widthPx.toFloat().coerceAtLeast(1f)
    val sy = 88f / page.heightPx.toFloat().coerceAtLeast(1f)
    c.scale(sx, sy)
    for (st in layer.strokes.takeLast(60)) {
        val raw = st.customBrushParams
        if (raw != null && raw.startsWith("manga:")) {
            val brushType = MangaBrushType.fromId(raw.split(':').getOrNull(1))
            MangaBrushEngine.renderMangaStroke(
                canvas = c,
                points = st.points,
                brush = brushType,
                baseColorArgb = st.color,
                brushSizePx = st.brushSize.coerceAtLeast(8f),
                opacity = st.opacity,
                oneBitInk = project.crispOneBitInk,
                halftoneLpi = project.halftoneLpi,
                pageDpi = project.dpi
            )
        } else {
            KodanimaGraphicsEngine.drawStrokeToCanvas(st, c)
        }
    }
    return bmp
}
