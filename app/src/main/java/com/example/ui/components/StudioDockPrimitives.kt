package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.DockPanelState
import com.example.model.DockRegion
import com.example.model.RustThemeTokens
import kotlin.math.roundToInt

/**
 * Reusable theme-token-driven panel header backed by Rust `DockManager`.
 * Supports minimize/collapse, move/re-dock region menu (`Left`, `Right`, `Top`, `Bottom`, `Float`),
 * and optional close/hide action.
 */
@Composable
fun StudioDockPanelHeader(
    title: String,
    panelId: String,
    tokens: RustThemeTokens,
    onCollapse: (String) -> Unit,
    onMoveRegion: (String, DockRegion) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(21.dp)
            .background(Color(tokens.header))
            .border(0.4.dp, Color(tokens.border))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            color = Color(tokens.text),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .clickable { onCollapse(panelId) }
                .testTag("dock_collapse_$panelId"),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.HorizontalRule, contentDescription = "Minimizar $title", tint = Color(tokens.textDim), modifier = Modifier.size(11.dp))
        }
        Box {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .clickable { menuOpen = true }
                    .testTag("dock_move_$panelId"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = "Mover $title", tint = Color(tokens.textDim), modifier = Modifier.size(10.dp))
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.background(Color(tokens.panel)).border(0.8.dp, Color(tokens.border))
            ) {
                listOf(
                    DockRegion.LEFT to "Acoplar à Esquerda",
                    DockRegion.RIGHT to "Acoplar à Direita",
                    DockRegion.BOTTOM to "Acoplar na Base",
                    DockRegion.FLOATING to "Janela Flutuante",
                    DockRegion.COLLAPSED_EDGE to "Minimizar na Borda"
                ).forEach { (region, label) ->
                    DropdownMenuItem(
                        onClick = {
                            menuOpen = false
                            onMoveRegion(panelId, region)
                        },
                        text = { Text(label, color = Color(tokens.text), fontSize = 10.sp) }
                    )
                }
            }
        }
    }
}

/**
 * Compact strip showing minimized/collapsed panels so users can restore any panel in one tap.
 */
@Composable
fun DockCollapsedStrip(
    collapsedPanels: List<DockPanelState>,
    tokens: RustThemeTokens,
    onRestorePanel: (String) -> Unit,
    onResetLayout: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (collapsedPanels.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(Color(tokens.header))
            .border(0.4.dp, Color(tokens.border))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Painéis:", color = Color(tokens.textDim), fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold)
        collapsedPanels.forEach { panel ->
            Row(
                modifier = Modifier
                    .height(16.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(tokens.panelAlt))
                    .border(0.6.dp, Color(tokens.accent).copy(alpha = 0.6f), RoundedCornerShape(3.dp))
                    .clickable { onRestorePanel(panel.id) }
                    .padding(horizontal = 5.dp)
                    .testTag("dock_restore_${panel.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(Icons.Default.UnfoldMore, contentDescription = null, tint = Color(tokens.accent), modifier = Modifier.size(9.dp))
                Text(panel.title, color = Color(tokens.text), fontSize = 7.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        Box(
            modifier = Modifier
                .height(16.dp)
                .clip(RoundedCornerShape(3.dp))
                .clickable(onClick = onResetLayout)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = "Restaurar layout", tint = Color(tokens.textDim), modifier = Modifier.size(11.dp))
        }
    }
}

/**
 * Draggable & resizable floating window frame backed by Rust `DockManager` coordinates.
 */
@Composable
fun StudioFloatingDockWindow(
    panel: DockPanelState,
    density: Float,
    tokens: RustThemeTokens,
    onMoveDeltaDp: (dxDp: Float, dyDp: Float) -> Unit,
    onResizeDeltaDp: (dwDp: Float, dhDp: Float) -> Unit,
    onDockBack: () -> Unit,
    onCloseCollapse: () -> Unit,
    content: @Composable () -> Unit
) {
    val safeD = density.coerceAtLeast(1f)
    Box(
        modifier = Modifier
            .zIndex(20f)
            .offset {
                IntOffset(
                    (panel.floatX * safeD).roundToInt(),
                    (panel.floatY * safeD).roundToInt()
                )
            }
            .width(panel.floatW.dp)
            .height(panel.floatH.dp)
            .shadow(10.dp, RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Color(tokens.panel))
            .border(1.dp, Color(tokens.accent).copy(alpha = 0.7f), RoundedCornerShape(6.dp))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Color(tokens.header))
                    .pointerInput(panel.id) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onMoveDeltaDp(dragAmount.x / safeD, dragAmount.y / safeD)
                        }
                    }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Default.DragIndicator, contentDescription = null, tint = Color(tokens.textDim), modifier = Modifier.size(12.dp))
                Text(panel.title, color = Color(tokens.text), fontSize = 8.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .clickable(onClick = onDockBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text("↩", color = Color(tokens.accent), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .clickable(onClick = onCloseCollapse),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Recolher", tint = Color(tokens.textDim), modifier = Modifier.size(11.dp))
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
        }
        // Bottom-right resize grip
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(16.dp)
                .background(Color(tokens.accent).copy(alpha = 0.28f), RoundedCornerShape(topStart = 4.dp))
                .pointerInput(panel.id) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onResizeDeltaDp(dragAmount.x / safeD, dragAmount.y / safeD)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text("◢", color = Color(tokens.accent), fontSize = 8.sp)
        }
    }
}
