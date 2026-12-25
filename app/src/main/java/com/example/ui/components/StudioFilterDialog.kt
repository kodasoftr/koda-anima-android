package com.example.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.CameraBuiltInEffect
import com.example.model.CameraPostEffectSettings
import com.example.model.RustThemeTokens

/**
 * Compact live Filter & Camera FX dialog using razor-thin [StudioThinSlider] bars.
 * Edits real [CameraPostEffectSettings], triggers [CameraBuiltInEffect] presets,
 * and applies direct layer stroke transformations (Invert, Grayscale, Dust Cleanup).
 */
@Composable
fun StudioFilterDialog(
    effects: CameraPostEffectSettings,
    cameraEnabled: Boolean,
    tokens: RustThemeTokens,
    onUpdateEffects: (CameraPostEffectSettings) -> Unit,
    onResetEffects: () -> Unit,
    onApplyStrokeFilter: (kind: String) -> Unit,
    onApplyCameraPreset: (CameraBuiltInEffect) -> Unit,
    onToggleCamera: () -> Unit,
    onDismiss: () -> Unit
) {
    val bg = Color(tokens.panel)
    val alt = Color(tokens.panelAlt)
    val border = Color(tokens.border)
    val accent = Color(tokens.accent)
    val text = Color(tokens.text)
    val textDim = Color(tokens.textDim)
    val track = Color(tokens.bg).copy(alpha = 0.85f)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .border(0.8.dp, border, RoundedCornerShape(8.dp))
                .testTag("studio_filter_dialog"),
            color = bg,
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Filtros e Efeitos", color = text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(alt)
                                .border(0.5.dp, border, RoundedCornerShape(4.dp))
                                .clickable(onClick = onResetEffects)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) { Text("Zerar", color = textDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(accent)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) { Text("OK", color = tokens.accentFgColor, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }

                // Live post-effect sliders
                Text("Efeitos ao Vivo", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(tokens.bg).copy(0.45f), RoundedCornerShape(6.dp))
                        .border(0.5.dp, border, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FilterThinRow("Desfoque Radial (Blur)", "${(effects.radialBlur * 100).toInt()}%", effects.radialBlur, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(radialBlur = it))
                    }
                    FilterThinRow("Brilho / Bloom", "${(effects.bloom * 100).toInt()}%", effects.bloom, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(bloom = it))
                    }
                    FilterThinRow("Vinheta", "${(effects.vignette * 100).toInt()}%", effects.vignette, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(vignette = it))
                    }
                    FilterThinRow("Aberração Cromática", "${(effects.chromaticAberration * 100).toInt()}%", effects.chromaticAberration, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(chromaticAberration = it))
                    }
                    FilterThinRow("Granulação / Ruído", "${(effects.filmGrain * 100).toInt()}%", effects.filmGrain, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(filmGrain = it))
                    }
                    FilterThinRow("Sépia", "${(effects.sepia * 100).toInt()}%", effects.sepia, 0f..1f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(sepia = it))
                    }
                    FilterThinRow("Contraste", "${if (effects.contrastBoost >= 0) "+" else ""}${(effects.contrastBoost * 100).toInt()}%", effects.contrastBoost, -0.5f..0.5f, accent, track, text, textDim) {
                        onUpdateEffects(effects.copy(contrastBoost = it))
                    }
                }

                // Direct layer stroke filters
                Text("Camada Ativa", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    listOf(
                        "INVERT" to "Inverter",
                        "GRAYSCALE" to "Cinza",
                        "SEPIA_TINT" to "Sépia",
                        "REMOVE_DUST" to "Limpar Ruído",
                        "BOOST_OPACITY" to "Reforçar Traço"
                    ).forEach { (kind, lbl) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(alt)
                                .border(0.5.dp, border, RoundedCornerShape(4.dp))
                                .clickable { onApplyStrokeFilter(kind) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                                .testTag("filter_layer_$kind")
                        ) { Text(lbl, color = text, fontSize = 9.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }

                // Camera 2D/3D movement presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Movimentos de Câmera", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (cameraEnabled) "Câmera: ON" else "Câmera: OFF",
                        color = if (cameraEnabled) accent else textDim,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onToggleCamera)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    CameraBuiltInEffect.entries.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(alt)
                                .border(0.5.dp, border, RoundedCornerShape(4.dp))
                                .clickable { onApplyCameraPreset(preset) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) { Text(preset.labelPt, color = text, fontSize = 8.8.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun FilterThinRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    track: Color,
    text: Color,
    textDim: Color,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = textDim, fontSize = 8.5.sp)
            Text(valueText, color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
        }
        StudioThinSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            accentColor = accent,
            trackColor = track,
            thumbColor = text,
            barHeightDp = 3f
        )
    }
}
