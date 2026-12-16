package com.example.ui.components

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.microedition.khronos.egl.EGLConfig as LegacyEGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3 distinct Android mascot 3D archetypes rendered cleanly in OpenGL ES 2.0
 * with unique silhouettes, visors, antennas, and procedural texture atlases.
 */
enum class MascotArchetype(val labelPt: String, val accentHex: Long, val visorHex: Long) {
    CLASSIC_BOT("Android Clássico", 0xFF3DDC84L, 0xFFFFFFFFL),
    CYBER_VISOR_BOT("Cyber Studio Bot", 0xFF00E5FFL, 0xFFB8FFFFL),
    MECHA_CAPE_BOT("Mecha Mangá Bot", 0xFFFF8C00L, 0xFFFFE066L)
}

/**
 * 10 distinct predefined procedural animations for the 3D Android mascots inside the PS2 cosmic About scene.
 */
enum class MascotAnimState(val labelPt: String) {
    RUN("Correndo"),
    WALK("Caminhando"),
    IDLE_BREATHE("Flutuando"),
    WAVE_TCHAU("Dando Tchau"),
    THUMBS_UP_JOINHA("Joinha"),
    EDGE_HUG("Abraçando Borda"),
    JUMP_FLIP("Salto Mortal"),
    SPIN_DANCE("Giro PS2"),
    PEEK_CORNER("Espiando Canto"),
    SIT_SWING("Sentado Balançando")
}

data class MascotJointPose(
    val bodyOffsetX: Float = 0f,
    val bodyOffsetY: Float = 0f,
    val bodyOffsetZ: Float = 0f,
    val bodyYawDeg: Float = 0f,
    val bodyPitchDeg: Float = 0f,
    val bodyRollDeg: Float = 0f,
    val headYawDeg: Float = 0f,
    val headPitchDeg: Float = 0f,
    val leftArmPitchDeg: Float = 0f,
    val leftArmRollDeg: Float = 0f,
    val rightArmPitchDeg: Float = 0f,
    val rightArmRollDeg: Float = 0f,
    val rightForearmRaiseDeg: Float = 0f,
    val thumbsUpRaised: Float = 0f,
    val leftLegPitchDeg: Float = 0f,
    val rightLegPitchDeg: Float = 0f,
    val scaleMultiplier: Float = 1f
)

data class MascotStageSlot(
    val slotIndex: Int,
    val archetype: MascotArchetype,
    val animState: MascotAnimState,
    val baseX: Float,
    val baseY: Float,
    val baseZ: Float,
    val phaseOffset: Float
)

/**
 * Automatic & interactive choreography controller for the 3 3D Android mascots.
 * Immediately cycles smoothly through predefined choreography across all 10 animations
 * (Tchau, Joinha, Abraçar Borda, Salto, Corrida, Espiar, etc.) automatically without manual buttons.
 */
class AndroidMascot3DController(
    private val createdAtMs: Long = System.currentTimeMillis()
) {

    private var slots: List<MascotStageSlot> = listOf(
        MascotStageSlot(0, MascotArchetype.CLASSIC_BOT, MascotAnimState.WAVE_TCHAU, -0.86f, 0.10f, 0.10f, 0.0f),
        MascotStageSlot(1, MascotArchetype.CYBER_VISOR_BOT, MascotAnimState.THUMBS_UP_JOINHA, 0.0f, 0.16f, 0.42f, 1.7f),
        MascotStageSlot(2, MascotArchetype.MECHA_CAPE_BOT, MascotAnimState.SPIN_DANCE, 0.86f, 0.10f, 0.10f, 3.4f)
    )

    @Volatile
    var foregroundSlotIndex: Int = 1
        private set

    @Volatile
    var lastInteractionMs: Long = createdAtMs
        private set

    private var lastAutoCycleBucket: Int = -1

    fun currentSlots(): List<MascotStageSlot> = slots

    fun currentForegroundArchetype(): MascotArchetype =
        slots.getOrNull(foregroundSlotIndex)?.archetype ?: MascotArchetype.CLASSIC_BOT

    fun currentForegroundAnimation(): MascotAnimState =
        slots.getOrNull(foregroundSlotIndex)?.animState ?: MascotAnimState.IDLE_BREATHE

    fun notifyUserInteraction(nowMs: Long = System.currentTimeMillis()) {
        lastInteractionMs = nowMs
    }

    fun triggerForegroundAnimation(anim: MascotAnimState, nowMs: Long = System.currentTimeMillis()) {
        lastInteractionMs = nowMs
        slots = slots.map { slot ->
            if (slot.slotIndex == foregroundSlotIndex) slot.copy(animState = anim) else slot
        }
    }

    fun cycleMascotOnTap(nowMs: Long = System.currentTimeMillis()) {
        lastInteractionMs = nowMs
        foregroundSlotIndex = (foregroundSlotIndex + 1) % slots.size
        val tapReactions = listOf(
            MascotAnimState.WAVE_TCHAU,
            MascotAnimState.THUMBS_UP_JOINHA,
            MascotAnimState.JUMP_FLIP,
            MascotAnimState.EDGE_HUG,
            MascotAnimState.SPIN_DANCE
        )
        val nextBucket = (lastAutoCycleBucket + 1).coerceAtLeast(0)
        lastAutoCycleBucket = nextBucket
        val chosen = tapReactions[nextBucket % tapReactions.size]
        slots = slots.map { slot ->
            if (slot.slotIndex == foregroundSlotIndex) {
                val allArch = MascotArchetype.entries
                val nextArch = allArch[(slot.archetype.ordinal + 1) % allArch.size]
                slot.copy(archetype = nextArch, animState = chosen)
            } else slot
        }
    }

    /**
     * Runs continuous automatic predefined choreography across all 10 animations,
     * spotlighting friendly gestures (Tchau, Joinha, Abraçar Borda, Espiar Canto) automatically.
     */
    fun tickIdleBehavior(nowMs: Long = System.currentTimeMillis()) {
        val elapsedSinceTouch = (nowMs - lastInteractionMs).coerceAtLeast(0L)
        if (elapsedSinceTouch < 800L) return
        val cycleBucket = ((elapsedSinceTouch - 800L) / 2800L).toInt()
        if (cycleBucket != lastAutoCycleBucket) {
            lastAutoCycleBucket = cycleBucket
            val spotlightSchedule = listOf(
                MascotAnimState.WAVE_TCHAU,
                MascotAnimState.THUMBS_UP_JOINHA,
                MascotAnimState.EDGE_HUG,
                MascotAnimState.JUMP_FLIP,
                MascotAnimState.PEEK_CORNER,
                MascotAnimState.SPIN_DANCE
            )
            foregroundSlotIndex = cycleBucket % slots.size
            val fgAnim = spotlightSchedule[cycleBucket % spotlightSchedule.size]
            val bgSchedule = listOf(
                MascotAnimState.WALK,
                MascotAnimState.RUN,
                MascotAnimState.SIT_SWING,
                MascotAnimState.IDLE_BREATHE
            )
            slots = slots.map { slot ->
                if (slot.slotIndex == foregroundSlotIndex) {
                    slot.copy(animState = fgAnim)
                } else {
                    slot.copy(animState = bgSchedule[(slot.slotIndex + cycleBucket) % bgSchedule.size])
                }
            }
        }
    }

    companion object {
        fun evaluateJointPose(
            animState: MascotAnimState,
            timeSec: Float,
            isForeground: Boolean = false
        ): MascotJointPose {
            val t = timeSec
            val fgZ = if (isForeground) 0.48f else 0f
            val fgScale = if (isForeground) 1.14f else 0.94f
            return when (animState) {
                MascotAnimState.RUN -> {
                    val s = sin(t * 9.2f)
                    val c = cos(t * 9.2f)
                    MascotJointPose(
                        bodyOffsetY = abs(s) * 0.18f,
                        bodyOffsetZ = fgZ,
                        bodyPitchDeg = 16f,
                        bodyYawDeg = c * 12f,
                        headPitchDeg = -8f,
                        leftArmPitchDeg = -s * 68f,
                        rightArmPitchDeg = s * 68f,
                        leftLegPitchDeg = s * 62f,
                        rightLegPitchDeg = -s * 62f,
                        scaleMultiplier = fgScale
                    )
                }
                MascotAnimState.WALK -> {
                    val s = sin(t * 4.8f)
                    MascotJointPose(
                        bodyOffsetX = sin(t * 1.1f) * 0.24f,
                        bodyOffsetY = abs(s) * 0.07f,
                        bodyOffsetZ = fgZ,
                        bodyYawDeg = cos(t * 1.1f) * 22f,
                        leftArmPitchDeg = -s * 36f,
                        rightArmPitchDeg = s * 36f,
                        leftLegPitchDeg = s * 36f,
                        rightLegPitchDeg = -s * 36f,
                        scaleMultiplier = fgScale
                    )
                }
                MascotAnimState.IDLE_BREATHE -> {
                    val b = sin(t * 2.2f)
                    MascotJointPose(
                        bodyOffsetY = b * 0.07f,
                        bodyOffsetZ = fgZ,
                        headYawDeg = sin(t * 0.9f) * 16f,
                        leftArmRollDeg = -10f - b * 5f,
                        rightArmRollDeg = 10f + b * 5f,
                        scaleMultiplier = fgScale
                    )
                }
                MascotAnimState.WAVE_TCHAU -> {
                    val wave = sin(t * 9.0f)
                    MascotJointPose(
                        bodyOffsetY = 0.08f + abs(sin(t * 3.0f)) * 0.06f,
                        bodyOffsetZ = fgZ + 0.16f,
                        bodyYawDeg = -10f,
                        headYawDeg = 10f,
                        headPitchDeg = -6f,
                        leftArmRollDeg = -16f,
                        rightArmPitchDeg = -142f,
                        rightArmRollDeg = 30f + wave * 26f,
                        rightForearmRaiseDeg = wave * 20f,
                        scaleMultiplier = fgScale * 1.05f
                    )
                }
                MascotAnimState.THUMBS_UP_JOINHA -> {
                    val pulse = sin(t * 4.5f)
                    MascotJointPose(
                        bodyOffsetY = 0.06f,
                        bodyOffsetZ = fgZ + 0.20f,
                        bodyYawDeg = -14f,
                        headYawDeg = 12f,
                        leftArmRollDeg = -18f,
                        rightArmPitchDeg = -96f + pulse * 6f,
                        rightArmRollDeg = 20f,
                        thumbsUpRaised = 1f,
                        scaleMultiplier = fgScale * 1.06f
                    )
                }
                MascotAnimState.EDGE_HUG -> {
                    val sway = sin(t * 3.4f)
                    MascotJointPose(
                        bodyOffsetX = 0.56f,
                        bodyOffsetY = -0.14f + abs(sway) * 0.06f,
                        bodyOffsetZ = fgZ + 0.35f,
                        bodyYawDeg = -28f,
                        bodyRollDeg = -10f + sway * 4f,
                        headYawDeg = 18f,
                        leftArmPitchDeg = -75f,
                        leftArmRollDeg = 35f,
                        rightArmPitchDeg = -85f,
                        rightArmRollDeg = -25f,
                        scaleMultiplier = fgScale * 1.08f
                    )
                }
                MascotAnimState.JUMP_FLIP -> {
                    val phase = (t * 1.15f) % 1f
                    val arc = 4f * phase * (1f - phase)
                    MascotJointPose(
                        bodyOffsetY = arc * 0.85f,
                        bodyOffsetZ = fgZ,
                        bodyPitchDeg = phase * 360f,
                        leftArmPitchDeg = -130f * arc,
                        rightArmPitchDeg = -130f * arc,
                        leftLegPitchDeg = 45f * arc,
                        rightLegPitchDeg = 45f * arc,
                        scaleMultiplier = fgScale
                    )
                }
                MascotAnimState.SPIN_DANCE -> {
                    MascotJointPose(
                        bodyOffsetY = sin(t * 5.0f) * 0.12f,
                        bodyOffsetZ = fgZ,
                        bodyYawDeg = (t * 135f) % 360f,
                        leftArmPitchDeg = -70f,
                        leftArmRollDeg = -45f,
                        rightArmPitchDeg = -70f,
                        rightArmRollDeg = 45f,
                        leftLegPitchDeg = sin(t * 5.0f) * 20f,
                        rightLegPitchDeg = -sin(t * 5.0f) * 20f,
                        scaleMultiplier = fgScale
                    )
                }
                MascotAnimState.PEEK_CORNER -> {
                    val peek = (0.5f + 0.5f * sin(t * 2.1f))
                    MascotJointPose(
                        bodyOffsetX = -0.62f + peek * 0.32f,
                        bodyOffsetY = -0.10f,
                        bodyOffsetZ = fgZ + 0.32f,
                        bodyYawDeg = 34f,
                        bodyRollDeg = 12f,
                        headYawDeg = -22f,
                        rightArmPitchDeg = -110f,
                        scaleMultiplier = fgScale * 1.05f
                    )
                }
                MascotAnimState.SIT_SWING -> {
                    val swing = sin(t * 4.0f)
                    MascotJointPose(
                        bodyOffsetY = -0.18f + cos(t * 2.0f) * 0.04f,
                        bodyOffsetZ = fgZ,
                        bodyPitchDeg = -8f,
                        leftLegPitchDeg = -75f + swing * 24f,
                        rightLegPitchDeg = -75f - swing * 24f,
                        leftArmPitchDeg = 22f,
                        rightArmPitchDeg = 22f,
                        headYawDeg = sin(t * 1.5f) * 18f,
                        scaleMultiplier = fgScale
                    )
                }
            }
        }
    }
}

/**
 * Offscreen OpenGL ES 2.0 (EGL14 Pbuffer + FBO -> Bitmap) engine for the PS2 About stage.
 * Renders directly to double-buffered Bitmaps so Compose Image displays genuine hardware 3D
 * across all Android GPUs, Dialogs, and streaming emulators without SurfaceView/TextureView Z-order issues.
 */
class Ps2AboutGlPbufferRunner(
    private val controller: AndroidMascot3DController,
    savedBlocksCount: Int = 24
) {
    private val renderer = Ps2AboutGlRenderer(controller, savedBlocksCount)
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val targetWidth = AtomicInteger(384)
    private val targetHeight = AtomicInteger(680)
    private val sizeDirty = AtomicBoolean(true)
    private var renderThread: Thread? = null

    fun setViewportSize(widthPx: Int, heightPx: Int) {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val maxDim = 480f
        val scale = (maxDim / maxOf(w, h).toFloat()).coerceAtMost(0.55f)
        val rw = (w * scale).toInt().coerceIn(220, 480) and 0xFFFE
        val rh = (h * scale).toInt().coerceIn(220, 480) and 0xFFFE
        if (targetWidth.getAndSet(rw) != rw || targetHeight.getAndSet(rh) != rh) {
            sizeDirty.set(true)
        }
    }

    fun onResumeView() {
        paused.set(false)
    }

    fun onPauseView() {
        paused.set(true)
    }

    fun start(onFrameBitmap: (android.graphics.Bitmap) -> Unit, onUnavailable: () -> Unit) {
        if (running.getAndSet(true)) return
        val t = Thread({
            var display: EGLDisplay? = null
            var eglCtx: EGLContext? = null
            var eglSurf: EGLSurface? = null
            var fbo = 0
            var colorTex = 0
            var depthRb = 0
            var fboW = 0
            var fboH = 0
            var readBuf: ByteBuffer? = null
            var bmpA: android.graphics.Bitmap? = null
            var bmpB: android.graphics.Bitmap? = null
            var toggle = false

            fun destroyFbo() {
                if (fbo != 0) {
                    GLES20.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
                    fbo = 0
                }
                if (colorTex != 0) {
                    GLES20.glDeleteTextures(1, intArrayOf(colorTex), 0)
                    colorTex = 0
                }
                if (depthRb != 0) {
                    GLES20.glDeleteRenderbuffers(1, intArrayOf(depthRb), 0)
                    depthRb = 0
                }
            }

            fun ensureFbo(w: Int, h: Int): Boolean {
                if (fbo != 0 && fboW == w && fboH == h) return true
                destroyFbo()
                val fbos = IntArray(1)
                val texs = IntArray(1)
                val rbs = IntArray(1)
                GLES20.glGenFramebuffers(1, fbos, 0)
                GLES20.glGenTextures(1, texs, 0)
                GLES20.glGenRenderbuffers(1, rbs, 0)
                fbo = fbos[0]; colorTex = texs[0]; depthRb = rbs[0]

                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, colorTex)
                GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

                GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depthRb)
                GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, colorTex, 0)
                GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, depthRb)
                val ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
                if (!ok) {
                    destroyFbo()
                    return false
                }
                fboW = w; fboH = h
                val bytes = w * h * 4
                readBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
                bmpA = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                bmpB = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                renderer.onSurfaceChanged(null, w, h)
                return true
            }

            try {
                display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (display == null || display == EGL14.EGL_NO_DISPLAY) {
                    onUnavailable(); return@Thread
                }
                val vers = IntArray(2)
                if (!EGL14.eglInitialize(display, vers, 0, vers, 1)) {
                    onUnavailable(); return@Thread
                }
                val cfgAttribs = intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, 16,
                    EGL14.EGL_NONE
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numCfg = IntArray(1)
                if (!EGL14.eglChooseConfig(display, cfgAttribs, 0, configs, 0, 1, numCfg, 0) ||
                    numCfg[0] <= 0 || configs[0] == null
                ) {
                    onUnavailable(); return@Thread
                }
                eglCtx = EGL14.eglCreateContext(
                    display, configs[0], EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
                )
                if (eglCtx == null || eglCtx == EGL14.EGL_NO_CONTEXT) {
                    onUnavailable(); return@Thread
                }
                eglSurf = EGL14.eglCreatePbufferSurface(
                    display, configs[0],
                    intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
                )
                if (eglSurf == null || eglSurf == EGL14.EGL_NO_SURFACE) {
                    onUnavailable(); return@Thread
                }
                if (!EGL14.eglMakeCurrent(display, eglSurf, eglSurf, eglCtx)) {
                    onUnavailable(); return@Thread
                }

                renderer.onSurfaceCreated(null, null)
                if (!renderer.hasValidShaders()) {
                    onUnavailable(); return@Thread
                }

                while (running.get()) {
                    if (paused.get()) {
                        Thread.sleep(45L)
                        continue
                    }
                    val rw = targetWidth.get().coerceAtLeast(64)
                    val rh = targetHeight.get().coerceAtLeast(64)
                    if (sizeDirty.compareAndSet(true, false) || fbo == 0 || fboW != rw || fboH != rh) {
                        if (!ensureFbo(rw, rh)) {
                            onUnavailable(); return@Thread
                        }
                    }

                    val frameStart = System.nanoTime()
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
                    renderer.onDrawFrame(null)
                    val buf = readBuf ?: continue
                    buf.position(0)
                    GLES20.glPixelStorei(GLES20.GL_PACK_ALIGNMENT, 1)
                    GLES20.glReadPixels(0, 0, fboW, fboH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
                    buf.position(0)
                    val targetBmp = if (toggle) bmpA else bmpB
                    toggle = !toggle
                    if (targetBmp != null && !targetBmp.isRecycled) {
                        targetBmp.copyPixelsFromBuffer(buf)
                        onFrameBitmap(targetBmp)
                    }

                    val elapsedMs = (System.nanoTime() - frameStart) / 1_000_000L
                    val sleepMs = (24L - elapsedMs).coerceIn(4L, 24L)
                    Thread.sleep(sleepMs)
                }
            } catch (_: Throwable) {
                onUnavailable()
            } finally {
                runCatching { destroyFbo() }
                runCatching { renderer.releaseResources() }
                runCatching {
                    if (display != null && display != EGL14.EGL_NO_DISPLAY) {
                        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                        if (eglSurf != null && eglSurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurf)
                        if (eglCtx != null && eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglCtx)
                        EGL14.eglTerminate(display)
                    }
                }
            }
        }, "KodanimaPs2AboutGL")
        t.isDaemon = true
        renderThread = t
        t.start()
    }

    fun stop() {
        running.set(false)
        val t = renderThread
        renderThread = null
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(350L) }
        }
    }
}

/**
 * Pure OpenGL ES 2.0 renderer (100% valid GLSL ES 1.00) producing:
 * - Animated full-screen PS2 cosmic nebula & swirling fog backdrop
 * - Orderly 4x6 PS2 Memory Card Browser grid of floating crystal save blocks + glowing cores
 * - Volumetric drifting 3D mist/neblina planes + rising glowing green code shards
 * - 3 distinct curved/cylindrical 3D Android mascots with automatic predefined animations
 */
class Ps2AboutGlRenderer(
    private val controller: AndroidMascot3DController,
    private val savedBlocksCount: Int = 24
) : GLSurfaceView.Renderer {

    private var skyProgram = 0
    private var skyTimeLoc = 0
    private var skyPosLoc = 0

    private var sceneProgram = 0
    private var aPosition = 0
    private var aNormal = 0
    private var aTexCoord = 0
    private var uMvpMatrix = 0
    private var uModelMatrix = 0
    private var uColor = 0
    private var uAlpha = 0
    private var uUseTexture = 0
    private var uIsUnlit = 0
    private var uTexture = 0

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val scratchMatrix = FloatArray(16)
    private val partLocalMatrix = FloatArray(16)
    private val mascotRootMatrix = FloatArray(16)
    private val headRootMatrix = FloatArray(16)

    private var startTimeMs = System.currentTimeMillis()
    private val archetypeTextures = IntArray(MascotArchetype.entries.size)
    private var fogTextureId = 0

    private var fullscreenQuadBuf: FloatBuffer? = null
    private lateinit var boxMesh: GlMesh
    private lateinit var cylinderMesh: GlMesh
    private lateinit var domeMesh: GlMesh
    private lateinit var sphereMesh: GlMesh
    private lateinit var quadMesh: GlMesh

    private data class CrystalBlock(
        val x: Float,
        val y: Float,
        val z: Float,
        val w: Float,
        val h: Float,
        val d: Float,
        val rotSpeed: Float,
        val phase: Float,
        val r: Float,
        val g: Float,
        val b: Float
    )

    private data class CodeParticle(
        val x: Float,
        val y: Float,
        val z: Float,
        val speedY: Float,
        val size: Float,
        val driftPhase: Float
    )

    private data class FogMistLayer(
        val baseX: Float,
        val baseY: Float,
        val z: Float,
        val scaleX: Float,
        val scaleY: Float,
        val speedX: Float,
        val phase: Float,
        val alpha: Float
    )

    private val crystalBlocks = buildList {
        val activeSaveCount = savedBlocksCount.coerceIn(12, 24)
        val cols = 6
        val rows = 4
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                val x = (c - (cols - 1) * 0.5f) * 0.88f
                val z = -2.2f - r * 1.15f
                val height = 0.65f + ((idx * 37) % 5) * 0.38f + r * 0.28f
                val y = -0.35f + height * 0.45f
                val isSaveHighlighted = idx < activeSaveCount
                add(
                    CrystalBlock(
                        x = x,
                        y = y,
                        z = z,
                        w = 0.42f,
                        h = height,
                        d = 0.42f,
                        rotSpeed = if ((idx % 2) == 0) 14f else -14f,
                        phase = r * 0.65f + c * 0.42f,
                        r = if (isSaveHighlighted) 0.16f else 0.12f,
                        g = if (isSaveHighlighted) 0.68f else 0.45f,
                        b = 0.98f
                    )
                )
            }
        }
    }

    private val codeParticles = List(38) { idx ->
        val fx = (((idx * 73) % 100) / 100f - 0.5f) * 5.6f
        val fy = (((idx * 37) % 100) / 100f - 0.5f) * 4.0f
        val fz = -0.3f - ((idx * 19) % 42) / 10f
        CodeParticle(
            x = fx,
            y = fy,
            z = fz,
            speedY = 0.34f + ((idx * 11) % 7) * 0.08f,
            size = 0.045f + ((idx * 5) % 4) * 0.015f,
            driftPhase = idx * 0.6f
        )
    }

    private val fogLayers = listOf(
        FogMistLayer(-0.6f, -0.45f, -0.7f, 4.4f, 1.45f, 0.22f, 0.0f, 0.26f),
        FogMistLayer(0.7f, -0.30f, -1.6f, 5.2f, 1.85f, -0.18f, 1.5f, 0.30f),
        FogMistLayer(-0.2f, 0.10f, -2.7f, 6.4f, 2.20f, 0.14f, 2.9f, 0.28f),
        FogMistLayer(0.3f, 0.35f, -3.9f, 7.6f, 2.60f, -0.12f, 4.1f, 0.24f),
        FogMistLayer(0.0f, -0.58f, 0.4f, 4.8f, 1.15f, 0.16f, 0.8f, 0.22f)
    )

    fun hasValidShaders(): Boolean = skyProgram != 0 && sceneProgram != 0

    override fun onSurfaceCreated(gl: GL10?, config: LegacyEGLConfig?) {
        startTimeMs = System.currentTimeMillis()
        GLES20.glClearColor(0.02f, 0.04f, 0.12f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        skyProgram = buildProgram(SKY_VERTEX_SHADER, SKY_FRAGMENT_SHADER)
        skyPosLoc = GLES20.glGetAttribLocation(skyProgram, "aPos")
        skyTimeLoc = GLES20.glGetUniformLocation(skyProgram, "uTime")

        sceneProgram = buildProgram(SCENE_VERTEX_SHADER, SCENE_FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(sceneProgram, "aPosition")
        aNormal = GLES20.glGetAttribLocation(sceneProgram, "aNormal")
        aTexCoord = GLES20.glGetAttribLocation(sceneProgram, "aTexCoord")
        uMvpMatrix = GLES20.glGetUniformLocation(sceneProgram, "uMvpMatrix")
        uModelMatrix = GLES20.glGetUniformLocation(sceneProgram, "uModelMatrix")
        uColor = GLES20.glGetUniformLocation(sceneProgram, "uColor")
        uAlpha = GLES20.glGetUniformLocation(sceneProgram, "uAlpha")
        uUseTexture = GLES20.glGetUniformLocation(sceneProgram, "uUseTexture")
        uIsUnlit = GLES20.glGetUniformLocation(sceneProgram, "uIsUnlit")
        uTexture = GLES20.glGetUniformLocation(sceneProgram, "uTexture")

        val quadVerts = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, -1f,
            1f, 1f,
            -1f, 1f
        )
        fullscreenQuadBuf = ByteBuffer.allocateDirect(quadVerts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(quadVerts).position(0) }

        boxMesh = createUnitBoxMesh()
        cylinderMesh = createCylinderMesh(slices = 18)
        domeMesh = createDomeMesh(stacks = 12, slices = 18)
        sphereMesh = createSphereMesh(stacks = 10, slices = 14)
        quadMesh = createTexturedQuadMesh()

        generateArchetypeTextures()
        fogTextureId = generateSoftFogTexture()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val w = width.coerceAtLeast(1)
        val h = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, w, h)
        val ratio = w.toFloat() / h.toFloat()
        val fovY = if (ratio < 0.9f) 58f else 46f
        Matrix.perspectiveM(projMatrix, 0, fovY, ratio, 0.3f, 28f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowMs = System.currentTimeMillis()
        val timeSec = ((nowMs - startTimeMs) / 1000.0).toFloat()
        controller.tickIdleBehavior(nowMs)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // 0. Full-screen animated PS2 cosmic nebula & swirling fog horizon backdrop
        drawSkyBackdrop(timeSec)

        if (sceneProgram == 0) return
        GLES20.glUseProgram(sceneProgram)

        // Drift PS2 camera so 3D Androids + 4x6 PS2 save-file towers sit clearly above the bottom info card
        val camX = sin(timeSec * 0.38f) * 0.26f
        val camY = 0.68f + cos(timeSec * 0.28f) * 0.10f
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, 3.65f, 0f, -0.16f, -1.2f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Dark luminous PS2 floor disc/pedestal beneath the mascots
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, -0.58f, -0.35f)
        Matrix.scaleM(modelMatrix, 0, 4.6f, 0.06f, 3.6f)
        drawMesh(cylinderMesh, 0.08f, 0.16f, 0.38f, 0.85f, texId = 0, unlit = false)

        // 2. Opaque 3D Android Mascots (smooth curved cylinder + dome meshes)
        val fgIdx = controller.foregroundSlotIndex
        for (slot in controller.currentSlots()) {
            drawMascot(slot, timeSec, isForeground = slot.slotIndex == fgIdx)
        }

        // 3. Translucent PS2 Crystal Monoliths + Swirling 3D Fog Mist Planes + Glowing Green Code Particles
        GLES20.glDepthMask(false)

        for (block in crystalBlocks) {
            val bobY = block.y + sin(timeSec * 0.85f + block.phase) * 0.18f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, block.x, bobY, block.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * block.rotSpeed + block.phase * 40f, 0f, 1f, 0.14f)
            Matrix.scaleM(modelMatrix, 0, block.w, block.h, block.d)
            drawMesh(boxMesh, block.r, block.g, block.b, 0.34f, texId = 0, unlit = false)
            // Inner glowing crystal core
            Matrix.scaleM(modelMatrix, 0, 0.45f, 0.88f, 0.45f)
            drawMesh(boxMesh, block.r + 0.25f, block.g + 0.25f, 1.0f, 0.26f, texId = 0, unlit = true)
        }

        for (p in codeParticles) {
            val cy = (((p.y + timeSec * p.speedY + 2.0f) % 4.0f) - 1.6f)
            val cx = p.x + sin(timeSec * 1.15f + p.driftPhase) * 0.18f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cx, cy, p.z)
            Matrix.rotateM(modelMatrix, 0, timeSec * 52f + p.driftPhase * 30f, 0.2f, 1f, 0.15f)
            Matrix.scaleM(modelMatrix, 0, p.size, p.size * 2.2f, p.size)
            drawMesh(boxMesh, 0.22f, 1.00f, 0.56f, 0.82f, texId = 0, unlit = true)
        }

        // Swirling translucent 3D Fog/Neblina mist sheets drifting smoothly across depth
        for (fog in fogLayers) {
            val fx = fog.baseX + sin(timeSec * fog.speedX + fog.phase) * 0.75f
            val fy = fog.baseY + cos(timeSec * 0.35f + fog.phase) * 0.10f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, fx, fy, fog.z)
            Matrix.scaleM(modelMatrix, 0, fog.scaleX, fog.scaleY, 1f)
            drawMesh(quadMesh, 0.28f, 0.62f, 1.00f, fog.alpha, texId = fogTextureId, unlit = true)
        }

        GLES20.glDepthMask(true)
    }

    private fun drawSkyBackdrop(timeSec: Float) {
        val quad = fullscreenQuadBuf ?: return
        if (skyProgram == 0 || skyPosLoc < 0) return
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(skyProgram)
        GLES20.glUniform1f(skyTimeLoc, timeSec)
        quad.position(0)
        GLES20.glEnableVertexAttribArray(skyPosLoc)
        GLES20.glVertexAttribPointer(skyPosLoc, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(skyPosLoc)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawMascot(slot: MascotStageSlot, timeSec: Float, isForeground: Boolean) {
        val pose = AndroidMascot3DController.evaluateJointPose(
            animState = slot.animState,
            timeSec = timeSec + slot.phaseOffset,
            isForeground = isForeground
        )
        val arch = slot.archetype
        val texId = archetypeTextures[arch.ordinal]
        val (ar, ag, ab) = rgbFromHex(arch.accentHex)
        val (vr, vg, vb) = rgbFromHex(arch.visorHex)

        Matrix.setIdentityM(mascotRootMatrix, 0)
        Matrix.translateM(
            mascotRootMatrix, 0,
            slot.baseX + pose.bodyOffsetX,
            slot.baseY + pose.bodyOffsetY,
            slot.baseZ + pose.bodyOffsetZ
        )
        Matrix.rotateM(mascotRootMatrix, 0, pose.bodyYawDeg, 0f, 1f, 0f)
        Matrix.rotateM(mascotRootMatrix, 0, pose.bodyPitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(mascotRootMatrix, 0, pose.bodyRollDeg, 0f, 0f, 1f)
        Matrix.scaleM(mascotRootMatrix, 0, pose.scaleMultiplier, pose.scaleMultiplier, pose.scaleMultiplier)

        // Smooth cylindrical Android torso
        drawPart(mascotRootMatrix, 0f, 0.02f, 0f, 0f, 0f, 0f, 0.56f, 0.54f, 0.52f, ar, ag, ab, cylinderMesh, texId, unlit = false)

        // Archetype armor/cape details
        if (arch == MascotArchetype.MECHA_CAPE_BOT) {
            drawPart(mascotRootMatrix, 0f, -0.02f, -0.26f, 14f, 0f, 0f, 0.62f, 0.68f, 0.06f, 0.94f, 0.22f, 0.16f, boxMesh, 0, unlit = false)
        } else if (arch == MascotArchetype.CYBER_VISOR_BOT) {
            drawPart(mascotRootMatrix, 0f, 0.08f, 0.25f, 0f, 0f, 0f, 0.18f, 0.18f, 0.08f, vr, vg, vb, sphereMesh, 0, unlit = true)
        }

        // Articulated Head Dome + Glowing Eyes/Visor + Twin Antennas
        Matrix.setIdentityM(scratchMatrix, 0)
        Matrix.translateM(scratchMatrix, 0, 0f, 0.31f, 0f)
        Matrix.rotateM(scratchMatrix, 0, pose.headYawDeg, 0f, 1f, 0f)
        Matrix.rotateM(scratchMatrix, 0, pose.headPitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(headRootMatrix, 0, mascotRootMatrix, 0, scratchMatrix, 0)

        drawPart(headRootMatrix, 0f, 0.0f, 0f, 0f, 0f, 0f, 0.56f, 0.50f, 0.54f, ar, ag, ab, domeMesh, texId, unlit = false)
        if (arch == MascotArchetype.CYBER_VISOR_BOT) {
            drawPart(headRootMatrix, 0f, 0.12f, 0.23f, 0f, 0f, 0f, 0.42f, 0.10f, 0.08f, vr, vg, vb, boxMesh, 0, unlit = true)
        } else {
            drawPart(headRootMatrix, -0.11f, 0.13f, 0.23f, 0f, 0f, 0f, 0.075f, 0.075f, 0.075f, vr, vg, vb, sphereMesh, 0, unlit = true)
            drawPart(headRootMatrix, 0.11f, 0.13f, 0.23f, 0f, 0f, 0f, 0.075f, 0.075f, 0.075f, vr, vg, vb, sphereMesh, 0, unlit = true)
        }
        val antH = if (arch == MascotArchetype.MECHA_CAPE_BOT) 0.24f else 0.18f
        drawPart(headRootMatrix, -0.15f, 0.27f, 0f, 0f, 0f, 24f, 0.04f, antH, 0.04f, ar, ag, ab, cylinderMesh, 0, unlit = false)
        drawPart(headRootMatrix, 0.15f, 0.27f, 0f, 0f, 0f, -24f, 0.04f, antH, 0.04f, ar, ag, ab, cylinderMesh, 0, unlit = false)

        // Smooth cylindrical Arms + rounded Hands
        drawPart(
            mascotRootMatrix, -0.36f, 0.04f, 0f,
            pose.leftArmPitchDeg, 0f, pose.leftArmRollDeg,
            0.14f, 0.42f, 0.14f, ar, ag, ab, cylinderMesh, texId, unlit = false
        )
        drawPart(
            mascotRootMatrix, 0.36f, 0.04f, 0f,
            pose.rightArmPitchDeg, 0f, pose.rightArmRollDeg + pose.rightForearmRaiseDeg * 0.4f,
            0.14f, 0.42f, 0.14f, ar, ag, ab, cylinderMesh, texId, unlit = false
        )
        if (pose.thumbsUpRaised > 0.5f) {
            drawPart(
                mascotRootMatrix, 0.44f, 0.30f, 0.26f,
                0f, 0f, 0f,
                0.08f, 0.16f, 0.08f, vr, vg, vb, cylinderMesh, 0, unlit = true
            )
        }

        // Smooth cylindrical Legs
        drawPart(
            mascotRootMatrix, -0.14f, -0.36f, 0f,
            pose.leftLegPitchDeg, 0f, 0f,
            0.15f, 0.34f, 0.15f, ar * 0.92f, ag * 0.92f, ab * 0.92f, cylinderMesh, texId, unlit = false
        )
        drawPart(
            mascotRootMatrix, 0.14f, -0.36f, 0f,
            pose.rightLegPitchDeg, 0f, 0f,
            0.15f, 0.34f, 0.15f, ar * 0.92f, ag * 0.92f, ab * 0.92f, cylinderMesh, texId, unlit = false
        )
    }

    private fun drawPart(
        parentMat: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
        rxDeg: Float,
        ryDeg: Float,
        rzDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        r: Float,
        g: Float,
        b: Float,
        mesh: GlMesh,
        texId: Int,
        unlit: Boolean
    ) {
        Matrix.setIdentityM(partLocalMatrix, 0)
        Matrix.translateM(partLocalMatrix, 0, tx, ty, tz)
        if (rxDeg != 0f) Matrix.rotateM(partLocalMatrix, 0, rxDeg, 1f, 0f, 0f)
        if (ryDeg != 0f) Matrix.rotateM(partLocalMatrix, 0, ryDeg, 0f, 1f, 0f)
        if (rzDeg != 0f) Matrix.rotateM(partLocalMatrix, 0, rzDeg, 0f, 0f, 1f)
        Matrix.scaleM(partLocalMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(modelMatrix, 0, parentMat, 0, partLocalMatrix, 0)
        drawMesh(mesh, r, g, b, 1f, texId, unlit)
    }

    private fun drawMesh(mesh: GlMesh, r: Float, g: Float, b: Float, alpha: Float, texId: Int, unlit: Boolean) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniform3f(uColor, r, g, b)
        GLES20.glUniform1f(uAlpha, alpha)
        GLES20.glUniform1f(uIsUnlit, if (unlit) 1f else 0f)

        if (texId != 0) {
            GLES20.glUniform1f(uUseTexture, 1f)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniform1i(uTexture, 0)
        } else {
            GLES20.glUniform1f(uUseTexture, 0f)
        }

        if (aPosition >= 0) {
            mesh.vertices.position(0)
            GLES20.glEnableVertexAttribArray(aPosition)
            GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, 8 * 4, mesh.vertices)
        }
        if (aNormal >= 0) {
            mesh.vertices.position(3)
            GLES20.glEnableVertexAttribArray(aNormal)
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 8 * 4, mesh.vertices)
        }
        if (aTexCoord >= 0) {
            mesh.vertices.position(6)
            GLES20.glEnableVertexAttribArray(aTexCoord)
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 8 * 4, mesh.vertices)
        }

        mesh.indices.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.indexCount, GLES20.GL_UNSIGNED_SHORT, mesh.indices)

        if (aPosition >= 0) GLES20.glDisableVertexAttribArray(aPosition)
        if (aNormal >= 0) GLES20.glDisableVertexAttribArray(aNormal)
        if (aTexCoord >= 0) GLES20.glDisableVertexAttribArray(aTexCoord)
    }

    private fun generateArchetypeTextures() {
        GLES20.glGenTextures(archetypeTextures.size, archetypeTextures, 0)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        val size = 32
        val buf = ByteBuffer.allocateDirect(size * size * 4)
        MascotArchetype.entries.forEachIndexed { idx, arch ->
            val texId = archetypeTextures[idx]
            val (ar, ag, ab) = rgbFromHex(arch.accentHex)
            buf.clear()
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val stripe = when (arch) {
                        MascotArchetype.CLASSIC_BOT -> if ((x / 4 + y / 4) % 2 == 0) 1.0f else 0.90f
                        MascotArchetype.CYBER_VISOR_BOT -> if (y % 6 == 0 || x % 8 == 0) 1.15f else 0.85f
                        MascotArchetype.MECHA_CAPE_BOT -> if ((x - y).mod(8) < 2) 1.18f else 0.86f
                    }
                    buf.put((ar * 255f * stripe).toInt().coerceIn(0, 255).toByte())
                    buf.put((ag * 255f * stripe).toInt().coerceIn(0, 255).toByte())
                    buf.put((ab * 255f * stripe).toInt().coerceIn(0, 255).toByte())
                    buf.put(255.toByte())
                }
            }
            buf.flip()
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        }
    }

    private fun generateSoftFogTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        val size = 64
        val buf = ByteBuffer.allocateDirect(size * size * 4)
        for (y in 0 until size) {
            val ny = (y / (size - 1f)) * 2f - 1f
            for (x in 0 until size) {
                val nx = (x / (size - 1f)) * 2f - 1f
                val d2 = nx * nx + ny * ny
                val wisp = 0.78f + 0.22f * sin(nx * 4.5f) * cos(ny * 3.5f)
                val alpha = (exp(-d2 * 2.8f) * wisp).coerceIn(0f, 1f)
                buf.put(210.toByte())
                buf.put(235.toByte())
                buf.put(255.toByte())
                buf.put((alpha * 255f).toInt().coerceIn(0, 255).toByte())
            }
        }
        buf.flip()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        return ids[0]
    }

    fun releaseResources() {
        runCatching {
            if (archetypeTextures.any { it != 0 }) {
                GLES20.glDeleteTextures(archetypeTextures.size, archetypeTextures, 0)
            }
            if (fogTextureId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(fogTextureId), 0)
                fogTextureId = 0
            }
            if (sceneProgram != 0) {
                GLES20.glDeleteProgram(sceneProgram)
                sceneProgram = 0
            }
            if (skyProgram != 0) {
                GLES20.glDeleteProgram(skyProgram)
                skyProgram = 0
            }
        }
    }

    private fun rgbFromHex(hex: Long): Triple<Float, Float, Float> {
        val r = ((hex ushr 16) and 0xFF) / 255f
        val g = ((hex ushr 8) and 0xFF) / 255f
        val b = (hex and 0xFF) / 255f
        return Triple(r, g, b)
    }

    private class GlMesh(
        val vertices: FloatBuffer,
        val indices: ShortBuffer,
        val indexCount: Int
    )

    private fun createTexturedQuadMesh(): GlMesh {
        val v = floatArrayOf(
            -0.5f, -0.5f, 0f, 0f, 0f, 1f, 0f, 0f,
            0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 0f,
            0.5f, 0.5f, 0f, 0f, 0f, 1f, 1f, 1f,
            -0.5f, 0.5f, 0f, 0f, 0f, 1f, 0f, 1f
        )
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        return toGlMesh(v, idx)
    }

    private fun createUnitBoxMesh(): GlMesh {
        val v = floatArrayOf(
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0f, 0f,
            0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 1f, 0f,
            0.5f, 0.5f, 0.5f, 0f, 0f, 1f, 1f, 1f,
            -0.5f, 0.5f, 0.5f, 0f, 0f, 1f, 0f, 1f,
            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 0f, 0f,
            -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 1f, 0f,
            -0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 1f, 1f,
            0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 0f, 1f,
            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0f, 0f,
            0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 1f, 0f,
            0.5f, 0.5f, -0.5f, 0f, 1f, 0f, 1f, 1f,
            -0.5f, 0.5f, -0.5f, 0f, 1f, 0f, 0f, 1f,
            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0f, 0f,
            0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 1f, 0f,
            0.5f, -0.5f, 0.5f, 0f, -1f, 0f, 1f, 1f,
            -0.5f, -0.5f, 0.5f, 0f, -1f, 0f, 0f, 1f,
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, 0f, 0f,
            -0.5f, -0.5f, 0.5f, -1f, 0f, 0f, 1f, 0f,
            -0.5f, 0.5f, 0.5f, -1f, 0f, 0f, 1f, 1f,
            -0.5f, 0.5f, -0.5f, -1f, 0f, 0f, 0f, 1f,
            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0f, 0f,
            0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 1f, 0f,
            0.5f, 0.5f, -0.5f, 1f, 0f, 0f, 1f, 1f,
            0.5f, 0.5f, 0.5f, 1f, 0f, 0f, 0f, 1f
        )
        val idx = shortArrayOf(
            0, 1, 2, 0, 2, 3,
            4, 5, 6, 4, 6, 7,
            8, 9, 10, 8, 10, 11,
            12, 13, 14, 12, 14, 15,
            16, 17, 18, 16, 18, 19,
            20, 21, 22, 20, 22, 23
        )
        return toGlMesh(v, idx)
    }

    private fun createCylinderMesh(slices: Int): GlMesh {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (ring in 0..1) {
            val y = if (ring == 0) -0.5f else 0.5f
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val ang = u * (PI.toFloat() * 2f)
                val nx = cos(ang)
                val nz = sin(ang)
                verts.add(nx * 0.5f); verts.add(y); verts.add(nz * 0.5f)
                verts.add(nx); verts.add(0f); verts.add(nz)
                verts.add(u); verts.add(ring.toFloat())
            }
        }
        val stride = slices + 1
        for (j in 0 until slices) {
            val a = j.toShort()
            val b = (stride + j).toShort()
            val c = (stride + j + 1).toShort()
            val d = (j + 1).toShort()
            inds.add(a); inds.add(b); inds.add(c)
            inds.add(a); inds.add(c); inds.add(d)
        }
        // Top & bottom cap centers
        val topCenter = (2 * stride).toShort()
        verts.add(0f); verts.add(0.5f); verts.add(0f); verts.add(0f); verts.add(1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
        val botCenter = (2 * stride + 1).toShort()
        verts.add(0f); verts.add(-0.5f); verts.add(0f); verts.add(0f); verts.add(-1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
        for (j in 0 until slices) {
            inds.add(topCenter); inds.add((stride + j + 1).toShort()); inds.add((stride + j).toShort())
            inds.add(botCenter); inds.add(j.toShort()); inds.add((j + 1).toShort())
        }
        return toGlMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun createDomeMesh(stacks: Int, slices: Int): GlMesh {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..stacks) {
            val vFrac = i.toFloat() / stacks
            val phi = vFrac * (PI.toFloat() * 0.52f)
            val y = cos(phi) * 0.5f
            val r = sin(phi) * 0.5f
            for (j in 0..slices) {
                val uFrac = j.toFloat() / slices
                val theta = uFrac * (PI.toFloat() * 2f)
                val x = cos(theta) * r
                val z = sin(theta) * r
                val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.001f)
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(x / len); verts.add(y / len); verts.add(z / len)
                verts.add(uFrac); verts.add(vFrac)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(c)
                inds.add(a); inds.add(c); inds.add(d)
            }
        }
        return toGlMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun createSphereMesh(stacks: Int, slices: Int): GlMesh {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..stacks) {
            val vFrac = i.toFloat() / stacks
            val phi = vFrac * PI.toFloat()
            val y = cos(phi) * 0.5f
            val r = sin(phi) * 0.5f
            for (j in 0..slices) {
                val uFrac = j.toFloat() / slices
                val theta = uFrac * (PI.toFloat() * 2f)
                val x = cos(theta) * r
                val z = sin(theta) * r
                val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.001f)
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(x / len); verts.add(y / len); verts.add(z / len)
                verts.add(uFrac); verts.add(vFrac)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(c)
                inds.add(a); inds.add(c); inds.add(d)
            }
        }
        return toGlMesh(verts.toFloatArray(), inds.toShortArray())
    }

    private fun toGlMesh(verts: FloatArray, inds: ShortArray): GlMesh {
        val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(verts).position(0)
        val ib = ByteBuffer.allocateDirect(inds.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(inds).position(0)
        return GlMesh(vb, ib, inds.size)
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val SKY_VERTEX_SHADER = """
            attribute vec2 aPos;
            varying vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val SKY_FRAGMENT_SHADER = """
            precision mediump float;
            uniform float uTime;
            varying vec2 vUv;
            void main() {
                vec3 topCol = vec3(0.015, 0.025, 0.090);
                vec3 midCol = vec3(0.045, 0.115, 0.295);
                vec3 botCol = vec3(0.012, 0.022, 0.075);
                float hBand = exp(-((vUv.y - 0.54) * (vUv.y - 0.54)) * 11.0);
                vec3 col = mix(botCol, topCol, smoothstep(0.0, 1.0, vUv.y));
                col = mix(col, midCol, hBand);

                float f1 = sin(vUv.x * 5.0 + uTime * 0.45 + sin(vUv.y * 4.0 - uTime * 0.30));
                float f2 = cos(vUv.x * 8.0 - uTime * 0.35 + vUv.y * 6.0);
                float mist = clamp((f1 * 0.5 + f2 * 0.5) * 0.5 + 0.5, 0.0, 1.0);
                float mistZone = smoothstep(0.15, 0.85, 1.0 - abs(vUv.y - 0.50) * 1.45);
                col += vec3(0.05, 0.19, 0.38) * mist * mistZone * 0.68;
                col += vec3(0.02, 0.24, 0.22) * mist * hBand * 0.42;
                gl_FragColor = vec4(col, 1.0);
            }
        """

        private const val SCENE_VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec4 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            varying vec3 vNormalWorld;
            varying vec2 vTexCoord;
            varying float vViewDepth;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vNormalWorld = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                vTexCoord = aTexCoord;
                vViewDepth = gl_Position.w;
            }
        """

        private const val SCENE_FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec3 uColor;
            uniform float uAlpha;
            uniform float uUseTexture;
            uniform float uIsUnlit;
            uniform sampler2D uTexture;
            varying vec3 vNormalWorld;
            varying vec2 vTexCoord;
            varying float vViewDepth;
            void main() {
                vec3 baseCol = uColor;
                float alphaOut = uAlpha;
                if (uUseTexture > 0.5) {
                    vec4 texel = texture2D(uTexture, vTexCoord);
                    if (uIsUnlit > 0.5) {
                        baseCol = uColor * texel.rgb;
                        alphaOut = uAlpha * texel.a;
                    } else {
                        baseCol = texel.rgb;
                    }
                }
                vec3 lit = baseCol;
                if (uIsUnlit < 0.5) {
                    vec3 lightDir = normalize(vec3(0.45, 0.80, 0.65));
                    float diff = max(dot(normalize(vNormalWorld), lightDir), 0.18);
                    float rimTerm = clamp(1.0 - clamp(vNormalWorld.z, 0.0, 1.0), 0.0, 1.0);
                    vec3 rim = vec3(0.22, 0.56, 0.98) * (rimTerm * rimTerm) * 0.65;
                    lit = baseCol * (0.45 + diff * 0.72) + rim;
                }
                float fogAmt = clamp(1.0 - exp(-max(vViewDepth - 2.3, 0.0) * 0.24), 0.0, 0.80);
                vec3 fogColor = vec3(0.055, 0.135, 0.340);
                vec3 finalCol = mix(lit, fogColor, fogAmt);
                gl_FragColor = vec4(finalCol, alphaOut);
            }
        """
    }
}
