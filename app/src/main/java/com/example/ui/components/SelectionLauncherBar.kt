package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.RustThemeTokens

/**
 * Floating **Selection Launcher** quick action bar driven strictly by Rust semantic theme tokens.
 * Connects directly to real `KodanimaViewModel` + `SelectionEngine` actions (zero no-ops).
 */
@Composable
fun SelectionLauncherBar(
    tokens: RustThemeTokens,
    onDeselect: () -> Unit,
    onInvert: () -> Unit,
    onExpand: () -> Unit,
    onShrink: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPasteInPlace: () -> Unit,
    onFill: () -> Unit,
    onFlipH: () -> Unit,
    onRotate90: () -> Unit,
    onNewLayerFromSelection: () -> Unit,
    onDelete: () -> Unit,
    onDeleteOutside: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .shadow(6.dp, RoundedCornerShape(8.dp))
            .testTag("selection_launcher_bar"),
        shape = RoundedCornerShape(8.dp),
        color = Color(tokens.panel).copy(alpha = 0.96f),
        border = androidx.compose.foundation.BorderStroke(0.9.dp, Color(tokens.accent))
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LauncherIconChip(Icons.Default.Close, "Deselect", tokens, "sel_deselect", onClick = onDeselect)
            LauncherIconChip(Icons.Default.InvertColors, "Invert", tokens, "sel_invert", onClick = onInvert)
            LauncherTextChip("+4px", tokens, "sel_expand", onClick = onExpand)
            LauncherTextChip("-4px", tokens, "sel_shrink", onClick = onShrink)
            LauncherIconChip(Icons.Default.ContentCut, "Cut", tokens, "sel_cut", onClick = onCut)
            LauncherIconChip(Icons.Default.ContentCopy, "Copy", tokens, "sel_copy", onClick = onCopy)
            LauncherIconChip(Icons.Default.ContentPaste, "Paste", tokens, "sel_paste_place", onClick = onPasteInPlace)
            LauncherIconChip(Icons.Default.FormatColorFill, "Fill", tokens, "sel_fill", onClick = onFill)
            LauncherIconChip(Icons.Default.Flip, "Flip H", tokens, "sel_flip_h", onClick = onFlipH)
            LauncherIconChip(Icons.Default.RotateRight, "Rotate", tokens, "sel_rotate", onClick = onRotate90)
            LauncherIconChip(Icons.Default.AddBox, "New Layer", tokens, "sel_new_layer", onClick = onNewLayerFromSelection)
            if (onDeleteOutside != null) {
                LauncherTextChip("Apagar Fora", tokens, "sel_delete_outside", onClick = onDeleteOutside)
            }
            LauncherIconChip(Icons.Default.Delete, "Apagar Dentro", tokens, "sel_delete", tint = tokens.dangerColor, onClick = onDelete)
        }
    }
}

@Composable
private fun LauncherIconChip(
    icon: ImageVector,
    label: String,
    tokens: RustThemeTokens,
    tag: String,
    tint: Color = tokens.iconColor,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(tokens.panelAlt))
            .border(0.4.dp, Color(tokens.border), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun LauncherTextChip(
    label: String,
    tokens: RustThemeTokens,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(tokens.panelAlt))
            .border(0.4.dp, Color(tokens.border), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color(tokens.accent), fontSize = 8.sp, fontWeight = FontWeight.Bold)
    }
}
