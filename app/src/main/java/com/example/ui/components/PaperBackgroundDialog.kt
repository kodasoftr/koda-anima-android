package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.PaperTextureEngine
import com.example.model.BackgroundImageFitMode
import com.example.model.CanvasBackgroundSettings
import com.example.model.CanvasBackgroundStyle
import com.example.model.CanvasTexturePattern
import com.example.model.LocalAppStrings
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.roundToInt

private val PAPER_COLOR_SWATCHES = listOf(
    0xFFFFFFFFL,
    0xFFFAF6EBL,
    0xFFF3E9D2L,
    0xFFD8C29DL,
    0xFFECEFF4L,
    0xFF202534L,
    0xFF10131CL,
    0xFFFFE4E6L,
    0xFFE0F2FEL,
    0xFFDCFCE7L,
    0xFFFEF3C7L,
    0xFF00D2FFL,
    0xFFFF7A00L,
    0xFFFF3366L
)

private val PROCEDURAL_PAPERS = listOf(
    CanvasTexturePattern.SULFITE,
    CanvasTexturePattern.AQUARELA,
    CanvasTexturePattern.CANSON_GRAO_FINO,
    CanvasTexturePattern.KRAFT,
    CanvasTexturePattern.ENVELHECIDO,
    CanvasTexturePattern.PONTILHADO,
    CanvasTexturePattern.GRADE_FINA,
    CanvasTexturePattern.LINHAS_CADERNO,
    CanvasTexturePattern.PAPEL_GRANULADO
)

/**
 * Shared Paper / Background selector content used both inline in the unified project creator
 * and inside [PaperBackgroundDialog] for live editing in Animation 2D and Manga Studio.
 */
@Composable
fun PaperBackgroundConfigContent(
    background: CanvasBackgroundSettings,
    onChange: (CanvasBackgroundSettings) -> Unit,
    onPickImageUri: ((Uri) -> Unit)? = null,
    compactPreview: Boolean = false
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var pickingSecondaryColor by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val copied = PaperTextureEngine.copyPickedBackgroundToInternalStorage(context, uri)
            if (copied != null) {
                onChange(
                    background.copy(
                        style = CanvasBackgroundStyle.IMAGEM,
                        backgroundImageUri = copied
                    )
                )
            }
            onPickImageUri?.invoke(uri)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live miniature preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compactPreview) 58.dp else 82.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .testTag("paper_bg_live_preview")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { canvas ->
                    PaperTextureEngine.drawBackgroundSettingsToCanvas(
                        canvas = canvas.nativeCanvas,
                        width = size.width,
                        height = size.height,
                        bg = background,
                        drawCheckerboardWhenTransparent = true
                    )
                }
            }
        }

        // Style tabs: Sólido, Transparente, Degradê, Papel, Imagem
        val styleItems = listOf(
            CanvasBackgroundStyle.SOLIDO to (strings.paperStyleSolid to Icons.Default.Palette),
            CanvasBackgroundStyle.TRANSPARENTE to (strings.paperStyleTransparent to Icons.Default.GridOn),
            CanvasBackgroundStyle.DEGRADE to (strings.paperStyleGradient to Icons.Default.Gradient),
            CanvasBackgroundStyle.PAPEL to (strings.paperStylePaper to Icons.Default.Texture),
            CanvasBackgroundStyle.IMAGEM to (strings.paperStyleImage to Icons.Default.AddPhotoAlternate)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            styleItems.forEach { (style, meta) ->
                val isSelected = background.style == style ||
                    (style == CanvasBackgroundStyle.PAPEL && background.style == CanvasBackgroundStyle.TEXTURA)
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val next = when (style) {
                                CanvasBackgroundStyle.PAPEL -> {
                                    val pat = if (background.texturePattern == CanvasTexturePattern.NENHUMA) {
                                        CanvasTexturePattern.SULFITE
                                    } else background.texturePattern
                                    background.copy(style = CanvasBackgroundStyle.PAPEL, texturePattern = pat)
                                }
                                else -> background.copy(style = style)
                            }
                            onChange(next)
                        }
                        .testTag("paper_style_${style.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = meta.second,
                            contentDescription = meta.first,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = meta.first,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Style-specific controls
        when (background.style) {
            CanvasBackgroundStyle.TRANSPARENTE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.paperCheckerboardToggle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = background.showTransparencyCheckerboard,
                        onCheckedChange = { onChange(background.copy(showTransparencyCheckerboard = it)) }
                    )
                }
            }

            CanvasBackgroundStyle.SOLIDO,
            CanvasBackgroundStyle.DEGRADE -> {
                if (background.style == CanvasBackgroundStyle.DEGRADE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { pickingSecondaryColor = false },
                            color = if (!pickingSecondaryColor) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (!pickingSecondaryColor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(background.primaryColor))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                                Text(strings.paperPrimaryColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { pickingSecondaryColor = true },
                            color = if (pickingSecondaryColor) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (pickingSecondaryColor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(background.secondaryColor))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                                Text(strings.paperSecondaryColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Color Swatch Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeCol = if (background.style == CanvasBackgroundStyle.DEGRADE && pickingSecondaryColor) {
                        background.secondaryColor
                    } else {
                        background.primaryColor
                    }
                    PAPER_COLOR_SWATCHES.forEachIndexed { idx, argb ->
                        val isChosen = activeCol == argb
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isChosen) 2.5.dp else 1.dp,
                                    color = if (isChosen) OrangeAccent else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    val updated = if (background.style == CanvasBackgroundStyle.DEGRADE && pickingSecondaryColor) {
                                        background.copy(secondaryColor = argb)
                                    } else {
                                        background.copy(primaryColor = argb)
                                    }
                                    onChange(updated)
                                }
                                .testTag("paper_color_swatch_$idx")
                        )
                    }
                }

                if (background.style == CanvasBackgroundStyle.DEGRADE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${strings.paperGradientAngle}: ${background.gradientAngleDeg.roundToInt()}°",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(100.dp)
                        )
                        Slider(
                            value = background.gradientAngleDeg,
                            onValueChange = { onChange(background.copy(gradientAngleDeg = it)) },
                            valueRange = 0f..360f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            CanvasBackgroundStyle.PAPEL,
            CanvasBackgroundStyle.TEXTURA -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PROCEDURAL_PAPERS.forEach { pat ->
                        val isChosen = background.texturePattern == pat
                        val defaultBase = when (pat) {
                            CanvasTexturePattern.KRAFT -> 0xFFD8BA8FL
                            CanvasTexturePattern.ENVELHECIDO -> 0xFFF2E6C9L
                            CanvasTexturePattern.AQUARELA -> 0xFFFCF9F2L
                            else -> 0xFFFFFFFFL
                        }
                        val swatchBmp = remember(pat, defaultBase) {
                            PaperTextureEngine.renderPaperPatternBitmap(
                                width = 48,
                                height = 48,
                                pattern = pat,
                                primaryArgb = defaultBase,
                                secondaryArgb = 0xFFB0C4DEL,
                                intensity = 0.55f
                            ).asImageBitmap()
                        }
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onChange(
                                        background.copy(
                                            style = CanvasBackgroundStyle.PAPEL,
                                            texturePattern = pat,
                                            primaryColor = defaultBase,
                                            secondaryColor = 0xFF9FB4D6L
                                        )
                                    )
                                }
                                .testTag("paper_pattern_${pat.name.lowercase()}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isChosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                if (isChosen) 2.dp else 1.dp,
                                if (isChosen) NeonGreen else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Image(
                                    bitmap = swatchBmp,
                                    contentDescription = pat.labelPt,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                                )
                                Text(
                                    text = strings.localizedPaperPattern(pat),
                                    fontSize = 11.sp,
                                    fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${strings.paperIntensity}: ${(background.textureIntensity * 100f).roundToInt()}%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(105.dp)
                    )
                    Slider(
                        value = background.textureIntensity,
                        onValueChange = { onChange(background.copy(textureIntensity = it)) },
                        valueRange = 0.05f..1.0f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = NeonGreen,
                            activeTrackColor = NeonGreen
                        )
                    )
                }
            }

            CanvasBackgroundStyle.IMAGEM -> {
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("paper_pick_photo_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (background.backgroundImageUri.isBlank()) strings.paperPickPhoto else strings.paperChangePhoto,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BackgroundImageFitMode.entries.forEach { fit ->
                        val isChosen = background.backgroundImageFitMode == fit
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { onChange(background.copy(backgroundImageFitMode = fit)) }
                                .testTag("paper_fit_${fit.name.lowercase()}"),
                            color = if (isChosen) OrangeAccent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (isChosen) OrangeAccent else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(
                                    text = fit.labelPt,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isChosen) OrangeAccent else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${strings.opacity}: ${(background.backgroundImageOpacity * 100f).roundToInt()}%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(96.dp)
                    )
                    Slider(
                        value = background.backgroundImageOpacity,
                        onValueChange = { onChange(background.copy(backgroundImageOpacity = it)) },
                        valueRange = 0.1f..1.0f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = OrangeAccent,
                            activeTrackColor = OrangeAccent
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun PaperBackgroundDialog(
    initialBackground: CanvasBackgroundSettings,
    onApply: (CanvasBackgroundSettings) -> Unit,
    onPickImageUri: ((Uri) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var draft by remember(initialBackground) { mutableStateOf(initialBackground) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .testTag("paper_background_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.paperBackgroundTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("paper_background_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = strings.close)
                    }
                }

                PaperBackgroundConfigContent(
                    background = draft,
                    onChange = { draft = it },
                    onPickImageUri = { uri ->
                        onPickImageUri?.invoke(uri)
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(strings.cancel)
                    }
                    Button(
                        onClick = {
                            onApply(draft)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                            .testTag("paper_background_apply_btn"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(strings.apply, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
