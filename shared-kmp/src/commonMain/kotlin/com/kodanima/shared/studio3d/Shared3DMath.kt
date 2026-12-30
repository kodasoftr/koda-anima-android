package com.kodanima.shared.studio3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin 3D math, camera projection, Blinn-Phong / normal shading, backface culling,
 * and painter-sorted triangle pipeline shared by Android (`:app`), Windows, and Linux (`:desktop-app`).
 */
object Shared3DMath {

    fun degToRad(deg: Float): Float = (deg * (PI / 180.0)).toFloat()

    fun dot(a: SharedVec3, b: SharedVec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

    fun cross(a: SharedVec3, b: SharedVec3): SharedVec3 = SharedVec3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    )

    fun normalize(v: SharedVec3): SharedVec3 {
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        return if (len < 1e-6f) SharedVec3(0f, 1f, 0f) else SharedVec3(v.x / len, v.y / len, v.z / len)
    }

    fun lightDirection(light: Shared3DLight): SharedVec3 {
        val az = degToRad(light.azimuthDeg)
        val el = degToRad(light.elevationDeg)
        val cosEl = cos(el)
        return normalize(SharedVec3(cosEl * sin(az), sin(el), cosEl * cos(az)))
    }

    fun cameraPosition(cam: Shared3DCamera): SharedVec3 {
        val yaw = degToRad(cam.yawDeg)
        val pitch = degToRad(cam.pitchDeg.coerceIn(-85f, 85f))
        val d = cam.distance.coerceIn(1.2f, 60f)
        val cosP = cos(pitch)
        return SharedVec3(
            cam.targetX + d * cosP * sin(yaw),
            cam.targetY + d * sin(pitch),
            cam.targetZ + d * cosP * cos(yaw)
        )
    }

    fun transformLocalToWorld(v: SharedVec3, obj: Shared3DObject): SharedVec3 {
        // Scale
        var x = v.x * obj.scaleX
        var y = v.y * obj.scaleY
        var z = v.z * obj.scaleZ
        // Rotate X
        val rx = degToRad(obj.rotXDeg)
        val cx = cos(rx); val sx = sin(rx)
        val y1 = y * cx - z * sx
        val z1 = y * sx + z * cx
        y = y1; z = z1
        // Rotate Y
        val ry = degToRad(obj.rotYDeg)
        val cy = cos(ry); val sy = sin(ry)
        val x2 = x * cy + z * sy
        val z2 = -x * sy + z * cy
        x = x2; z = z2
        // Rotate Z
        val rz = degToRad(obj.rotZDeg)
        val cz = cos(rz); val sz = sin(rz)
        val x3 = x * cz - y * sz
        val y3 = x * sz + y * cz
        return SharedVec3(x3 + obj.posX, y3 + obj.posY, z + obj.posZ)
    }

    fun projectWorldPoint(
        world: SharedVec3,
        cam: Shared3DCamera,
        viewportW: Float,
        viewportH: Float
    ): SharedVec3? {
        val eye = cameraPosition(cam)
        val target = SharedVec3(cam.targetX, cam.targetY, cam.targetZ)
        val forward = normalize(target - eye)
        val worldUp = SharedVec3(0f, 1f, 0f)
        val right = normalize(cross(forward, worldUp))
        val up = cross(right, forward)

        val rel = world - eye
        val cx = dot(rel, right)
        val cy = dot(rel, up)
        val cz = dot(rel, forward)
        if (cz <= 0.12f) return null

        val f = 1f / tan(degToRad(cam.fovDeg.coerceIn(15f, 110f)) * 0.5f)
        val halfH = viewportH * 0.5f
        val sx = viewportW * 0.5f + (cx * f / cz) * halfH
        val sy = halfH - (cy * f / cz) * halfH
        return SharedVec3(sx, sy, cz)
    }

    fun buildRenderList(
        objects: List<Shared3DObject>,
        selectedId: String?,
        cam: Shared3DCamera,
        light: Shared3DLight,
        shadingMode: Shared3DShadingMode,
        viewportW: Float,
        viewportH: Float,
        objectTextures: Map<String, SharedTextureCanvas> = emptyMap()
    ): List<SharedProjectedTriangle> {
        if (viewportW < 8f || viewportH < 8f) return emptyList()
        val eye = cameraPosition(cam)
        val lightDir = lightDirection(light)
        val out = ArrayList<SharedProjectedTriangle>(objects.size * 64)

        for (obj in objects) {
            if (!obj.visible) continue
            val isSelected = obj.id == selectedId
            val mesh = obj.mesh
            val tex = objectTextures[obj.id]
            val worldVerts = Array(mesh.vertices.size) { i -> transformLocalToWorld(mesh.vertices[i], obj) }
            val projVerts = Array(worldVerts.size) { i -> projectWorldPoint(worldVerts[i], cam, viewportW, viewportH) }

            val fallbackR = ((obj.material.baseColorArgb ushr 16) and 0xFF) / 255f
            val fallbackG = ((obj.material.baseColorArgb ushr 8) and 0xFF) / 255f
            val fallbackB = (obj.material.baseColorArgb and 0xFF) / 255f
            val wireArgb = if (isSelected) 0xFF00E5FF.toInt() else 0x8814161E.toInt()

            for (face in mesh.faces) {
                val idxs = face.indices
                val uvIdxs = face.uvIndices
                if (idxs.size < 3) continue
                val i0 = idxs[0]
                if (i0 !in worldVerts.indices) continue

                for (t in 1 until idxs.lastIndex) {
                    val i1 = idxs[t]
                    val i2 = idxs[t + 1]
                    if (i1 !in worldVerts.indices || i2 !in worldVerts.indices) continue
                    val p0 = projVerts[i0] ?: continue
                    val p1 = projVerts[i1] ?: continue
                    val p2 = projVerts[i2] ?: continue

                    val w0 = worldVerts[i0]
                    val w1 = worldVerts[i1]
                    val w2 = worldVerts[i2]
                    val e1 = w1 - w0
                    val e2 = w2 - w0
                    val normal = normalize(cross(e1, e2))

                    val center = SharedVec3((w0.x + w1.x + w2.x) / 3f, (w0.y + w1.y + w2.y) / 3f, (w0.z + w1.z + w2.z) / 3f)
                    val viewDir = normalize(eye - center)
                    if (!obj.material.doubleSided && shadingMode != Shared3DShadingMode.WIREFRAME) {
                        if (dot(normal, viewDir) <= -0.02f) continue
                    }

                    val fillArgb = when (shadingMode) {
                        Shared3DShadingMode.WIREFRAME -> 0x00000000
                        Shared3DShadingMode.NORMALS -> {
                            val nr = ((normal.x * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt()
                            val ng = ((normal.y * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt()
                            val nb = ((normal.z * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).roundToInt()
                            (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                        }
                        else -> {
                            val uv0 = if (tex != null && uvIdxs.isNotEmpty()) mesh.uvs.getOrNull(uvIdxs[0]) else null
                            val uv1 = if (tex != null && uvIdxs.size > t) mesh.uvs.getOrNull(uvIdxs[t]) else null
                            val uv2 = if (tex != null && uvIdxs.size > t + 1) mesh.uvs.getOrNull(uvIdxs[t + 1]) else null
                            val baseR: Float
                            val baseG: Float
                            val baseB: Float
                            if (tex != null && uv0 != null && uv1 != null && uv2 != null) {
                                val sampled = tex.sampleUv((uv0.u + uv1.u + uv2.u) / 3f, (uv0.v + uv1.v + uv2.v) / 3f)
                                baseR = ((sampled ushr 16) and 0xFF) / 255f
                                baseG = ((sampled ushr 8) and 0xFF) / 255f
                                baseB = (sampled and 0xFF) / 255f
                            } else {
                                baseR = fallbackR
                                baseG = fallbackG
                                baseB = fallbackB
                            }
                            val ndl = max(0f, if (obj.material.doubleSided) abs(dot(normal, lightDir)) else dot(normal, lightDir))
                            val halfVec = normalize(lightDir + viewDir)
                            val specPower = (1f - obj.material.roughness.coerceIn(0.05f, 0.98f)) * 48f + 4f
                            val spec = max(0f, dot(normal, halfVec)).pow(specPower) * (0.25f + obj.material.metallic * 0.75f) * light.intensity
                            val shade = (light.ambient + ndl * light.intensity * 0.85f).coerceIn(0.08f, 1.35f)
                            val r = ((baseR * shade + spec * (0.7f + baseR * 0.3f)).coerceIn(0f, 1f) * 255f).roundToInt()
                            val g = ((baseG * shade + spec * (0.7f + baseG * 0.3f)).coerceIn(0f, 1f) * 255f).roundToInt()
                            val b = ((baseB * shade + spec * (0.7f + baseB * 0.3f)).coerceIn(0f, 1f) * 255f).roundToInt()
                            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }

                    val stroke = when (shadingMode) {
                        Shared3DShadingMode.WIREFRAME -> if (isSelected) 0xFF00E5FF.toInt() else obj.material.baseColorArgb
                        Shared3DShadingMode.SOLID_WIRE -> wireArgb
                        else -> if (isSelected) 0x5500E5FF else 0x00000000
                    }

                    out.add(
                        SharedProjectedTriangle(
                            objectId = obj.id,
                            x0 = p0.x, y0 = p0.y,
                            x1 = p1.x, y1 = p1.y,
                            x2 = p2.x, y2 = p2.y,
                            avgDepth = (p0.z + p1.z + p2.z) / 3f,
                            fillArgb = fillArgb,
                            strokeArgb = stroke
                        )
                    )
                }
            }
        }

        out.sortByDescending { it.avgDepth }
        return out
    }

    /**
     * Picks the nearest visible object whose projected center or triangle bounding box contains (sx, sy).
     */
    fun pickObjectAt(
        triangles: List<SharedProjectedTriangle>,
        sx: Float,
        sy: Float
    ): String? {
        for (i in triangles.lastIndex downTo 0) {
            val t = triangles[i]
            val minX = min(t.x0, min(t.x1, t.x2))
            val maxX = max(t.x0, max(t.x1, t.x2))
            val minY = min(t.y0, min(t.y1, t.y2))
            val maxY = max(t.y0, max(t.y1, t.y2))
            if (sx in minX..maxX && sy in minY..maxY) {
                if (pointInTriangle(sx, sy, t.x0, t.y0, t.x1, t.y1, t.x2, t.y2)) {
                    return t.objectId
                }
            }
        }
        return null
    }

    private fun pointInTriangle(
        px: Float, py: Float,
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float
    ): Boolean {
        val d1 = (px - x1) * (y0 - y1) - (x0 - x1) * (py - y1)
        val d2 = (px - x2) * (y1 - y2) - (x1 - x2) * (py - y2)
        val d3 = (px - x0) * (y2 - y0) - (x2 - x0) * (py - y0)
        val hasNeg = (d1 < 0f) || (d2 < 0f) || (d3 < 0f)
        val hasPos = (d1 > 0f) || (d2 > 0f) || (d3 > 0f)
        return !(hasNeg && hasPos)
    }

    fun screenDistanceTo(ax: Float, ay: Float, bx: Float, by: Float): Float = hypot(bx - ax, by - ay)
}
