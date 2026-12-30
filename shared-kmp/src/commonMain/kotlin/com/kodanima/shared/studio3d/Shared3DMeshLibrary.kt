package com.kodanima.shared.studio3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural 3D primitive mesh generator and real Wavefront `.obj` parser/exporter.
 * Shared identically by Android (`:app`), Windows, and Linux (`:desktop-app`).
 */
object Shared3DMeshLibrary {

    fun createPrimitive(kind: Shared3DPrimitiveKind): Shared3DMesh = when (kind) {
        Shared3DPrimitiveKind.CUBE -> createCube()
        Shared3DPrimitiveKind.SPHERE -> createSphere()
        Shared3DPrimitiveKind.CYLINDER -> createCylinder()
        Shared3DPrimitiveKind.CONE -> createCone()
        Shared3DPrimitiveKind.PLANE -> createPlane()
        Shared3DPrimitiveKind.TORUS -> createTorus()
        Shared3DPrimitiveKind.PYRAMID -> createPyramid()
    }

    fun createCube(size: Float = 1.6f): Shared3DMesh {
        val h = size * 0.5f
        val v = listOf(
            SharedVec3(-h, -h, h), SharedVec3(h, -h, h), SharedVec3(h, h, h), SharedVec3(-h, h, h),
            SharedVec3(-h, -h, -h), SharedVec3(h, -h, -h), SharedVec3(h, h, -h), SharedVec3(-h, h, -h)
        )
        val uvs = listOf(SharedVec2(0f, 0f), SharedVec2(1f, 0f), SharedVec2(1f, 1f), SharedVec2(0f, 1f))
        val faces = listOf(
            Shared3DFace(intArrayOf(0, 1, 2, 3), intArrayOf(0, 1, 2, 3)),
            Shared3DFace(intArrayOf(5, 4, 7, 6), intArrayOf(0, 1, 2, 3)),
            Shared3DFace(intArrayOf(4, 0, 3, 7), intArrayOf(0, 1, 2, 3)),
            Shared3DFace(intArrayOf(1, 5, 6, 2), intArrayOf(0, 1, 2, 3)),
            Shared3DFace(intArrayOf(3, 2, 6, 7), intArrayOf(0, 1, 2, 3)),
            Shared3DFace(intArrayOf(4, 5, 1, 0), intArrayOf(0, 1, 2, 3))
        )
        return Shared3DMesh("Cubo", v, uvs, faces)
    }

    fun createPlane(size: Float = 3.0f): Shared3DMesh {
        val h = size * 0.5f
        val v = listOf(
            SharedVec3(-h, 0f, h), SharedVec3(h, 0f, h),
            SharedVec3(h, 0f, -h), SharedVec3(-h, 0f, -h)
        )
        val uvs = listOf(SharedVec2(0f, 0f), SharedVec2(1f, 0f), SharedVec2(1f, 1f), SharedVec2(0f, 1f))
        return Shared3DMesh("Plano", v, uvs, listOf(Shared3DFace(intArrayOf(0, 1, 2, 3), intArrayOf(0, 1, 2, 3))))
    }

    fun createPyramid(base: Float = 1.6f, height: Float = 1.8f): Shared3DMesh {
        val h = base * 0.5f
        val v = listOf(
            SharedVec3(-h, 0f, h), SharedVec3(h, 0f, h),
            SharedVec3(h, 0f, -h), SharedVec3(-h, 0f, -h),
            SharedVec3(0f, height, 0f)
        )
        val uvs = listOf(SharedVec2(0f, 0f), SharedVec2(1f, 0f), SharedVec2(1f, 1f), SharedVec2(0f, 1f), SharedVec2(0.5f, 1f))
        val faces = listOf(
            Shared3DFace(intArrayOf(0, 1, 4), intArrayOf(0, 1, 4)),
            Shared3DFace(intArrayOf(1, 2, 4), intArrayOf(0, 1, 4)),
            Shared3DFace(intArrayOf(2, 3, 4), intArrayOf(0, 1, 4)),
            Shared3DFace(intArrayOf(3, 0, 4), intArrayOf(0, 1, 4)),
            Shared3DFace(intArrayOf(3, 2, 1, 0), intArrayOf(0, 1, 2, 3))
        )
        return Shared3DMesh("Pirâmide", v, uvs, faces)
    }

    fun createSphere(radius: Float = 1.0f, stacks: Int = 10, slices: Int = 16): Shared3DMesh {
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        for (i in 0..stacks) {
            val vFrac = i.toFloat() / stacks
            val phi = vFrac * PI
            val y = (cos(phi) * radius).toFloat()
            val r = (sin(phi) * radius).toFloat()
            for (j in 0..slices) {
                val uFrac = j.toFloat() / slices
                val theta = uFrac * PI * 2.0
                verts.add(SharedVec3((cos(theta) * r).toFloat(), y, (sin(theta) * r).toFloat()))
                uvs.add(SharedVec2(uFrac, 1f - vFrac))
            }
        }
        val row = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * row + j
                val b = a + 1
                val c = (i + 1) * row + j
                val d = c + 1
                faces.add(Shared3DFace(intArrayOf(a, c, d, b)))
            }
        }
        return Shared3DMesh("Esfera", verts, uvs, faces)
    }

    fun createCylinder(radius: Float = 0.8f, height: Float = 1.8f, segments: Int = 16): Shared3DMesh {
        val h = height * 0.5f
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        for (i in 0 until segments) {
            val frac = i.toFloat() / segments
            val ang = frac * PI * 2.0
            val x = (cos(ang) * radius).toFloat()
            val z = (sin(ang) * radius).toFloat()
            verts.add(SharedVec3(x, -h, z)); uvs.add(SharedVec2(frac, 0f))
            verts.add(SharedVec3(x, h, z)); uvs.add(SharedVec2(frac, 1f))
        }
        val botCenter = verts.size; verts.add(SharedVec3(0f, -h, 0f)); uvs.add(SharedVec2(0.5f, 0.5f))
        val topCenter = verts.size; verts.add(SharedVec3(0f, h, 0f)); uvs.add(SharedVec2(0.5f, 0.5f))
        for (i in 0 until segments) {
            val n = (i + 1) % segments
            val b0 = i * 2; val t0 = b0 + 1
            val b1 = n * 2; val t1 = b1 + 1
            faces.add(Shared3DFace(intArrayOf(b0, b1, t1, t0)))
            faces.add(Shared3DFace(intArrayOf(botCenter, b1, b0)))
            faces.add(Shared3DFace(intArrayOf(topCenter, t0, t1)))
        }
        return Shared3DMesh("Cilindro", verts, uvs, faces)
    }

    fun createCone(radius: Float = 0.9f, height: Float = 1.9f, segments: Int = 16): Shared3DMesh {
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        val apexIdx = 0; verts.add(SharedVec3(0f, height * 0.5f, 0f)); uvs.add(SharedVec2(0.5f, 1f))
        val botCenter = 1; verts.add(SharedVec3(0f, -height * 0.5f, 0f)); uvs.add(SharedVec2(0.5f, 0.5f))
        for (i in 0 until segments) {
            val frac = i.toFloat() / segments
            val ang = frac * PI * 2.0
            verts.add(SharedVec3((cos(ang) * radius).toFloat(), -height * 0.5f, (sin(ang) * radius).toFloat()))
            uvs.add(SharedVec2(frac, 0f))
        }
        for (i in 0 until segments) {
            val c = 2 + i
            val n = 2 + (i + 1) % segments
            faces.add(Shared3DFace(intArrayOf(c, n, apexIdx)))
            faces.add(Shared3DFace(intArrayOf(botCenter, n, c)))
        }
        return Shared3DMesh("Cone", verts, uvs, faces)
    }

    fun createTorus(majorR: Float = 1.0f, minorR: Float = 0.36f, majorSegs: Int = 18, minorSegs: Int = 10): Shared3DMesh {
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        for (i in 0..majorSegs) {
            val u = i.toFloat() / majorSegs
            val theta = u * PI * 2.0
            val ct = cos(theta); val st = sin(theta)
            for (j in 0..minorSegs) {
                val v = j.toFloat() / minorSegs
                val phi = v * PI * 2.0
                val cp = cos(phi); val sp = sin(phi)
                val r = majorR + minorR * cp
                verts.add(SharedVec3((r * ct).toFloat(), (minorR * sp).toFloat(), (r * st).toFloat()))
                uvs.add(SharedVec2(u, v))
            }
        }
        val row = minorSegs + 1
        for (i in 0 until majorSegs) {
            for (j in 0 until minorSegs) {
                val a = i * row + j
                val b = (i + 1) * row + j
                val c = b + 1
                val d = a + 1
                faces.add(Shared3DFace(intArrayOf(a, b, c, d)))
            }
        }
        return Shared3DMesh("Torus", verts, uvs, faces)
    }

    /**
     * Parses a real Wavefront `.obj` text string into a [Shared3DMesh].
     * Supports `v`, `vt`, and N-gon `f` records (positive and negative indices).
     */
    fun parseObj(objText: String, fallbackName: String = "Malha OBJ"): Shared3DMesh {
        val verts = ArrayList<SharedVec3>()
        val uvs = ArrayList<SharedVec2>()
        val faces = ArrayList<Shared3DFace>()
        var name = fallbackName

        for (rawLine in objText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            val parts = line.split(Regex("\\s+"))
            when (parts[0]) {
                "o", "g" -> if (parts.size >= 2 && name == fallbackName) name = parts.drop(1).joinToString(" ")
                "v" -> if (parts.size >= 4) {
                    val x = parts[1].toFloatOrNull() ?: 0f
                    val y = parts[2].toFloatOrNull() ?: 0f
                    val z = parts[3].toFloatOrNull() ?: 0f
                    verts.add(SharedVec3(x, y, z))
                }
                "vt" -> if (parts.size >= 3) {
                    uvs.add(SharedVec2(parts[1].toFloatOrNull() ?: 0f, parts[2].toFloatOrNull() ?: 0f))
                }
                "f" -> if (parts.size >= 4) {
                    val vIdx = ArrayList<Int>(parts.size - 1)
                    val tIdx = ArrayList<Int>(parts.size - 1)
                    for (k in 1 until parts.size) {
                        val tok = parts[k].split('/')
                        val rawVi = tok[0].toIntOrNull() ?: continue
                        val vi = if (rawVi > 0) rawVi - 1 else verts.size + rawVi
                        if (vi in verts.indices) {
                            vIdx.add(vi)
                            val rawTi = tok.getOrNull(1)?.toIntOrNull()
                            val ti = when {
                                rawTi == null -> vi
                                rawTi > 0 -> rawTi - 1
                                else -> uvs.size + rawTi
                            }
                            tIdx.add(ti)
                        }
                    }
                    if (vIdx.size >= 3) {
                        faces.add(Shared3DFace(vIdx.toIntArray(), tIdx.toIntArray()))
                    }
                }
            }
        }
        if (verts.isEmpty() || faces.isEmpty()) return createCube()
        return Shared3DMesh(name, verts, uvs, faces)
    }

    /**
     * Exports a [Shared3DObject] (with world transforms applied) to Wavefront `.obj` text.
     */
    fun exportObj(obj: Shared3DObject): String {
        val sb = StringBuilder()
        sb.appendLine("# Exported by Kodanima Studio 3D (Shared3DMeshLibrary)")
        sb.appendLine("o ${obj.name.replace(' ', '_')}")
        for (v in obj.mesh.vertices) {
            val w = Shared3DMath.transformLocalToWorld(v, obj)
            sb.appendLine("v ${w.x} ${w.y} ${w.z}")
        }
        for (uv in obj.mesh.uvs) {
            sb.appendLine("vt ${uv.u} ${uv.v}")
        }
        val hasUv = obj.mesh.uvs.isNotEmpty()
        for (f in obj.mesh.faces) {
            sb.append('f')
            for (k in f.indices.indices) {
                val vi = f.indices[k] + 1
                if (hasUv && k < f.uvIndices.size && f.uvIndices[k] in obj.mesh.uvs.indices) {
                    sb.append(" $vi/${f.uvIndices[k] + 1}")
                } else {
                    sb.append(" $vi")
                }
            }
            sb.appendLine()
        }
        return sb.toString()
    }
}
