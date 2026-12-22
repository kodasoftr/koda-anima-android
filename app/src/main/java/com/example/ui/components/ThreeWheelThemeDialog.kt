package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.NativeRustBridge
import com.example.model.KodanimaTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive **3 Rodas Cromáticas** state persisted offline per user and resolved via Rust
 * (`mode_engines::resolve_three_wheel_theme_tokens_json`) across all 4 studio modes.
 */
data class ThreeWheelCustomTheme(
    val enabled: Boolean = false,
    val bgArgb: Long = KodanimaTheme.ROXO_BLACK.bg,
    val panelArgb: Long = KodanimaTheme.ROXO_BLACK.panel,
    val accentArgb: Long = KodanimaTheme.ROXO_BLACK.accent
)

/**
 * Full **3 Rodas** theme dialog restoring:
 *  - Tab 0: **3 Rodas Cromáticas** (independent Hue/Sat wheels + Value sliders for Fundo, Painéis, Destaque)
 *  - Tab 1: **Temas Prontos** (10 presets synced with the 3 wheels)
 *  - Direct shortcut to **Mais Ferramentas (3 Rodas)** extras menu
 */
@Composable
fun ThreeWheelThemePickerDialog(
    currentTheme: KodanimaTheme,
    customTheme: ThreeWheelCustomTheme,
    palette: WorkspacePalette,
    onSelectPreset: (KodanimaTheme) -> Unit,
    onApplyThreeWheels: (ThreeWheelCustomTheme) -> Unit,
    onResetDefault: () -> Unit,
    onOpenThreeWheelsExtras: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var bgColor by remember(customTheme, currentTheme) {
        mutableStateOf(if (customTheme.enabled) customTheme.bgArgb else currentTheme.bg)
    }
    var panelColor by remember(customTheme, currentTheme) {
        mutableStateOf(if (customTheme.enabled) customTheme.panelArgb else currentTheme.panel)
    }
    var accentColor by remember(customTheme, currentTheme) {
        mutableStateOf(if (customTheme.enabled) customTheme.accentArgb else currentTheme.accent)
    }

    // Live semantic resolution via Rust core (or 1:1 Kotlin mirror)
    val previewTokens = remember(bgColor, panelColor, accentColor) {
        NativeRustBridge.resolveThreeWheelThemeTokens(bgColor, panelColor, accentColor)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(previewTokens.panel),
            border = androidx.compose.foundation.BorderStroke(1.2.dp, Color(previewTokens.accent).copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().testTag("three_wheel_theme_dialog")
        ) {
            Column(
                modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThreeWheelsIcon(
                        tint = Color(previewTokens.text),
                        accentColor = Color(previewTokens.accent),
                        size = 20.dp
                    )
                    Text(
                        "Temas & 3 Rodas",
                        color = Color(previewTokens.text),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (onOpenThreeWheelsExtras != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(previewTokens.accent).copy(alpha = 0.2f))
                                .border(0.8.dp, Color(previewTokens.accent), RoundedCornerShape(6.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenThreeWheelsExtras()
                                }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                .testTag("theme_open_3wheels_extras_btn")
                        ) {
                            Text("Menu 3 Rodas", color = Color(previewTokens.accent), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Tabs: 3 Rodas Cromáticas | Temas Prontos
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(previewTokens.bg))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("3 Rodas Cromáticas", "Temas Prontos").forEachIndexed { idx, label ->
                        val sel = activeTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (sel) Color(previewTokens.accent) else Color.Transparent)
                                .clickable { activeTab = idx }
                                .padding(vertical = 6.dp)
                                .testTag("theme_tab_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (sel) previewTokens.accentFgColor else Color(previewTokens.textDim),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        KodanimaTheme.PRETO_OLED to "Preto OLED",
                        KodanimaTheme.CINZA_CLARO_PC to "Cinza Claro PC",
                        KodanimaTheme.GRAFITE_PRO to "Grafite Pro"
                    ).forEach { (preset, shortLabel) ->
                        val active = !customTheme.enabled && currentTheme == preset
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(preset.bg))
                                .border(
                                    width = if (active) 1.5.dp else 0.7.dp,
                                    color = if (active) Color(preset.accent) else Color(previewTokens.border),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    bgColor = preset.bg
                                    panelColor = preset.panel
                                    accentColor = preset.accent
                                    onSelectPreset(preset)
                                }
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                                .testTag("theme_quick_${preset.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.accent))
                            )
                            Text(
                                shortLabel,
                                color = Color(preset.text),
                                fontSize = 8.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (activeTab == 0) {
                    // 3 Independent HSV Chromatic Wheels
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        MiniChromaticWheelColumn(
                            title = "1. Fundo",
                            subtitle = "Superfícies",
                            colorArgb = bgColor,
                            labelColor = Color(previewTokens.text),
                            dimColor = Color(previewTokens.textDim),
                            accentColor = Color(previewTokens.accent),
                            testTag = "wheel_bg",
                            onColorChange = { next ->
                                bgColor = next
                                onApplyThreeWheels(ThreeWheelCustomTheme(true, next, panelColor, accentColor))
                            }
                        )
                        MiniChromaticWheelColumn(
                            title = "2. Painéis",
                            subtitle = "Bordas",
                            colorArgb = panelColor,
                            labelColor = Color(previewTokens.text),
                            dimColor = Color(previewTokens.textDim),
                            accentColor = Color(previewTokens.accent),
                            testTag = "wheel_panel",
                            onColorChange = { next ->
                                panelColor = next
                                onApplyThreeWheels(ThreeWheelCustomTheme(true, bgColor, next, accentColor))
                            }
                        )
                        MiniChromaticWheelColumn(
                            title = "3. Destaque",
                            subtitle = "Acentos",
                            colorArgb = accentColor,
                            labelColor = Color(previewTokens.text),
                            dimColor = Color(previewTokens.textDim),
                            accentColor = Color(previewTokens.accent),
                            testTag = "wheel_accent",
                            onColorChange = { next ->
                                accentColor = next
                                onApplyThreeWheels(ThreeWheelCustomTheme(true, bgColor, panelColor, next))
                            }
                        )
                    }

                    // Live preview bar showing Rust-resolved contrast tokens
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(previewTokens.bg))
                            .border(1.dp, Color(previewTokens.border), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(previewTokens.panelAlt))
                                .border(0.8.dp, Color(previewTokens.border), RoundedCornerShape(5.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Painel", color = Color(previewTokens.text), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(previewTokens.accent))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Destaque", color = previewTokens.accentFgColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.weight(1f))
                        val bgLum = (((previewTokens.bg shr 16) and 0xFF) * 0.2126f +
                            ((previewTokens.bg shr 8) and 0xFF) * 0.7152f +
                            (previewTokens.bg and 0xFF) * 0.0722f) / 255f
                        Text(
                            if (bgLum > 0.52f) "Claro" else "Escuro",
                            color = Color(previewTokens.textDim),
                            fontSize = 8.5.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                bgColor = KodanimaTheme.ROXO_BLACK.bg
                                panelColor = KodanimaTheme.ROXO_BLACK.panel
                                accentColor = KodanimaTheme.ROXO_BLACK.accent
                                onResetDefault()
                            },
                            modifier = Modifier.weight(1f).testTag("three_wheel_reset_btn")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(previewTokens.text))
                            Text(" Padrão", fontSize = 10.sp, color = Color(previewTokens.text))
                        }
                        Button(
                            onClick = {
                                onApplyThreeWheels(ThreeWheelCustomTheme(true, bgColor, panelColor, accentColor))
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(previewTokens.accent)),
                            modifier = Modifier.weight(1f).testTag("three_wheel_apply_btn")
                        ) {
                            Text("Aplicar", fontSize = 10.sp, color = previewTokens.accentFgColor, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    KodanimaTheme.entries.forEach { t ->
                        val sel = !customTheme.enabled && t == currentTheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(t.bg))
                                .border(if (sel) 2.dp else 1.dp, Color(t.accent).copy(alpha = if (sel) 1f else 0.4f), RoundedCornerShape(8.dp))
                                .clickable {
                                    bgColor = t.bg
                                    panelColor = t.panel
                                    accentColor = t.accent
                                    onSelectPreset(t)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(Modifier.size(13.dp).clip(CircleShape).background(Color(t.panel)).border(0.5.dp, Color.White.copy(0.3f), CircleShape))
                                Box(Modifier.size(13.dp).clip(CircleShape).background(Color(t.accent)))
                            }
                            Text(t.namePt, color = Color(t.text), fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (sel) Text("Ativo", color = Color(t.accent), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniChromaticWheelColumn(
    title: String,
    subtitle: String,
    colorArgb: Long,
    labelColor: Color,
    dimColor: Color,
    accentColor: Color,
    testTag: String,
    onColorChange: (Long) -> Unit
) {
    val hsvInit = remember(colorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(colorArgb.toInt(), it) }
    }
    var hue by remember(colorArgb) { mutableFloatStateOf(hsvInit[0]) }
    var sat by remember(colorArgb) { mutableFloatStateOf(hsvInit[1]) }
    var value by remember(colorArgb) { mutableFloatStateOf(hsvInit[2]) }

    fun emit(h: Float, s: Float, v: Float) {
        hue = h
        sat = s
        value = v
        val argb = AndroidColor.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL
        onColorChange(argb or 0xFF000000L)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Text(title, color = labelColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(subtitle, color = dimColor, fontSize = 7.5.sp, textAlign = TextAlign.Center)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .testTag(testTag)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = min(cx, cy).coerceAtLeast(1f)
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val nh = (((atan2(dy, dx) * 180.0 / PI).toFloat()) + 360f) % 360f
                        val ns = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                        emit(nh, ns, value)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val r = min(cx, cy).coerceAtLeast(1f)
                        val dx = change.position.x - cx
                        val dy = change.position.y - cy
                        val nh = (((atan2(dy, dx) * 180.0 / PI).toFloat()) + 360f) % 360f
                        val ns = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                        emit(nh, ns, value)
                    }
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val r = min(size.width, size.height) * 0.5f
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val sweepColors = listOf(
                    Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                )
                drawCircle(Brush.sweepGradient(sweepColors, center = center), radius = r, center = center)
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White, Color.Transparent),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center
                )
                drawCircle(Color.Black.copy(alpha = 1f - value.coerceIn(0.08f, 1f)), radius = r, center = center)
                drawCircle(Color.White.copy(alpha = 0.45f), radius = r, center = center, style = Stroke(width = 1.2f))

                val angRad = (hue * PI / 180.0).toFloat()
                val markerR = sat.coerceIn(0f, 1f) * (r - 4f)
                val mx = center.x + cos(angRad) * markerR
                val my = center.y + sin(angRad) * markerR
                drawCircle(Color.White, radius = 5f, center = Offset(mx, my), style = Stroke(width = 2f))
                drawCircle(Color(colorArgb), radius = 3.5f, center = Offset(mx, my))
            }
        }
        Slider(
            value = value.coerceIn(0.06f, 1f),
            onValueChange = { emit(hue, sat, it) },
            valueRange = 0.06f..1f,
            modifier = Modifier.size(width = 74.dp, height = 18.dp),
            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
        )
    }
}
