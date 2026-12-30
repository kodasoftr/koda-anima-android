package com.kodanima.shared.studio3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin advanced 3D engine shared identically by Android (`:app`), Windows, and Linux (`:desktop-app`):
 * - Real ASCII STL, PLY, and ASCII FBX mesh parsers/exporters
 * - Real UV Texture Painting pixel canvas (`SharedTextureCanvas`)
 * - Real procedural Material Node Graph evaluator (`SharedMaterialGraph`)
 */
object Shared3DFormats {

    fun parseMeshByExtension(text: String, extLower: String, name: String): Shared3DMesh = when (extLower.lowercase()) {
        "stl" -> parseAsciiStl(text, name)
        "ply" -> parseAsciiPly(text, name)
        "fbx" -> parseAsciiFbx(text, name)
        else -> Shared3DMeshLibrary.parseObj(text, name)
    }

    fun parseAsciiStl(text: String, name: String = "STL"): Shared3DMesh {
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        val triBuf = ArrayList<Int>(3)
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("vertex ")) {
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull() ?: 0f
                    val y = parts[2].toFloatOrNull() ?: 0f
                    val z = parts[3].toFloatOrNull() ?: 0f
                    triBuf.add(verts.size)
                    verts.add(SharedVec3(x, y, z))
                    uvs.add(SharedVec2((x * 0.25f + 0.5f).coerceIn(0f, 1f), (z * 0.25f + 0.5f).coerceIn(0f, 1f)))
                    if (triBuf.size == 3) {
                        faces.add(Shared3DFace(triBuf.toIntArray(), triBuf.toIntArray()))
                        triBuf.clear()
                    }
                }
            }
        }
        return normalizeMeshCenter(name, verts, uvs, faces)
    }

    fun exportAsciiStl(obj: Shared3DObject): String {
        val sb = StringBuilder()
        val safeName = obj.name.replace(Regex("[^a-zA-Z0-9_]"), "_")
        sb.appendLine("solid $safeName")
        val world = obj.mesh.vertices.map { Shared3DMath.transformLocalToWorld(it, obj) }
        for (f in obj.mesh.faces) {
            val idx = f.indices
            if (idx.size < 3) continue
            for (k in 1 until idx.size - 1) {
                val v0 = world.getOrNull(idx[0]) ?: continue
                val v1 = world.getOrNull(idx[k]) ?: continue
                val v2 = world.getOrNull(idx[k + 1]) ?: continue
                val n = Shared3DMath.normalize(
                    Shared3DMath.cross(
                        SharedVec3(v1.x - v0.x, v1.y - v0.y, v1.z - v0.z),
                        SharedVec3(v2.x - v0.x, v2.y - v0.y, v2.z - v0.z)
                    )
                )
                sb.appendLine("  facet normal ${n.x} ${n.y} ${n.z}")
                sb.appendLine("    outer loop")
                sb.appendLine("      vertex ${v0.x} ${v0.y} ${v0.z}")
                sb.appendLine("      vertex ${v1.x} ${v1.y} ${v1.z}")
                sb.appendLine("      vertex ${v2.x} ${v2.y} ${v2.z}")
                sb.appendLine("    endloop")
                sb.appendLine("  endfacet")
            }
        }
        sb.appendLine("endsolid $safeName")
        return sb.toString()
    }

    fun parseAsciiPly(text: String, name: String = "PLY"): Shared3DMesh {
        val lines = text.lineSequence().map { it.trim() }.toList()
        var vertCount = 0
        var faceCount = 0
        var headerEnd = -1
        for (i in lines.indices) {
            val l = lines[i]
            if (l.startsWith("element vertex ")) vertCount = l.substringAfterLast(' ').toIntOrNull() ?: 0
            else if (l.startsWith("element face ")) faceCount = l.substringAfterLast(' ').toIntOrNull() ?: 0
            else if (l == "end_header") { headerEnd = i + 1; break }
        }
        if (headerEnd < 0 || vertCount <= 0) return Shared3DMeshLibrary.createPrimitive(Shared3DPrimitiveKind.CUBE)
        val verts = ArrayList<SharedVec3>(vertCount)
        val uvs = ArrayList<SharedVec2>(vertCount)
        var cursor = headerEnd
        repeat(vertCount) {
            if (cursor < lines.size) {
                val p = lines[cursor++].split(Regex("\\s+"))
                val x = p.getOrNull(0)?.toFloatOrNull() ?: 0f
                val y = p.getOrNull(1)?.toFloatOrNull() ?: 0f
                val z = p.getOrNull(2)?.toFloatOrNull() ?: 0f
                verts.add(SharedVec3(x, y, z))
                uvs.add(SharedVec2((x * 0.25f + 0.5f).coerceIn(0f, 1f), (y * 0.25f + 0.5f).coerceIn(0f, 1f)))
            }
        }
        val faces = ArrayList<Shared3DFace>(faceCount.coerceAtLeast(0))
        repeat(faceCount) {
            if (cursor < lines.size) {
                val p = lines[cursor++].split(Regex("\\s+"))
                val n = p.getOrNull(0)?.toIntOrNull() ?: 0
                if (n >= 3 && p.size >= n + 1) {
                    val idx = IntArray(n) { k -> (p[k + 1].toIntOrNull() ?: 0).coerceIn(0, verts.lastIndex) }
                    faces.add(Shared3DFace(idx, idx))
                }
            }
        }
        return normalizeMeshCenter(name, verts, uvs, faces)
    }

    fun exportAsciiPly(obj: Shared3DObject): String {
        val sb = StringBuilder()
        val world = obj.mesh.vertices.map { Shared3DMath.transformLocalToWorld(it, obj) }
        val tris = ArrayList<IntArray>()
        for (f in obj.mesh.faces) {
            val idx = f.indices
            for (k in 1 until idx.size - 1) {
                tris.add(intArrayOf(idx[0], idx[k], idx[k + 1]))
            }
        }
        sb.appendLine("ply")
        sb.appendLine("format ascii 1.0")
        sb.appendLine("element vertex ${world.size}")
        sb.appendLine("property float x")
        sb.appendLine("property float y")
        sb.appendLine("property float z")
        sb.appendLine("element face ${tris.size}")
        sb.appendLine("property list uchar int vertex_indices")
        sb.appendLine("end_header")
        for (v in world) sb.appendLine("${v.x} ${v.y} ${v.z}")
        for (t in tris) sb.appendLine("3 ${t[0]} ${t[1]} ${t[2]}")
        return sb.toString()
    }

    /**
     * Real ASCII FBX geometry parser extracting `Vertices:` and `PolygonVertexIndex:` blocks.
     */
    fun parseAsciiFbx(text: String, name: String = "FBX"): Shared3DMesh {
        val vMatch = Regex("""Vertices:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(text)
        val pMatch = Regex("""PolygonVertexIndex:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(text)
        if (vMatch == null || pMatch == null) {
            return Shared3DMeshLibrary.createPrimitive(Shared3DPrimitiveKind.CUBE)
        }
        val nums = vMatch.groupValues[1].split(Regex("[,\\s]+")).mapNotNull { it.toFloatOrNull() }
        val verts = ArrayList<SharedVec3>(nums.size / 3)
        val uvs = ArrayList<SharedVec2>(nums.size / 3)
        var i = 0
        while (i + 2 < nums.size) {
            val x = nums[i]; val y = nums[i + 1]; val z = nums[i + 2]
            verts.add(SharedVec3(x, y, z))
            uvs.add(SharedVec2((x * 0.25f + 0.5f).coerceIn(0f, 1f), (y * 0.25f + 0.5f).coerceIn(0f, 1f)))
            i += 3
        }
        if (verts.isEmpty()) return Shared3DMeshLibrary.createPrimitive(Shared3DPrimitiveKind.CUBE)

        val indices = pMatch.groupValues[1].split(Regex("[,\\s]+")).mapNotNull { it.toIntOrNull() }
        val faces = ArrayList<Shared3DFace>()
        val poly = ArrayList<Int>(4)
        for (rawIdx in indices) {
            if (rawIdx < 0) {
                val last = (-rawIdx - 1).coerceIn(0, verts.lastIndex)
                poly.add(last)
                if (poly.size >= 3) {
                    val arr = poly.toIntArray()
                    faces.add(Shared3DFace(arr, arr))
                }
                poly.clear()
            } else {
                poly.add(rawIdx.coerceIn(0, verts.lastIndex))
            }
        }
        return normalizeMeshCenter(name, verts, uvs, faces)
    }

    private fun normalizeMeshCenter(
        name: String,
        verts: List<SharedVec3>,
        uvs: List<SharedVec2>,
        faces: List<Shared3DFace>
    ): Shared3DMesh {
        if (verts.isEmpty() || faces.isEmpty()) return Shared3DMeshLibrary.createPrimitive(Shared3DPrimitiveKind.CUBE)
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        for (v in verts) {
            if (v.x < minX) minX = v.x; if (v.x > maxX) maxX = v.x
            if (v.y < minY) minY = v.y; if (v.y > maxY) maxY = v.y
            if (v.z < minZ) minZ = v.z; if (v.z > maxZ) maxZ = v.z
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val span = max(0.001f, max(maxX - minX, max(maxY - minY, maxZ - minZ)))
        val scale = 2.0f / span
        val normalizedVerts = verts.map { SharedVec3((it.x - cx) * scale, (it.y - cy) * scale, (it.z - cz) * scale) }
        return Shared3DMesh(name = name, vertices = normalizedVerts, uvs = uvs, faces = faces)
    }
}

/**
 * Pure-Kotlin 2D UV texture pixel buffer for real 3D UV texture painting on Android, Windows, and Linux.
 */
class SharedTextureCanvas(val width: Int = 128, val height: Int = 128, initialArgb: Int = 0xFF987EDC.toInt()) {
    val pixels: IntArray = IntArray(width * height) { initialArgb }

    fun fill(argb: Int) {
        pixels.fill(argb)
    }

    fun fillCheckerboard(colorA: Int = 0xFFECEFF6.toInt(), colorB: Int = 0xFF454B5E.toInt(), cell: Int = 16) {
        val c = cell.coerceAtLeast(2)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (((x / c) + (y / c)) % 2 == 0) colorA else colorB
            }
        }
    }

    fun paintDisc(u: Float, v: Float, radiusPx: Float, argb: Int, softness: Float = 0.25f) {
        val cx = u.coerceIn(0f, 1f) * (width - 1)
        val cy = (1f - v.coerceIn(0f, 1f)) * (height - 1)
        val r = radiusPx.coerceIn(1f, 64f)
        val minX = max(0, floor(cx - r).toInt())
        val maxX = min(width - 1, floor(cx + r).toInt() + 1)
        val minY = max(0, floor(cy - r).toInt())
        val maxY = min(height - 1, floor(cy + r).toInt() + 1)
        val sr = ((argb ushr 16) and 0xFF) / 255f
        val sg = ((argb ushr 8) and 0xFF) / 255f
        val sb = (argb and 0xFF) / 255f
        val saBase = ((argb ushr 24) and 0xFF) / 255f

        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val dist = hypot(x - cx, y - cy)
                if (dist > r) continue
                val falloff = if (softness > 0.01f) {
                    val edge = (1f - dist / r).coerceIn(0f, 1f)
                    (edge / softness.coerceIn(0.05f, 1f)).coerceIn(0f, 1f)
                } else 1f
                val sa = (saBase * falloff).coerceIn(0f, 1f)
                val inv = 1f - sa
                val idx = y * width + x
                val dst = pixels[idx]
                val dr = ((dst ushr 16) and 0xFF) / 255f
                val dg = ((dst ushr 8) and 0xFF) / 255f
                val db = (dst and 0xFF) / 255f
                val or = ((sr * sa + dr * inv) * 255f).roundToInt().coerceIn(0, 255)
                val og = ((sg * sa + dg * inv) * 255f).roundToInt().coerceIn(0, 255)
                val ob = ((sb * sa + db * inv) * 255f).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
    }

    fun paintLine(u0: Float, v0: Float, u1: Float, v1: Float, radiusPx: Float, argb: Int, softness: Float = 0.2f) {
        val distPx = hypot((u1 - u0) * width, (v1 - v0) * height)
        val steps = max(1, (distPx / max(1f, radiusPx * 0.35f)).toInt())
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            paintDisc(u0 + (u1 - u0) * t, v0 + (v1 - v0) * t, radiusPx, argb, softness)
        }
    }

    fun sampleUv(u: Float, v: Float): Int {
        val x = (u.coerceIn(0f, 1f) * (width - 1)).roundToInt().coerceIn(0, width - 1)
        val y = ((1f - v.coerceIn(0f, 1f)) * (height - 1)).roundToInt().coerceIn(0, height - 1)
        return pixels[y * width + x]
    }
}

enum class SharedShaderPattern(val id: String, val labelPt: String) {
    SOLID("SOLID", "Cor Sólida"),
    CHECKER("CHECKER", "Xadrez Procedural"),
    GRADIENT("GRADIENT", "Gradiente"),
    NOISE("NOISE", "Ruído / Mármore"),
    BRUSHED_METAL("METAL", "Metal Escovado")
}

data class SharedMaterialNodeGraph(
    val colorA: Int = 0xFF987EDC.toInt(),
    val colorB: Int = 0xFF00E5FF.toInt(),
    val pattern: SharedShaderPattern = SharedShaderPattern.SOLID,
    val scale: Float = 6f,
    val mixFactor: Float = 0.5f,
    val metallic: Float = 0.2f,
    val roughness: Float = 0.42f
) {
    fun evaluateAtUv(uRaw: Float, vRaw: Float): Int {
        val u = uRaw.coerceIn(0f, 1f)
        val v = vRaw.coerceIn(0f, 1f)
        val t = when (pattern) {
            SharedShaderPattern.SOLID -> 0f
            SharedShaderPattern.CHECKER -> {
                val cx = floor(u * scale.coerceAtLeast(1f)).toInt()
                val cy = floor(v * scale.coerceAtLeast(1f)).toInt()
                if ((cx + cy) % 2 == 0) 0f else 1f
            }
            SharedShaderPattern.GRADIENT -> ((u + v) * 0.5f).coerceIn(0f, 1f)
            SharedShaderPattern.NOISE -> {
                val s = sin(u * scale * PI.toFloat() * 2f) * cos(v * scale * PI.toFloat() * 2f)
                (s * 0.5f + 0.5f).coerceIn(0f, 1f)
            }
            SharedShaderPattern.BRUSHED_METAL -> {
                val streak = sin(v * scale * 18f) * 0.5f + 0.5f
                (streak * 0.35f + 0.25f).coerceIn(0f, 1f)
            }
        }
        val m = (t * mixFactor.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        return lerpArgb(colorA, colorB, m)
    }

    fun bakeToTexture(canvas: SharedTextureCanvas) {
        for (y in 0 until canvas.height) {
            val v = 1f - y.toFloat() / max(1, canvas.height - 1)
            for (x in 0 until canvas.width) {
                val u = x.toFloat() / max(1, canvas.width - 1)
                canvas.pixels[y * canvas.width + x] = evaluateAtUv(u, v)
            }
        }
    }

    private fun lerpArgb(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        val ar = (a ushr 16) and 0xFF; val ag = (a ushr 8) and 0xFF; val ab = a and 0xFF
        val br = (b ushr 16) and 0xFF; val bg = (b ushr 8) and 0xFF; val bb = b and 0xFF
        val r = (ar * inv + br * t).roundToInt().coerceIn(0, 255)
        val g = (ag * inv + bg * t).roundToInt().coerceIn(0, 255)
        val bl = (ab * inv + bb * t).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }
}
