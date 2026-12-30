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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.NativeRustBridge
import com.example.model.DockPanelState
import com.example.model.DockRegion
import com.example.model.RustThemeTokens
import kotlin.math.roundToInt

/**
 * Active panel drag state used across the active studio modes (`KodanimaMod`, `ClipMode`, `ClipNeo`).
 * to render translucent magnetic `Snap Zones` previews computed in Rust.
 */
data class ActiveDockDrag(
    val panelId: String,
    val title: String,
    val cursorXDp: Float,
    val cursorYDp: Float,
    val snapPreview: NativeRustBridge.DockSnapPreview
)

/**
 * Translucent magnetic snap-zone overlay rendered in the active theme's accent color
 * whenever the user drags any panel header or floating window edge.
 */
@Composable
fun DockSnapPreviewOverlay(
    drag: ActiveDockDrag,
    tokens: RustThemeTokens,
    modifier: Modifier = Modifier
) {
    val accent = Color(tokens.accent)
    val preview = drag.snapPreview
    Box(modifier = modifier.fillMaxSize().zIndex(60f)) {
        Box(
            modifier = Modifier
                .offset(x = preview.previewXDp.dp, y = preview.previewYDp.dp)
                .width(preview.previewWDp.dp)
                .height(preview.previewHDp.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = 0.22f))
                .border(2.dp, accent.copy(alpha = 0.90f), RoundedCornerShape(8.dp))
                .testTag("dock_snap_preview_${preview.zone.lowercase()}"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(tokens.panel).copy(alpha = 0.92f))
                    .border(1.dp, accent, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${drag.title} → ${preview.label}",
                    color = Color(tokens.text),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Reusable theme-token-driven panel header backed by Rust `DockManager`.
 * Supports:
 *  - **Drag by title/handle** with live magnetic `Snap Zones` across all 4 modes (without blocking button taps)
 *  - **Minimize/collapse** to the edge restore strip
 *  - **Move/re-dock menu** (`Left`, `Right`, `Top`, `Bottom`, `Floating`, `Collapse`)
 */
@Composable
fun StudioDockPanelHeader(
    title: String,
    panelId: String,
    tokens: RustThemeTokens,
    onCollapse: (String) -> Unit,
    onMoveRegion: (String, DockRegion) -> Unit,
    modifier: Modifier = Modifier,
    onHeaderDragStart: ((panelId: String, title: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragMove: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragEnd: ((panelId: String, rootXDp: Float, rootYDp: Float) -> Unit)? = null,
    onHeaderDragCancel: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    var handleOriginPx by remember { mutableStateOf(Offset.Zero) }
    var lastCursorDp by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    val latestDragStart by rememberUpdatedState(onHeaderDragStart)
    val latestDragMove by rememberUpdatedState(onHeaderDragMove)
    val latestDragEnd by rememberUpdatedState(onHeaderDragEnd)
    val latestDragCancel by rememberUpdatedState(onHeaderDragCancel)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .background(Color(tokens.header))
            .border(0.4.dp, Color(tokens.border))
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Dedicated draggable handle (icon + title) so inner buttons always receive clean taps
        Row(
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { coords ->
                    handleOriginPx = coords.positionInRoot()
                }
                .pointerInput(panelId) {
                    if (latestDragStart == null && latestDragMove == null) return@pointerInput
                    detectDragGestures(
                        onDragStart = { localOffset ->
                            val rx = (handleOriginPx.x + localOffset.x) / density
                            val ry = (handleOriginPx.y + localOffset.y) / density
                            lastCursorDp = Offset(rx, ry)
                            latestDragStart?.invoke(panelId, title, rx, ry)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val rx = lastCursorDp.x + dragAmount.x / density
                            val ry = lastCursorDp.y + dragAmount.y / density
                            lastCursorDp = Offset(rx, ry)
                            latestDragMove?.invoke(panelId, rx, ry)
                        },
                        onDragEnd = {
                            latestDragEnd?.invoke(panelId, lastCursorDp.x, lastCursorDp.y)
                        },
                        onDragCancel = {
                            latestDragCancel?.invoke()
                        }
                    )
                }
                .testTag("dock_drag_handle_$panelId"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                Icons.Default.DragIndicator,
                contentDescription = "Arrastar $title",
                tint = Color(tokens.textDim).copy(alpha = 0.78f),
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = title,
                color = Color(tokens.text),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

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
                    DockRegion.TOP to "Acoplar no Topo",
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
                .padding(horizontal = 4.dp)
                .testTag("dock_reset_layout_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.RestartAlt, contentDescription = "Restaurar layout", tint = Color(tokens.textDim), modifier = Modifier.size(11.dp))
        }
    }
}

/**
 * Draggable & resizable floating window frame backed by Rust `DockManager` coordinates
 * with live magnetic snap preview when dragged near any screen edge.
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
    onFloatDragMove: ((cursorXDp: Float, cursorYDp: Float) -> Unit)? = null,
    onFloatDragEnd: ((cursorXDp: Float, cursorYDp: Float) -> Unit)? = null,
    onFloatDragCancel: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val safeD = density.coerceAtLeast(1f)
    var headerPosPx by remember { mutableStateOf(Offset.Zero) }
    var lastCursorDp by remember { mutableStateOf(Offset.Zero) }
    val latestFloatMove by rememberUpdatedState(onFloatDragMove)
    val latestFloatEnd by rememberUpdatedState(onFloatDragEnd)
    val latestFloatCancel by rememberUpdatedState(onFloatDragCancel)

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
            .testTag("floating_dock_${panel.id}")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(Color(tokens.header))
                    .onGloballyPositioned { coords ->
                        headerPosPx = coords.positionInRoot()
                    }
                    .pointerInput(panel.id) {
                        detectDragGestures(
                            onDragStart = { local ->
                                lastCursorDp = Offset(
                                    (headerPosPx.x + local.x) / safeD,
                                    (headerPosPx.y + local.y) / safeD
                                )
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dxDp = dragAmount.x / safeD
                                val dyDp = dragAmount.y / safeD
                                lastCursorDp = Offset(lastCursorDp.x + dxDp, lastCursorDp.y + dyDp)
                                onMoveDeltaDp(dxDp, dyDp)
                                latestFloatMove?.invoke(lastCursorDp.x, lastCursorDp.y)
                            },
                            onDragEnd = {
                                latestFloatEnd?.invoke(lastCursorDp.x, lastCursorDp.y)
                            },
                            onDragCancel = {
                                latestFloatCancel?.invoke()
                            }
                        )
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
