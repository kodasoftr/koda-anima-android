package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Custom Canvas-drawn two-tone angled block eraser icon so the Eraser tool
 * is immediately recognizable (replacing the generic 'X' Clear icon).
 */
@Composable
fun EraserVectorIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.085f).coerceAtLeast(1.4f)

        rotate(degrees = -34f, pivot = Offset(w * 0.48f, h * 0.48f)) {
            val left = w * 0.16f
            val top = h * 0.24f
            val rectW = w * 0.66f
            val rectH = h * 0.44f
            val divX = left + rectW * 0.45f

            // Rubber tip fill (tinted lightly)
            drawRoundRect(
                color = tint.copy(alpha = 0.28f),
                topLeft = Offset(left, top),
                size = Size(divX - left + 1f, rectH),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            // Outer eraser block outline
            drawRoundRect(
                color = tint,
                topLeft = Offset(left, top),
                size = Size(rectW, rectH),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = Stroke(width = strokeW, join = StrokeJoin.Round)
            )
            // Dividing sleeve line
            drawLine(
                color = tint,
                start = Offset(divX, top),
                end = Offset(divX, top + rectH),
                strokeWidth = strokeW
            )
        }
        // Baseline rub mark at bottom
        drawLine(
            color = tint,
            start = Offset(w * 0.20f, h * 0.84f),
            end = Offset(w * 0.84f, h * 0.84f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Custom Canvas-drawn dashed Lasso loop + rope tail icon
 * so the Lasso Selection tool is instantly recognizable across PC and Mobile toolbars.
 */
@Composable
fun LassoVectorIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.09f).coerceAtLeast(1.5f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(w * 0.14f, w * 0.10f), 0f)

        val loopPath = Path().apply {
            moveTo(w * 0.20f, h * 0.42f)
            cubicTo(w * 0.16f, h * 0.14f, w * 0.78f, h * 0.10f, w * 0.84f, h * 0.36f)
            cubicTo(w * 0.90f, h * 0.62f, w * 0.56f, h * 0.72f, w * 0.36f, h * 0.66f)
            cubicTo(w * 0.24f, h * 0.63f, w * 0.22f, h * 0.52f, w * 0.20f, h * 0.42f)
            close()
        }
        drawPath(
            path = loopPath,
            color = tint,
            style = Stroke(
                width = strokeW,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = dash
            )
        )
        // Lasso knot dot + trailing rope handle
        val knot = Offset(w * 0.48f, h * 0.68f)
        drawCircle(color = tint, radius = strokeW * 1.15f, center = knot)
        val tailPath = Path().apply {
            moveTo(knot.x, knot.y)
            quadraticTo(w * 0.60f, h * 0.84f, w * 0.74f, h * 0.88f)
        }
        drawPath(
            path = tailPath,
            color = tint,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }
}

/**
 * Clickable numeric "px" badge that smoothly turns into an editable numeric field
 * so users can type exact brush/eraser thickness directly next to any slider.
 */
@Composable
fun InlineNumericPxInput(
    valuePx: Float,
    minPx: Float = 1f,
    maxPx: Float = 120f,
    accentColor: Color,
    textColor: Color,
    panelBgColor: Color,
    testTag: String = "inline_numeric_px_input",
    onCommitValue: (Float) -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var textValue by remember(valuePx) { mutableStateOf(valuePx.roundToInt().toString()) }

    LaunchedEffect(valuePx) {
        if (!editing) {
            textValue = valuePx.roundToInt().toString()
        }
    }

    fun applyParsed() {
        val parsed = textValue.trim().replace(",", ".").toFloatOrNull()
        if (parsed != null) {
            onCommitValue(parsed.coerceIn(minPx, maxPx))
        }
        editing = false
    }

    if (editing) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(panelBgColor)
                .border(1.dp, accentColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp)
                .testTag("${testTag}_editing"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BasicTextField(
                value = textValue,
                onValueChange = { raw ->
                    if (raw.length <= 4 && raw.all { it.isDigit() }) {
                        textValue = raw
                        raw.toFloatOrNull()?.let { n ->
                            onCommitValue(n.coerceIn(minPx, maxPx))
                        }
                    }
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                cursorBrush = SolidColor(accentColor),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { applyParsed() }),
                modifier = Modifier.width(34.dp)
            )
            Text(
                text = "OK",
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clickable { applyParsed() }
                    .padding(horizontal = 2.dp)
            )
        }
    } else {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                .clickable {
                    textValue = valuePx.roundToInt().toString()
                    editing = true
                }
                .padding(horizontal = 7.dp, vertical = 3.dp)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${valuePx.roundToInt()}px",
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Custom Canvas icon: an open window frame with layered paper sheets peeking inside,
 * designed to pair harmoniously (icon-only) beside NewProjectPaperIcon in the floating Home tray.
 */
@Composable
fun ImportWindowPapersIcon(
    tint: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.075f).coerceAtLeast(1.5f)

        // Open outer window frame
        val frameLeft = w * 0.12f
        val frameTop = h * 0.14f
        val frameW = w * 0.76f
        val frameH = h * 0.72f
        drawRoundRect(
            color = tint.copy(alpha = 0.08f),
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = strokeW, join = StrokeJoin.Round)
        )

        // Window top bar divider & subtle dots
        val barY = frameTop + frameH * 0.24f
        drawLine(
            color = tint.copy(alpha = 0.55f),
            start = Offset(frameLeft, barY),
            end = Offset(frameLeft + frameW, barY),
            strokeWidth = strokeW * 0.7f
        )
        val dotY = frameTop + frameH * 0.12f
        drawCircle(color = accentColor, radius = strokeW * 0.58f, center = Offset(frameLeft + w * 0.11f, dotY))
        drawCircle(color = tint.copy(alpha = 0.55f), radius = strokeW * 0.50f, center = Offset(frameLeft + w * 0.21f, dotY))

        // Back tilted paper inside window
        rotate(degrees = -9f, pivot = Offset(w * 0.44f, h * 0.60f)) {
            drawRoundRect(
                color = accentColor.copy(alpha = 0.24f),
                topLeft = Offset(w * 0.25f, h * 0.40f),
                size = Size(w * 0.28f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
            )
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(w * 0.25f, h * 0.40f),
                size = Size(w * 0.28f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                style = Stroke(width = strokeW * 0.82f)
            )
        }

        // Front upright paper inside window
        rotate(degrees = 7f, pivot = Offset(w * 0.56f, h * 0.60f)) {
            val px = w * 0.45f
            val py = h * 0.37f
            val pw = w * 0.30f
            val ph = h * 0.37f
            drawRoundRect(
                color = tint.copy(alpha = 0.18f),
                topLeft = Offset(px, py),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(px, py),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                style = Stroke(width = strokeW * 0.88f)
            )
            drawLine(
                color = accentColor,
                start = Offset(px + pw * 0.24f, py + ph * 0.38f),
                end = Offset(px + pw * 0.76f, py + ph * 0.38f),
                strokeWidth = strokeW * 0.68f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tint.copy(alpha = 0.70f),
                start = Offset(px + pw * 0.24f, py + ph * 0.62f),
                end = Offset(px + pw * 0.68f, py + ph * 0.62f),
                strokeWidth = strokeW * 0.68f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Custom Canvas icon: clean folded paper sheet with subtle lines & crisp '+' badge,
 * designed to match ImportWindowPapersIcon visually in weight and proportion.
 */
@Composable
fun NewProjectPaperIcon(
    tint: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = (w * 0.075f).coerceAtLeast(1.5f)

        val left = w * 0.20f
        val top = h * 0.12f
        val right = w * 0.76f
        val bottom = h * 0.86f
        val fold = w * 0.17f

        val sheetPath = Path().apply {
            moveTo(left + w * 0.07f, top)
            lineTo(right - fold, top)
            lineTo(right, top + fold)
            lineTo(right, bottom - w * 0.07f)
            quadraticTo(right, bottom, right - w * 0.07f, bottom)
            lineTo(left + w * 0.07f, bottom)
            quadraticTo(left, bottom, left, bottom - w * 0.07f)
            lineTo(left, top + w * 0.07f)
            quadraticTo(left, top, left + w * 0.07f, top)
            close()
        }
        drawPath(path = sheetPath, color = tint.copy(alpha = 0.14f))
        drawPath(
            path = sheetPath,
            color = tint,
            style = Stroke(width = strokeW, join = StrokeJoin.Round)
        )

        val foldPath = Path().apply {
            moveTo(right - fold, top)
            lineTo(right - fold, top + fold)
            lineTo(right, top + fold)
        }
        drawPath(
            path = foldPath,
            color = tint.copy(alpha = 0.85f),
            style = Stroke(width = strokeW * 0.78f, join = StrokeJoin.Round)
        )

        drawLine(
            color = tint.copy(alpha = 0.55f),
            start = Offset(left + w * 0.12f, h * 0.44f),
            end = Offset(right - w * 0.14f, h * 0.44f),
            strokeWidth = strokeW * 0.7f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint.copy(alpha = 0.42f),
            start = Offset(left + w * 0.12f, h * 0.58f),
            end = Offset(right - w * 0.22f, h * 0.58f),
            strokeWidth = strokeW * 0.7f,
            cap = StrokeCap.Round
        )

        // Crisp harmonic '+' badge
        val cx = w * 0.74f
        val cy = h * 0.74f
        val br = w * 0.175f
        drawCircle(color = accentColor, radius = br, center = Offset(cx, cy))
        val plusArm = br * 0.50f
        drawLine(
            color = Color.Black,
            start = Offset(cx - plusArm, cy),
            end = Offset(cx + plusArm, cy),
            strokeWidth = strokeW * 0.88f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.Black,
            start = Offset(cx, cy - plusArm),
            end = Offset(cx, cy + plusArm),
            strokeWidth = strokeW * 0.88f,
            cap = StrokeCap.Round
        )
    }
}

