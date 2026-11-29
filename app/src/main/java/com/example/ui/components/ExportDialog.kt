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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideoFile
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
import com.example.model.AntiAliasingMode
import com.example.model.RenderEnhancementSettings
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import com.example.viewmodel.ExportState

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
    onResetRenderEnhancement: (() -> Unit)? = null
) {
    var widthText by remember(renderEnhancement.width) { mutableStateOf(renderEnhancement.width.toString()) }
    var heightText by remember(renderEnhancement.height) { mutableStateOf(renderEnhancement.height.toString()) }
    var selectedAa by remember(renderEnhancement.antiAliasing) { mutableStateOf(renderEnhancement.antiAliasing) }
    var fpsInterp by remember(renderEnhancement.fpsInterpolationEnabled) { mutableStateOf(renderEnhancement.fpsInterpolationEnabled) }

    Dialog(onDismissRequest = onClose) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("export_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Exportar Animação",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_dialog_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (onToggleCameraCropOnly != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                if (cameraCropOnly) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(12.dp)
                            ),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Videocam,
                                    contentDescription = null,
                                    tint = if (cameraCropOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Considerar apenas o que está dentro da câmera (2D/3D)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (cameraCropOnly) {
                                            if (cameraEnabled) "Renderiza somente o enquadramento ativo da câmera" else "Ative a câmera para recortar pelo quadro de captura"
                                        } else {
                                            "Exporta o quadro completo do canvas ignorando o recorte da câmera"
                                        },
                                        fontSize = 9.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = cameraCropOnly,
                                onCheckedChange = onToggleCameraCropOnly,
                                modifier = Modifier.testTag("export_camera_crop_switch")
                            )
                        }
                    }
                }

                if (onApplyRenderEnhancement != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .testTag("export_enhancement_panel"),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoFixHigh,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Aprimoramento de Renderização",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = widthText,
                                    onValueChange = { raw ->
                                        widthText = raw.filter { it.isDigit() }.take(4)
                                    },
                                    label = { Text("Largura", fontSize = 10.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_width_input")
                                )
                                Text("x", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(
                                    value = heightText,
                                    onValueChange = { raw ->
                                        heightText = raw.filter { it.isDigit() }.take(4)
                                    },
                                    label = { Text("Altura", fontSize = 10.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_height_input")
                                )
                            }

                            Text(
                                text = "QLV Anti-Aliasing",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AntiAliasingMode.entries.forEach { mode ->
                                    val isChosen = selectedAa == mode
                                    Surface(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(
                                                1.dp,
                                                if (isChosen) CyanAccent else MaterialTheme.colorScheme.outlineVariant,
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { selectedAa = mode }
                                            .testTag("export_aa_${mode.name.lowercase()}"),
                                        color = if (isChosen) CyanAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.labelPt,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isChosen) CyanAccent else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Interpolação FPS (Fluidez 60fps)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Gera quadros intermediários nativos para suavizar movimento",
                                        fontSize = 9.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = fpsInterp,
                                    onCheckedChange = { fpsInterp = it },
                                    modifier = Modifier.testTag("export_fps_interp_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val w = widthText.toIntOrNull() ?: renderEnhancement.width
                                        val h = heightText.toIntOrNull() ?: renderEnhancement.height
                                        onApplyRenderEnhancement(w, h, selectedAa, fpsInterp)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("export_enhancement_apply_btn"),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyanAccent,
                                        contentColor = Color.Black
                                    )
                                ) {
                                    Text("Aplicar", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }

                                if (onResetRenderEnhancement != null) {
                                    OutlinedButton(
                                        onClick = { onResetRenderEnhancement() },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 42.dp)
                                            .testTag("export_enhancement_reset_btn"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Redefinir", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (exportState) {
                    is ExportState.Progress -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = exportState.message,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { exportState.percent },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                    is ExportState.Success -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeonGreen.copy(alpha = 0.15f))
                                .border(1.dp, NeonGreen.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NeonGreen)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = exportState.message,
                                    color = NeonGreen,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = exportState.filename,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                    is ExportState.Error -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(OrangeAccent.copy(alpha = 0.15f))
                                .border(1.dp, OrangeAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = OrangeAccent)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = exportState.error,
                                color = OrangeAccent,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                    ExportState.Idle -> { /* Idle */ }
                }

                if (onExportMp4 != null) {
                    ExportOptionCard(
                        icon = Icons.Default.VideoFile,
                        title = "Vídeo MP4 (Hardware H.264 AVC)",
                        subtitle = "Vídeo de alta qualidade renderizado por hardware com áudio da timeline",
                        accentColor = MaterialTheme.colorScheme.primary,
                        testTag = "export_option_mp4",
                        onClick = onExportMp4
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (onExportWebm != null) {
                    ExportOptionCard(
                        icon = Icons.Default.Movie,
                        title = "Vídeo WebM (VP8/VP9)",
                        subtitle = "Exportação web compacta e fluida compatível com navegadores",
                        accentColor = CyanAccent,
                        testTag = "export_option_webm",
                        onClick = onExportWebm
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                ExportOptionCard(
                    icon = Icons.Default.Animation,
                    title = "GIF Animado",
                    subtitle = "Animação em loop pronta para WhatsApp, Discord e redes",
                    accentColor = NeonPink,
                    testTag = "export_option_gif",
                    onClick = onExportGif
                )

                Spacer(modifier = Modifier.height(10.dp))

                ExportOptionCard(
                    icon = Icons.Default.Image,
                    title = "Quadro Atual (PNG)",
                    subtitle = "Salvar quadro atual com transparência ou fundo branco",
                    accentColor = OrangeAccent,
                    testTag = "export_option_png",
                    onClick = onExportPngFrame
                )

                if (onExportFramePackZip != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ExportOptionCard(
                        icon = Icons.Default.FolderZip,
                        title = "Pacote de Imagens PNG (ZIP)",
                        subtitle = "Arquivo compactado com todos os quadros em PNG",
                        accentColor = NeonGreen,
                        testTag = "export_option_zip_png",
                        onClick = onExportFramePackZip
                    )
                }

                if (onExportTiffPackZip != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ExportOptionCard(
                        icon = Icons.Default.PhotoLibrary,
                        title = "Pacote de Imagens TIFF (ZIP)",
                        subtitle = "Sequência de quadros sem perdas em RGBA TIFF 32-bit",
                        accentColor = CyanAccent,
                        testTag = "export_option_zip_tiff",
                        onClick = onExportTiffPackZip
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                ExportOptionCard(
                    icon = Icons.Default.GridOn,
                    title = "Sprite Sheet (PNG)",
                    subtitle = "Grade com todos os quadros para motores de jogos (Godot, Unity)",
                    accentColor = NeonGreen,
                    testTag = "export_option_spritesheet",
                    onClick = onExportSpriteSheet
                )

                Spacer(modifier = Modifier.height(10.dp))

                ExportOptionCard(
                    icon = Icons.Default.Description,
                    title = "Projeto Kodanima (.kodanima)",
                    subtitle = "Salvar arquivo de projeto editável com camadas e histórico",
                    accentColor = Color(0xFFB388FF),
                    testTag = "export_option_project",
                    onClick = onExportProjectFile
                )
            }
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
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }
        }
    }
}
