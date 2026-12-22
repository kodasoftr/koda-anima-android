package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.RustThemeTokens

private data class IndexedMenuCommand(
    val menuTitle: String,
    val item: DesktopMenuItemSpec,
    val isRecent: Boolean
)

/**
 * Fast desktop-style **Command Palette (`Ctrl+K`)** indexing every active mode menu action
 * with instant filtering and a **Recentes** strip for one-tap repeat.
 */
@Composable
fun DesktopCommandPaletteDialog(
    menus: List<DesktopMenuSpec>,
    recentLabels: List<String>,
    tokens: RustThemeTokens,
    modeLabel: String,
    onInvoke: (DesktopMenuItemSpec) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val allCommands = remember(menus, recentLabels) {
        val recentSet = recentLabels.toSet()
        buildList {
            menus.forEach { menu ->
                menu.items.forEach { item ->
                    if (!item.isDivider && !item.isSectionHeader && item.label.isNotBlank()) {
                        add(IndexedMenuCommand(menu.title, item, item.label in recentSet))
                    }
                }
            }
        }
    }

    val filtered by remember(allCommands, query, recentLabels) {
        derivedStateOf {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                val recents = recentLabels.mapNotNull { lbl ->
                    allCommands.firstOrNull { it.item.label == lbl }
                }
                val rest = allCommands.filter { it.item.label !in recentLabels }
                (recents + rest).take(40)
            } else {
                allCommands.filter {
                    it.item.label.lowercase().contains(q) ||
                        it.menuTitle.lowercase().contains(q) ||
                        it.item.shortcut.lowercase().contains(q)
                }.take(40)
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(tokens.panel),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(tokens.accent).copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("desktop_command_palette")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Search header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(tokens.header))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Buscar comando",
                        tint = Color(tokens.accent),
                        modifier = Modifier.size(16.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "Buscar comando em $modeLabel… (Ctrl+K)",
                                color = Color(tokens.textDim),
                                fontSize = 11.sp
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color(tokens.text), fontSize = 11.5.sp),
                            cursorBrush = SolidColor(Color(tokens.accent)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("desktop_command_palette_input")
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color(tokens.textDim), modifier = Modifier.size(14.dp))
                    }
                }
                HorizontalDivider(thickness = 0.8.dp, color = Color(tokens.border))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "Nenhum comando encontrado para \"$query\".",
                                color = Color(tokens.textDim),
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { "${it.menuTitle}:${it.item.label}" }) { entry ->
                            val enabled = entry.item.enabled
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = enabled) {
                                        onDismiss()
                                        onInvoke(entry.item)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(modifier = Modifier.width(16.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        entry.item.checked == true -> Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = Color(tokens.accent),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        entry.item.icon != null -> Icon(
                                            entry.item.icon,
                                            contentDescription = null,
                                            tint = if (enabled) tokens.iconColor else Color(tokens.textDim).copy(alpha = 0.45f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        entry.isRecent && query.isBlank() -> Icon(
                                            Icons.Default.History,
                                            contentDescription = null,
                                            tint = Color(tokens.accent).copy(alpha = 0.8f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = entry.item.label,
                                    color = if (enabled) Color(tokens.text) else Color(tokens.textDim).copy(alpha = 0.45f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(tokens.panelAlt))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(entry.menuTitle, color = Color(tokens.textDim), fontSize = 8.5.sp)
                                }
                                if (entry.item.shortcut.isNotEmpty()) {
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        entry.item.shortcut,
                                        color = Color(tokens.accent),
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 0.4.dp, color = Color(tokens.border).copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }
}
