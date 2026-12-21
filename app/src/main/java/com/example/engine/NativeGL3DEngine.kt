package com.example.engine

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import com.example.model.ObjectShaderMode
import com.example.model.SceneObject3D
import com.example.model.ShaderNodeKind
import com.example.model.StageShadingMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hardware-accelerated OpenGL ES 2.0 / EGL14 3D renderer running on a persistent offscreen GL context.
 *
 * Upgraded architecture:
 * - Persistent static GPU VBO + IBO buffers (`GL_STATIC_DRAW`) keyed strictly by
 *   `(meshAssetPath, subMeshIndex, animBucket, uvSlotSig, isWireframe)` — moving/orbiting/zooming
 *   the camera NEVER re-uploads vertex, UV, or texture data, updating ONLY matrix/light uniforms.
 * - Object-space AABB + bounding sphere cached per submesh for O(1) ProjectedObjectBounds and
 *   frustum culling prior to draw submission.
 * - `GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)` enforced prior to every texture upload.
 */
object NativeGL3DEngine {

    private const val MAX_CACHED_TEXTURES = 24
    private const val MAX_CACHED_MESH_BUFFERS = 64
    private const val DEFAULT_CONTORNO_COLOR = 0xFF10131CL

    private val glExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Kodanima-GL3D").apply { isDaemon = true }
    }

    @Volatile
    private var probed = false

    @Volatile
    private var hardwareSupported = false

    @Volatile
    var lastFrustumCulledCount: Int = 0
        private set

    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var eglSurface: EGLSurface? = null

    private var meshProgram = 0
    private var maskProgram = 0
    private var outlineProgram = 0
    private var gridProgram = 0

    private var mainFbo = 0
    private var mainColorTex = 0
    private var mainDepthRb = 0
    private var fboWidth = 0
    private var fboHeight = 0

    private var maskFbo = 0
    private var maskColorTex = 0
    private var maskDepthRb = 0

    private var quadVbo = 0
    private var readbackByteBuf: ByteBuffer? = null
    private var readbackCapBytes = 0
    private var texUploadBytes = ByteArray(0)
    private var texUploadBuf: ByteBuffer? = null

    private data class CachedGlTexture(val texId: Int, val w: Int, val h: Int)
    private val textureCache = object : LinkedHashMap<String, CachedGlTexture>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedGlTexture>?): Boolean {
            if (size > MAX_CACHED_TEXTURES && eldest != null) {
                GLES20.glDeleteTextures(1, intArrayOf(eldest.value.texId), 0)
                return true
            }
            return false
        }
    }

    /**
     * Static GPU mesh cache key independent of camera yaw, pitch, roll, pan, zoom, and viewport.
     */
    data class StaticMeshBufferKey(
        val meshAssetPath: String,
        val subMeshIndex: Int,
        val animBucket: Int,
        val uvSlotSignature: Int,
        val useWireframe: Boolean,
        val vertexCount: Int,
        val indexCount: Int
    )

    private data class CachedGlMeshBuffer(
        val vboId: Int,
        val iboId: Int,
        val indexCount: Int,
        val strideFloats: Int,
        val useWireframe: Boolean,
        val minX: Float,
        val minY: Float,
        val minZ: Float,
        val maxX: Float,
        val maxY: Float,
        val maxZ: Float,
        val centerX: Float,
        val centerY: Float,
        val centerZ: Float,
        val radius: Float
    )

    private val meshBufferCache = object : LinkedHashMap<StaticMeshBufferKey, CachedGlMeshBuffer>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<StaticMeshBufferKey, CachedGlMeshBuffer>?): Boolean {
            if (size > MAX_CACHED_MESH_BUFFERS && eldest != null) {
                GLES20.glDeleteBuffers(2, intArrayOf(eldest.value.vboId, eldest.value.iboId), 0)
                return true
            }
            return false
        }
    }

    private data class GlOutlineJob(
        val radiusPx: Int,
        val colorInt: Int,
        val drawCalls: List<GlSubMeshCall>
    )

    private data class GlSubMeshCall(
        val meshBuf: CachedGlMeshBuffer,
        val objRotMat3: FloatArray, // column-major 3x3 rotation*scale (obj->world)
        val normMat3: FloatArray,   // column-major 3x3 normalized rotation (obj->world)
        val objTranslateMinusPanX: Float,
        val objTranslateMinusPanY: Float,
        val objTranslateZ: Float,
        val camYawSin: Float,
        val camYawCos: Float,
        val camPitchSin: Float,
        val camPitchCos: Float,
        val camRollSin: Float,
        val camRollCos: Float,
        val camDist: Float,
        val vpCx: Float,
        val vpCy: Float,
        val outW: Float,
        val outH: Float,
        val lightDirX: Float,
        val lightDirY: Float,
        val lightDirZ: Float,
        val effShader: Int,
        val hasTex: Boolean,
        val texId: Int,
        val baseColorR: Float,
        val baseColorG: Float,
        val baseColorB: Float,
        val tintR: Float,
        val tintG: Float,
        val tintB: Float,
        val tintA: Float,
        val lightR: Float,
        val lightG: Float,
        val lightB: Float,
        val effLightIntensity: Float,
        val effAmbient: Float,
        val effRim: Float,
        val effEmissive: Float,
        val celSteps: Float,
        val brushStrength: Float,
        val brushDensity: Float,
        val noiseAmt: Float,
        val noiseScale: Float,
        val isSelected: Boolean,
        val isWireframeDots: Boolean,
        val zFilterActive: Boolean,
        val zNearLimit: Float,
        val zFarLimit: Float
    )

    fun computeStaticMeshBufferKey(
        meshAssetPath: String,
        subMeshIndex: Int,
        animTimeSec: Float,
        uvSlotSignature: Int,
        useWireframe: Boolean,
        vertexCount: Int,
        indexCount: Int
    ): StaticMeshBufferKey {
        val animBucket = (animTimeSec * 20f).roundToInt()
        return StaticMeshBufferKey(
            meshAssetPath = meshAssetPath,
            subMeshIndex = subMeshIndex,
            animBucket = animBucket,
            uvSlotSignature = uvSlotSignature,
            useWireframe = useWireframe,
            vertexCount = vertexCount,
            indexCount = indexCount
        )
    }

    /**
     * Pure world-to-camera frustum culling check on bounding sphere.
     * Callable directly from unit tests without GL context.
     */
    fun isSphereInsideFrustum(
        worldCenterX: Float,
        worldCenterY: Float,
        worldCenterZ: Float,
        worldRadius: Float,
        camYawDeg: Float,
        camPitchDeg: Float,
        camPanX: Float,
        camPanY: Float,
        camDist: Float,
        vpCx: Float,
        vpCy: Float,
        outW: Int,
        outH: Int
    ): Boolean {
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val cosY = cos(yawRad).toFloat(); val sinY = sin(yawRad).toFloat()
        val cosP = cos(pitchRad).toFloat(); val sinP = sin(pitchRad).toFloat()

        val wx = worldCenterX - camPanX
        val wy = worldCenterY - camPanY
        val wz = worldCenterZ

        val rx = wx * cosY - wz * sinY
        val rz = wx * sinY + wz * cosY
        val ry = wy * cosP - rz * sinP
        val rz2 = wy * sinP + rz * cosP

        val safeRadius = worldRadius.coerceAtLeast(0f)
        val centerClipZ = camDist + rz2
        if (centerClipZ + safeRadius < 24f) return false

        val effDepth = max(24f, centerClipZ - safeRadius)
        val maxSpanHalf = (max(outW, outH) * 0.85f) + abs(vpCx - outW * 0.5f) + abs(vpCy - outH * 0.5f)
        val maxProjOffset = (maxSpanHalf * effDepth) / camDist.coerceAtLeast(1f) + safeRadius * 1.414f
        if (abs(rx) > maxProjOffset || abs(ry) > maxProjOffset) return false
        return true
    }

    fun isHardwareAvailable(): Boolean {
        if (probed) return hardwareSupported
        synchronized(this) {
            if (probed) return hardwareSupported
            hardwareSupported = try {
                glExecutor.submit(Callable { ensureGlInitializedOnGlThread() }).get(3, TimeUnit.SECONDS)
            } catch (_: Throwable) {
                false
            }
            probed = true
            return hardwareSupported
        }
    }

    fun renderSceneObjects(
        outW: Int,
        outH: Int,
        sceneObjects: List<SceneObject3D>,
        autoInterpolate: Boolean,
        camYawDeg: Float,
        camPitchDeg: Float,
        camRollDeg: Float,
        camPanX: Float,
        camPanY: Float,
        focalPx: Float,
        vpCx: Float,
        vpCy: Float,
        worldUnitScale: Float,
        zNearLimit: Float,
        zFarLimit: Float,
        selectedObjectId: String?,
        tickFloat: Float,
        animTimeSec: Float,
        reuseBitmap: Bitmap?,
        shadingMode: StageShadingMode,
        showFloorGrid: Boolean = false
    ): Pair<Bitmap, Map<String, ProjectedObjectBounds>>? {
        if (!isHardwareAvailable() || outW <= 0 || outH <= 0) return null
        val visibleObjs = sceneObjects.filter { it.isVisible && it.meshAssetPath.isNotBlank() }
        if (visibleObjs.isEmpty() && !showFloorGrid) return null

        return try {
            glExecutor.submit(Callable {
                renderOnGlThread(
                    outW = outW,
                    outH = outH,
                    visibleObjs = visibleObjs,
                    autoInterpolate = autoInterpolate,
                    camYawDeg = camYawDeg,
                    camPitchDeg = camPitchDeg,
                    camRollDeg = camRollDeg,
                    camPanX = camPanX,
                    camPanY = camPanY,
                    focalPx = focalPx,
                    vpCx = vpCx,
                    vpCy = vpCy,
                    worldUnitScale = worldUnitScale,
                    zNearLimit = zNearLimit,
                    zFarLimit = zFarLimit,
                    selectedObjectId = selectedObjectId,
                    tickFloat = tickFloat,
                    animTimeSec = animTimeSec,
                    reuseBitmap = reuseBitmap,
                    shadingMode = shadingMode,
                    showFloorGrid = showFloorGrid
                )
            }).get(5, TimeUnit.SECONDS)
        } catch (_: Throwable) {
            null
        }
    }

    private fun getOrUploadStaticMeshBuffer(
        key: StaticMeshBufferKey,
        verts: FloatArray,
        norms: FloatArray,
        uvs: FloatArray,
        indices: IntArray,
        vCount: Int,
        useWire: Boolean
    ): CachedGlMeshBuffer? {
        meshBufferCache[key]?.let { return it }

        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (vi in 0 until vCount) {
            val vo = vi * 3
            val vx = verts[vo]; val vy = verts[vo + 1]; val vz = verts[vo + 2]
            if (vx < minX) minX = vx; if (vx > maxX) maxX = vx
            if (vy < minY) minY = vy; if (vy > maxY) maxY = vy
            if (vz < minZ) minZ = vz; if (vz > maxZ) maxZ = vz
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        var maxR2 = 0f
        for (vi in 0 until vCount) {
            val vo = vi * 3
            val dx = verts[vo] - cx; val dy = verts[vo + 1] - cy; val dz = verts[vo + 2] - cz
            val r2 = dx * dx + dy * dy + dz * dz
            if (r2 > maxR2) maxR2 = r2
        }
        val radius = sqrt(maxR2).coerceAtLeast(0.001f)

        val validIndices = ArrayList<Short>(indices.size)
        var t = 0
        while (t + 2 < indices.size) {
            val i0 = indices[t]; val i1 = indices[t + 1]; val i2 = indices[t + 2]
            t += 3
            if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount &&
                i0 <= 0xFFFF && i1 <= 0xFFFF && i2 <= 0xFFFF
            ) {
                validIndices.add(i0.toShort())
                validIndices.add(i1.toShort())
                validIndices.add(i2.toShort())
            }
        }
        if (validIndices.isEmpty()) return null

        val hasNorms = norms.size >= vCount * 3
        val uvsSize = uvs.size
        val strideFloats = if (useWire) 11 else 8
        val vboFloatArr: FloatArray
        val iboShortArr: ShortArray

        if (useWire) {
            val triCount = validIndices.size / 3
            val expandedVCount = triCount * 3
            vboFloatArr = FloatArray(expandedVCount * strideFloats)
            iboShortArr = ShortArray(expandedVCount) { it.toShort() }
            for (k in 0 until expandedVCount) {
                val vi = validIndices[k].toInt() and 0xFFFF
                val vo = vi * 3
                val uvo = vi * 2
                val dst = k * strideFloats
                vboFloatArr[dst] = verts[vo]
                vboFloatArr[dst + 1] = verts[vo + 1]
                vboFloatArr[dst + 2] = verts[vo + 2]
                vboFloatArr[dst + 3] = if (hasNorms) norms[vo] else 0f
                vboFloatArr[dst + 4] = if (hasNorms) norms[vo + 1] else -1f
                vboFloatArr[dst + 5] = if (hasNorms) norms[vo + 2] else 0f
                vboFloatArr[dst + 6] = if (uvo < uvsSize) uvs[uvo] else 0f
                vboFloatArr[dst + 7] = if (uvo + 1 < uvsSize) uvs[uvo + 1] else 0f
                val corner = k % 3
                vboFloatArr[dst + 8] = if (corner == 0) 1f else 0f
                vboFloatArr[dst + 9] = if (corner == 1) 1f else 0f
                vboFloatArr[dst + 10] = if (corner == 2) 1f else 0f
            }
        } else {
            vboFloatArr = FloatArray(vCount * strideFloats)
            iboShortArr = validIndices.toShortArray()
            for (vi in 0 until vCount) {
                val vo = vi * 3
                val uvo = vi * 2
                val dst = vi * strideFloats
                vboFloatArr[dst] = verts[vo]
                vboFloatArr[dst + 1] = verts[vo + 1]
                vboFloatArr[dst + 2] = verts[vo + 2]
                vboFloatArr[dst + 3] = if (hasNorms) norms[vo] else 0f
                vboFloatArr[dst + 4] = if (hasNorms) norms[vo + 1] else -1f
                vboFloatArr[dst + 5] = if (hasNorms) norms[vo + 2] else 0f
                vboFloatArr[dst + 6] = if (uvo < uvsSize) uvs[uvo] else 0f
                vboFloatArr[dst + 7] = if (uvo + 1 < uvsSize) uvs[uvo + 1] else 0f
            }
        }

        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        val vboId = ids[0]
        val iboId = ids[1]
        if (vboId == 0 || iboId == 0) {
            if (vboId != 0) GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
            if (iboId != 0) GLES20.glDeleteBuffers(1, intArrayOf(iboId), 0)
            return null
        }

        val vByteBuf = ByteBuffer.allocateDirect(vboFloatArr.size * 4).order(ByteOrder.nativeOrder())
        vByteBuf.asFloatBuffer().apply { put(vboFloatArr); position(0) }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vboFloatArr.size * 4, vByteBuf, GLES20.GL_STATIC_DRAW)

        val iByteBuf = ByteBuffer.allocateDirect(iboShortArr.size * 2).order(ByteOrder.nativeOrder())
        iByteBuf.asShortBuffer().apply { put(iboShortArr); position(0) }
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboShortArr.size * 2, iByteBuf, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

        val cached = CachedGlMeshBuffer(
            vboId = vboId,
            iboId = iboId,
            indexCount = iboShortArr.size,
            strideFloats = strideFloats,
            useWireframe = useWire,
            minX = minX, minY = minY, minZ = minZ,
            maxX = maxX, maxY = maxY, maxZ = maxZ,
            centerX = cx, centerY = cy, centerZ = cz,
            radius = radius
        )
        meshBufferCache[key] = cached
        return cached
    }

    private fun renderOnGlThread(
        outW: Int,
        outH: Int,
        visibleObjs: List<SceneObject3D>,
        autoInterpolate: Boolean,
        camYawDeg: Float,
        camPitchDeg: Float,
        camRollDeg: Float,
        camPanX: Float,
        camPanY: Float,
        focalPx: Float,
        vpCx: Float,
        vpCy: Float,
        worldUnitScale: Float,
        zNearLimit: Float,
        zFarLimit: Float,
        selectedObjectId: String?,
        tickFloat: Float,
        animTimeSec: Float,
        reuseBitmap: Bitmap?,
        shadingMode: StageShadingMode,
        showFloorGrid: Boolean = false
    ): Pair<Bitmap, Map<String, ProjectedObjectBounds>>? {
        if (!ensureGlInitializedOnGlThread()) return null
        if (!ensureFboSize(outW, outH)) return null

        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val rollRad = Math.toRadians(camRollDeg.toDouble())
        val cosY = cos(yawRad).toFloat(); val sinY = sin(yawRad).toFloat()
        val cosP = cos(pitchRad).toFloat(); val sinP = sin(pitchRad).toFloat()
        val cosR = cos(rollRad).toFloat(); val sinR = sin(rollRad).toFloat()
        val camDist = focalPx.coerceAtLeast(240f)

        val boundsMap = HashMap<String, ProjectedObjectBounds>(visibleObjs.size)
        val allDrawCalls = ArrayList<GlSubMeshCall>(visibleObjs.size * 2)
        val outlineJobs = ArrayList<GlOutlineJob>(visibleObjs.size)
        val zFilterActive = zNearLimit > -1e20f || zFarLimit < 1e20f
        var culledCount = 0

        for (obj in visibleObjs) {
            val meshData = Mesh3DImporter.getOrLoadMesh(obj.meshAssetPath) ?: continue
            val objTf = Camera3DEngine.evaluateObjectTransformAtTick(obj.keyframes, tickFloat, autoInterpolate)
            if (objTf.opacity <= 0.01f) continue

            val ng = obj.nodeGraph
            val ngNodes = if (ng.enabled) ng.nodes else emptyList()
            fun findNode(k: ShaderNodeKind) = ngNodes.firstOrNull { it.kind == k }
            val uvNode = findNode(ShaderNodeKind.UV_COORD)
            val lightNode = findNode(ShaderNodeKind.LUZ_OBJETO)
            val celNode = findNode(ShaderNodeKind.CEL_RAMP)
            val brushNode = findNode(ShaderNodeKind.BRUSH_GRAIN)
            val outlineNode = findNode(ShaderNodeKind.CONTORNO)
            val bsdfNode = findNode(ShaderNodeKind.PRINCIPLED_BSDF)
            val fresnelNode = findNode(ShaderNodeKind.FRESNEL)
            val mixRgbNode = findNode(ShaderNodeKind.MIX_RGB)
            val noiseNode = findNode(ShaderNodeKind.NOISE_PROC)
            val emissaoNode = findNode(ShaderNodeKind.EMISSAO)

            val effShaderEnum = when {
                shadingMode == StageShadingMode.WIREFRAME -> ObjectShaderMode.ARAMADO
                shadingMode == StageShadingMode.SOLID -> ObjectShaderMode.PADRAO
                shadingMode == StageShadingMode.TEXTURE -> ObjectShaderMode.SEM_LUZ
                ng.enabled && brushNode != null && brushNode.paramA > 0.08f -> ObjectShaderMode.CARTOON_BRUSH
                ng.enabled && celNode != null -> ObjectShaderMode.ANIME_CEL
                else -> obj.shaderMode
            }
            val effShaderInt = effShaderEnum.ordinal
            val celSteps = (celNode?.paramA?.roundToInt() ?: 3).coerceIn(2, 6).toFloat()
            val brushStrength = (brushNode?.paramA ?: if (effShaderEnum == ObjectShaderMode.CARTOON_BRUSH) 0.42f else 0f).coerceIn(0f, 1f)
            val brushDensity = (brushNode?.paramB ?: 0.55f).coerceIn(0.15f, 1f)
            val bsdfRoughness = (bsdfNode?.paramA ?: 0.5f).coerceIn(0.05f, 1f)
            val bsdfMetallic = (bsdfNode?.paramB ?: 0f).coerceIn(0f, 1f)
            val fresnelBoost = (fresnelNode?.paramA ?: 0f).coerceIn(0f, 1.2f)
            val mixFactor = (mixRgbNode?.paramA ?: 0f).coerceIn(0f, 1f)
            val mixColor = mixRgbNode?.colorArgb ?: 0xFFFFFFFFL
            val noiseAmt = (noiseNode?.paramA ?: 0f).coerceIn(0f, 0.8f)
            val noiseScale = (noiseNode?.paramB ?: 0.5f).coerceIn(0.1f, 1f)
            val nodeEmissive = emissaoNode?.paramA?.coerceIn(0f, 1.5f) ?: 0f
            val nodeUvScaleMul = (uvNode?.paramA ?: 1f).coerceIn(0.25f, 6f)
            val nodeUvOffsetShift = uvNode?.paramB ?: 0f

            val effLightIntensity = (obj.light.intensity * (if (lightNode != null) lightNode.paramA * 1.4f else 1f) * (1f + (1f - bsdfRoughness) * 0.35f)).coerceIn(0.1f, 3f)
            val effAmbient = (obj.light.ambient + (lightNode?.paramB?.let { (it - 0.3f) * 0.6f } ?: 0f) - bsdfMetallic * 0.12f).coerceIn(0.05f, 0.9f)
            val effRim = (obj.light.rimStrength + (celNode?.paramB?.let { it * 0.45f } ?: 0f) + fresnelBoost * 0.65f + bsdfMetallic * 0.2f).coerceIn(0f, 1.5f)
            val effEmissive = (obj.light.emissiveGlow + nodeEmissive).coerceIn(0f, 1.5f)

            val lAzRad = Math.toRadians(obj.light.azimuthDeg.toDouble())
            val lElRad = Math.toRadians(obj.light.elevationDeg.toDouble())
            val lHoriz = cos(lElRad).toFloat()
            val lightDirX = (sin(lAzRad) * lHoriz).toFloat()
            val lightDirY = (-sin(lElRad)).toFloat()
            val lightDirZ = (-cos(lAzRad) * lHoriz).toFloat()

            val mixColR = ((mixColor ushr 16) and 0xFF) / 255f
            val mixColG = ((mixColor ushr 8) and 0xFF) / 255f
            val mixColB = (mixColor and 0xFF) / 255f
            val lightR = ((obj.light.lightColorArgb ushr 16) and 0xFF) / 255f * (1f - mixFactor) + mixColR * mixFactor
            val lightG = ((obj.light.lightColorArgb ushr 8) and 0xFF) / 255f * (1f - mixFactor) + mixColG * mixFactor
            val lightB = (obj.light.lightColorArgb and 0xFF) / 255f * (1f - mixFactor) + mixColB * mixFactor

            val baseSlot = obj.uvSlots.getOrNull(obj.activeUvSlotIndex) ?: obj.uvSlots.firstOrNull() ?: com.example.model.ObjectUVMapSlot()
            val effSlot = if (ng.enabled && uvNode != null) {
                baseSlot.copy(
                    scaleU = baseSlot.scaleU * nodeUvScaleMul,
                    scaleV = baseSlot.scaleV * nodeUvScaleMul,
                    offsetU = baseSlot.offsetU + nodeUvOffsetShift * 0.1f,
                    offsetV = baseSlot.offsetV + nodeUvOffsetShift * 0.1f
                )
            } else baseSlot

            val effOutlineEnabled = if (shadingMode == StageShadingMode.RENDERED) {
                if (ng.enabled && outlineNode != null) (outlineNode.paramB > 0.15f) || obj.outline.enabled else obj.outline.enabled
            } else false
            val effOutlineWidth = if (ng.enabled && outlineNode != null) {
                if (obj.outline.enabled && outlineNode.paramA == 2.0f && obj.outline.width > 2.0f) obj.outline.width else outlineNode.paramA
            } else obj.outline.width
            val effOutlineColor = if (ng.enabled && outlineNode != null) {
                if (obj.outline.enabled && outlineNode.colorArgb == DEFAULT_CONTORNO_COLOR && outlineNode.colorArgb != obj.outline.colorArgb) {
                    obj.outline.colorArgb.toInt()
                } else {
                    outlineNode.colorArgb.toInt()
                }
            } else obj.outline.colorArgb.toInt()

            val oxRad = Math.toRadians(objTf.rotX.toDouble())
            val oyRad = Math.toRadians(objTf.rotY.toDouble())
            val ozRad = Math.toRadians(objTf.rotZ.toDouble())
            val cox = cos(oxRad).toFloat(); val sox = sin(oxRad).toFloat()
            val coy = cos(oyRad).toFloat(); val soy = sin(oyRad).toFloat()
            val coz = cos(ozRad).toFloat(); val soz = sin(ozRad).toFloat()

            val posX = objTf.x * worldUnitScale
            val posY = objTf.y * worldUnitScale
            val posZ = objTf.z * worldUnitScale
            val sx = objTf.scaleX * worldUnitScale
            val sy = objTf.scaleY * worldUnitScale
            val sz = objTf.scaleZ * worldUnitScale
            val maxAxisScale = max(abs(sx), max(abs(sy), abs(sz)))

            // Column-major 3x3 normal rotation matrix R = Rz * Ry * Rx
            val r00 = coz * coy
            val r01 = coz * soy * sox - soz * cox
            val r02 = coz * soy * cox + soz * sox
            val r10 = soz * coy
            val r11 = soz * soy * sox + coz * cox
            val r12 = soz * soy * cox - coz * sox
            val r20 = -soy
            val r21 = coy * sox
            val r22 = coy * cox

            val normMat3 = floatArrayOf(
                r00, r10, r20, // col 0
                r01, r11, r21, // col 1
                r02, r12, r22  // col 2
            )
            val objRotMat3 = floatArrayOf(
                r00 * sx, r10 * sx, r20 * sx,
                r01 * sy, r11 * sy, r21 * sy,
                r02 * sz, r12 * sz, r22 * sz
            )

            val tintA = objTf.opacity.coerceIn(0f, 1f)
            val tintR = ((obj.colorTint ushr 16) and 0xFF) / 255f
            val tintG = ((obj.colorTint ushr 8) and 0xFF) / 255f
            val tintB = (obj.colorTint and 0xFF) / 255f
            val isSel = obj.id == selectedObjectId

            var bMinX = Float.MAX_VALUE; var bMinY = Float.MAX_VALUE
            var bMaxX = -Float.MAX_VALUE; var bMaxY = -Float.MAX_VALUE
            var depthSum = 0f; var depthCount = 0

            val activeSubMeshes = Mesh3DImporter.evaluateSceneAtTime(meshData, animTimeSec)
            var subMeshVertOffset = 0
            val objDrawCalls = ArrayList<GlSubMeshCall>(activeSubMeshes.size)

            for ((smIdx, sm) in activeSubMeshes.withIndex()) {
                val vCount = sm.vertices.size / 3
                if (vCount < 3 || sm.indices.size < 3) {
                    subMeshVertOffset += vCount
                    continue
                }
                val useWire = effShaderEnum == ObjectShaderMode.ARAMADO
                val slotSig = effSlot.hashCode()
                val bufKey = computeStaticMeshBufferKey(
                    meshAssetPath = obj.meshAssetPath,
                    subMeshIndex = smIdx,
                    animTimeSec = animTimeSec,
                    uvSlotSignature = slotSig,
                    useWireframe = useWire,
                    vertexCount = vCount,
                    indexCount = sm.indices.size
                )

                val cachedBuf = meshBufferCache[bufKey] ?: run {
                    val uvs = Studio3DPaintEngine.generateUVsForProjection(sm.vertices, sm.uvs, effSlot, subMeshVertOffset)
                    getOrUploadStaticMeshBuffer(
                        key = bufKey,
                        verts = sm.vertices,
                        norms = sm.normals,
                        uvs = uvs,
                        indices = sm.indices,
                        vCount = vCount,
                        useWire = useWire
                    )
                }
                subMeshVertOffset += vCount
                if (cachedBuf == null) continue

                // World-space bounding sphere frustum culling
                val worldCenterX = posX + objRotMat3[0] * cachedBuf.centerX + objRotMat3[3] * cachedBuf.centerY + objRotMat3[6] * cachedBuf.centerZ
                val worldCenterY = posY + objRotMat3[1] * cachedBuf.centerX + objRotMat3[4] * cachedBuf.centerY + objRotMat3[7] * cachedBuf.centerZ
                val worldCenterZ = posZ + objRotMat3[2] * cachedBuf.centerX + objRotMat3[5] * cachedBuf.centerY + objRotMat3[8] * cachedBuf.centerZ
                val worldRadius = cachedBuf.radius * maxAxisScale

                if (!isSphereInsideFrustum(
                        worldCenterX = worldCenterX,
                        worldCenterY = worldCenterY,
                        worldCenterZ = worldCenterZ,
                        worldRadius = worldRadius,
                        camYawDeg = camYawDeg,
                        camPitchDeg = camPitchDeg,
                        camPanX = camPanX,
                        camPanY = camPanY,
                        camDist = camDist,
                        vpCx = vpCx,
                        vpCy = vpCy,
                        outW = outW,
                        outH = outH
                    )
                ) {
                    culledCount++
                    continue
                }

                // O(1) projected bounds from cached 8 AABB corners
                val xs = floatArrayOf(cachedBuf.minX, cachedBuf.maxX)
                val ys = floatArrayOf(cachedBuf.minY, cachedBuf.maxY)
                val zs = floatArrayOf(cachedBuf.minZ, cachedBuf.maxZ)
                for (lx in xs) for (ly in ys) for (lz in zs) {
                    val wx = (posX - camPanX) + objRotMat3[0] * lx + objRotMat3[3] * ly + objRotMat3[6] * lz
                    val wy = (posY - camPanY) + objRotMat3[1] * lx + objRotMat3[4] * ly + objRotMat3[7] * lz
                    val wz = posZ + objRotMat3[2] * lx + objRotMat3[5] * ly + objRotMat3[8] * lz
                    val rx = wx * cosY - wz * sinY
                    val rz = wx * sinY + wz * cosY
                    val ry = wy * cosP - rz * sinP
                    val rz2 = wy * sinP + rz * cosP
                    val rawClipZ = camDist + rz2
                    if (rawClipZ >= 24f) {
                        val depth = rawClipZ.coerceAtLeast(24f)
                        val pScale = camDist / depth
                        val sx2d = rx * pScale
                        val sy2d = ry * pScale
                        val finalX = vpCx + (sx2d * cosR - sy2d * sinR)
                        val finalY = vpCy + (sx2d * sinR + sy2d * cosR)
                        if (finalX < bMinX) bMinX = finalX; if (finalX > bMaxX) bMaxX = finalX
                        if (finalY < bMinY) bMinY = finalY; if (finalY > bMaxY) bMaxY = finalY
                        depthSum += depth
                        depthCount++
                    }
                }

                val useTexture = shadingMode == StageShadingMode.TEXTURE || shadingMode == StageShadingMode.RENDERED
                val compTex = if (useTexture) {
                    Studio3DPaintEngine.resolveCompositeObjectTexture(
                        obj = obj,
                        basePixels = sm.texturePixels,
                        baseW = sm.textureWidth,
                        baseH = sm.textureHeight,
                        baseColorArgb = sm.baseColorArgb
                    )
                } else null
                val texPix = if (useTexture) (compTex?.pixels ?: sm.texturePixels) else null
                val texW = if (useTexture) (compTex?.width ?: sm.textureWidth) else 0
                val texH = if (useTexture) (compTex?.height ?: sm.textureHeight) else 0
                val hasTex = useTexture && texPix != null && texW > 0 && texH > 0
                val glTexId = if (hasTex) {
                    val pixArr = texPix!!
                    val pSig = if (pixArr.isNotEmpty()) {
                        pixArr[0] xor pixArr[pixArr.size / 2] xor pixArr[pixArr.size - 1]
                    } else 0
                    val cacheKey = "${obj.id}:$smIdx:$texW:$texH:${System.identityHashCode(pixArr)}:$pSig"
                    getOrUploadTexture(cacheKey, pixArr, texW, texH)
                } else 0

                val baseR = ((sm.baseColorArgb ushr 16) and 0xFF) / 255f
                val baseG = ((sm.baseColorArgb ushr 8) and 0xFF) / 255f
                val baseB = (sm.baseColorArgb and 0xFF) / 255f

                val call = GlSubMeshCall(
                    meshBuf = cachedBuf,
                    objRotMat3 = objRotMat3,
                    normMat3 = normMat3,
                    objTranslateMinusPanX = posX - camPanX,
                    objTranslateMinusPanY = posY - camPanY,
                    objTranslateZ = posZ,
                    camYawSin = sinY,
                    camYawCos = cosY,
                    camPitchSin = sinP,
                    camPitchCos = cosP,
                    camRollSin = sinR,
                    camRollCos = cosR,
                    camDist = camDist,
                    vpCx = vpCx,
                    vpCy = vpCy,
                    outW = outW.toFloat(),
                    outH = outH.toFloat(),
                    lightDirX = lightDirX,
                    lightDirY = lightDirY,
                    lightDirZ = lightDirZ,
                    effShader = effShaderInt,
                    hasTex = hasTex && glTexId != 0,
                    texId = glTexId,
                    baseColorR = baseR,
                    baseColorG = baseG,
                    baseColorB = baseB,
                    tintR = tintR,
                    tintG = tintG,
                    tintB = tintB,
                    tintA = tintA,
                    lightR = lightR,
                    lightG = lightG,
                    lightB = lightB,
                    effLightIntensity = effLightIntensity,
                    effAmbient = effAmbient,
                    effRim = effRim,
                    effEmissive = effEmissive,
                    celSteps = celSteps,
                    brushStrength = brushStrength,
                    brushDensity = brushDensity,
                    noiseAmt = noiseAmt,
                    noiseScale = noiseScale,
                    isSelected = isSel,
                    isWireframeDots = shadingMode == StageShadingMode.WIREFRAME,
                    zFilterActive = zFilterActive,
                    zNearLimit = zNearLimit,
                    zFarLimit = zFarLimit
                )
                allDrawCalls.add(call)
                objDrawCalls.add(call)
            }

            if (depthCount > 0 && bMinX <= bMaxX && bMinY <= bMaxY) {
                boundsMap[obj.id] = ProjectedObjectBounds(
                    id = obj.id,
                    centerX = (bMinX + bMaxX) * 0.5f,
                    centerY = (bMinY + bMaxY) * 0.5f,
                    minX = bMinX,
                    minY = bMinY,
                    maxX = bMaxX,
                    maxY = bMaxY,
                    avgDepth = depthSum / depthCount.toFloat()
                )
                if (effOutlineEnabled && effOutlineWidth >= 0.5f && objDrawCalls.isNotEmpty()) {
                    val aByte = (objTf.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(24, 255)
                    val col = (aByte shl 24) or (effOutlineColor and 0x00FFFFFF)
                    outlineJobs.add(
                        GlOutlineJob(
                            radiusPx = effOutlineWidth.roundToInt().coerceIn(1, 5),
                            colorInt = col,
                            drawCalls = objDrawCalls
                        )
                    )
                }
            }
        }
        lastFrustumCulledCount = culledCount

        // Pass 1: Render 3D Geometry to mainFbo using persistent cached GPU VBOs/IBOs
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mainFbo)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        if (showFloorGrid && gridProgram != 0) {
            drawInfiniteFloorGridOnGl(
                outW = outW.toFloat(),
                outH = outH.toFloat(),
                camYawDeg = camYawDeg,
                camPitchDeg = camPitchDeg,
                camRollDeg = camRollDeg,
                camPanX = camPanX,
                camPanY = camPanY,
                focalPx = focalPx,
                vpCx = vpCx,
                vpCy = vpCy,
                worldUnitScale = worldUnitScale
            )
        }

        GLES20.glUseProgram(meshProgram)
        for (call in allDrawCalls) {
            drawSubMeshOnGl(call, isMaskPass = false)
        }

        // Pass 2: GPU Silhouette Contorno (Outline) pass per outlined object
        if (outlineJobs.isNotEmpty()) {
            for (job in outlineJobs) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, maskFbo)
                GLES20.glViewport(0, 0, outW, outH)
                GLES20.glEnable(GLES20.GL_DEPTH_TEST)
                GLES20.glDepthMask(true)
                GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glClearColor(0f, 0f, 0f, 0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
                GLES20.glUseProgram(maskProgram)
                for (call in job.drawCalls) {
                    drawSubMeshOnGl(call, isMaskPass = true)
                }

                // Composite dilated outline behind existing geometry on mainFbo
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mainFbo)
                GLES20.glDisable(GLES20.GL_DEPTH_TEST)
                GLES20.glDepthMask(false)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_ONE_MINUS_DST_ALPHA, GLES20.GL_ONE)
                drawOutlineQuad(outW, outH, job.radiusPx, job.colorInt)
            }
            GLES20.glDepthMask(true)
        }

        // Readback pixels cleanly into Bitmap
        val neededBytes = outW * outH * 4
        var buf = readbackByteBuf
        if (buf == null || readbackCapBytes < neededBytes) {
            buf = ByteBuffer.allocateDirect(neededBytes).order(ByteOrder.nativeOrder())
            readbackByteBuf = buf
            readbackCapBytes = neededBytes
        }
        buf.position(0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mainFbo)
        GLES20.glReadPixels(0, 0, outW, outH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        buf.position(0)

        val outBmp = if (reuseBitmap != null && !reuseBitmap.isRecycled && reuseBitmap.isMutable &&
            reuseBitmap.width == outW && reuseBitmap.height == outH
        ) {
            reuseBitmap
        } else {
            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        }
        outBmp.copyPixelsFromBuffer(buf)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return outBmp to boundsMap
    }

    private fun drawSubMeshOnGl(call: GlSubMeshCall, isMaskPass: Boolean) {
        val prog = if (isMaskPass) maskProgram else meshProgram
        val buf = call.meshBuf
        val strideBytes = buf.strideFloats * 4

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buf.vboId)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buf.iboId)

        val aObjPos = GLES20.glGetAttribLocation(prog, "aObjPos")
        GLES20.glEnableVertexAttribArray(aObjPos)
        GLES20.glVertexAttribPointer(aObjPos, 3, GLES20.GL_FLOAT, false, strideBytes, 0)

        val aUv = GLES20.glGetAttribLocation(prog, "aUv")
        if (aUv >= 0) {
            GLES20.glEnableVertexAttribArray(aUv)
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, strideBytes, 6 * 4)
        }

        // Camera & object matrix uniforms (only lightweight matrices updated per frame)
        GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(prog, "uObjRotScale"), 1, false, call.objRotMat3, 0)
        GLES20.glUniform3f(
            GLES20.glGetUniformLocation(prog, "uObjTransMinusPan"),
            call.objTranslateMinusPanX,
            call.objTranslateMinusPanY,
            call.objTranslateZ
        )
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(prog, "uCamTrig"),
            call.camYawSin,
            call.camYawCos,
            call.camPitchSin,
            call.camPitchCos
        )
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(prog, "uCamRollDist"),
            call.camRollSin,
            call.camRollCos,
            call.camDist,
            0f
        )
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(prog, "uViewport"),
            call.vpCx,
            call.vpCy,
            call.outW,
            call.outH
        )
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uZFilterActive"), if (call.zFilterActive) 1 else 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uZLimits"), call.zNearLimit, call.zFarLimit)

        if (!isMaskPass) {
            val aObjNorm = GLES20.glGetAttribLocation(prog, "aObjNorm")
            if (aObjNorm >= 0) {
                GLES20.glEnableVertexAttribArray(aObjNorm)
                GLES20.glVertexAttribPointer(aObjNorm, 3, GLES20.GL_FLOAT, false, strideBytes, 3 * 4)
            }
            val aBary = GLES20.glGetAttribLocation(prog, "aBary")
            if (aBary >= 0) {
                if (buf.useWireframe) {
                    GLES20.glEnableVertexAttribArray(aBary)
                    GLES20.glVertexAttribPointer(aBary, 3, GLES20.GL_FLOAT, false, strideBytes, 8 * 4)
                } else {
                    GLES20.glDisableVertexAttribArray(aBary)
                    GLES20.glVertexAttrib3f(aBary, 0.5f, 0.5f, 0.5f)
                }
            }

            GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(prog, "uNormMat"), 1, false, call.normMat3, 0)
            GLES20.glUniform3f(GLES20.glGetUniformLocation(prog, "uLightDir"), call.lightDirX, call.lightDirY, call.lightDirZ)
            GLES20.glUniform4f(
                GLES20.glGetUniformLocation(prog, "uLightParams"),
                call.effAmbient,
                call.effLightIntensity,
                call.effEmissive,
                call.effRim
            )
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uShaderMode"), call.effShader)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uHasTex"), if (call.hasTex) 1 else 0)
            GLES20.glUniform3f(
                GLES20.glGetUniformLocation(prog, "uSolidColor"),
                call.baseColorR * call.tintR * call.lightR,
                call.baseColorG * call.tintG * call.lightG,
                call.baseColorB * call.tintB * call.lightB
            )
            GLES20.glUniform3f(
                GLES20.glGetUniformLocation(prog, "uTintLight"),
                call.tintR * call.lightR,
                call.tintG * call.lightG,
                call.tintB * call.lightB
            )
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uTintAlpha"), call.tintA)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uEmissive"), call.effEmissive)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uCelSteps"), call.celSteps)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uBrushStrength"), call.brushStrength)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uBrushStepPx"), max(3.5f, 11f - call.brushDensity * 7f))
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uNoiseAmt"), call.noiseAmt)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uNoiseScale"), call.noiseScale)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uSelected"), if (call.isSelected) 1 else 0)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uWireDots"), if (call.isWireframeDots) 1 else 0)
            if (call.hasTex) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, call.texId)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTexture"), 0)
            }
        } else {
            GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uHasTex"), if (call.hasTex) 1 else 0)
            if (call.hasTex) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, call.texId)
                GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTexture"), 0)
            }
        }

        GLES20.glDrawElements(GLES20.GL_TRIANGLES, buf.indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun drawOutlineQuad(outW: Int, outH: Int, radiusPx: Int, colorInt: Int) {
        GLES20.glUseProgram(outlineProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskColorTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(outlineProgram, "uMaskTex"), 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(outlineProgram, "uTexelSize"), 1f / outW, 1f / outH)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(outlineProgram, "uRadius"), radiusPx)
        val a = ((colorInt ushr 24) and 0xFF) / 255f
        val r = ((colorInt ushr 16) and 0xFF) / 255f
        val g = ((colorInt ushr 8) and 0xFF) / 255f
        val b = (colorInt and 0xFF) / 255f
        GLES20.glUniform4f(GLES20.glGetUniformLocation(outlineProgram, "uOutlineColor"), r * a, g * a, b * a, a)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        val aPos = GLES20.glGetAttribLocation(outlineProgram, "aPos")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun drawInfiniteFloorGridOnGl(
        outW: Float,
        outH: Float,
        camYawDeg: Float,
        camPitchDeg: Float,
        camRollDeg: Float,
        camPanX: Float,
        camPanY: Float,
        focalPx: Float,
        vpCx: Float,
        vpCy: Float,
        worldUnitScale: Float
    ) {
        if (gridProgram == 0 || quadVbo == 0) return
        val yawRad = Math.toRadians(camYawDeg.toDouble())
        val pitchRad = Math.toRadians(camPitchDeg.toDouble())
        val rollRad = Math.toRadians(camRollDeg.toDouble())
        GLES20.glUseProgram(gridProgram)
        GLES20.glDepthMask(false)
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(gridProgram, "uCamTrig"),
            sin(yawRad).toFloat(),
            cos(yawRad).toFloat(),
            sin(pitchRad).toFloat(),
            cos(pitchRad).toFloat()
        )
        GLES20.glUniform4f(
            GLES20.glGetUniformLocation(gridProgram, "uCamRollDist"),
            sin(rollRad).toFloat(),
            cos(rollRad).toFloat(),
            focalPx.coerceAtLeast(240f),
            worldUnitScale.coerceAtLeast(0.1f)
        )
        GLES20.glUniform4f(GLES20.glGetUniformLocation(gridProgram, "uViewport"), vpCx, vpCy, outW, outH)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(gridProgram, "uPan"), camPanX, camPanY)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        val aPos = GLES20.glGetAttribLocation(gridProgram, "aPos")
        if (aPos >= 0) {
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glDepthMask(true)
    }

    private fun getOrUploadTexture(key: String, pixels: IntArray, w: Int, h: Int): Int {
        textureCache[key]?.let { return it.texId }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0

        val needed = w * h * 4
        if (texUploadBytes.size < needed) texUploadBytes = ByteArray(needed)
        if (texUploadBuf == null || texUploadBuf!!.capacity() < needed) {
            texUploadBuf = ByteBuffer.allocateDirect(needed).order(ByteOrder.nativeOrder())
        }
        val arr = texUploadBytes
        var bi = 0
        for (i in 0 until w * h) {
            val px = pixels[i]
            arr[bi++] = ((px ushr 16) and 0xFF).toByte()
            arr[bi++] = ((px ushr 8) and 0xFF).toByte()
            arr[bi++] = (px and 0xFF).toByte()
            arr[bi++] = ((px ushr 24) and 0xFF).toByte()
        }
        val buf = texUploadBuf!!
        buf.position(0)
        buf.put(arr, 0, needed)
        buf.position(0)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)

        textureCache[key] = CachedGlTexture(texId, w, h)
        return texId
    }

    fun releaseGlResourcesOnPause() {
        try {
            glExecutor.submit {
                cleanupGlOnGlThread()
            }.get(800, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {}
    }

    fun trimMemory(level: Int) {
        if (level >= 15) {
            releaseGlResourcesOnPause()
        } else {
            try {
                glExecutor.submit {
                    if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
                        clearTextureCacheOnGlThread()
                        clearMeshBufferCacheOnGlThread()
                    }
                }.get(400, TimeUnit.MILLISECONDS)
            } catch (_: Throwable) {}
        }
    }

    private fun clearTextureCacheOnGlThread() {
        if (textureCache.isNotEmpty()) {
            val ids = textureCache.values.map { it.texId }.toIntArray()
            if (ids.isNotEmpty()) {
                GLES20.glDeleteTextures(ids.size, ids, 0)
            }
            textureCache.clear()
        }
    }

    private fun clearMeshBufferCacheOnGlThread() {
        if (meshBufferCache.isNotEmpty()) {
            val ids = IntArray(meshBufferCache.size * 2)
            var idx = 0
            for (b in meshBufferCache.values) {
                ids[idx++] = b.vboId
                ids[idx++] = b.iboId
            }
            if (ids.isNotEmpty()) {
                GLES20.glDeleteBuffers(ids.size, ids, 0)
            }
            meshBufferCache.clear()
        }
    }

    private fun cleanupGlOnGlThread() {
        try {
            if (eglDisplay != null && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT && eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
                    clearTextureCacheOnGlThread()
                    clearMeshBufferCacheOnGlThread()
                    if (mainFbo != 0) {
                        GLES20.glDeleteFramebuffers(2, intArrayOf(mainFbo, maskFbo), 0)
                        GLES20.glDeleteTextures(2, intArrayOf(mainColorTex, maskColorTex), 0)
                        GLES20.glDeleteRenderbuffers(2, intArrayOf(mainDepthRb, maskDepthRb), 0)
                    }
                    if (quadVbo != 0) {
                        GLES20.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
                    }
                    if (meshProgram != 0) GLES20.glDeleteProgram(meshProgram)
                    if (maskProgram != 0) GLES20.glDeleteProgram(maskProgram)
                    if (outlineProgram != 0) GLES20.glDeleteProgram(outlineProgram)
                    if (gridProgram != 0) GLES20.glDeleteProgram(gridProgram)
                }
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != null && eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
        } catch (_: Throwable) {
        } finally {
            eglDisplay = null; eglSurface = null; eglContext = null
            meshProgram = 0; maskProgram = 0; outlineProgram = 0; gridProgram = 0
            mainFbo = 0; mainColorTex = 0; mainDepthRb = 0
            maskFbo = 0; maskColorTex = 0; maskDepthRb = 0
            quadVbo = 0; fboWidth = 0; fboHeight = 0
            readbackByteBuf = null; readbackCapBytes = 0
            texUploadBuf = null; texUploadBytes = ByteArray(0)
        }
    }

    private fun ensureFboSize(reqW: Int, reqH: Int): Boolean {
        val maxDim = HardwareCapabilitiesEngine.currentProfile.gpuTier.maxFboDim.coerceAtLeast(512)
        val w = reqW.coerceIn(1, maxDim)
        val h = reqH.coerceIn(1, maxDim)
        if (mainFbo != 0 && maskFbo != 0 && fboWidth == w && fboHeight == h) return true
        if (mainFbo != 0) {
            GLES20.glDeleteFramebuffers(2, intArrayOf(mainFbo, maskFbo), 0)
            GLES20.glDeleteTextures(2, intArrayOf(mainColorTex, maskColorTex), 0)
            GLES20.glDeleteRenderbuffers(2, intArrayOf(mainDepthRb, maskDepthRb), 0)
            mainFbo = 0; maskFbo = 0
            mainColorTex = 0; maskColorTex = 0
            mainDepthRb = 0; maskDepthRb = 0
        }
        val fbos = IntArray(2); val texs = IntArray(2); val rbs = IntArray(2)
        GLES20.glGenFramebuffers(2, fbos, 0)
        GLES20.glGenTextures(2, texs, 0)
        GLES20.glGenRenderbuffers(2, rbs, 0)

        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texs[i])
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, rbs[i])
            GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[i])
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texs[i], 0)
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, rbs[i])
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                GLES20.glDeleteFramebuffers(2, fbos, 0)
                GLES20.glDeleteTextures(2, texs, 0)
                GLES20.glDeleteRenderbuffers(2, rbs, 0)
                mainFbo = 0; maskFbo = 0
                mainColorTex = 0; maskColorTex = 0
                mainDepthRb = 0; maskDepthRb = 0
                fboWidth = 0; fboHeight = 0
                return false
            }
        }
        mainFbo = fbos[0]; maskFbo = fbos[1]
        mainColorTex = texs[0]; maskColorTex = texs[1]
        mainDepthRb = rbs[0]; maskDepthRb = rbs[1]
        fboWidth = w; fboHeight = h
        return true
    }

    private fun ensureGlInitializedOnGlThread(): Boolean {
        if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT && meshProgram != 0) {
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            return true
        }
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == null || dpy == EGL14.EGL_NO_DISPLAY) return false
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return false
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
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val numCfg = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, cfgAttribs, 0, cfgs, 0, 1, numCfg, 0) || numCfg[0] <= 0 || cfgs[0] == null) {
            EGL14.eglTerminate(dpy)
            return false
        }
        val surf = EGL14.eglCreatePbufferSurface(dpy, cfgs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (surf == null || surf == EGL14.EGL_NO_SURFACE) {
            EGL14.eglTerminate(dpy)
            return false
        }
        var ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        }
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT || !EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) {
            if (ctx != null && ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglTerminate(dpy)
            return false
        }
        val rendererStr = try { GLES20.glGetString(GLES20.GL_RENDERER) } catch (_: Throwable) { null }
        if (rendererStr.isNullOrBlank()) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglTerminate(dpy)
            return false
        }
        val mp = compileProgram(MESH_VERT_SHADER, MESH_FRAG_SHADER)
        val mkp = compileProgram(MASK_VERT_SHADER, MASK_FRAG_SHADER)
        val op = compileProgram(OUTLINE_VERT_SHADER, OUTLINE_FRAG_SHADER)
        val gp = compileProgram(GRID_VERT_SHADER, GRID_FRAG_SHADER)
        if (mp == 0 || mkp == 0 || op == 0) {
            if (mp != 0) GLES20.glDeleteProgram(mp)
            if (mkp != 0) GLES20.glDeleteProgram(mkp)
            if (op != 0) GLES20.glDeleteProgram(op)
            if (gp != 0) GLES20.glDeleteProgram(gp)
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglTerminate(dpy)
            return false
        }

        val probeTex = IntArray(1)
        val probeFbo = IntArray(1)
        GLES20.glGenTextures(1, probeTex, 0)
        GLES20.glGenFramebuffers(1, probeFbo, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, probeTex[0])
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, probeFbo[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, probeTex[0], 0)
        val fboOk = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
        val probeBuf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        if (fboOk) {
            GLES20.glViewport(0, 0, 1, 1)
            GLES20.glClearColor(1f, 0f, 1f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glReadPixels(0, 0, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, probeBuf)
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glDeleteFramebuffers(1, probeFbo, 0)
        GLES20.glDeleteTextures(1, probeTex, 0)
        val rByte = probeBuf.get(0).toInt() and 0xFF
        val gByte = probeBuf.get(1).toInt() and 0xFF
        val bByte = probeBuf.get(2).toInt() and 0xFF
        val aByte = probeBuf.get(3).toInt() and 0xFF
        if (!fboOk || rByte < 250 || gByte > 5 || bByte < 250 || aByte < 250) {
            GLES20.glDeleteProgram(mp)
            GLES20.glDeleteProgram(mkp)
            GLES20.glDeleteProgram(op)
            if (gp != 0) GLES20.glDeleteProgram(gp)
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglTerminate(dpy)
            return false
        }

        val vbos = IntArray(1)
        GLES20.glGenBuffers(1, vbos, 0)
        quadVbo = vbos[0]
        val quadData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val qBuf = ByteBuffer.allocateDirect(quadData.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quadData); position(0)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, quadData.size * 4, qBuf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        eglDisplay = dpy; eglSurface = surf; eglContext = ctx
        meshProgram = mp; maskProgram = mkp; outlineProgram = op; gridProgram = gp
        return true
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            if (s == 0) return 0
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val st = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, st, 0)
            if (st[0] == 0) {
                GLES20.glDeleteShader(s)
                return 0
            }
            return s
        }
        val vs = compile(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return 0
        }
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val st = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, st, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (st[0] == 0) {
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private const val MESH_VERT_SHADER = """
        attribute vec3 aObjPos;
        attribute vec3 aObjNorm;
        attribute vec2 aUv;
        attribute vec3 aBary;
        uniform mat3 uObjRotScale;
        uniform mat3 uNormMat;
        uniform vec3 uObjTransMinusPan;
        uniform vec4 uCamTrig;
        uniform vec4 uCamRollDist;
        uniform vec4 uViewport;
        uniform vec3 uLightDir;
        uniform vec4 uLightParams;
        varying float vClipZ;
        varying float vWorldZ;
        varying vec2 vUv;
        varying float vShade;
        varying float vRim;
        varying vec3 vBary;
        void main() {
            vec3 w = (uObjRotScale * aObjPos) + uObjTransMinusPan;
            vWorldZ = w.z;
            vec3 nw = uNormMat * aObjNorm;
            float sinY = uCamTrig.x;
            float cosY = uCamTrig.y;
            float sinP = uCamTrig.z;
            float cosP = uCamTrig.w;
            float rx = w.x * cosY - w.z * sinY;
            float rz = w.x * sinY + w.z * cosY;
            float ry = w.y * cosP - rz * sinP;
            float rz2 = w.y * sinP + rz * cosP;
            float camDist = uCamRollDist.z;
            float rawClipZ = camDist + rz2;
            float depth = max(rawClipZ, 24.0);
            float pScale = camDist / depth;
            float sx2d = rx * pScale;
            float sy2d = ry * pScale;
            float sinR = uCamRollDist.x;
            float cosR = uCamRollDist.y;
            float finalX = uViewport.x + (sx2d * cosR - sy2d * sinR);
            float finalY = uViewport.y + (sx2d * sinR + sy2d * cosR);
            float ndcX = (finalX * 2.0 / uViewport.z) - 1.0;
            float ndcY = (finalY * 2.0 / uViewport.w) - 1.0;
            float nearZ = 24.0;
            float farZ = 24000.0;
            float clipZOut = (depth * (farZ + nearZ) - (2.0 * farZ * nearZ)) / (farZ - nearZ);
            gl_Position = vec4(ndcX * depth, ndcY * depth, clipZOut, depth);
            vClipZ = rawClipZ;
            vUv = aUv;
            float dotKey = dot(nw, uLightDir);
            float viewRz = nw.x * sinY + nw.z * cosY;
            float viewNz = clamp(nw.y * sinP + viewRz * cosP, -1.0, 1.0);
            vRim = pow(clamp(1.0 - abs(viewNz), 0.0, 1.0), 2.2) * uLightParams.w;
            float hemi = clamp((-nw.y) * 0.5 + 0.5, 0.0, 1.0);
            vShade = clamp(uLightParams.x + hemi * 0.14 + max(0.0, dotKey) * 0.62 * uLightParams.y + uLightParams.z * 0.55, 0.12, 1.35);
            vBary = aBary;
        }
    """

    private const val MESH_FRAG_SHADER = """
        precision mediump float;
        varying float vClipZ;
        varying float vWorldZ;
        varying vec2 vUv;
        varying float vShade;
        varying float vRim;
        varying vec3 vBary;
        uniform int uZFilterActive;
        uniform vec2 uZLimits;
        uniform int uShaderMode;
        uniform int uHasTex;
        uniform sampler2D uTexture;
        uniform vec3 uSolidColor;
        uniform vec3 uTintLight;
        uniform float uTintAlpha;
        uniform float uEmissive;
        uniform float uCelSteps;
        uniform float uBrushStrength;
        uniform float uBrushStepPx;
        uniform float uNoiseAmt;
        uniform float uNoiseScale;
        uniform int uSelected;
        uniform int uWireDots;
        void main() {
            if (vClipZ < 24.0) discard;
            if (uZFilterActive == 1 && (vWorldZ < uZLimits.x || vWorldZ > uZLimits.y)) discard;
            float shadeVal = 1.0;
            if (uShaderMode == 3) {
                shadeVal = 1.0;
            } else if (uShaderMode == 4) {
                shadeVal = clamp(vShade * 0.35 + 0.15, 0.15, 0.55);
            } else if (uShaderMode == 1) {
                float q = floor(clamp(vShade, 0.0, 1.15) * uCelSteps) / uCelSteps;
                shadeVal = clamp(0.32 + q * 0.72 + (vRim > 0.32 ? 0.24 : 0.0), 0.28, 1.25);
            } else if (uShaderMode == 2) {
                float q = floor(clamp(vShade, 0.0, 1.15) * uCelSteps) / uCelSteps;
                float diag = (gl_FragCoord.x + gl_FragCoord.y * 0.65) / uBrushStepPx;
                float strokeWave = abs(diag - floor(diag) - 0.5) * 2.0;
                float shadowBoost = (q < 0.55) ? (1.0 - strokeWave * uBrushStrength * 0.52) : (1.0 - strokeWave * uBrushStrength * 0.12);
                shadeVal = clamp((0.34 + q * 0.72) * shadowBoost + (vRim > 0.30 ? 0.22 : 0.0), 0.22, 1.25);
            } else {
                shadeVal = clamp(vShade + vRim * 0.35, 0.18, 1.25);
            }
            if (uNoiseAmt > 0.01) {
                float nx = floor(gl_FragCoord.x * uNoiseScale * 0.45);
                float ny = floor(gl_FragCoord.y * uNoiseScale * 0.45);
                float n = fract(sin(nx * 12.9898 + ny * 78.233) * 43758.5453);
                shadeVal = clamp(shadeVal * (1.0 - uNoiseAmt * 0.35 + n * uNoiseAmt * 0.5), 0.15, 1.4);
            }
            bool isWireEdge = (uShaderMode == 4) && (vBary.x < 0.05 || vBary.y < 0.05 || vBary.z < 0.05);
            bool isVertexDot = (uWireDots == 1) && (vBary.x > 0.90 || vBary.y > 0.90 || vBary.z > 0.90);
            if (isVertexDot) {
                gl_FragColor = vec4(vec3(1.0, 0.666, 0.0) * uTintAlpha, uTintAlpha);
                return;
            }
            if (isWireEdge) {
                gl_FragColor = vec4(vec3(0.0, 0.898, 1.0) * uTintAlpha, uTintAlpha);
                return;
            }
            vec3 outRgb;
            float outA = uTintAlpha;
            if (uHasTex == 1) {
                vec4 texel = texture2D(uTexture, fract(vUv));
                if (texel.a * 255.0 <= 5.0) discard;
                outRgb = texel.rgb * uTintLight * shadeVal;
                if (uEmissive > 0.02) {
                    outRgb += texel.rgb * uEmissive * 0.45;
                }
                outA *= texel.a;
            } else {
                outRgb = uSolidColor * shadeVal;
            }
            if (uSelected == 1) {
                outRgb = outRgb * 0.88 + vec3(0.12, 0.08, 0.0);
            }
            outRgb = clamp(outRgb, 0.0, 1.0);
            gl_FragColor = vec4(outRgb * outA, outA);
        }
    """

    private const val MASK_VERT_SHADER = """
        attribute vec3 aObjPos;
        attribute vec2 aUv;
        uniform mat3 uObjRotScale;
        uniform vec3 uObjTransMinusPan;
        uniform vec4 uCamTrig;
        uniform vec4 uCamRollDist;
        uniform vec4 uViewport;
        varying float vClipZ;
        varying float vWorldZ;
        varying vec2 vUv;
        void main() {
            vec3 w = (uObjRotScale * aObjPos) + uObjTransMinusPan;
            vWorldZ = w.z;
            float sinY = uCamTrig.x;
            float cosY = uCamTrig.y;
            float sinP = uCamTrig.z;
            float cosP = uCamTrig.w;
            float rx = w.x * cosY - w.z * sinY;
            float rz = w.x * sinY + w.z * cosY;
            float ry = w.y * cosP - rz * sinP;
            float rz2 = w.y * sinP + rz * cosP;
            float camDist = uCamRollDist.z;
            float rawClipZ = camDist + rz2;
            float depth = max(rawClipZ, 24.0);
            float pScale = camDist / depth;
            float sx2d = rx * pScale;
            float sy2d = ry * pScale;
            float sinR = uCamRollDist.x;
            float cosR = uCamRollDist.y;
            float finalX = uViewport.x + (sx2d * cosR - sy2d * sinR);
            float finalY = uViewport.y + (sx2d * sinR + sy2d * cosR);
            float ndcX = (finalX * 2.0 / uViewport.z) - 1.0;
            float ndcY = (finalY * 2.0 / uViewport.w) - 1.0;
            float nearZ = 24.0;
            float farZ = 24000.0;
            float clipZOut = (depth * (farZ + nearZ) - (2.0 * farZ * nearZ)) / (farZ - nearZ);
            gl_Position = vec4(ndcX * depth, ndcY * depth, clipZOut, depth);
            vClipZ = rawClipZ;
            vUv = aUv;
        }
    """

    private const val MASK_FRAG_SHADER = """
        precision mediump float;
        varying float vClipZ;
        varying float vWorldZ;
        varying vec2 vUv;
        uniform int uZFilterActive;
        uniform vec2 uZLimits;
        uniform int uHasTex;
        uniform sampler2D uTexture;
        void main() {
            if (vClipZ < 24.0) discard;
            if (uZFilterActive == 1 && (vWorldZ < uZLimits.x || vWorldZ > uZLimits.y)) discard;
            if (uHasTex == 1) {
                if (texture2D(uTexture, fract(vUv)).a * 255.0 <= 5.0) discard;
            }
            gl_FragColor = vec4(1.0, 1.0, 1.0, 1.0);
        }
    """

    private const val OUTLINE_VERT_SHADER = """
        attribute vec2 aPos;
        varying vec2 vScreenUv;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
            vScreenUv = aPos * 0.5 + 0.5;
        }
    """

    private const val OUTLINE_FRAG_SHADER = """
        precision mediump float;
        varying vec2 vScreenUv;
        uniform sampler2D uMaskTex;
        uniform vec2 uTexelSize;
        uniform int uRadius;
        uniform vec4 uOutlineColor;
        void main() {
            if (texture2D(uMaskTex, vScreenUv).a > 0.5) discard;
            int r2 = uRadius * uRadius + 1;
            bool hit = false;
            for (int oy = -5; oy <= 5; oy++) {
                if (oy < -uRadius || oy > uRadius) continue;
                for (int ox = -5; ox <= 5; ox++) {
                    if (ox < -uRadius || ox > uRadius) continue;
                    if (ox * ox + oy * oy <= r2) {
                        vec2 sampleUv = clamp(vScreenUv + vec2(float(ox), float(oy)) * uTexelSize, 0.0, 1.0);
                        if (texture2D(uMaskTex, sampleUv).a > 0.5) {
                            hit = true;
                            break;
                        }
                    }
                }
                if (hit) break;
            }
            if (!hit) discard;
            gl_FragColor = uOutlineColor;
        }
    """

    private const val GRID_VERT_SHADER = """
        attribute vec2 aPos;
        varying vec2 vScreenPx;
        uniform vec4 uViewport;
        void main() {
            gl_Position = vec4(aPos, 0.999, 1.0);
            vec2 uv = aPos * 0.5 + 0.5;
            vScreenPx = vec2(uv.x * uViewport.z, (1.0 - uv.y) * uViewport.w);
        }
    """

    private const val GRID_FRAG_SHADER = """
        precision mediump float;
        varying vec2 vScreenPx;
        uniform vec4 uCamTrig;
        uniform vec4 uCamRollDist;
        uniform vec4 uViewport;
        uniform vec2 uPan;
        void main() {
            float sx = vScreenPx.x - uViewport.x;
            float sy = vScreenPx.y - uViewport.y;
            float sinR = uCamRollDist.x;
            float cosR = uCamRollDist.y;
            float camDist = uCamRollDist.z;
            float unitScale = uCamRollDist.w;
            float ux = sx * cosR + sy * sinR;
            float uy = -sx * sinR + sy * cosR;
            float sinP = uCamTrig.z;
            float cosP = uCamTrig.w;
            float denom = uy * cosP - camDist * sinP;
            if (denom <= 2.0) discard;
            float rz = (camDist * cosP * (120.0 * unitScale) + uy * sinP * (120.0 * unitScale)) / denom;
            float wx = (ux * (camDist + rz)) / camDist + uPan.x;
            float wz = ((camDist + rz) * sinP - uy * cosP) / max(0.05, abs(denom));
            float sinY = uCamTrig.x;
            float cosY = uCamTrig.y;
            float gx = (wx * cosY + rz * sinY) / max(10.0, 90.0 * unitScale);
            float gz = (-wx * sinY + rz * cosY) / max(10.0, 90.0 * unitScale);
            float fx = abs(fract(gx - 0.5) - 0.5);
            float fz = abs(fract(gz - 0.5) - 0.5);
            float line = smoothstep(0.045, 0.012, min(fx, fz));
            float distFade = clamp(1.0 - length(vec2(gx, gz)) * 0.055, 0.0, 1.0);
            if (line * distFade <= 0.01) discard;
            vec3 col = vec3(0.45, 0.55, 0.72);
            if (abs(gz) < 0.06) col = vec3(0.95, 0.30, 0.35);
            else if (abs(gx) < 0.06) col = vec3(0.25, 0.65, 0.98);
            float a = line * distFade * 0.38;
            gl_FragColor = vec4(col * a, a);
        }
    """
}

