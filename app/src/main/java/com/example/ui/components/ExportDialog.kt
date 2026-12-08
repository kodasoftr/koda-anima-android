package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.ResolutionResolver
import com.example.model.AntiAliasingMode
import com.example.model.ColorSpaceMode
import com.example.model.ExportCodec
import com.example.model.ExportContainer
import com.example.model.ExportMode
import com.example.model.ExportQuality
import com.example.model.ExportSettings
import com.example.model.ExportWebPreset
import com.example.model.FallbackNotice
import com.example.model.RenderEnhancementSettings
import com.example.model.ResolutionSource
import com.example.model.ScaleAlgorithm
import com.example.model.Toggleable
import com.example.model.VideoBackend
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import com.example.viewmodel.ExportState
import kotlin.math.roundToInt

@Composable
fun ExportDialog(
    exportState: ExportState,
    onExportMp4: (() -> Unit)? = null,
    onExportWebm: (() -> Unit)? = null,
    onExportGif: () -> Unit,
    onExportSpriteSheet: () -> Unit,
    onExportPngFrame: () -> Unit,
    onExportFramePackZip: (() -> Unit)? = null,
    onExportTiffPackZip: (() -> Unit)? = null,
    onExportProjectFile: () -> Unit,
    onDismissState: () -> Unit,
    onClose: () -> Unit,
    cameraEnabled: Boolean = false,
    cameraCropOnly: Boolean = true,
    onToggleCameraCropOnly: ((Boolean) -> Unit)? = null,
    renderEnhancement: RenderEnhancementSettings = RenderEnhancementSettings(),
    onApplyRenderEnhancement: ((Int, Int, AntiAliasingMode, Boolean) -> Unit)? = null,
    onResetRenderEnhancement: (() -> Unit)? = null,
    exportSettings: ExportSettings = ExportSettings(
        resolutionSource = if (cameraCropOnly && cameraEnabled) ResolutionSource.CAMERA else ResolutionSource.CANVAS
    ),
    projectWidth: Int = 1280,
    projectHeight: Int = 720,
    cameraWidth: Int = 1280,
    cameraHeight: Int = 720,
    projectFps: Int = 24,
    hasAudioTracks: Boolean = false,
    isExportRendering: Boolean = false,
    fallbackNotice: FallbackNotice? = null,
    onUpdateExportSettings: (((ExportSettings) -> ExportSettings) -> Unit)? = null,
    onApplyWebPreset: ((ExportWebPreset) -> Unit)? = null,
    onRenderExport: (() -> Unit)? = null,
    onCancelExport: (() -> Unit)? = null
) {
    var filtersExpanded by remember { mutableStateOf(false) }
    var quickFormatsExpanded by remember { mutableStateOf(false) }
    val scalePair = (exportSettings.filters.scale as? Toggleable.Enabled)?.value?.second
    var customWidthText by remember(scalePair?.first) {
        mutableStateOf((scalePair?.first ?: projectWidth).toString())
    }
    var customHeightText by remember(scalePair?.second) {
        mutableStateOf((scalePair?.second ?: projectHeight).toString())
    }
    var customBitrateText by remember(exportSettings.customBitrateKbps) {
        mutableStateOf(if (exportSettings.customBitrateKbps > 0) exportSettings.customBitrateKbps.toString() else "")
    }

    val previewContainer = if (exportSettings.webPreset != ExportWebPreset.NONE) {
        exportSettings.webPreset.container
    } else {
        exportSettings.container
    }
    val previewDims = remember(
        projectWidth, projectHeight, cameraEnabled, cameraWidth, cameraHeight, exportSettings, previewContainer
    ) {
        ResolutionResolver.resolveRaw(
            canvasWidth = projectWidth,
            canvasHeight = projectHeight,
            cameraEnabled = cameraEnabled,
            cameraWidth = cameraWidth,
            cameraHeight = cameraHeight,
            settings = exportSettings,
            container = previewContainer
        )
    }

    Dialog(onDismissRequest = { if (!isExportRendering) onClose() }) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("export_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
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
                            text = "Exportar Animação",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Backend: ${exportSettings.preferredBackend.labelPt}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { if (!isExportRendering) onClose() },
                        enabled = !isExportRendering,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_dialog_close")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Fechar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 1. Single Source of Resolution (Canvas vs Câmera)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .testTag("export_resolution_source_panel"),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Origem da Resolução (Vídeo e GIF)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isCanvas = exportSettings.resolutionSource == ResolutionSource.CANVAS || !cameraEnabled
                            ResolutionSourceCard(
                                title = "Canvas",
                                dimsLabel = "${projectWidth}x${projectHeight}",
                                icon = Icons.Default.Description,
                                selected = isCanvas,
                                enabled = !isExportRendering,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_source_canvas"),
                                onClick = {
                                    onUpdateExportSettings?.invoke {
                                        it.copy(resolutionSource = ResolutionSource.CANVAS)
                                    } ?: onToggleCameraCropOnly?.invoke(false)
                                }
                            )
                            val isCamera = exportSettings.resolutionSource == ResolutionSource.CAMERA && cameraEnabled
                            ResolutionSourceCard(
                                title = "Câmera",
                                dimsLabel = if (cameraEnabled) "${cameraWidth}x${cameraHeight}" else "Desativada",
                                icon = Icons.Default.Videocam,
                                selected = isCamera,
                                enabled = cameraEnabled && !isExportRendering,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_source_camera"),
                                onClick = {
                                    if (cameraEnabled) {
                                        onUpdateExportSettings?.invoke {
                                            it.copy(resolutionSource = ResolutionSource.CAMERA)
                                        } ?: onToggleCameraCropOnly?.invoke(true)
                                    }
                                }
                            )
                        }
                        if (!cameraEnabled) {
                            Text(
                                text = "Câmera desativada neste projeto — usando área lógica completa do Canvas.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Resolução final: ${previewDims.outputWidth} × ${previewDims.outputHeight} px (${previewContainer.labelPt})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CyanAccent,
                            modifier = Modifier.testTag("export_resolved_dims_text")
                        )
                        if (previewDims.warningMessage != null) {
                            Text(
                                text = previewDims.warningMessage,
                                fontSize = 10.sp,
                                color = OrangeAccent
                            )
                        }
                    }
                }

                // 2. Mode & Container & Web Preset
                if (onUpdateExportSettings != null) {
                    Text(
                        text = "Modo de Exportação",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportMode.entries.forEach { mode ->
                            val selected = exportSettings.mode == mode
                            FilterChipPill(
                                label = mode.labelPt,
                                selected = selected,
                                enabled = !isExportRendering,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_mode_${mode.name.lowercase()}"),
                                onClick = {
                                    onUpdateExportSettings {
                                        val nextFilters = if (mode != ExportMode.CUSTOM) {
                                            com.example.model.ExportFilterSettings()
                                        } else it.filters
                                        it.copy(mode = mode, filters = nextFilters)
                                    }
                                }
                            )
                        }
                    }

                    Text(
                        text = "Formato / Container",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportContainer.entries.forEach { container ->
                            val selected = previewContainer == container && exportSettings.webPreset == ExportWebPreset.NONE
                            FilterChipPill(
                                label = container.labelPt,
                                selected = selected,
                                enabled = !isExportRendering,
                                modifier = Modifier.testTag("export_container_${container.name.lowercase()}"),
                                onClick = {
                                    onUpdateExportSettings { cur ->
                                        val nextCodec = if (cur.codec in container.supportedCodecs) {
                                            cur.codec
                                        } else {
                                            container.supportedCodecs.firstOrNull() ?: ExportCodec.NONE
                                        }
                                        cur.copy(
                                            container = container,
                                            codec = nextCodec,
                                            webPreset = ExportWebPreset.NONE
                                        )
                                    }
                                }
                            )
                        }
                    }

                    // Web presets (strictly affect codec/bitrate/FPS, never Canvas vs Camera)
                    Text(
                        text = "Predefinições Web (ajusta apenas codec, bitrate e FPS)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExportWebPreset.entries.forEach { preset ->
                            val selected = exportSettings.webPreset == preset
                            FilterChipPill(
                                label = preset.labelPt,
                                selected = selected,
                                enabled = !isExportRendering,
                                modifier = Modifier.testTag("export_web_preset_${preset.name.lowercase()}"),
                                onClick = { onApplyWebPreset?.invoke(preset) }
                            )
                        }
                    }

                    // Video-specific settings (Codec, Quality, FPS, Audio)
                    if (previewContainer.isVideo) {
                        val codecs = previewContainer.supportedCodecs
                        if (codecs.isNotEmpty()) {
                            Text(
                                text = "Codec de Vídeo",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                codecs.forEach { codec ->
                                    FilterChipPill(
                                        label = codec.labelPt,
                                        selected = exportSettings.codec == codec,
                                        enabled = !isExportRendering,
                                        modifier = Modifier.testTag("export_codec_${codec.name.lowercase()}"),
                                        onClick = { onUpdateExportSettings { it.copy(codec = codec) } }
                                    )
                                }
                            }
                        }

                        if (exportSettings.mode != ExportMode.AUTO) {
                            Text(
                                text = "Qualidade & Bitrate",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                com.example.model.ExportQuality.entries.forEach { q ->
                                    FilterChipPill(
                                        label = q.labelPt,
                                        selected = exportSettings.quality == q,
                                        enabled = !isExportRendering,
                                        modifier = Modifier.testTag("export_quality_${q.name.lowercase()}"),
                                        onClick = { onUpdateExportSettings { it.copy(quality = q) } }
                                    )
                                }
                            }
                        }

                        if (exportSettings.mode == ExportMode.CUSTOM) {
                            OutlinedTextField(
                                value = customBitrateText,
                                onValueChange = { raw ->
                                    val filtered = raw.filter { it.isDigit() }.take(6)
                                    customBitrateText = filtered
                                    val kbps = filtered.toIntOrNull() ?: 0
                                    onUpdateExportSettings { it.copy(customBitrateKbps = kbps) }
                                },
                                label = { Text("Bitrate personalizado (kbps)", fontSize = 11.sp) },
                                singleLine = true,
                                enabled = !isExportRendering,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_custom_bitrate_input")
                            )
                        }

                        // FPS & Audio row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Áudio da Timeline (${if (hasAudioTracks) "Faixas detectadas" else "Sem faixas"})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Opcional (desligado por padrão) • Mixagem 48kHz estéreo",
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = exportSettings.audio.enabled,
                                enabled = !isExportRendering,
                                onCheckedChange = { checked ->
                                    onUpdateExportSettings { it.copy(audio = it.audio.copy(enabled = checked)) }
                                },
                                modifier = Modifier.testTag("export_audio_switch")
                            )
                        }
                    }

                    // FPS Interpolation row (Video & GIF)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Interpolação FPS (2x até 60 fps)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Base do projeto: $projectFps fps",
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = exportSettings.fpsInterpolationEnabled,
                            enabled = !isExportRendering,
                            onCheckedChange = { checked ->
                                onUpdateExportSettings {
                                    it.copy(
                                        fpsInterpolationEnabled = checked,
                                        fpsOverride = if (checked) (projectFps * 2).coerceIn(12, 60) else 0
                                    )
                                }
                            },
                            modifier = Modifier.testTag("export_fps_interp_switch")
                        )
                    }

                    // 3. Opt-in Advanced Filters (ALL OFF by default)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !isExportRendering) { filtersExpanded = !filtersExpanded }
                                    .testTag("export_filters_toggle"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Tune, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text(
                                            text = "Filtros Avançados (Opcional — Desligados por padrão)",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (exportSettings.filters.hasAnyVisualFilter()) {
                                                "Filtros ativos no pipeline"
                                            } else {
                                                "Passthrough fiel pixel a pixel (sem borrão)"
                                            },
                                            fontSize = 9.5.sp,
                                            color = if (exportSettings.filters.hasAnyVisualFilter()) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (filtersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (filtersExpanded) "Recolher filtros" else "Expandir filtros",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(visible = filtersExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Anti-aliasing
                                    val activeAa = when (val aa = exportSettings.filters.antiAliasing) {
                                        is Toggleable.Enabled -> aa.value
                                        Toggleable.Disabled -> AntiAliasingMode.NONE
                                    }
                                    Text("Anti-Aliasing", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AntiAliasingMode.entries.forEach { mode ->
                                            FilterChipPill(
                                                label = mode.labelPt,
                                                selected = activeAa == mode,
                                                enabled = !isExportRendering,
                                                modifier = Modifier.testTag("export_aa_${mode.name.lowercase()}"),
                                                onClick = {
                                                    onUpdateExportSettings { cur ->
                                                        cur.copy(
                                                            mode = ExportMode.CUSTOM,
                                                            filters = cur.filters.copy(
                                                                antiAliasing = if (mode == AntiAliasingMode.NONE) {
                                                                    Toggleable.Disabled
                                                                } else {
                                                                    Toggleable.Enabled(mode)
                                                                }
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    // Sharpen
                                    val sharpenOn = exportSettings.filters.sharpen is Toggleable.Enabled
                                    val sharpenStrength = (exportSettings.filters.sharpen as? Toggleable.Enabled)?.value ?: 0.25f
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Nitidez (Sharpen)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                        Switch(
                                            checked = sharpenOn,
                                            enabled = !isExportRendering,
                                            onCheckedChange = { on ->
                                                onUpdateExportSettings { cur ->
                                                    cur.copy(
                                                        mode = ExportMode.CUSTOM,
                                                        filters = cur.filters.copy(
                                                            sharpen = if (on) Toggleable.Enabled(sharpenStrength) else Toggleable.Disabled
                                                        )
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("export_sharpen_switch")
                                        )
                                    }
                                    if (sharpenOn) {
                                        Slider(
                                            value = sharpenStrength,
                                            onValueChange = { v ->
                                                onUpdateExportSettings { cur ->
                                                    cur.copy(filters = cur.filters.copy(sharpen = Toggleable.Enabled(v)))
                                                }
                                            },
                                            valueRange = 0.05f..1.0f
                                        )
                                    }

                                    // Dither / Deband
                                    val ditherOn = (exportSettings.filters.ditherDeband as? Toggleable.Enabled)?.value == true
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Dither / Debanding", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                        Switch(
                                            checked = ditherOn,
                                            enabled = !isExportRendering,
                                            onCheckedChange = { on ->
                                                onUpdateExportSettings { cur ->
                                                    cur.copy(
                                                        mode = ExportMode.CUSTOM,
                                                        filters = cur.filters.copy(
                                                            ditherDeband = if (on) Toggleable.Enabled(true) else Toggleable.Disabled
                                                        )
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("export_dither_switch")
                                        )
                                    }

                                    // Scale Algorithm
                                    val activeScaleCfg = (exportSettings.filters.scale as? Toggleable.Enabled)?.value
                                    val activeScale = activeScaleCfg?.first
                                    Text("Escala Personalizada", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterChipPill(
                                            label = "Nenhuma",
                                            selected = activeScale == null || activeScale == ScaleAlgorithm.NONE,
                                            enabled = !isExportRendering,
                                            onClick = {
                                                onUpdateExportSettings { cur ->
                                                    cur.copy(
                                                        filters = cur.filters.copy(
                                                            scale = Toggleable.Disabled
                                                        )
                                                    )
                                                }
                                            }
                                        )
                                        ScaleAlgorithm.entries.filter { it != ScaleAlgorithm.NONE }.forEach { alg ->
                                            FilterChipPill(
                                                label = alg.labelPt,
                                                selected = activeScale == alg,
                                                enabled = !isExportRendering,
                                                onClick = {
                                                    val tw = (customWidthText.toIntOrNull() ?: projectWidth).coerceIn(16, 4096)
                                                    val th = (customHeightText.toIntOrNull() ?: projectHeight).coerceIn(16, 4096)
                                                    onUpdateExportSettings { cur ->
                                                        cur.copy(
                                                            mode = ExportMode.CUSTOM,
                                                            filters = cur.filters.copy(
                                                                scale = Toggleable.Enabled(alg to (tw to th))
                                                            )
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    if (activeScale != null && activeScale != ScaleAlgorithm.NONE) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedTextField(
                                                value = customWidthText,
                                                onValueChange = { raw ->
                                                    val clean = raw.filter { it.isDigit() }.take(4)
                                                    customWidthText = clean
                                                    val nw = clean.toIntOrNull()?.coerceIn(16, 4096)
                                                    if (nw != null) {
                                                        val nh = (customHeightText.toIntOrNull() ?: projectHeight).coerceIn(16, 4096)
                                                        onUpdateExportSettings { cur ->
                                                            cur.copy(filters = cur.filters.copy(scale = Toggleable.Enabled(activeScale to (nw to nh))))
                                                        }
                                                    }
                                                },
                                                label = { Text("Largura", fontSize = 10.sp) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("export_width_input")
                                            )
                                            Text("×", fontWeight = FontWeight.Bold)
                                            OutlinedTextField(
                                                value = customHeightText,
                                                onValueChange = { raw ->
                                                    val clean = raw.filter { it.isDigit() }.take(4)
                                                    customHeightText = clean
                                                    val nh = clean.toIntOrNull()?.coerceIn(16, 4096)
                                                    if (nh != null) {
                                                        val nw = (customWidthText.toIntOrNull() ?: projectWidth).coerceIn(16, 4096)
                                                        onUpdateExportSettings { cur ->
                                                            cur.copy(filters = cur.filters.copy(scale = Toggleable.Enabled(activeScale to (nw to nh))))
                                                        }
                                                    }
                                                },
                                                label = { Text("Altura", fontSize = 10.sp) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("export_height_input")
                                            )
                                        }
                                    }

                                    // Color space
                                    val activeColorSpace = (exportSettings.filters.colorSpace as? Toggleable.Enabled)?.value ?: ColorSpaceMode.PASSTHROUGH
                                    Text("Espaço de Cor", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ColorSpaceMode.entries.forEach { cs ->
                                            FilterChipPill(
                                                label = cs.labelPt,
                                                selected = activeColorSpace == cs,
                                                enabled = !isExportRendering,
                                                onClick = {
                                                    onUpdateExportSettings { cur ->
                                                        cur.copy(
                                                            mode = ExportMode.CUSTOM,
                                                            filters = cur.filters.copy(
                                                                colorSpace = if (cs == ColorSpaceMode.PASSTHROUGH) {
                                                                    Toggleable.Disabled
                                                                } else {
                                                                    Toggleable.Enabled(cs)
                                                                }
                                                            )
                                                        )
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

                // Fallback Notice Banner (if MediaCodec triggered C++ fallback)
                if (fallbackNotice != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(OrangeAccent.copy(alpha = 0.14f))
                            .border(1.dp, OrangeAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                            .testTag("export_fallback_notice"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Fallback ativo (${fallbackNotice.toBackend.labelPt}): ${fallbackNotice.reason}",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Progress / Success / Error Banner
                when (exportState) {
                    is ExportState.Progress -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = exportState.message,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { exportState.percent.coerceIn(0f, 1f) },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    is ExportState.Success -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeonGreen.copy(alpha = 0.15f))
                                .border(1.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonGreen)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exportState.message,
                                    color = NeonGreen,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = exportState.filename,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                    is ExportState.Error -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(OrangeAccent.copy(alpha = 0.15f))
                                .border(1.dp, OrangeAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = OrangeAccent)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = exportState.error,
                                color = OrangeAccent,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    ExportState.Idle -> {}
                }

                // Primary Action Button: Renderizar / Cancelar
                if (onRenderExport != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRenderExport,
                            enabled = !isExportRendering,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_render_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = if (isExportRendering) "Renderizando..." else "Renderizar ${previewContainer.labelPt}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (isExportRendering && onCancelExport != null) {
                            OutlinedButton(
                                onClick = onCancelExport,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("export_cancel_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Cancelar", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = OrangeAccent)
                            }
                        }
                    }
                } else {
                    // Legacy fallback buttons when caller didn't pass onRenderExport
                    if (onExportMp4 != null) {
                        ExportOptionCard(
                            icon = Icons.Default.Animation,
                            title = "Vídeo MP4",
                            subtitle = "Renderizar MP4 H.264",
                            accentColor = MaterialTheme.colorScheme.primary,
                            testTag = "export_option_mp4",
                            onClick = onExportMp4
                        )
                    }
                    if (onExportWebm != null) {
                        ExportOptionCard(
                            icon = Icons.Default.Animation,
                            title = "Vídeo WebM",
                            subtitle = "Renderizar WebM VP8/VP9",
                            accentColor = CyanAccent,
                            testTag = "export_option_webm",
                            onClick = onExportWebm
                        )
                    }
                    ExportOptionCard(
                        icon = Icons.Default.Animation,
                        title = "GIF Animado",
                        subtitle = "Animação em loop",
                        accentColor = NeonPink,
                        testTag = "export_option_gif",
                        onClick = onExportGif
                    )
                }

                // Quick image & project file exports section
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isExportRendering) { quickFormatsExpanded = !quickFormatsExpanded }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Imagens, Pacotes ZIP & Arquivo de Projeto",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (quickFormatsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (quickFormatsExpanded) "Recolher" else "Expandir",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = quickFormatsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportOptionCard(
                            icon = Icons.Default.Image,
                            title = "Quadro Atual (PNG)",
                            subtitle = "Salvar quadro atual com transparência ou fundo",
                            accentColor = OrangeAccent,
                            testTag = "export_option_png",
                            onClick = onExportPngFrame
                        )
                        if (onExportFramePackZip != null) {
                            ExportOptionCard(
                                icon = Icons.Default.FolderZip,
                                title = "Pacote de Imagens PNG (ZIP)",
                                subtitle = "Sequência de quadros em PNG",
                                accentColor = NeonGreen,
                                testTag = "export_option_zip_png",
                                onClick = onExportFramePackZip
                            )
                        }
                        if (onExportTiffPackZip != null) {
                            ExportOptionCard(
                                icon = Icons.Default.PhotoLibrary,
                                title = "Pacote de Imagens TIFF (ZIP)",
                                subtitle = "Sequência sem perdas em RGBA TIFF 32-bit",
                                accentColor = CyanAccent,
                                testTag = "export_option_zip_tiff",
                                onClick = onExportTiffPackZip
                            )
                        }
                        ExportOptionCard(
                            icon = Icons.Default.GridOn,
                            title = "Sprite Sheet (PNG)",
                            subtitle = "Grade com todos os quadros (Godot, Unity)",
                            accentColor = NeonGreen,
                            testTag = "export_option_spritesheet",
                            onClick = onExportSpriteSheet
                        )
                        ExportOptionCard(
                            icon = Icons.Default.Description,
                            title = "Projeto Kodanima (.kodanima)",
                            subtitle = "Salvar projeto editável com camadas e histórico",
                            accentColor = Color(0xFFB388FF),
                            testTag = "export_option_project",
                            onClick = onExportProjectFile
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResolutionSourceCard(
    title: String,
    dimsLabel: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) CyanAccent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        color = if (selected) CyanAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                else if (selected) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = dimsLabel,
                    fontSize = 10.sp,
                    color = if (!enabled) OrangeAccent.copy(alpha = 0.7f)
                    else if (selected) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) CyanAccent else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled) { onClick() },
        color = if (selected) CyanAccent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) CyanAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ExportOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    testTag: String = "",
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }
        }
    }
}
