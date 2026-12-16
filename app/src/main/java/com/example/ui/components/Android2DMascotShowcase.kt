package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Animated 2D Android mascot eras spanning from Android 2.0 Eclair and 4.4 KitKat
 * all the way to the newest Android 14–16+ Bugdroid generations.
 */
enum class Android2DEra(
    val shortBadge: String,
    val labelPt: String,
    val bodyHex: Long,
    val eyeHex: Long,
    val accentHex: Long,
    val eraNotePt: String
) {
    ECLAIR_2_0("2.0", "Android 2.0 Éclair", 0xFFA4C639L, 0xFFFFFFFFL, 0xFFFFD54FL, "2009 • Brilho Clássico"),
    GINGERBREAD_2_3("2.3", "Android 2.3 Gingerbread", 0xFF9AC332L, 0xFFFFF8E1L, 0xFFD97706L, "2010 • Gravatinha"),
    ICS_4_0("4.0", "Android 4.0 ICS", 0xFF33B5E5L, 0xFFE0F7FAL, 0xFF00E5FFL, "2011 • Holo Azul"),
    KITKAT_4_4("4.4", "Android 4.4 KitKat", 0xFFA4C639L, 0xFFFFFFFFL, 0xFFEF4444L, "2013 • Flat & Lenço"),
    LOLLIPOP_5_0("5.0", "Android 5.0 Lollipop", 0xFF78C257L, 0xFFFFFFFFL, 0xFFF472B6L, "2014 • Material 2D"),
    OREO_8_0("8.0", "Android 8.0 Oreo", 0xFF3DDC84L, 0xFF073042L, 0xFF38BDF8L, "2017 • Capa Herói"),
    MODERN_10_13("10–13", "Android 10–13 Flat", 0xFF3DDC84L, 0xFF073042L, 0xFF4285F4L, "2019 • Novo Bugdroid"),
    LATEST_14_16("14–16+", "Android 14–16+ Atual", 0xFF3DDC84L, 0xFF073042L, 0xFF00E5FFL, "2024+ • Material You")
}

enum class Android2DAnimState(val labelPt: String) {
    WAVE_TCHAU("Dando Tchau"),
    BOUNCE_DANCE("Dançando"),
    CHEER_JUMP("Pulando Alegre"),
    BLINK_WINK("Piscando"),
    SPIN_TWIRL("Giro 2D"),
    HOVER_FLOAT("Flutuando")
}

data class Android2DPose(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val tiltDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val leftArmDeg: Float = 0f,
    val rightArmDeg: Float = 0f,
    val leftLegLift: Float = 0f,
    val rightLegLift: Float = 0f,
    val eyeBlink: Float = 0f,
    val winkRight: Boolean = false,
    val capeWave: Float = 0f,
    val haloPulse: Float = 0f
)

data class Android2DMascotSlot(
    val slotIndex: Int,
    val era: Android2DEra,
    val animState: Android2DAnimState,
    val phaseOffset: Float
)

private val PS2_PARTICLE_COLORS = arrayOf(
    Color(0xFF00E5FF),
    Color(0xFF3DDC84),
    Color(0xFFFFD54F),
    Color(0xFFFF4081),
    Color(0xFFA855F7)
)

private val GOOGLE_PALETTE_DOTS = arrayOf(
    Color(0xFF4285F4),
    Color(0xFFEA4335),
    Color(0xFFFBBC05),
    Color(0xFF34A853)
)

private val OREO_CAPE_COLOR = Color(0xFF1E293B)
private val OREO_CAPE_RIM = Color(0xFF38BDF8).copy(alpha = 0.55f)
private val DARK_INK_COLOR = Color(0xFF073042)
private val GINGERBREAD_BOW_COLOR = Color(0xFF92400E)
private val GINGERBREAD_ICING_COLOR = Color(0xFFFFF8E1)
private val ECLAIR_CORE_DARK = Color(0xFF6B3E26)
private val LOLLIPOP_CORE_YELLOW = Color(0xFFFDE047)
private val OREO_SHIELD_DARK = Color(0xFF0F172A)

/**
 * Reusable zero-allocation scratch paths & unit-cached brushes so 60 FPS drawing creates zero GC churn.
 */
class Android2DRenderScratch {
    val torsoPath = Path()
    val capePath = Path()
    val bowPath = Path()

    private var cachedUnit = -1f
    private val cachedBrushes = arrayOfNulls<Brush>(Android2DEra.entries.size)

    fun brushFor(era: Android2DEra, unit: Float): Brush {
        if (abs(unit - cachedUnit) > 0.5f) {
            cachedUnit = unit
            cachedBrushes.fill(null)
            buildTorsoPath(unit)
        }
        val idx = era.ordinal
        val existing = cachedBrushes[idx]
        if (existing != null) return existing

        val bodyColor = Color(era.bodyHex)
        val created = when (era) {
            Android2DEra.ECLAIR_2_0, Android2DEra.GINGERBREAD_2_3 -> {
                val dark = Color(bodyColor.red * 0.72f, bodyColor.green * 0.72f, bodyColor.blue * 0.72f)
                val hi = Color(
                    (bodyColor.red + 0.24f).coerceAtMost(1f),
                    (bodyColor.green + 0.24f).coerceAtMost(1f),
                    (bodyColor.blue + 0.24f).coerceAtMost(1f)
                )
                Brush.verticalGradient(
                    colors = listOf(hi, bodyColor, dark),
                    startY = -unit * 1.1f,
                    endY = unit * 1.3f
                )
            }
            Android2DEra.ICS_4_0 -> Brush.linearGradient(
                colors = listOf(Color(0xFF5CE1FF), bodyColor, Color(0xFF0284C7)),
                start = Offset(-unit * 0.6f, -unit * 1.1f),
                end = Offset(unit * 0.6f, unit * 1.3f)
            )
            else -> Brush.verticalGradient(
                colors = listOf(bodyColor, bodyColor),
                startY = -unit,
                endY = unit
            )
        }
        cachedBrushes[idx] = created
        return created
    }

    fun ensureTorsoPath(unit: Float): Path {
        if (abs(unit - cachedUnit) > 0.5f) {
            cachedUnit = unit
            cachedBrushes.fill(null)
            buildTorsoPath(unit)
        }
        return torsoPath
    }

    private fun buildTorsoPath(unit: Float) {
        val bodyW = unit * 1.24f
        val bodyH = unit * 1.04f
        val bodyTop = -unit * 0.20f
        val r = unit * 0.22f
        val left = -bodyW * 0.5f
        val right = bodyW * 0.5f
        val bottom = bodyTop + bodyH
        torsoPath.reset()
        torsoPath.moveTo(left, bodyTop)
        torsoPath.lineTo(right, bodyTop)
        torsoPath.lineTo(right, bottom - r)
        torsoPath.quadraticTo(right, bottom, right - r, bottom)
        torsoPath.lineTo(left + r, bottom)
        torsoPath.quadraticTo(left, bottom, left, bottom - r)
        torsoPath.close()
    }
}

/**
 * Pure 2D single-mascot showcase controller cycling one Android era at a time (2.0 Eclair -> 16+).
 */
class Android2DMascotController(
    createdAtMs: Long = System.currentTimeMillis()
) {
    private val defaultAnims = arrayOf(
        Android2DAnimState.WAVE_TCHAU,
        Android2DAnimState.BOUNCE_DANCE,
        Android2DAnimState.HOVER_FLOAT,
        Android2DAnimState.CHEER_JUMP,
        Android2DAnimState.BLINK_WINK,
        Android2DAnimState.SPIN_TWIRL,
        Android2DAnimState.WAVE_TCHAU,
        Android2DAnimState.BOUNCE_DANCE
    )

    private var slots: List<Android2DMascotSlot> = Android2DEra.entries.mapIndexed { idx, era ->
        Android2DMascotSlot(
            slotIndex = idx,
            era = era,
            animState = defaultAnims[idx % defaultAnims.size],
            phaseOffset = idx * 0.7f
        )
    }

    @Volatile
    var activeIndex: Int = 0
        private set

    @Volatile
    var lastSwitchTimeSec: Float = 0f
        private set

    @Volatile
    var lastTapTriggerTimeSec: Float = -10f
        private set

    @Volatile
    var lastAutoStepMs: Long = createdAtMs
        private set

    fun currentSlots(): List<Android2DMascotSlot> = slots

    fun currentMascot(): Android2DMascotSlot =
        slots.getOrElse(activeIndex) { slots.first() }

    fun selectEra(index: Int, animTimeSec: Float = 0f, nowMs: Long = System.currentTimeMillis()) {
        val safeIdx = ((index % slots.size) + slots.size) % slots.size
        val changed = safeIdx != activeIndex
        activeIndex = safeIdx
        if (changed) {
            lastSwitchTimeSec = animTimeSec
        }
        lastTapTriggerTimeSec = animTimeSec
        lastAutoStepMs = nowMs
    }

    fun nextEra(animTimeSec: Float = 0f, nowMs: Long = System.currentTimeMillis()) {
        selectEra(activeIndex + 1, animTimeSec, nowMs)
    }

    fun prevEra(animTimeSec: Float = 0f, nowMs: Long = System.currentTimeMillis()) {
        selectEra(activeIndex - 1, animTimeSec, nowMs)
    }

    fun triggerCheerTap(animTimeSec: Float = 0f, nowMs: Long = System.currentTimeMillis()) {
        lastTapTriggerTimeSec = animTimeSec
        lastAutoStepMs = nowMs
        val targetIdx = activeIndex
        val allAnims = Android2DAnimState.entries
        slots = slots.mapIndexed { idx, slot ->
            if (idx == targetIdx) {
                slot.copy(animState = allAnims[(slot.animState.ordinal + 1) % allAnims.size])
            } else {
                slot
            }
        }
    }

    /**
     * Advances cleanly to the next Android era one at a time on idle timer.
     * Should ONLY be called from a coroutine ticker, never inside DrawScope.
     */
    fun tickIdleBehavior(animTimeSec: Float = 0f, nowMs: Long = System.currentTimeMillis()): Boolean {
        val elapsed = nowMs - lastAutoStepMs
        if (elapsed >= 4000L) {
            lastAutoStepMs = nowMs
            val nextIdx = (activeIndex + 1) % slots.size
            activeIndex = nextIdx
            lastSwitchTimeSec = animTimeSec
            val allAnims = Android2DAnimState.entries
            slots = slots.mapIndexed { idx, slot ->
                if (idx == nextIdx) {
                    slot.copy(animState = allAnims[(slot.animState.ordinal + 1) % allAnims.size])
                } else {
                    slot
                }
            }
            return true
        }
        return false
    }

    companion object {
        fun evaluate2DPose(
            animState: Android2DAnimState,
            timeSec: Float,
            phaseOffset: Float = 0f,
            enterProgress: Float = 1f,
            tapBoost: Float = 0f
        ): Android2DPose {
            val t = timeSec + phaseOffset
            val blinkCycle = (t * 0.45f) % 1f
            val baseBlink = if (blinkCycle > 0.93f) sin(((blinkCycle - 0.93f) / 0.07f) * PI.toFloat()) else 0f
            val boostJump = if (tapBoost > 0f) -abs(sin(tapBoost * PI.toFloat())) * 0.28f else 0f
            val boostSquash = if (tapBoost > 0f) sin(tapBoost * PI.toFloat() * 2f) * 0.10f else 0f

            // Smooth pop-in bounce when switching to the next Android era
            val p = enterProgress.coerceIn(0f, 1f)
            val enterScale = if (p < 1f) {
                val inv = 1f - p
                1f + sin(p * PI.toFloat()) * 0.14f - inv * inv * 0.35f
            } else 1f
            val enterDrop = if (p < 1f) (1f - p) * (1f - p) * -0.25f else 0f

            val pose = when (animState) {
                Android2DAnimState.WAVE_TCHAU -> {
                    val wave = sin(t * 6.8f) * 26f
                    val bob = sin(t * 3.1f) * 0.05f
                    Android2DPose(
                        offsetY = bob,
                        tiltDeg = sin(t * 2.4f) * 4.5f,
                        leftArmDeg = 12f + sin(t * 3f) * 6f,
                        rightArmDeg = -132f + wave,
                        rightLegLift = maxOf(0f, sin(t * 3.1f)) * 0.04f,
                        eyeBlink = baseBlink,
                        capeWave = sin(t * 4.5f),
                        haloPulse = 0.5f + 0.5f * sin(t * 3.2f)
                    )
                }
                Android2DAnimState.BOUNCE_DANCE -> {
                    val bounce = abs(sin(t * 4.8f))
                    val sway = sin(t * 2.4f)
                    Android2DPose(
                        offsetX = sway * 0.06f,
                        offsetY = -bounce * 0.13f,
                        tiltDeg = sway * 8.5f,
                        scaleX = 1f + (1f - bounce) * 0.06f,
                        scaleY = 1f - (1f - bounce) * 0.05f,
                        leftArmDeg = -28f + sway * 34f,
                        rightArmDeg = 28f - sway * 34f,
                        leftLegLift = maxOf(0f, sway) * 0.10f,
                        rightLegLift = maxOf(0f, -sway) * 0.10f,
                        eyeBlink = baseBlink,
                        capeWave = sin(t * 6f),
                        haloPulse = bounce
                    )
                }
                Android2DAnimState.CHEER_JUMP -> {
                    val jumpPhase = abs(sin(t * 3.9f))
                    val squash = if (jumpPhase < 0.18f) 0.10f else -0.05f
                    Android2DPose(
                        offsetY = -jumpPhase * 0.22f,
                        tiltDeg = sin(t * 3.9f) * 6f,
                        scaleX = 1f + squash,
                        scaleY = 1f - squash,
                        leftArmDeg = -125f + sin(t * 7.8f) * 18f,
                        rightArmDeg = 125f - sin(t * 7.8f) * 18f,
                        leftLegLift = jumpPhase * 0.11f,
                        rightLegLift = jumpPhase * 0.11f,
                        eyeBlink = baseBlink,
                        capeWave = sin(t * 7f),
                        haloPulse = jumpPhase
                    )
                }
                Android2DAnimState.BLINK_WINK -> {
                    val bob = sin(t * 2.6f) * 0.05f
                    val winkWindow = ((t * 0.6f) % 1f) > 0.65f
                    Android2DPose(
                        offsetY = bob,
                        tiltDeg = if (winkWindow) -7f else sin(t * 2.2f) * 3f,
                        leftArmDeg = 10f,
                        rightArmDeg = if (winkWindow) -98f + sin(t * 8f) * 10f else -18f,
                        eyeBlink = baseBlink,
                        winkRight = winkWindow,
                        capeWave = sin(t * 4f),
                        haloPulse = if (winkWindow) 1f else 0.35f
                    )
                }
                Android2DAnimState.SPIN_TWIRL -> {
                    val spin = sin(t * 2.8f)
                    val scaleFlip = cos(t * 2.8f).let { if (abs(it) < 0.25f) 0.25f else abs(it) }
                    Android2DPose(
                        offsetY = -abs(spin) * 0.11f,
                        tiltDeg = spin * 10f,
                        scaleX = scaleFlip,
                        scaleY = 1.02f,
                        leftArmDeg = -46f + spin * 22f,
                        rightArmDeg = 46f - spin * 22f,
                        leftLegLift = abs(spin) * 0.08f,
                        eyeBlink = baseBlink,
                        capeWave = spin,
                        haloPulse = abs(spin)
                    )
                }
                Android2DAnimState.HOVER_FLOAT -> {
                    val floatY = sin(t * 2.2f) * 0.10f
                    Android2DPose(
                        offsetX = cos(t * 1.4f) * 0.04f,
                        offsetY = floatY,
                        tiltDeg = sin(t * 1.4f) * 5f,
                        leftArmDeg = -18f + sin(t * 2.2f) * 12f,
                        rightArmDeg = 18f - sin(t * 2.2f) * 12f,
                        leftLegLift = 0.03f,
                        rightLegLift = 0.03f,
                        eyeBlink = baseBlink,
                        capeWave = sin(t * 5f),
                        haloPulse = 0.5f + 0.5f * cos(t * 2.2f)
                    )
                }
            }

            return pose.copy(
                offsetY = pose.offsetY + boostJump + enterDrop,
                scaleX = (pose.scaleX - boostSquash) * enterScale,
                scaleY = (pose.scaleY + boostSquash) * enterScale
            )
        }
    }
}

/**
 * Pre-renders the PS2 cosmic gradient, soft mist glow, and crystalline memory-card pillars
 * ONCE into an offscreen capped ImageBitmap so frame rendering executes 1 single GPU blit with zero lag.
 */
fun buildCachedPs2BackdropBitmap(
    widthPx: Int,
    heightPx: Int,
    savedDrawingsCount: Int
): ImageBitmap {
    val maxSide = 640f
    val scale = minOf(1f, maxSide / maxOf(widthPx, heightPx).coerceAtLeast(1))
    val bw = (widthPx * scale).roundToInt().coerceIn(120, 640)
    val bh = (heightPx * scale).roundToInt().coerceIn(120, 640)

    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val w = bw.toFloat()
    val h = bh.toFloat()

    // 1. Deep PS2 twilight gradient
    paint.shader = LinearGradient(
        0f, 0f, 0f, h,
        intArrayOf(0xFF020617.toInt(), 0xFF091B42.toInt(), 0xFF04091B.toInt()),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawRect(0f, 0f, w, h, paint)

    // 2. Soft centered nebula & neblina haze
    paint.shader = RadialGradient(
        w * 0.5f, h * 0.34f, w * 0.65f,
        intArrayOf(0x421D84FF, 0x1E00E5FF, 0x00000000),
        floatArrayOf(0f, 0.48f, 1f),
        Shader.TileMode.CLAMP
    )
    canvas.drawCircle(w * 0.5f, h * 0.34f, w * 0.65f, paint)
    paint.shader = null

    // 3. Orderly 2D PS2 Memory-Card crystal grid baked statically into backdrop
    val activeCount = savedDrawingsCount.coerceIn(10, 24)
    val cols = 6
    val rows = 4
    val gridTop = h * 0.13f
    val gridSpanW = w * 0.84f
    val startX = (w - gridSpanW) * 0.5f
    val colStep = gridSpanW / (cols - 1).coerceAtLeast(1)
    val rect = RectF()
    val innerRect = RectF()

    for (r in (rows - 1) downTo 0) {
        val depthFade = (1f - r * 0.18f).coerceIn(0.24f, 0.90f)
        val pillarW = (w * 0.056f) * (1f - r * 0.08f)
        val baseY = gridTop + r * (h * 0.090f)
        for (c in 0 until cols) {
            val idx = r * cols + c
            val pillarH = (h * (0.044f + ((idx * 19) % 4) * 0.017f)) * (1f - r * 0.07f)
            val cx = startX + c * colStep
            val topY = baseY - pillarH * 0.5f
            val isLit = idx < activeCount

            rect.set(cx - pillarW * 0.5f, topY, cx + pillarW * 0.5f, topY + pillarH)
            paint.style = Paint.Style.FILL
            paint.color = if (isLit) {
                android.graphics.Color.argb((0.18f * depthFade * 255).toInt(), 40, 158, 255)
            } else {
                android.graphics.Color.argb((0.14f * depthFade * 255).toInt(), 29, 78, 216)
            }
            canvas.drawRoundRect(rect, pillarW * 0.22f, pillarW * 0.22f, paint)

            innerRect.set(
                cx - pillarW * 0.23f,
                topY + pillarH * 0.10f,
                cx + pillarW * 0.23f,
                topY + pillarH * 0.90f
            )
            paint.color = if (isLit) {
                android.graphics.Color.argb((0.26f * depthFade * 255).toInt(), 103, 243, 255)
            } else {
                android.graphics.Color.argb((0.20f * depthFade * 255).toInt(), 59, 130, 246)
            }
            canvas.drawRoundRect(innerRect, pillarW * 0.10f, pillarW * 0.10f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f
            paint.color = android.graphics.Color.argb((0.26f * depthFade * 255).toInt(), 155, 231, 255)
            canvas.drawRoundRect(rect, pillarW * 0.22f, pillarW * 0.22f, paint)
        }
    }

    return bmp.asImageBitmap()
}

/**
 * Draws the cached offscreen backdrop + lightweight zero-alloc floating particles + ONE animated 2D Android mascot.
 */
fun DrawScope.drawSingle2DAndroidStage(
    cachedBackdrop: ImageBitmap?,
    timeSec: Float,
    controller: Android2DMascotController,
    scratch: Android2DRenderScratch
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return

    // 1. Single GPU blit for cached PS2 background (zero gradient/loop overhead)
    if (cachedBackdrop != null) {
        drawImage(
            image = cachedBackdrop,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(cachedBackdrop.width, cachedBackdrop.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Low
        )
    } else {
        drawRect(Color(0xFF04091B))
    }

    // 2. 10 Lightweight PS2 floating sparks (zero matrix allocations)
    for (i in 0 until 10) {
        val fracY = (i * 0.17f + timeSec * (0.10f + (i % 4) * 0.025f)) % 1f
        val px = w * (0.08f + ((i * 29) % 84) / 100f) + sin(timeSec * 1.2f + i) * 10f
        val py = h * (0.66f - fracY * 0.56f)
        val col = PS2_PARTICLE_COLORS[i % PS2_PARTICLE_COLORS.size]
        drawCircle(
            color = col.copy(alpha = 0.55f),
            radius = 4.2f,
            center = Offset(px, py)
        )
    }

    // 3. Single prominent animated 2D Android mascot centered above the info card
    val slot = controller.currentMascot()
    val unitR = minOf(w * 0.145f, h * 0.095f).coerceIn(28f, 82f)
    val switchAge = timeSec - controller.lastSwitchTimeSec
    val enterProgress = if (switchAge in 0f..0.40f) (switchAge / 0.40f) else 1f
    val tapAge = timeSec - controller.lastTapTriggerTimeSec
    val tapBoostNorm = if (tapAge in 0f..0.70f) (tapAge / 0.70f) else 0f

    val pose = Android2DMascotController.evaluate2DPose(
        animState = slot.animState,
        timeSec = timeSec,
        phaseOffset = slot.phaseOffset,
        enterProgress = enterProgress,
        tapBoost = tapBoostNorm
    )

    val stageCenterX = w * 0.50f + pose.offsetX * unitR
    val stageCenterY = h * 0.305f + pose.offsetY * unitR
    val accentColor = Color(slot.era.accentHex)

    // Ground shadow oval
    drawOval(
        color = accentColor.copy(alpha = 0.24f),
        topLeft = Offset(stageCenterX - unitR * 1.15f, h * 0.305f + unitR * 1.22f),
        size = Size(unitR * 2.30f, unitR * 0.36f)
    )

    // Local coordinate space around (0,0) so cached Brushes and Paths stay valid across frames!
    translate(left = stageCenterX, top = stageCenterY) {
        drawAnimated2DAndroidCentered(
            era = slot.era,
            pose = pose,
            unit = unitR,
            scratch = scratch
        )
    }

    // Burst particles on tap
    if (tapBoostNorm > 0f) {
        val burstRadius = unitR * (1.0f + tapBoostNorm * 1.55f)
        val fade = (1f - tapBoostNorm).coerceIn(0f, 1f)
        for (k in 0 until 8) {
            val ang = (k * (2f * PI.toFloat() / 8f)) + tapBoostNorm * 1.3f
            drawCircle(
                color = PS2_PARTICLE_COLORS[k % PS2_PARTICLE_COLORS.size].copy(alpha = fade * 0.85f),
                radius = unitR * 0.11f * fade,
                center = Offset(stageCenterX + cos(ang) * burstRadius, stageCenterY + sin(ang) * burstRadius)
            )
        }
    }
}

private fun DrawScope.drawAnimated2DAndroidCentered(
    era: Android2DEra,
    pose: Android2DPose,
    unit: Float,
    scratch: Android2DRenderScratch
) {
    val bodyColor = Color(era.bodyHex)
    val eyeColor = Color(era.eyeHex)
    val accentColor = Color(era.accentHex)
    val bodyBrush = scratch.brushFor(era, unit)
    val torsoPath = scratch.ensureTorsoPath(unit)

    val bodyW = unit * 1.24f
    val bodyH = unit * 1.04f
    val headR = bodyW * 0.50f
    val limbW = unit * 0.27f
    val armH = unit * 0.80f
    val legH = unit * 0.56f

    val bodyTop = -unit * 0.20f
    val headBaseY = bodyTop - unit * 0.08f
    val outlineStroke = (unit * 0.068f).coerceAtLeast(2.0f)

    rotate(degrees = pose.tiltDeg, pivot = Offset.Zero) {
        scale(scaleX = pose.scaleX, scaleY = pose.scaleY, pivot = Offset.Zero) {
            // Subtle accent aura ring
            drawCircle(
                color = accentColor.copy(alpha = 0.16f + pose.haloPulse * 0.14f),
                radius = unit * (1.36f + pose.haloPulse * 0.08f),
                center = Offset(0f, -unit * 0.04f),
                style = Stroke(width = unit * 0.06f)
            )

            // Superhero Cape for Android 8.0 Oreo
            if (era == Android2DEra.OREO_8_0) {
                val capePath = scratch.capePath
                capePath.reset()
                capePath.moveTo(-bodyW * 0.44f, bodyTop + unit * 0.06f)
                capePath.lineTo(bodyW * 0.44f, bodyTop + unit * 0.06f)
                capePath.lineTo(bodyW * 0.76f + pose.capeWave * unit * 0.12f, bodyTop + bodyH * 1.15f)
                capePath.lineTo(-bodyW * 0.76f + pose.capeWave * unit * 0.12f, bodyTop + bodyH * 1.15f)
                capePath.close()
                drawPath(capePath, OREO_CAPE_COLOR)
                drawPath(capePath, OREO_CAPE_RIM, style = Stroke(width = 2.0f))
            }

            // 1. Legs
            val legOffset = bodyW * 0.23f
            val legTop = bodyTop + bodyH - unit * 0.12f
            val legRadius = CornerRadius(limbW * 0.5f, limbW * 0.5f)
            drawRoundRect(
                brush = bodyBrush,
                topLeft = Offset(-legOffset - limbW * 0.5f, legTop - pose.leftLegLift * unit),
                size = Size(limbW, legH),
                cornerRadius = legRadius
            )
            drawRoundRect(
                brush = bodyBrush,
                topLeft = Offset(legOffset - limbW * 0.5f, legTop - pose.rightLegLift * unit),
                size = Size(limbW, legH),
                cornerRadius = legRadius
            )
            if (era == Android2DEra.LATEST_14_16) {
                drawRoundRect(
                    color = DARK_INK_COLOR,
                    topLeft = Offset(-legOffset - limbW * 0.5f, legTop - pose.leftLegLift * unit),
                    size = Size(limbW, legH),
                    cornerRadius = legRadius,
                    style = Stroke(width = outlineStroke)
                )
                drawRoundRect(
                    color = DARK_INK_COLOR,
                    topLeft = Offset(legOffset - limbW * 0.5f, legTop - pose.rightLegLift * unit),
                    size = Size(limbW, legH),
                    cornerRadius = legRadius,
                    style = Stroke(width = outlineStroke)
                )
            }

            // 2. Arms
            val shoulderY = bodyTop + limbW * 0.48f
            val leftShoulder = Offset(-bodyW * 0.5f - limbW * 0.62f, shoulderY)
            rotate(degrees = pose.leftArmDeg, pivot = leftShoulder) {
                drawRoundRect(
                    brush = bodyBrush,
                    topLeft = Offset(leftShoulder.x - limbW * 0.5f, leftShoulder.y - limbW * 0.42f),
                    size = Size(limbW, armH),
                    cornerRadius = legRadius
                )
                if (era == Android2DEra.LATEST_14_16) {
                    drawRoundRect(
                        color = DARK_INK_COLOR,
                        topLeft = Offset(leftShoulder.x - limbW * 0.5f, leftShoulder.y - limbW * 0.42f),
                        size = Size(limbW, armH),
                        cornerRadius = legRadius,
                        style = Stroke(width = outlineStroke)
                    )
                }
            }
            val rightShoulder = Offset(bodyW * 0.5f + limbW * 0.62f, shoulderY)
            rotate(degrees = pose.rightArmDeg, pivot = rightShoulder) {
                drawRoundRect(
                    brush = bodyBrush,
                    topLeft = Offset(rightShoulder.x - limbW * 0.5f, rightShoulder.y - limbW * 0.42f),
                    size = Size(limbW, armH),
                    cornerRadius = legRadius
                )
                if (era == Android2DEra.LATEST_14_16) {
                    drawRoundRect(
                        color = DARK_INK_COLOR,
                        topLeft = Offset(rightShoulder.x - limbW * 0.5f, rightShoulder.y - limbW * 0.42f),
                        size = Size(limbW, armH),
                        cornerRadius = legRadius,
                        style = Stroke(width = outlineStroke)
                    )
                }
            }

            // 3. Torso (pre-built cached Path)
            drawPath(path = torsoPath, brush = bodyBrush)
            if (era == Android2DEra.ECLAIR_2_0) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    topLeft = Offset(-bodyW * 0.38f, bodyTop + unit * 0.08f),
                    size = Size(bodyW * 0.76f, unit * 0.18f),
                    cornerRadius = CornerRadius(unit * 0.09f, unit * 0.09f)
                )
            }
            if (era == Android2DEra.LATEST_14_16) {
                drawPath(path = torsoPath, color = DARK_INK_COLOR, style = Stroke(width = outlineStroke, join = StrokeJoin.Round))
            }

            // Era-specific chest accents
            val badgeCenter = Offset(0f, bodyTop + bodyH * 0.48f)
            when (era) {
                Android2DEra.ECLAIR_2_0 -> {
                    drawCircle(color = accentColor, radius = unit * 0.14f, center = badgeCenter)
                    drawCircle(color = ECLAIR_CORE_DARK, radius = unit * 0.06f, center = badgeCenter)
                }
                Android2DEra.GINGERBREAD_2_3 -> {
                    val bowY = bodyTop + unit * 0.16f
                    val bow = scratch.bowPath
                    bow.reset()
                    bow.moveTo(0f, bowY)
                    bow.lineTo(-unit * 0.22f, bowY - unit * 0.10f)
                    bow.lineTo(-unit * 0.22f, bowY + unit * 0.10f)
                    bow.close()
                    bow.moveTo(0f, bowY)
                    bow.lineTo(unit * 0.22f, bowY - unit * 0.10f)
                    bow.lineTo(unit * 0.22f, bowY + unit * 0.10f)
                    bow.close()
                    drawPath(bow, GINGERBREAD_BOW_COLOR)
                    drawCircle(GINGERBREAD_ICING_COLOR, radius = unit * 0.055f, center = Offset(0f, bowY))
                }
                Android2DEra.ICS_4_0 -> {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.85f),
                        radius = unit * 0.20f,
                        center = badgeCenter,
                        style = Stroke(width = unit * 0.05f)
                    )
                }
                Android2DEra.KITKAT_4_4 -> {
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(-bodyW * 0.44f, bodyTop + unit * 0.03f),
                        size = Size(bodyW * 0.88f, unit * 0.17f),
                        cornerRadius = CornerRadius(unit * 0.08f, unit * 0.08f)
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(-unit * 0.14f, bodyTop + unit * 0.07f),
                        size = Size(unit * 0.28f, unit * 0.08f),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
                Android2DEra.LOLLIPOP_5_0 -> {
                    drawCircle(color = accentColor, radius = unit * 0.18f, center = badgeCenter)
                    drawCircle(color = LOLLIPOP_CORE_YELLOW, radius = unit * 0.09f, center = badgeCenter)
                }
                Android2DEra.OREO_8_0 -> {
                    drawCircle(color = OREO_SHIELD_DARK, radius = unit * 0.20f, center = badgeCenter)
                    drawCircle(color = Color.White, radius = unit * 0.10f, center = badgeCenter)
                }
                Android2DEra.MODERN_10_13 -> {
                    for (idx in GOOGLE_PALETTE_DOTS.indices) {
                        drawCircle(
                            color = GOOGLE_PALETTE_DOTS[idx],
                            radius = unit * 0.06f,
                            center = Offset((idx - 1.5f) * unit * 0.16f, badgeCenter.y)
                        )
                    }
                }
                Android2DEra.LATEST_14_16 -> {
                    drawCircle(color = DARK_INK_COLOR, radius = unit * 0.16f, center = badgeCenter)
                    drawCircle(color = accentColor, radius = unit * 0.08f, center = badgeCenter)
                }
            }

            // 4. Antennas
            val antWidth = if (era == Android2DEra.LATEST_14_16) (unit * 0.10f).coerceAtLeast(3.0f) else (unit * 0.075f).coerceAtLeast(2.2f)
            val antBaseL = Offset(-headR * 0.44f, headBaseY - headR * 0.68f)
            val antTipL = Offset(-headR * 0.72f, headBaseY - headR * 1.18f)
            val antBaseR = Offset(headR * 0.44f, headBaseY - headR * 0.68f)
            val antTipR = Offset(headR * 0.72f, headBaseY - headR * 1.18f)
            if (era == Android2DEra.LATEST_14_16) {
                drawLine(color = DARK_INK_COLOR, start = antBaseL, end = antTipL, strokeWidth = antWidth + outlineStroke * 1.2f, cap = StrokeCap.Round)
                drawLine(color = DARK_INK_COLOR, start = antBaseR, end = antTipR, strokeWidth = antWidth + outlineStroke * 1.2f, cap = StrokeCap.Round)
            }
            drawLine(color = bodyColor, start = antBaseL, end = antTipL, strokeWidth = antWidth, cap = StrokeCap.Round)
            drawLine(color = bodyColor, start = antBaseR, end = antTipR, strokeWidth = antWidth, cap = StrokeCap.Round)

            // 5. Semi-circular Dome Head
            val domeHeight = if (era == Android2DEra.MODERN_10_13 || era == Android2DEra.LATEST_14_16) headR * 1.92f else headR * 1.82f
            drawArc(
                brush = bodyBrush,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(-headR, headBaseY - domeHeight * 0.5f),
                size = Size(headR * 2f, domeHeight)
            )
            if (era == Android2DEra.ECLAIR_2_0) {
                drawArc(
                    color = Color.White.copy(alpha = 0.28f),
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(-headR * 0.80f, headBaseY - domeHeight * 0.42f),
                    size = Size(headR * 1.60f, domeHeight * 0.68f),
                    style = Stroke(width = unit * 0.08f, cap = StrokeCap.Round)
                )
            }
            if (era == Android2DEra.LATEST_14_16) {
                drawArc(
                    color = DARK_INK_COLOR,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(-headR, headBaseY - domeHeight * 0.5f),
                    size = Size(headR * 2f, domeHeight),
                    style = Stroke(width = outlineStroke, join = StrokeJoin.Round)
                )
            }

            // 6. Blinking / Winking Eyes
            val eyeSpread = if (era == Android2DEra.MODERN_10_13 || era == Android2DEra.LATEST_14_16) headR * 0.42f else headR * 0.36f
            val eyeY = headBaseY - headR * 0.36f
            val eyeR = (headR * (if (era == Android2DEra.LATEST_14_16) 0.14f else 0.115f)).coerceAtLeast(3.0f)
            val openFactor = (1f - pose.eyeBlink).coerceIn(0.08f, 1f)

            if (era == Android2DEra.ICS_4_0 && !pose.winkRight && pose.eyeBlink < 0.3f) {
                drawRoundRect(
                    color = eyeColor,
                    topLeft = Offset(-eyeSpread - eyeR, eyeY - eyeR * 0.55f),
                    size = Size((eyeSpread + eyeR) * 2f, eyeR * 1.10f),
                    cornerRadius = CornerRadius(eyeR, eyeR)
                )
            } else {
                drawOval(
                    color = eyeColor,
                    topLeft = Offset(-eyeSpread - eyeR, eyeY - eyeR * openFactor),
                    size = Size(eyeR * 2f, (eyeR * 2f * openFactor).coerceAtLeast(2.4f))
                )
                val rightOpen = if (pose.winkRight) 0.14f else openFactor
                drawOval(
                    color = eyeColor,
                    topLeft = Offset(eyeSpread - eyeR, eyeY - eyeR * rightOpen),
                    size = Size(eyeR * 2f, (eyeR * 2f * rightOpen).coerceAtLeast(2.4f))
                )
            }
        }
    }
}

/**
 * Checks whether a tap hit near the centered 2D Android mascot.
 */
fun hitTestSingle2DAndroid(
    tapPos: Offset,
    canvasSize: Size
): Boolean {
    val w = canvasSize.width
    val h = canvasSize.height
    if (w <= 1f || h <= 1f) return false
    val unitR = minOf(w * 0.145f, h * 0.095f).coerceIn(28f, 82f)
    val cx = w * 0.50f
    val cy = h * 0.305f
    return hypot(tapPos.x - cx, tapPos.y - cy) <= unitR * 2.1f
}
