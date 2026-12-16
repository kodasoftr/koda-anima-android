package com.example.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.LivePerformanceSnapshot
import com.example.engine.SplashAudioEngine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Custom Canvas split mini-emblem combining the coastal crest of Maceió (left half: azure sea waves,
 * jangada sail silhouette, sunlit palm horizon) with Brazil's emerald/gold/celestial flag motif (right half).
 */
@Composable
fun MaceioBrazilHalfLogo(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .testTag("maceio_brazil_half_logo")
    ) {
        val w = this.size.width
        val h = this.size.height
        val rad = w * 0.20f

        val leftClip = Path().apply {
            moveTo(0f, 0f)
            lineTo(w * 0.50f, 0f)
            lineTo(w * 0.44f, h)
            lineTo(0f, h)
            close()
        }
        clipPath(leftClip) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A4DA2), Color(0xFF0099DC), Color(0xFF00C2D1))
                ),
                cornerRadius = CornerRadius(rad, rad)
            )
            drawCircle(
                color = Color(0xFFFFD54F),
                radius = w * 0.14f,
                center = Offset(w * 0.24f, h * 0.28f)
            )
            val sail = Path().apply {
                moveTo(w * 0.14f, h * 0.62f)
                lineTo(w * 0.36f, h * 0.62f)
                lineTo(w * 0.24f, h * 0.38f)
                close()
            }
            drawPath(sail, Color.White)
            val wave = Path().apply {
                moveTo(0f, h * 0.72f)
                quadraticTo(w * 0.16f, h * 0.64f, w * 0.32f, h * 0.72f)
                quadraticTo(w * 0.44f, h * 0.78f, w * 0.55f, h * 0.70f)
            }
            drawPath(wave, Color(0xFFE0F7FA), style = Stroke(width = w * 0.06f, cap = StrokeCap.Round))
        }

        val rightClip = Path().apply {
            moveTo(w * 0.50f, 0f)
            lineTo(w, 0f)
            lineTo(w, h)
            lineTo(w * 0.44f, h)
            close()
        }
        clipPath(rightClip) {
            drawRoundRect(
                color = Color(0xFF009B3A),
                cornerRadius = CornerRadius(rad, rad)
            )
            val diamond = Path().apply {
                moveTo(w * 0.50f, h * 0.15f)
                lineTo(w * 0.90f, h * 0.50f)
                lineTo(w * 0.50f, h * 0.85f)
                lineTo(w * 0.12f, h * 0.50f)
                close()
            }
            drawPath(diamond, Color(0xFFFEDF00))
            drawCircle(
                color = Color(0xFF002776),
                radius = w * 0.19f,
                center = Offset(w * 0.54f, h * 0.50f)
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.37f, h * 0.46f),
                end = Offset(w * 0.72f, h * 0.56f),
                strokeWidth = w * 0.055f,
                cap = StrokeCap.Round
            )
        }

        drawLine(
            color = Color.White.copy(alpha = 0.85f),
            start = Offset(w * 0.50f, h * 0.04f),
            end = Offset(w * 0.44f, h * 0.96f),
            strokeWidth = (w * 0.045f).coerceAtLeast(1.2f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.45f),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(rad, rad),
            style = Stroke(width = (w * 0.055f).coerceAtLeast(1.4f))
        )
    }
}

/**
 * Full-screen PS2 Cosmic 3D "Sobre / About" view triggered by tapping the Kodanima logo on HomeScreen.
 * Exits directly via the Android system Back button/gesture (BackHandler), with zero Dialog window
 * occlusion issues. Renders hardware OpenGL ES 2.0 offscreen FBO frames + automatic 3D perspective
 * Compose fallback so the PS2 save-block columns, fog/neblina, and 3 animated 3D Androids always show.
 */
@Composable
fun Ps2AboutModal(
    visible: Boolean,
    savedDrawingsCount: Int = 24,
    onDismiss: () -> Unit
) {
    if (!visible) return

    BackHandler(enabled = true) {
        SplashAudioEngine.stopPs2AboutAmbient()
        onDismiss()
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { AndroidMascot3DController() }
    val glRunner = remember(savedDrawingsCount) {
        Ps2AboutGlPbufferRunner(controller, savedBlocksCount = savedDrawingsCount)
    }

    var audioEnabled by remember { mutableStateOf(true) }
    var activeArchLabel by remember { mutableStateOf(controller.currentForegroundArchetype().labelPt) }
    var activeAnimLabel by remember { mutableStateOf(controller.currentForegroundAnimation().labelPt) }
    var glImageBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var glUnavailable by remember { mutableStateOf(false) }
    var glFrameSeq by remember { mutableLongStateOf(0L) }
    var animTimeSec by remember { mutableStateOf(0f) }

    var perfSnapshot by remember {
        mutableStateOf(HardwareCapabilitiesEngine.captureLivePerformanceSnapshot(context))
    }

    // Drive smooth fallback 3D animation clock when GL frame hasn't arrived or is unavailable
    LaunchedEffect(visible, glUnavailable) {
        val startNanos = System.nanoTime()
        while (visible) {
            withFrameNanos { nowNanos ->
                animTimeSec = ((nowNanos - startNanos) / 1_000_000_000.0).toFloat()
            }
            if (glImageBitmap != null && !glUnavailable) {
                delay(250L)
            }
        }
    }

    // Update live hardware monitor + automatic choreography status pill
    LaunchedEffect(visible) {
        while (visible) {
            perfSnapshot = HardwareCapabilitiesEngine.captureLivePerformanceSnapshot(context)
            controller.tickIdleBehavior()
            activeArchLabel = controller.currentForegroundArchetype().labelPt
            activeAnimLabel = controller.currentForegroundAnimation().labelPt
            delay(800L)
        }
    }

    DisposableEffect(glRunner) {
        glRunner.start(
            onFrameBitmap = { bmp: Bitmap ->
                glImageBitmap = bmp.asImageBitmap()
                glFrameSeq++
            },
            onUnavailable = {
                glUnavailable = true
            }
        )
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glRunner.onResumeView()
                Lifecycle.Event.ON_PAUSE -> glRunner.onPauseView()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            glRunner.stop()
        }
    }

    DisposableEffect(visible, audioEnabled) {
        if (visible && audioEnabled) {
            SplashAudioEngine.playPs2AboutAmbientLoop(context)
        } else {
            SplashAudioEngine.stopPs2AboutAmbient()
        }
        onDispose {
            SplashAudioEngine.stopPs2AboutAmbient()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030714))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controller.cycleMascotOnTap()
                activeArchLabel = controller.currentForegroundArchetype().labelPt
                activeAnimLabel = controller.currentForegroundAnimation().labelPt
            }
            .testTag("ps2_about_modal")
    ) {
        // 1. Live 3D Stage (Hardware OpenGL ES 2.0 FBO Bitmap + Instant 3D Perspective Canvas Fallback)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { sz ->
                    glRunner.setViewportSize(sz.width, sz.height)
                }
                .testTag("ps2_about_gl_viewport")
        ) {
            val seq = glFrameSeq // read inside DrawScope so only Draw invalidates per frame
            val bmp = glImageBitmap
            if (bmp != null && !glUnavailable && seq >= 0L) {
                scale(scaleX = 1f, scaleY = -1f, pivot = center) {
                    drawImage(
                        image = bmp,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                    )
                }
            } else {
                drawPs2PerspectiveFallback3D(
                    timeSec = animTimeSec,
                    controller = controller,
                    savedBlocksCount = savedDrawingsCount
                )
            }
        }

        // 2. Minimal Top Controls (Subtle "Voltar para sair" hint + Audio Mute/Unmute only)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0A1229).copy(alpha = 0.60f),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.28f))
            ) {
                Text(
                    text = "Voltar para sair",
                    color = Color(0xFFBFDBFE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = { audioEnabled = !audioEnabled },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A1229).copy(alpha = 0.72f))
                    .testTag("about_ps2_audio_toggle")
            ) {
                Icon(
                    imageVector = if (audioEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    contentDescription = if (audioEnabled) "Silenciar Sintetizador" else "Ativar Sintetizador",
                    tint = if (audioEnabled) NeonGreen else Color(0xFF94A3B8)
                )
            }
        }

        // 3. Single Unified Bottom Info Tab ("uma única aba")
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF071028).copy(alpha = 0.84f),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.36f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .fillMaxWidth()
                .heightIn(max = 264.dp)
                .testTag("ps2_about_single_tab")
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "KODANIMA 2D",
                            color = CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Software Brasileiro — Desenvolvido pela KodaSoft utilizando IDE Google Android Studio",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("ps2_about_brazil_attribution")
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NeonGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, NeonGreen.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                controller.cycleMascotOnTap()
                                activeArchLabel = controller.currentForegroundArchetype().labelPt
                                activeAnimLabel = controller.currentForegroundAnimation().labelPt
                            }
                    ) {
                        Text(
                            text = "$activeArchLabel • $activeAnimLabel",
                            color = NeonGreen,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                SingleTabPerfSection(snapshot = perfSnapshot)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Dev: Gabriel Freitas",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.testTag("ps2_about_dev_footer")
                        )
                        Text(
                            text = "Maceió — Alagoas • Brasil",
                            color = Color(0xFF93C5FD),
                            fontSize = 10.sp
                        )
                    }
                    MaceioBrazilHalfLogo(size = 30.dp)
                }
            }
        }
    }
}

/**
 * Software-projected 3D perspective fallback of the exact PS2 scene:
 * - Animated cosmic nebula + layered volumetric mist (neblina)
 * - Orderly 4x6 PS2 Save-File crystal column grid receding into perspective fog
 * - Rising glowing green code shards
 * - 3 articulated animated 3D Android mascots with automatic predefined choreography
 */
private fun DrawScope.drawPs2PerspectiveFallback3D(
    timeSec: Float,
    controller: AndroidMascot3DController,
    savedBlocksCount: Int
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    controller.tickIdleBehavior()

    // 0. Cosmic PS2 sky + nebula horizon
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF030717), Color(0xFF0B1F4E), Color(0xFF050B20))
        )
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x552288FF), Color(0x2200E5FF), Color.Transparent),
            center = Offset(w * (0.50f + 0.08f * sin(timeSec * 0.45f)), h * 0.42f),
            radius = w * 0.72f
        ),
        center = Offset(w * (0.50f + 0.08f * sin(timeSec * 0.45f)), h * 0.42f),
        radius = w * 0.72f
    )

    val focal = minOf(w, h) * 0.92f
    val camX = sin(timeSec * 0.38f) * 0.24f
    val camY = 0.65f
    val camZ = 3.65f
    val horizonY = h * 0.41f

    fun project(wx: Float, wy: Float, wz: Float): Offset? {
        val dz = camZ - wz
        if (dz <= 0.35f) return null
        val px = w * 0.5f + ((wx - camX) / dz) * focal
        val py = horizonY - ((wy - camY) / dz) * focal
        return Offset(px, py)
    }

    // 1. Orderly 4x6 PS2 Memory Card Save-File Crystal Grid (back-to-front painter's order)
    val activeSaveCount = savedBlocksCount.coerceIn(12, 24)
    val cols = 6
    val rows = 4
    for (r in (rows - 1) downTo 0) {
        for (c in 0 until cols) {
            val idx = r * cols + c
            val bx = (c - (cols - 1) * 0.5f) * 0.88f
            val bz = -2.2f - r * 1.15f
            val blockH = 0.65f + ((idx * 37) % 5) * 0.36f + r * 0.26f
            val bob = sin(timeSec * 0.9f + r * 0.65f + c * 0.42f) * 0.14f
            val by = -0.35f + blockH * 0.45f + bob
            val dz = camZ - bz
            if (dz <= 0.4f) continue
            val screenW = (0.40f / dz) * focal
            val screenH = (blockH / dz) * focal
            val centerPt = project(bx, by, bz) ?: continue
            val isLit = idx < activeSaveCount
            val fogFade = (1f - (r * 0.16f)).coerceIn(0.28f, 1f)
            val outerColor = if (isLit) Color(0xFF289EFF) else Color(0xFF1D5DC8)
            val innerColor = if (isLit) Color(0xFF67F3FF) else Color(0xFF439BFF)

            drawRoundRect(
                color = outerColor.copy(alpha = 0.30f * fogFade),
                topLeft = Offset(centerPt.x - screenW * 0.5f, centerPt.y - screenH * 0.5f),
                size = Size(screenW, screenH),
                cornerRadius = CornerRadius(screenW * 0.14f, screenW * 0.14f)
            )
            drawRoundRect(
                color = innerColor.copy(alpha = 0.42f * fogFade),
                topLeft = Offset(centerPt.x - screenW * 0.24f, centerPt.y - screenH * 0.42f),
                size = Size(screenW * 0.48f, screenH * 0.84f),
                cornerRadius = CornerRadius(screenW * 0.08f, screenW * 0.08f)
            )
            drawRoundRect(
                color = Color(0xFF9BE7FF).copy(alpha = 0.38f * fogFade),
                topLeft = Offset(centerPt.x - screenW * 0.5f, centerPt.y - screenH * 0.5f),
                size = Size(screenW, screenH),
                cornerRadius = CornerRadius(screenW * 0.14f, screenW * 0.14f),
                style = Stroke(width = 1.3f)
            )
        }
    }

    // 2. Drifting Mist / Neblina clouds behind mascots
    for (m in 0..3) {
        val mx = w * (0.5f + 0.30f * sin(timeSec * (0.28f + m * 0.07f) + m * 1.4f))
        val my = h * (0.36f + m * 0.07f)
        val mr = w * (0.42f + m * 0.06f)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x304EA8FF), Color.Transparent),
                center = Offset(mx, my),
                radius = mr
            ),
            topLeft = Offset(mx - mr, my - mr * 0.38f),
            size = Size(mr * 2f, mr * 0.76f)
        )
    }

    // 3. Rising glowing green code shards
    for (i in 0 until 24) {
        val fracY = ((i * 0.17f + timeSec * (0.14f + (i % 4) * 0.04f)) % 1f)
        val sx = w * (0.08f + ((i * 41) % 84) / 100f) + sin(timeSec * 1.4f + i) * 14f
        val sy = h * (0.72f - fracY * 0.65f)
        drawRoundRect(
            color = NeonGreen.copy(alpha = 0.65f),
            topLeft = Offset(sx, sy),
            size = Size(4f, 11f),
            cornerRadius = CornerRadius(2f, 2f)
        )
    }

    // 4. 3 Articulated 3D Shaded Android Mascots (sorted back-to-front by Z)
    val fgIdx = controller.foregroundSlotIndex
    val sortedSlots = controller.currentSlots().sortedBy { it.baseZ }
    for (slot in sortedSlots) {
        val isFg = slot.slotIndex == fgIdx
        val pose = AndroidMascot3DController.evaluateJointPose(
            animState = slot.animState,
            timeSec = timeSec + slot.phaseOffset,
            isForeground = isFg
        )
        val center = project(
            slot.baseX + pose.bodyOffsetX,
            slot.baseY + pose.bodyOffsetY,
            slot.baseZ + pose.bodyOffsetZ
        ) ?: continue
        val dz = (camZ - (slot.baseZ + pose.bodyOffsetZ)).coerceAtLeast(0.5f)
        val unitPx = (focal / dz) * 0.34f * pose.scaleMultiplier
        val accent = Color(slot.archetype.accentHex)
        val darkAccent = Color(
            red = accent.red * 0.55f,
            green = accent.green * 0.55f,
            blue = accent.blue * 0.55f
        )
        val visor = Color(slot.archetype.visorHex)

        // Floor shadow disc
        drawOval(
            color = Color(0x55000000),
            topLeft = Offset(center.x - unitPx * 0.9f, center.y + unitPx * 1.25f),
            size = Size(unitPx * 1.8f, unitPx * 0.38f)
        )

        rotate(degrees = pose.bodyRollDeg, pivot = center) {
            // Legs
            val legW = unitPx * 0.30f
            val legH = unitPx * 0.68f
            val leftLegSwing = sin(pose.leftLegPitchDeg * PI.toFloat() / 180f) * unitPx * 0.25f
            val rightLegSwing = sin(pose.rightLegPitchDeg * PI.toFloat() / 180f) * unitPx * 0.25f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(darkAccent, accent)),
                topLeft = Offset(center.x - unitPx * 0.44f, center.y + unitPx * 0.58f + leftLegSwing * 0.3f),
                size = Size(legW, legH),
                cornerRadius = CornerRadius(legW * 0.5f, legW * 0.5f)
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(darkAccent, accent)),
                topLeft = Offset(center.x + unitPx * 0.14f, center.y + unitPx * 0.58f + rightLegSwing * 0.3f),
                size = Size(legW, legH),
                cornerRadius = CornerRadius(legW * 0.5f, legW * 0.5f)
            )

            // Torso cylinder shaded 3D gradient
            val bodyW = unitPx * 1.12f
            val bodyH = unitPx * 1.06f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(darkAccent, accent, Color.White.copy(alpha = 0.7f), accent, darkAccent)),
                topLeft = Offset(center.x - bodyW * 0.5f, center.y - bodyH * 0.38f),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(bodyW * 0.14f, bodyW * 0.14f)
            )

            // Arms (articulated angle)
            val armW = unitPx * 0.26f
            val armH = unitPx * 0.82f
            val lArmCenter = Offset(center.x - bodyW * 0.66f, center.y - bodyH * 0.24f)
            rotate(degrees = pose.leftArmRollDeg - pose.leftArmPitchDeg * 0.35f, pivot = lArmCenter) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(darkAccent, accent)),
                    topLeft = Offset(lArmCenter.x - armW * 0.5f, lArmCenter.y),
                    size = Size(armW, armH),
                    cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
                )
            }
            val rArmCenter = Offset(center.x + bodyW * 0.66f, center.y - bodyH * 0.24f)
            rotate(degrees = pose.rightArmRollDeg + pose.rightArmPitchDeg * 0.45f, pivot = rArmCenter) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(darkAccent, accent)),
                    topLeft = Offset(rArmCenter.x - armW * 0.5f, rArmCenter.y),
                    size = Size(armW, armH),
                    cornerRadius = CornerRadius(armW * 0.5f, armW * 0.5f)
                )
            }

            // Head Dome + Antennas + Glowing Eyes/Visor
            val headR = bodyW * 0.50f
            val headCenterY = center.y - bodyH * 0.46f
            val headYawShift = (pose.headYawDeg / 45f) * headR * 0.22f
            // Antennas
            drawLine(
                color = accent,
                start = Offset(center.x - headR * 0.45f, headCenterY - headR * 0.65f),
                end = Offset(center.x - headR * 0.78f, headCenterY - headR * 1.18f),
                strokeWidth = (unitPx * 0.08f).coerceAtLeast(2.5f),
                cap = StrokeCap.Round
            )
            drawLine(
                color = accent,
                start = Offset(center.x + headR * 0.45f, headCenterY - headR * 0.65f),
                end = Offset(center.x + headR * 0.78f, headCenterY - headR * 1.18f),
                strokeWidth = (unitPx * 0.08f).coerceAtLeast(2.5f),
                cap = StrokeCap.Round
            )
            // Dome
            drawArc(
                brush = Brush.horizontalGradient(listOf(darkAccent, accent, Color.White.copy(alpha = 0.55f), accent)),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(center.x - headR, headCenterY - headR),
                size = Size(headR * 2f, headR * 2f)
            )
            // Eyes / Visor
            if (slot.archetype == MascotArchetype.CYBER_VISOR_BOT) {
                drawRoundRect(
                    color = visor,
                    topLeft = Offset(center.x - headR * 0.55f + headYawShift, headCenterY - headR * 0.42f),
                    size = Size(headR * 1.10f, headR * 0.22f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            } else {
                val eyeR = (headR * 0.13f).coerceAtLeast(3f)
                drawCircle(color = visor, radius = eyeR, center = Offset(center.x - headR * 0.36f + headYawShift, headCenterY - headR * 0.34f))
                drawCircle(color = visor, radius = eyeR, center = Offset(center.x + headR * 0.36f + headYawShift, headCenterY - headR * 0.34f))
            }
        }
    }
}

@Composable
private fun SingleTabPerfSection(snapshot: LivePerformanceSnapshot) {
    val ramProgress = (snapshot.usedRamMb.toFloat() / snapshot.totalRamMb.coerceAtLeast(1L).toFloat())
        .coerceIn(0.02f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("ps2_about_perf_monitor"),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Monitor em Tempo Real",
                    color = CyanAccent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = "Android ${snapshot.androidRelease} (API ${snapshot.apiLevel}) • ${snapshot.displayHz}Hz",
                color = NeonGreen,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        PerfInfoLine("CPU", "${snapshot.cpuModel} • ${snapshot.cpuCores} núcleos (${snapshot.cpuAbiLabel})")
        PerfInfoLine("GPU / API", "${snapshot.gpuRenderer} • ${snapshot.graphicsApi}")
        PerfInfoLine("Extensões", snapshot.extensionsSummary)

        Spacer(modifier = Modifier.height(1.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "RAM: ${snapshot.usedRamMb} / ${snapshot.totalRamMb} MB",
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Livre: ${snapshot.availRamMb} MB • ${snapshot.thermalState}",
                color = Color(0xFF93C5FD),
                fontSize = 9.5.sp
            )
        }
        LinearProgressIndicator(
            progress = { ramProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (ramProgress > 0.85f) OrangeAccent else NeonGreen,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
    }
}

@Composable
private fun PerfInfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "$label: ",
            color = Color(0xFF93C5FD),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 9.5.sp,
            maxLines = 2
        )
    }
}
