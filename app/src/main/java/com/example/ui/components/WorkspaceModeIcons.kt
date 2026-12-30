package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.WorkspaceUiTheme

/**
 * Distinct, crisp per-mode badge icons:
 * - **Kodanima Mod**: the real Koda Anima app icon (`ic_kodanima_k`).
 * - **Clip Mode**: illustration/cel studio icon (cool light tile, G-pen nib & ink curve).
 * - **Clip Neo**: minimalist flip-book studio icon (crimson tile, peeled frame stack & motion arc).
 */
@Composable
fun WorkspaceModeIcon(
    mode: WorkspaceUiTheme,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    val shape = RoundedCornerShape(size * 0.26f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .semantics { contentDescription = "Ícone ${mode.labelPt}" },
        contentAlignment = Alignment.Center
    ) {
        when (mode) {
            WorkspaceUiTheme.KODANIMA_MOD -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF120A1E))
                        .border(1.dp, Color(0xFF9B7BFF).copy(alpha = 0.7f), shape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_kodanima_k),
                        contentDescription = "Kodanima Mod",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }


            WorkspaceUiTheme.CLIP_MODE -> {
                // Cool silver-white studio tile with angled G-pen nib & crisp ink stroke
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    drawRect(
                        brush = Brush.linearGradient(
                            listOf(Color(0xFFF4F7FB), Color(0xFFD6E4F2)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    drawRoundRect(
                        color = Color(0xFF3FA9F5).copy(alpha = 0.85f),
                        topLeft = Offset(w * 0.04f, h * 0.04f),
                        size = Size(w * 0.92f, h * 0.92f),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                        style = Stroke(width = w * 0.055f)
                    )
                    // Subtle dynamic ink flourish behind nib
                    val wave = Path().apply {
                        moveTo(w * 0.16f, h * 0.78f)
                        quadraticTo(w * 0.42f, h * 0.90f, w * 0.76f, h * 0.68f)
                    }
                    drawPath(
                        path = wave,
                        color = Color(0xFF1F77C7),
                        style = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
                    )
                    // Stylized G-pen nib tilted diagonally
                    val nib = Path().apply {
                        moveTo(w * 0.76f, h * 0.18f) // sharp nib tip
                        lineTo(w * 0.56f, h * 0.56f)
                        lineTo(w * 0.34f, h * 0.66f)
                        lineTo(w * 0.22f, h * 0.54f)
                        lineTo(w * 0.36f, h * 0.32f)
                        close()
                    }
                    drawPath(path = nib, color = Color(0xFF202A36))
                    drawPath(
                        path = nib,
                        color = Color(0xFF3FA9F5),
                        style = Stroke(width = w * 0.035f, join = StrokeJoin.Round)
                    )
                    // Nib slit & breather hole
                    drawLine(
                        color = Color.White,
                        start = Offset(w * 0.72f, h * 0.22f),
                        end = Offset(w * 0.48f, h * 0.46f),
                        strokeWidth = w * 0.038f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(Color.White, radius = w * 0.052f, center = Offset(w * 0.46f, h * 0.48f))
                }
            }

            WorkspaceUiTheme.CLIP_NEX -> {
                // Vibrant coral-crimson flip-book studio tile with stacked peeled frame & motion arc
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    drawRect(
                        brush = Brush.linearGradient(
                            listOf(Color(0xFFFF4663), Color(0xFFC9183B)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                    )
                    // Back stacked frame sheet
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.42f),
                        topLeft = Offset(w * 0.19f, h * 0.16f),
                        size = Size(w * 0.54f, h * 0.60f),
                        cornerRadius = CornerRadius(w * 0.09f, w * 0.09f)
                    )
                    // Front flipped sheet
                    val sheet = Path().apply {
                        moveTo(w * 0.28f, h * 0.24f)
                        lineTo(w * 0.82f, h * 0.24f)
                        lineTo(w * 0.82f, h * 0.64f)
                        lineTo(w * 0.62f, h * 0.84f)
                        lineTo(w * 0.28f, h * 0.84f)
                        close()
                    }
                    drawPath(path = sheet, color = Color.White)
                    // Folded page corner
                    val peel = Path().apply {
                        moveTo(w * 0.62f, h * 0.84f)
                        lineTo(w * 0.62f, h * 0.64f)
                        lineTo(w * 0.82f, h * 0.64f)
                        close()
                    }
                    drawPath(path = peel, color = Color(0xFFFFC1CC))
                    // Energetic brush motion mark inside the page
                    val arc = Path().apply {
                        moveTo(w * 0.39f, h * 0.60f)
                        quadraticTo(w * 0.52f, h * 0.34f, w * 0.67f, h * 0.48f)
                    }
                    drawPath(
                        path = arc,
                        color = Color(0xFFD61C40),
                        style = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
                    )
                }
            }

        }
    }
}
