package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.LipSyncViseme
import com.example.model.PostFxSettings
import com.example.model.ProStudioTab
import com.example.model.Symmetry2DMode
import com.example.model.Symmetry2DSettings
import com.example.model.ToolSearchEntry
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Non-intercepting overlay rendering 2D Symmetry guides & subtle Post-FX vignette/grade preview. */
@Composable
fun ProCanvasLiveOverlay(
    symmetry: Symmetry2DSettings,
    postFx: PostFxSettings,
    activeViseme: LipSyncViseme?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (symmetry.mode != Symmetry2DMode.OFF && symmetry.showGuideLines) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * symmetry.centerXNorm
                val cy = size.height * symmetry.centerYNorm
                val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                val lineColor = accentColor.copy(alpha = 0.65f)
                when (symmetry.mode) {
                    Symmetry2DMode.HORIZONTAL -> {
                        drawLine(lineColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2.5f, pathEffect = dash)
                    }
                    Symmetry2DMode.VERTICAL -> {
                        drawLine(lineColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 2.5f, pathEffect = dash)
                    }
                    Symmetry2DMode.QUAD -> {
                        drawLine(lineColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2.5f, pathEffect = dash)
                        drawLine(lineColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 2.5f, pathEffect = dash)
                    }
                    Symmetry2DMode.RADIAL -> {
                        val n = symmetry.radialCount.coerceIn(3, 12)
                        val r = min(size.width, size.height) * 0.58f
                        for (k in 0 until n) {
                            val ang = (2.0 * PI * k) / n
                            drawLine(
                                color = lineColor.copy(alpha = 0.52f),
                                start = Offset(cx, cy),
                                end = Offset(cx + cos(ang).toFloat() * r, cy + sin(ang).toFloat() * r),
                                strokeWidth = 2f,
                                pathEffect = dash
                            )
                        }
                    }
                    Symmetry2DMode.OFF -> Unit
                }
                drawCircle(color = accentColor, radius = 6f, center = Offset(cx, cy))
                drawCircle(color = Color.White, radius = 3f, center = Offset(cx, cy))
            }
        }

        if (postFx.enabled && postFx.vignette > 0.02f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = (postFx.vignette * 0.65f).coerceIn(0f, 0.72f))
                            )
                        )
                    )
            )
        }

        AnimatedVisibility(
            visible = activeViseme != null,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 92.dp)
        ) {
            activeViseme?.let { vis ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC121622),
                    border = androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.RecordVoiceOver,
                            contentDescription = "Visema ativo",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Lip-Sync: ${vis.code} (${vis.labelPt})",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Tool Search & Quickstart Onboarding Guide modal for Koda Anima.
 */
@Composable
fun ProQuickSearchAndGuideDialog(
    panelColor: Color,
    accentColor: Color,
    textColor: Color,
    onJumpToTab: (ProStudioTab) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allEntries = remember {
        listOf(
            ToolSearchEntry(ProStudioTab.AUDIO_LIPSYNC.id, "Gravar Voz & Lip-Sync", "Dublagem no microfone e visemas automáticos", "Áudio"),
            ToolSearchEntry(ProStudioTab.GRAPH.id, "Editor de Curvas (Graph)", "Curvas Bézier de aceleração e overshoot", "Animação"),
            ToolSearchEntry(ProStudioTab.SYMMETRY_DEFORM.id, "Simetria 2D (Espelho/Radial)", "Desenhe espelhado H, V, 4X ou Mandala", "Desenho"),
            ToolSearchEntry(ProStudioTab.SYMMETRY_DEFORM.id, "Liquify / Esfumar / Borrar", "Empurrar, expandir, encolher e suavizar traços", "Desenho"),
            ToolSearchEntry(ProStudioTab.IK_PATHS.id, "Cinemática Inversa (IK)", "Articulação automática de 2 ossos com polo", "Rig"),
            ToolSearchEntry(ProStudioTab.IK_PATHS.id, "Rotas de Movimento", "Trajetória animada com auto-orientação", "Animação"),
            ToolSearchEntry(ProStudioTab.SCENES_FX.id, "Cenas / Storyboard", "Organizar takes com Corte, Fade e Wipe", "Produção"),
            ToolSearchEntry(ProStudioTab.SCENES_FX.id, "Pós-Processamento (FX)", "Brilho, contraste, saturação, vinheta, grão", "Imagem"),
            ToolSearchEntry(ProStudioTab.ASSETS_EXPORT.id, "Biblioteca Global de Assets", "Salvar e reutilizar mãos, poses e expressões", "Biblioteca"),
            ToolSearchEntry(ProStudioTab.ASSETS_EXPORT.id, "Exportar SVG / APNG", "Vetores SVG e animação PNG com transparência", "Exportação"),
            ToolSearchEntry(ProStudioTab.ASSETS_EXPORT.id, "Backup Local (.ZIP)", "Salvar e restaurar pacote completo offline", "Segurança")
        )
    }
    val filtered = remember(query) {
        if (query.isBlank()) allEntries
        else allEntries.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.subtitle.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pro_quick_search_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = panelColor,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accentColor)
                        Text("Guia & Busca Rápida", color = textColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = textColor.copy(alpha = 0.8f))
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pro_tool_search_input"),
                    singleLine = true,
                    placeholder = { Text("Buscar ferramenta (ex: Lip-Sync, IK, Simetria...)", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = accentColor) }
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentColor.copy(alpha = 0.12f)
                ) {
                    Text(
                        "Dica rápida: abra o menu das 3 rodas (Mais Ferramentas) para acessar o Estúdio Pro com dublagem, curvas Bézier, simetria 2D, IK, cenas, FX e backup.",
                        color = textColor.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.title }) { entry ->
                        val targetTab = ProStudioTab.entries.firstOrNull { it.id == entry.id } ?: ProStudioTab.AUDIO_LIPSYNC
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(textColor.copy(alpha = 0.06f))
                                .clickable {
                                    onJumpToTab(targetTab)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(entry.subtitle, color = textColor.copy(alpha = 0.68f), fontSize = 11.sp)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accentColor.copy(alpha = 0.18f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(entry.category, color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
