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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BucketFillConfig
import com.example.model.BucketFillMode
import com.example.model.BucketGradientPreset
import com.example.model.BucketGradientType
import com.example.model.BucketReferenceMode
import com.example.model.GradientColorStop
import com.example.model.Layer
import com.example.model.LocalAppStrings
import kotlin.math.roundToInt

/**
 * Floating Config. Balde popover opened when tapping the Bucket tool (or its gear icon).
 * Exposes Expandir Área (px), Pintar Sempre Por Baixo da Line Art, Referência (Todas / Selecionadas),
 * and quick multi-layer reference checkboxes + creation of multiple Bucket fill layers.
 */
@Composable
fun BucketConfigPopover(
    config: BucketFillConfig,
    frameLayers: List<Layer>,
    localLayers: List<Layer>,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onUpdateConfig: (BucketFillConfig) -> Unit,
    onToggleTimelineLayerReference: (Int) -> Unit,
    onToggleLocalLayerReference: (Int) -> Unit,
    onCreateBucketLayer: () -> Unit,
    onSelectBucketTargetLayer: (String) -> Unit,
    onDismiss: () -> Unit,
    currentBrushColor: Long = 0xFF00D2FFL,
    onPickTextureImage: (() -> Unit)? = null,
    onSaveGradientPreset: ((String) -> Unit)? = null,
    onApplyGradientPreset: ((BucketGradientPreset) -> Unit)? = null,
    onOpenTextureMeshEditor: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var expandText by remember(config.expandPixels) { mutableStateOf(config.expandPixels.toString()) }
    var activeStopIndex by remember { mutableIntStateOf(0) }
    val allAvailableLayers = remember(frameLayers, localLayers) {
        val list = ArrayList<Triple<Layer, Boolean, Int>>(frameLayers.size + localLayers.size)
        frameLayers.forEachIndexed { idx, l -> list.add(Triple(l, false, idx)) }
        localLayers.forEachIndexed { idx, l -> list.add(Triple(l, true, idx)) }
        list
    }
    val bucketLayers = allAvailableLayers.filter { it.first.isBucketLayer }
    val activeBucketName = allAvailableLayers.firstOrNull {
        it.first.id == config.activeBucketTargetLayerId
    }?.first?.name ?: bucketLayers.lastOrNull()?.first?.name ?: "Criada automaticamente"

    Surface(
        modifier = modifier
            .widthIn(min = 255.dp, max = 315.dp)
            .heightIn(max = 520.dp)
            .testTag("bucket_config_popover"),
        shape = RoundedCornerShape(16.dp),
        color = panelColor.copy(alpha = 0.98f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.FormatColorFill,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        strings.bucketConfigTitle,
                        color = textColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar Config. do Balde",
                        tint = textColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.1f))

            // 1. Expandir Área (Crescer Pixels)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Expandir área (px)",
                        color = textColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Evita bordas brancas no contorno",
                        color = textColor.copy(alpha = 0.6f),
                        fontSize = 9.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(textColor.copy(alpha = 0.1f))
                            .clickable {
                                val next = (config.expandPixels - 1).coerceIn(-8, 24)
                                expandText = next.toString()
                                onUpdateConfig(config.copy(expandPixels = next))
                            }
                            .testTag("bucket_expand_minus"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Diminuir expansão", tint = textColor, modifier = Modifier.size(14.dp))
                    }
                    BasicTextField(
                        value = expandText,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() || it == '-' }.take(3)
                            expandText = clean
                            clean.toIntOrNull()?.let { v ->
                                onUpdateConfig(config.copy(expandPixels = v.coerceIn(-8, 24)))
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(accentColor),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.12f))
                            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("bucket_expand_input")
                    )
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(textColor.copy(alpha = 0.1f))
                            .clickable {
                                val next = (config.expandPixels + 1).coerceIn(-8, 24)
                                expandText = next.toString()
                                onUpdateConfig(config.copy(expandPixels = next))
                            }
                            .testTag("bucket_expand_plus"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Aumentar expansão", tint = textColor, modifier = Modifier.size(14.dp))
                    }
                }
            }

            // 1b. Tolerância de Cor (anti-aliasing) e Fechar Lacunas
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Tolerância: ${config.tolerance}",
                        color = textColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    androidx.compose.material3.Slider(
                        value = config.tolerance.toFloat(),
                        onValueChange = { v ->
                            onUpdateConfig(config.copy(tolerance = v.toInt().coerceIn(0, 120)))
                        },
                        valueRange = 0f..120f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .testTag("bucket_tolerance_slider"),
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor
                        )
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "Fechar lacunas",
                        color = textColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(0, 1, 2, 4).forEach { gapPx ->
                            val chosen = config.closeGapsPixels == gapPx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (chosen) accentColor else textColor.copy(alpha = 0.08f))
                                    .clickable { onUpdateConfig(config.copy(closeGapsPixels = gapPx)) }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .testTag("bucket_gap_$gapPx")
                            ) {
                                Text(
                                    text = if (gapPx == 0) "Off" else "${gapPx}px",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (chosen) Color.White else textColor
                                )
                            }
                        }
                    }
                }
            }

            // 1c. Opacidade do Balde & Modo de Preenchimento (Sólido / Degradê / Textura)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${strings.bucketFillOpacityLabel}: ${(config.fillOpacity * 100).roundToInt()}%",
                        color = textColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Slider(
                    value = config.fillOpacity.coerceIn(0.05f, 1.0f),
                    onValueChange = { v -> onUpdateConfig(config.copy(fillOpacity = v.coerceIn(0.05f, 1.0f))) },
                    valueRange = 0.05f..1.0f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .testTag("bucket_opacity_slider"),
                    colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val modes = listOf(
                        BucketFillMode.SOLID to strings.bucketSolidLabel,
                        BucketFillMode.GRADIENT to strings.bucketGradientLabel,
                        BucketFillMode.TEXTURE to strings.bucketTextureLabel
                    )
                    modes.forEach { (mode, label) ->
                        val chosen = config.fillMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (chosen) accentColor else textColor.copy(alpha = 0.08f))
                                .clickable { onUpdateConfig(config.copy(fillMode = mode)) }
                                .padding(vertical = 5.dp)
                                .testTag("bucket_fill_mode_${mode.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (chosen) Color.White else textColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (config.fillMode == BucketFillMode.GRADIENT) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(textColor.copy(alpha = 0.05f))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                BucketGradientType.LINEAR to strings.bucketLinearLabel,
                                BucketGradientType.RADIAL to strings.bucketRadialLabel
                            ).forEach { (gType, gLabel) ->
                                val active = config.gradientType == gType
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) accentColor.copy(alpha = 0.25f) else Color.Transparent)
                                        .border(1.dp, if (active) accentColor else textColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .clickable { onUpdateConfig(config.copy(gradientType = gType)) }
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(gLabel, color = if (active) accentColor else textColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Text(
                            "${strings.bucketAngleLabel}: ${config.gradientAngleDeg.roundToInt()}°",
                            color = textColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = config.gradientAngleDeg.coerceIn(0f, 360f),
                            onValueChange = { onUpdateConfig(config.copy(gradientAngleDeg = it)) },
                            valueRange = 0f..360f,
                            modifier = Modifier.fillMaxWidth().height(20.dp),
                            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                        )

                        val safeStops = if (config.gradientStops.size >= 2) config.gradientStops else listOf(
                            GradientColorStop(0f, 0xFF00D2FFL, "stop_0"),
                            GradientColorStop(1f, 0xFFFF3366L, "stop_1")
                        )
                        val clampedStopIdx = activeStopIndex.coerceIn(0, safeStops.lastIndex)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            safeStops.forEachIndexed { sIdx, stop ->
                                val isSelStop = sIdx == clampedStopIdx
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(stop.color))
                                        .border(if (isSelStop) 2.dp else 1.dp, if (isSelStop) accentColor else textColor.copy(alpha = 0.45f), CircleShape)
                                        .clickable { activeStopIndex = sIdx }
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accentColor.copy(alpha = 0.16f))
                                    .clickable {
                                        val updated = safeStops.toMutableList()
                                        updated[clampedStopIdx] = updated[clampedStopIdx].copy(color = currentBrushColor)
                                        onUpdateConfig(config.copy(gradientStops = updated))
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text("Usar Cor Ativa", color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                0xFF00D2FFL, 0xFFFF3366L, 0xFF7C4DFFL, 0xFF00E676L,
                                0xFFFFB300L, 0xFFFFFFFFL, 0xFF14161FL
                            ).forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(0.8.dp, textColor.copy(alpha = 0.4f), CircleShape)
                                        .clickable {
                                            val updated = safeStops.toMutableList()
                                            updated[clampedStopIdx] = updated[clampedStopIdx].copy(color = col)
                                            onUpdateConfig(config.copy(gradientStops = updated))
                                        }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onSaveGradientPreset != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accentColor.copy(alpha = 0.2f))
                                        .clickable { onSaveGradientPreset("P${config.savedGradientPresets.size + 1}") }
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                        .testTag("bucket_save_gradient_preset_btn")
                                ) {
                                    Text("+ Preset", color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            config.savedGradientPresets.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(textColor.copy(alpha = 0.08f))
                                        .clickable { onApplyGradientPreset?.invoke(preset) }
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(preset.name, color = textColor, fontSize = 9.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                } else if (config.fillMode == BucketFillMode.TEXTURE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(textColor.copy(alpha = 0.05f))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor.copy(alpha = 0.18f))
                                .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                .clickable { onPickTextureImage?.invoke() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("bucket_pick_texture_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                                Text(
                                    strings.bucketSelectTextureLabel,
                                    color = accentColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!config.texturePatternUri.isNullOrBlank()) {
                            Text(
                                "Escala: ${(config.textureScale * 100).roundToInt()}%",
                                color = textColor,
                                fontSize = 9.5.sp
                            )
                            Slider(
                                value = config.textureScale.coerceIn(0.25f, 3.0f),
                                onValueChange = { onUpdateConfig(config.copy(textureScale = it)) },
                                valueRange = 0.25f..3.0f,
                                modifier = Modifier.fillMaxWidth().height(20.dp),
                                colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                            )
                            Text(
                                "${strings.bucketAngleLabel}: ${config.textureRotationDeg.roundToInt()}°",
                                color = textColor,
                                fontSize = 9.5.sp
                            )
                            Slider(
                                value = config.textureRotationDeg.coerceIn(0f, 360f),
                                onValueChange = { onUpdateConfig(config.copy(textureRotationDeg = it)) },
                                valueRange = 0f..360f,
                                modifier = Modifier.fillMaxWidth().height(20.dp),
                                colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor)
                            )
                            if (onOpenTextureMeshEditor != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(accentColor)
                                        .clickable { onOpenTextureMeshEditor() }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("bucket_modify_texture_mesh_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Default.GridOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Text(
                                            strings.bucketModifyTextureLabel,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Pintar Sempre Por Baixo da Line Art
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(textColor.copy(alpha = 0.05f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Pintar por baixo da line art",
                        color = textColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (config.paintUnderneathLineArt) "Alvo: $activeBucketName"
                        else "Preenche direto na camada ativa",
                        color = if (config.paintUnderneathLineArt) accentColor else textColor.copy(alpha = 0.6f),
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = config.paintUnderneathLineArt,
                    onCheckedChange = { checked ->
                        onUpdateConfig(config.copy(paintUnderneathLineArt = checked))
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accentColor),
                    modifier = Modifier.testTag("bucket_paint_under_switch")
                )
            }

            if (config.paintUnderneathLineArt) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Camadas Balde:", color = textColor.copy(alpha = 0.72f), fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.2f))
                            .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .clickable { onCreateBucketLayer() }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("bucket_add_layer_btn")
                    ) {
                        Text("+ Balde", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (bucketLayers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        bucketLayers.take(3).forEach { (layer, _, _) ->
                            val isTarget = layer.id == config.activeBucketTargetLayerId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isTarget) accentColor else textColor.copy(alpha = 0.08f))
                                    .clickable { onSelectBucketTargetLayer(layer.id) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    layer.name,
                                    color = if (isTarget) Color.White else textColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.1f))

            // 3. Modo de Referência (Todas vs Múltiplas Camadas Selecionadas)
            Text(
                "Camadas de Referência (Limite):",
                color = textColor.copy(alpha = 0.8f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BucketReferenceMode.entries.forEach { mode ->
                    val selected = config.referenceMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accentColor else textColor.copy(alpha = 0.08f))
                            .clickable { onUpdateConfig(config.copy(referenceMode = mode)) }
                            .padding(vertical = 6.dp)
                            .testTag("bucket_ref_mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (mode == BucketReferenceMode.ALL_LAYERS) "Todas" else "Selecionadas",
                            color = if (selected) Color.White else textColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (config.referenceMode == BucketReferenceMode.SELECTED_LAYERS) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    allAvailableLayers.reversed().take(5).forEach { (layer, isLocal, idx) ->
                        val isRef = layer.isBucketReference || layer.id in config.selectedReferenceLayerIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isRef) accentColor.copy(alpha = 0.16f) else textColor.copy(alpha = 0.04f))
                                .clickable {
                                    if (isLocal) onToggleLocalLayerReference(idx)
                                    else onToggleTimelineLayerReference(idx)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Layers,
                                contentDescription = null,
                                tint = if (isRef) accentColor else textColor.copy(alpha = 0.5f),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isLocal) "${layer.name} (Quadro)" else layer.name,
                                color = textColor,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (isRef) "REF ✓" else "Marcar",
                                color = if (isRef) accentColor else textColor.copy(alpha = 0.5f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextureMeshWarpToolbar(
    config: BucketFillConfig,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onSelectGridDensity: (Int) -> Unit,
    onResetMesh: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier
            .testTag("texture_mesh_warp_toolbar"),
        shape = RoundedCornerShape(14.dp),
        color = panelColor.copy(alpha = 0.96f),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.7f)),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.GridOn, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
            Text(
                text = strings.meshGridLabel,
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )

            listOf(2, 3, 4).forEach { gridN ->
                val selected = config.meshGridDensity == gridN
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) accentColor else textColor.copy(alpha = 0.08f))
                        .clickable { onSelectGridDensity(gridN) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("mesh_grid_${gridN}x${gridN}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${gridN}x${gridN}",
                        color = if (selected) Color.White else textColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(textColor.copy(alpha = 0.08f))
                    .clickable { onResetMesh() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("mesh_reset_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, tint = textColor, modifier = Modifier.size(13.dp))
                    Text(strings.meshResetLabel, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(accentColor)
                    .clickable { onDone() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("mesh_done_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Text(strings.meshDoneLabel, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
