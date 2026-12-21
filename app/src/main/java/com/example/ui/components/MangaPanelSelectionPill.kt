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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.VectorPanelFrame
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPink
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

/**
 * Contextual floating toolbar for a selected Vector Koma (quadro HQ).
 * Provides live window border thickness, color, opaque/transparent backing,
 * Z-order stacking (Topo / Avançar / Recuar / Fundo), Lock toggle,
 * Enter Mask Edit, Clear Content, and Full Panel Delete.
 */
@Composable
fun MangaPanelSelectionPill(
    panel: VectorPanelFrame,
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    borderColors: List<Long>,
    onChangeBorderWidth: (Float) -> Unit,
    onChangeBorderColor: (Long) -> Unit,
    onApplyBorderToAll: () -> Unit,
    onToggleOpaque: () -> Unit,
    onBringToFront: () -> Unit,
    onBringForward: () -> Unit,
    onSendBackward: () -> Unit,
    onSendToBack: () -> Unit,
    onToggleLock: () -> Unit,
    onEnterEditInside: () -> Unit,
    onClearContent: () -> Unit,
    onDeleteFullPanel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locked = panel.isLocked
    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .widthIn(max = 560.dp)
            .shadow(12.dp, RoundedCornerShape(22.dp))
            .border(
                width = 1.2.dp,
                color = if (locked) OrangeAccent else accentColor,
                shape = RoundedCornerShape(22.dp)
            )
            .testTag("manga_koma_selection_pill"),
        shape = RoundedCornerShape(22.dp),
        color = panelColor.copy(alpha = 0.96f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Name + Z-order + Lock + Edit Inside + Clear Content + Delete Full + Close
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${panel.name} (Z:${panel.zIndex})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (locked) OrangeAccent else accentColor,
                    modifier = Modifier.padding(end = 6.dp)
                )

                IconButton(
                    onClick = onBringToFront,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_z_front")
                ) {
                    Icon(
                        Icons.Default.VerticalAlignTop,
                        contentDescription = "Topo (Frente)",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onBringForward,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_z_forward")
                ) {
                    Icon(
                        Icons.Default.ArrowUpward,
                        contentDescription = "Avançar",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onSendBackward,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_z_backward")
                ) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = "Recuar",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onSendToBack,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_z_back")
                ) {
                    Icon(
                        Icons.Default.VerticalAlignBottom,
                        contentDescription = "Fundo (Trás)",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else textColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(textColor.copy(alpha = 0.18f))
                )

                IconButton(
                    onClick = onToggleLock,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_lock_toggle")
                ) {
                    Icon(
                        if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (locked) "Destravar Quadro" else "Travar Quadro",
                        tint = if (locked) OrangeAccent else NeonGreen,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onToggleOpaque,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_opaque_toggle")
                ) {
                    Icon(
                        Icons.Default.Opacity,
                        contentDescription = if (panel.opaqueBackground) "Fundo Opaco" else "Fundo Transparente",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else if (panel.opaqueBackground) accentColor else textColor.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onEnterEditInside,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_edit_inside")
                ) {
                    Icon(
                        Icons.Default.Layers,
                        contentDescription = "Editar Dentro do Quadro",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onClearContent,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_clear_content")
                ) {
                    Icon(
                        Icons.Default.CleaningServices,
                        contentDescription = "Limpar Conteúdo",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else OrangeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteFullPanel,
                    enabled = !locked,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_delete_full")
                ) {
                    Icon(
                        Icons.Default.DeleteForever,
                        contentDescription = "Excluir Quadro Completo",
                        tint = if (locked) textColor.copy(alpha = 0.3f) else NeonPink,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("manga_koma_close_pill")
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar Barra",
                        tint = textColor.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Row 2: Live Window Border Thickness + Quick Presets + Color + Apply to All
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Janela ${panel.borderWidth.roundToInt()}px",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                Slider(
                    value = panel.borderWidth.coerceIn(1f, 32f),
                    onValueChange = { if (!locked) onChangeBorderWidth(it) },
                    valueRange = 1f..32f,
                    enabled = !locked,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor
                    ),
                    modifier = Modifier
                        .width(120.dp)
                        .testTag("manga_koma_border_slider")
                )
                listOf(2f, 5f, 10f, 16f, 24f).forEach { px ->
                    val isSel = kotlin.math.abs(panel.borderWidth - px) < 0.8f
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !locked) { onChangeBorderWidth(px) }
                            .testTag("manga_koma_border_preset_${px.toInt()}"),
                        color = if (isSel) accentColor.copy(alpha = 0.25f) else textColor.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, if (isSel) accentColor else Color.Transparent)
                    ) {
                        Text(
                            text = "${px.toInt()}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSel) accentColor else textColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
                borderColors.take(5).forEach { argb ->
                    val sel = panel.borderColor == argb
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(enabled = !locked) { onChangeBorderColor(argb) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (sel) 2.5.dp else 1.dp,
                                    color = if (sel) accentColor else textColor.copy(alpha = 0.45f),
                                    shape = CircleShape
                                )
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !locked) { onApplyBorderToAll() }
                        .testTag("manga_koma_apply_all_borders"),
                    color = OrangeAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, OrangeAccent.copy(alpha = 0.65f))
                ) {
                    Text(
                        text = "Aplicar Todos",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (locked) textColor.copy(alpha = 0.35f) else OrangeAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
