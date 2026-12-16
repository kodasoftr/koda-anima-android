package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.example.engine.HardwareCapabilitiesEngine
import com.example.engine.LivePerformanceSnapshot
import com.example.engine.SplashAudioEngine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Custom Canvas split mini-emblem combining the coastal crest of Maceió (left half: azure sea waves,
 * jangada sail silhouette, sunlit palm horizon) with Brazil's emerald/gold/celestial flag motif (right half).
 */
@Composable
fun MaceioBrazilHalfLogo(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val leftClip = remember { Path() }
    val rightClip = remember { Path() }
    val sailPath = remember { Path() }
    val wavePath = remember { Path() }
    val diamondPath = remember { Path() }

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("maceio_brazil_half_logo")
    ) {
        val w = this.size.width
        val h = this.size.height
        val rad = w * 0.20f

        leftClip.reset()
        leftClip.moveTo(0f, 0f)
        leftClip.lineTo(w * 0.50f, 0f)
        leftClip.lineTo(w * 0.44f, h)
        leftClip.lineTo(0f, h)
        leftClip.close()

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
            sailPath.reset()
            sailPath.moveTo(w * 0.14f, h * 0.62f)
            sailPath.lineTo(w * 0.36f, h * 0.62f)
            sailPath.lineTo(w * 0.24f, h * 0.38f)
            sailPath.close()
            drawPath(sailPath, Color.White)

            wavePath.reset()
            wavePath.moveTo(0f, h * 0.72f)
            wavePath.quadraticTo(w * 0.16f, h * 0.64f, w * 0.32f, h * 0.72f)
            wavePath.quadraticTo(w * 0.44f, h * 0.78f, w * 0.55f, h * 0.70f)
            drawPath(wavePath, Color(0xFFE0F7FA), style = Stroke(width = w * 0.06f, cap = StrokeCap.Round))
        }

        rightClip.reset()
        rightClip.moveTo(w * 0.50f, 0f)
        rightClip.lineTo(w, 0f)
        rightClip.lineTo(w, h)
        rightClip.lineTo(w * 0.44f, h)
        rightClip.close()

        clipPath(rightClip) {
            drawRoundRect(
                color = Color(0xFF009B3A),
                cornerRadius = CornerRadius(rad, rad)
            )
            diamondPath.reset()
            diamondPath.moveTo(w * 0.50f, h * 0.15f)
            diamondPath.lineTo(w * 0.90f, h * 0.50f)
            diamondPath.lineTo(w * 0.50f, h * 0.85f)
            diamondPath.lineTo(w * 0.12f, h * 0.50f)
            diamondPath.close()
            drawPath(diamondPath, Color(0xFFFEDF00))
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
 * Full-screen PS2 Cosmic 2D "Sobre / About" view triggered by tapping the Kodanima logo on HomeScreen.
 * Displays ONE animated 2D Android mascot at a time (cycling 2.0 Eclair -> 4.4 KitKat -> 14-16+)
 * over a cached offscreen PS2 background so frame pacing stays silky-smooth with zero lag.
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
    val controller = remember { Android2DMascotController() }
    val scratch = remember { Android2DRenderScratch() }
    val animTimeState = remember { mutableFloatStateOf(0f) }

    var audioEnabled by remember { mutableStateOf(true) }
    var activeSlot by remember { mutableStateOf(controller.currentMascot()) }
    var viewportIntSize by remember { mutableStateOf(IntSize.Zero) }
    var cachedBackdrop by remember { mutableStateOf<ImageBitmap?>(null) }

    var perfSnapshot by remember {
        mutableStateOf(HardwareCapabilitiesEngine.captureLivePerformanceSnapshot(context))
    }

    // Build / cache static PS2 background offscreen on background dispatcher whenever viewport size changes
    LaunchedEffect(viewportIntSize, savedDrawingsCount) {
        if (viewportIntSize.width > 16 && viewportIntSize.height > 16) {
            val bmp = withContext(Dispatchers.Default) {
                buildCachedPs2BackdropBitmap(
                    widthPx = viewportIntSize.width,
                    heightPx = viewportIntSize.height,
                    savedDrawingsCount = savedDrawingsCount
                )
            }
            cachedBackdrop = bmp
        }
    }

    // 60 FPS clock read ONLY inside Canvas draw lambda (zero Compose recomposition)
    LaunchedEffect(visible) {
        val startNanos = System.nanoTime()
        while (visible) {
            withFrameNanos { nowNanos ->
                animTimeState.floatValue = ((nowNanos - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    // Gentle auto-cycling one mascot at a time + off-main-thread perf snapshot every 2.5s
    LaunchedEffect(visible) {
        var perfTick = 0
        while (visible) {
            delay(650L)
            if (controller.tickIdleBehavior(animTimeState.floatValue)) {
                activeSlot = controller.currentMascot()
            }
            perfTick++
            if (perfTick >= 4) {
                perfTick = 0
                perfSnapshot = withContext(Dispatchers.Default) {
                    HardwareCapabilitiesEngine.captureLivePerformanceSnapshot(context)
                }
            }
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
            .background(Color(0xFF020617))
            .testTag("ps2_about_modal")
    ) {
        // 1. Live Cached-Backdrop 2D Stage showing ONE animated 2D Android at a time
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportIntSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { tapOffset ->
                        if (hitTestSingle2DAndroid(tapOffset, viewportIntSize.toSize())) {
                            controller.triggerCheerTap(animTimeState.floatValue)
                        } else {
                            controller.nextEra(animTimeState.floatValue)
                        }
                        activeSlot = controller.currentMascot()
                    }
                }
                .testTag("ps2_about_2d_stage")
        ) {
            drawSingle2DAndroidStage(
                cachedBackdrop = cachedBackdrop,
                timeSec = animTimeState.floatValue,
                controller = controller,
                scratch = scratch
            )
        }

        // 2. Minimal Top Controls (Subtle "Voltar para sair" hint + Audio Mute/Unmute)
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
                color = Color(0xFF0A1229).copy(alpha = 0.64f),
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
                    imageVector = if (audioEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = if (audioEnabled) "Silenciar Sintetizador" else "Ativar Sintetizador",
                    tint = if (audioEnabled) NeonGreen else Color(0xFF94A3B8)
                )
            }
        }

        // 3. Single-Mascot Version Switcher Bar right above the bottom info tab
        val activeAccent = Color(activeSlot.era.accentHex)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 278.dp, start = 20.dp, end = 20.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    controller.prevEra(animTimeState.floatValue)
                    activeSlot = controller.currentMascot()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF071028).copy(alpha = 0.76f))
                    .testTag("ps2_about_prev_android")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Android Anterior",
                    tint = activeAccent
                )
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF071028).copy(alpha = 0.84f),
                border = BorderStroke(1.2.dp, activeAccent.copy(alpha = 0.62f)),
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        controller.nextEra(animTimeState.floatValue)
                        activeSlot = controller.currentMascot()
                    }
                    .testTag("ps2_about_era_badge")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "${activeSlot.era.labelPt} (${activeSlot.slotIndex + 1}/${Android2DEra.entries.size})",
                        color = activeAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${activeSlot.era.eraNotePt} • ${activeSlot.animState.labelPt}",
                        color = Color(0xFFDBEAFE),
                        fontSize = 10.sp
                    )
                }
            }

            IconButton(
                onClick = {
                    controller.nextEra(animTimeState.floatValue)
                    activeSlot = controller.currentMascot()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF071028).copy(alpha = 0.76f))
                    .testTag("ps2_about_next_android")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Próximo Android",
                    tint = activeAccent
                )
            }
        }

        // 4. Single Unified Bottom Info Tab ("uma única aba")
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF071028).copy(alpha = 0.88f),
            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.36f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .fillMaxWidth()
                .heightIn(max = 258.dp)
                .testTag("ps2_about_single_tab")
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
