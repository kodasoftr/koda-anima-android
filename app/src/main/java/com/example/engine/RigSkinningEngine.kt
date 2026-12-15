package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.model.BoneInterpolationCurve
import com.example.model.BoneKeyframe
import com.example.model.RigBone
import com.example.model.RigMesh
import com.example.model.RigPin
import com.example.model.RigSetup
import com.example.model.RigTriangle
import com.example.model.RigVertex
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 2D Skeletal Rigging, Bendy-Bone ("Ossos Manipuláveis") Rubber-Hose Spline + Dual Quaternion
 * Skinning engine. Mirrors `rust-core/src/rig_skinning.rs` cleanly and delegates vertex deformation
 * via `NativeRustBridge.deformMeshDualQuaternionNativeOrNull` when the `.so` is loaded.
 */
object RigSkinningEngine {

    data class EvaluatedBonePose(
        val bone: RigBone,
        val poseHeadX: Float,
        val poseHeadY: Float,
        val poseTailX: Float,
        val poseTailY: Float,
        val curvature: Float,
        val effectiveSymbolId: String? = null
    )

    /**
     * Generates a clean triangulated 2D grid mesh covering `[minX..maxX] x [minY..maxY]`.
     */
    fun buildTriangulatedGridMesh(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        cols: Int = 6,
        rows: Int = 6,
        ownerLayerId: String? = null,
        ownerSymbolInstanceId: String? = null
    ): RigMesh {
        val cx = cols.coerceIn(2, 16)
        val ry = rows.coerceIn(2, 16)
        val safeW = (maxX - minX).coerceAtLeast(32f)
        val safeH = (maxY - minY).coerceAtLeast(32f)
        val verts = ArrayList<RigVertex>((cx + 1) * (ry + 1))
        for (r in 0..ry) {
            val v = r.toFloat() / ry.toFloat()
            val y = minY + v * safeH
            for (c in 0..cx) {
                val u = c.toFloat() / cx.toFloat()
                val x = minX + u * safeW
                verts.add(RigVertex(id = "v_${r}_${c}", x = x, y = y, u = u, v = v))
            }
        }
        val tris = ArrayList<RigTriangle>(cx * ry * 2)
        val stride = cx + 1
        for (r in 0 until ry) {
            for (c in 0 until cx) {
                val i00 = r * stride + c
                val i10 = i00 + 1
                val i01 = (r + 1) * stride + c
                val i11 = i01 + 1
                tris.add(RigTriangle(i00, i10, i11))
                tris.add(RigTriangle(i00, i11, i01))
            }
        }
        return RigMesh(
            ownerLayerId = ownerLayerId,
            ownerSymbolInstanceId = ownerSymbolInstanceId,
            vertices = verts,
            triangles = tris
        )
    }

    /**
     * Evaluates bone local keyframe transforms + Parent-Child hierarchy at [tickFloat].
     */
    fun evaluateRigPoseAtTick(rig: RigSetup, tickFloat: Float): List<EvaluatedBonePose> {
        if (rig.bones.isEmpty()) return emptyList()
        val trackByBone = rig.tracks.associateBy { it.boneId }
        val boneById = rig.bones.associateBy { it.id }

        data class LocalEval(
            val dx: Float,
            val dy: Float,
            val rotDeg: Float,
            val curvature: Float,
            val sx: Float,
            val sy: Float,
            val symOverride: String?
        )

        val localMap = LinkedHashMap<String, LocalEval>(rig.bones.size)
        for (b in rig.bones) {
            val kfs = trackByBone[b.id]?.keyframes?.sortedBy { it.tick }.orEmpty()
            if (kfs.isEmpty()) {
                localMap[b.id] = LocalEval(0f, 0f, 0f, b.curvature, 1f, 1f, null)
            } else {
                val first = kfs.first()
                val last = kfs.last()
                when {
                    tickFloat <= first.tick.toFloat() -> {
                        localMap[b.id] = LocalEval(
                            first.offsetX, first.offsetY, first.rotationDeg,
                            first.curvature, first.scaleX, first.scaleY,
                            first.attachedSymbolIdOverride
                        )
                    }
                    tickFloat >= last.tick.toFloat() -> {
                        localMap[b.id] = LocalEval(
                            last.offsetX, last.offsetY, last.rotationDeg,
                            last.curvature, last.scaleX, last.scaleY,
                            last.attachedSymbolIdOverride
                        )
                    }
                    else -> {
                        var a = first
                        var next = last
                        for (i in 0 until kfs.lastIndex) {
                            if (tickFloat >= kfs[i].tick && tickFloat <= kfs[i + 1].tick) {
                                a = kfs[i]
                                next = kfs[i + 1]
                                break
                            }
                        }
                        val span = (next.tick - a.tick).coerceAtLeast(1).toFloat()
                        val rawT = ((tickFloat - a.tick) / span).coerceIn(0f, 1f)
                        val t = applyCurve(rawT, a.curveType)
                        localMap[b.id] = LocalEval(
                            dx = a.offsetX + (next.offsetX - a.offsetX) * t,
                            dy = a.offsetY + (next.offsetY - a.offsetY) * t,
                            rotDeg = a.rotationDeg + (next.rotationDeg - a.rotationDeg) * t,
                            curvature = a.curvature + (next.curvature - a.curvature) * t,
                            sx = a.scaleX + (next.scaleX - a.scaleX) * t,
                            sy = a.scaleY + (next.scaleY - a.scaleY) * t,
                            symOverride = a.attachedSymbolIdOverride ?: next.attachedSymbolIdOverride
                        )
                    }
                }
            }
        }

        val resolved = LinkedHashMap<String, EvaluatedBonePose>(rig.bones.size)
        val visiting = HashSet<String>()

        fun solve(bone: RigBone): EvaluatedBonePose {
            resolved[bone.id]?.let { return it }
            if (!visiting.add(bone.id)) {
                return EvaluatedBonePose(bone, bone.headX, bone.headY, bone.tailX, bone.tailY, bone.curvature)
            }
            val loc = localMap[bone.id] ?: LocalEval(0f, 0f, 0f, bone.curvature, 1f, 1f, null)
            val parentPose = bone.parentBoneId?.let { boneById[it] }?.let { solve(it) }

            val baseHx: Float
            val baseHy: Float
            var totalRotRad = Math.toRadians(loc.rotDeg.toDouble())
            if (parentPose != null) {
                val restParentAng = atan2((parentPose.bone.tailY - parentPose.bone.headY).toDouble(), (parentPose.bone.tailX - parentPose.bone.headX).toDouble())
                val poseParentAng = atan2((parentPose.poseTailY - parentPose.poseHeadY).toDouble(), (parentPose.poseTailX - parentPose.poseHeadX).toDouble())
                val parentDeltaAng = poseParentAng - restParentAng

                val offsetHx = bone.headX - parentPose.bone.headX
                val offsetHy = bone.headY - parentPose.bone.headY
                val pc = cos(parentDeltaAng).toFloat()
                val ps = sin(parentDeltaAng).toFloat()
                baseHx = parentPose.poseHeadX + (offsetHx * pc - offsetHy * ps) + loc.dx
                baseHy = parentPose.poseHeadY + (offsetHx * ps + offsetHy * pc) + loc.dy
                totalRotRad += parentDeltaAng
            } else {
                baseHx = bone.headX + loc.dx
                baseHy = bone.headY + loc.dy
            }

            val bdx = (bone.tailX - bone.headX) * loc.sx
            val bdy = (bone.tailY - bone.headY) * loc.sy
            val c = cos(totalRotRad).toFloat()
            val s = sin(totalRotRad).toFloat()
            val poseTx = baseHx + (bdx * c - bdy * s)
            val poseTy = baseHy + (bdx * s + bdy * c)

            val out = EvaluatedBonePose(
                bone = bone,
                poseHeadX = baseHx,
                poseHeadY = baseHy,
                poseTailX = poseTx,
                poseTailY = poseTy,
                curvature = loc.curvature,
                effectiveSymbolId = loc.symOverride
            )
            resolved[bone.id] = out
            return out
        }

        return rig.bones.map { solve(it) }
    }

    private fun applyCurve(t: Float, curve: BoneInterpolationCurve): Float = when (curve) {
        BoneInterpolationCurve.LINEAR -> t
        BoneInterpolationCurve.EASE_IN_OUT -> t * t * (3f - 2f * t)
        BoneInterpolationCurve.BEZIER -> {
            val u = 1f - t
            3f * u * u * t * 0.15f + 3f * u * t * t * 0.92f + t * t * t
        }
        BoneInterpolationCurve.STEP -> if (t >= 0.999f) 1f else 0f
    }

    /**
     * Evaluates automatic inverse-distance bone weights `(vertexCount * boneCount)` for any unpainted vertices,
     * merging custom painted vertex weights smoothly.
     */
    fun resolveMeshWeights(mesh: RigMesh, bones: List<RigBone>): FloatArray {
        val vCount = mesh.vertices.size
        val bCount = bones.size
        if (vCount == 0 || bCount == 0) return FloatArray(0)
        val out = FloatArray(vCount * bCount)
        for (vi in 0 until vCount) {
            val v = mesh.vertices[vi]
            val custom = mesh.weightsByVertexId[v.id]
            var sum = 0f
            if (!custom.isNullOrEmpty()) {
                for (bi in 0 until bCount) {
                    val w = custom[bones[bi].id]?.coerceIn(0f, 1f) ?: 0f
                    out[vi * bCount + bi] = w
                    sum += w
                }
            }
            if (sum <= 1e-5f) {
                sum = 0f
                for (bi in 0 until bCount) {
                    val b = bones[bi]
                    val dist = distPointToSegment(v.x, v.y, b.headX, b.headY, b.tailX, b.tailY).first
                    val denom = dist + 6f
                    val w = 1f / (denom * denom)
                    out[vi * bCount + bi] = w
                    sum += w
                }
            }
            if (sum > 1e-5f) {
                for (bi in 0 until bCount) {
                    out[vi * bCount + bi] /= sum
                }
            }
        }
        return out
    }

    /**
     * Deforms [mesh] vertices using Bendy-Bone spline tangent frames + Dual Quaternion Blending.
     * Also incorporates optional interactive Control [RigPin]s cleanly via smooth Gaussian radial falloff.
     */
    fun deformMesh(
        mesh: RigMesh,
        bonePoses: List<EvaluatedBonePose>
    ): FloatArray {
        val vCount = mesh.vertices.size
        if (vCount == 0) return FloatArray(0)
        val restXy = FloatArray(vCount * 2)
        for (i in 0 until vCount) {
            restXy[i * 2] = mesh.vertices[i].x
            restXy[i * 2 + 1] = mesh.vertices[i].y
        }

        val deformed = if (bonePoses.isEmpty()) {
            restXy.copyOf()
        } else {
            val bonesFlat = FloatArray(bonePoses.size * 9)
            bonePoses.forEachIndexed { i, bp ->
                val o = i * 9
                bonesFlat[o] = bp.bone.headX
                bonesFlat[o + 1] = bp.bone.headY
                bonesFlat[o + 2] = bp.bone.tailX
                bonesFlat[o + 3] = bp.bone.tailY
                bonesFlat[o + 4] = bp.poseHeadX
                bonesFlat[o + 5] = bp.poseHeadY
                bonesFlat[o + 6] = bp.poseTailX
                bonesFlat[o + 7] = bp.poseTailY
                bonesFlat[o + 8] = bp.curvature
            }
            val weights = resolveMeshWeights(mesh, bonePoses.map { it.bone })
            NativeRustBridge.deformMeshDualQuaternionNativeOrNull(restXy, bonesFlat, weights)
                ?: deformMeshDualQuaternionKotlin(restXy, bonePoses, weights)
        }

        // Apply optional Control Pin deformations smoothly over top
        if (mesh.pins.isNotEmpty()) {
            for (pin in mesh.pins) {
                val dx = pin.targetX - pin.x
                val dy = pin.targetY - pin.y
                if (kotlin.math.abs(dx) < 0.05f && kotlin.math.abs(dy) < 0.05f) continue
                val sigma2 = (pin.radius.coerceAtLeast(16f) * pin.radius.coerceAtLeast(16f))
                for (i in 0 until vCount) {
                    val vx = restXy[i * 2]
                    val vy = restXy[i * 2 + 1]
                    val d2 = (vx - pin.x) * (vx - pin.x) + (vy - pin.y) * (vy - pin.y)
                    val inf = kotlin.math.exp((-d2 / sigma2).toDouble()).toFloat()
                    deformed[i * 2] += dx * inf
                    deformed[i * 2 + 1] += dy * inf
                }
            }
        }
        return deformed
    }

    /**
     * Evaluates a Bendy-Bone point `(px, py)` and unit tangent `(ux, uy)` along its quadratic spline.
     */
    fun evalBendySpline(
        hx: Float,
        hy: Float,
        tx: Float,
        ty: Float,
        curvature: Float,
        t: Float
    ): FloatArray {
        val dx = tx - hx
        val dy = ty - hy
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-4f)
        val nx = -dy / len
        val ny = dx / len
        val mx = 0.5f * (hx + tx) + nx * curvature
        val my = 0.5f * (hy + ty) + ny * curvature

        val omt = 1f - t
        val px = omt * omt * hx + 2f * omt * t * mx + t * t * tx
        val py = omt * omt * hy + 2f * omt * t * my + t * t * ty

        val dpx = 2f * omt * (mx - hx) + 2f * t * (tx - mx)
        val dpy = 2f * omt * (my - hy) + 2f * t * (ty - my)
        val dlen = hypot(dpx.toDouble(), dpy.toDouble()).toFloat().coerceAtLeast(1e-4f)
        return floatArrayOf(px, py, dpx / dlen, dpy / dlen)
    }

    /**
     * Maps vertex influence weight in `[0.0, 1.0]` to an intuitive Blue -> Cyan -> Green -> Yellow -> Red heatmap color.
     */
    fun heatmapColorForWeight(weight: Float): Int {
        val w = weight.coerceIn(0f, 1f)
        val r: Int
        val g: Int
        val b: Int
        when {
            w < 0.25f -> {
                val t = w / 0.25f
                r = 0; g = (t * 255f).roundToInt(); b = 255
            }
            w < 0.50f -> {
                val t = (w - 0.25f) / 0.25f
                r = 0; g = 255; b = ((1f - t) * 255f).roundToInt()
            }
            w < 0.75f -> {
                val t = (w - 0.50f) / 0.25f
                r = (t * 255f).roundToInt(); g = 255; b = 0
            }
            else -> {
                val t = (w - 0.75f) / 0.25f
                r = 255; g = ((1f - t) * 255f).roundToInt(); b = 0
            }
        }
        return Color.argb(235, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    /**
     * Draws a source [Bitmap] warped cleanly by [mesh] + [deformedXy] triangles onto [canvas].
     */
    fun drawWarpedBitmapWithMesh(
        canvas: Canvas,
        sourceBitmap: Bitmap,
        mesh: RigMesh,
        deformedXy: FloatArray,
        meshLeft: Float,
        meshTop: Float,
        meshWidth: Float,
        meshHeight: Float,
        opacity: Float = 1f
    ) {
        if (mesh.vertices.isEmpty() || mesh.triangles.isEmpty() || deformedXy.size < mesh.vertices.size * 2) return
        val bw = sourceBitmap.width.toFloat().coerceAtLeast(1f)
        val bh = sourceBitmap.height.toFloat().coerceAtLeast(1f)
        val safeW = meshWidth.coerceAtLeast(1f)
        val safeH = meshHeight.coerceAtLeast(1f)

        val triIdxCount = mesh.triangles.size * 3
        val verts = FloatArray(mesh.vertices.size * 2)
        val texs = FloatArray(mesh.vertices.size * 2)
        for (i in mesh.vertices.indices) {
            verts[i * 2] = deformedXy[i * 2]
            verts[i * 2 + 1] = deformedXy[i * 2 + 1]
            val restV = mesh.vertices[i]
            val uNorm = ((restV.x - meshLeft) / safeW).coerceIn(0f, 1f)
            val vNorm = ((restV.y - meshTop) / safeH).coerceIn(0f, 1f)
            texs[i * 2] = uNorm * bw
            texs[i * 2 + 1] = vNorm * bh
        }
        val indices = ShortArray(triIdxCount)
        var k = 0
        for (tri in mesh.triangles) {
            indices[k++] = tri.i0.toShort()
            indices[k++] = tri.i1.toShort()
            indices[k++] = tri.i2.toShort()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = android.graphics.BitmapShader(
                sourceBitmap,
                android.graphics.Shader.TileMode.CLAMP,
                android.graphics.Shader.TileMode.CLAMP
            )
            alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        }
        canvas.drawVertices(
            Canvas.VertexMode.TRIANGLES,
            verts.size,
            verts,
            0,
            texs,
            0,
            null,
            0,
            indices,
            0,
            indices.size,
            paint
        )
    }

    private fun distPointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Pair<Float, Float> {
        val abx = bx - ax
        val aby = by - ay
        val len2 = abx * abx + aby * aby
        if (len2 <= 1e-6f) {
            val dx = px - ax
            val dy = py - ay
            return sqrt(dx * dx + dy * dy) to 0f
        }
        val t = (((px - ax) * abx + (py - ay) * aby) / len2).coerceIn(0f, 1f)
        val cx = ax + abx * t
        val cy = ay + aby * t
        val dx = px - cx
        val dy = py - cy
        return sqrt(dx * dx + dy * dy) to t
    }

    private fun deformMeshDualQuaternionKotlin(
        restXy: FloatArray,
        bonePoses: List<EvaluatedBonePose>,
        weights: FloatArray
    ): FloatArray {
        val vCount = restXy.size / 2
        val bCount = bonePoses.size
        val out = FloatArray(vCount * 2)
        for (vi in 0 until vCount) {
            val vx = restXy[vi * 2]
            val vy = restXy[vi * 2 + 1]
            var dc0 = 0f; var ds0 = 0f; var dx0 = 0f; var dy0 = 0f
            var hasRef = false
            var refC = 1f; var refS = 0f
            var totalW = 0f

            for (bi in 0 until bCount) {
                val w = weights[vi * bCount + bi]
                if (w <= 1e-5f) continue
                val bp = bonePoses[bi]
                val b = bp.bone
                val (_, t) = distPointToSegment(vx, vy, b.headX, b.headY, b.tailX, b.tailY)
                val rdx = b.tailX - b.headX
                val rdy = b.tailY - b.headY
                val restAng = atan2(rdy.toDouble(), rdx.toDouble()).toFloat()
                val restPx = b.headX + rdx * t
                val restPy = b.headY + rdy * t

                val spline = evalBendySpline(bp.poseHeadX, bp.poseHeadY, bp.poseTailX, bp.poseTailY, bp.curvature, t)
                val posePx = spline[0]; val posePy = spline[1]
                val poseAng = atan2(spline[3].toDouble(), spline[2].toDouble()).toFloat()
                val deltaAng = poseAng - restAng
                val cosD = cos(deltaAng.toDouble()).toFloat()
                val sinD = sin(deltaAng.toDouble()).toFloat()
                val tx = posePx - (restPx * cosD - restPy * sinD)
                val ty = posePy - (restPx * sinD + restPy * cosD)

                val half = deltaAng * 0.5f
                var c = cos(half.toDouble()).toFloat()
                var s = sin(half.toDouble()).toFloat()
                var dx = 0.5f * (tx * c + ty * s)
                var dy = 0.5f * (ty * c - tx * s)

                if (!hasRef) {
                    hasRef = true; refC = c; refS = s
                } else if (c * refC + s * refS < 0f) {
                    c = -c; s = -s; dx = -dx; dy = -dy
                }
                dc0 += c * w; ds0 += s * w; dx0 += dx * w; dy0 += dy * w
                totalW += w
            }

            if (totalW > 1e-5f) {
                val norm = sqrt(dc0 * dc0 + ds0 * ds0).coerceAtLeast(1e-6f)
                val cn = dc0 / norm; val sn = ds0 / norm
                val dxn = dx0 / norm; val dyn = dy0 / norm
                val rotC = cn * cn - sn * sn
                val rotS = 2f * cn * sn
                val tx = 2f * (dxn * cn - dyn * sn)
                val ty = 2f * (dxn * sn + dyn * cn)
                out[vi * 2] = vx * rotC - vy * rotS + tx
                out[vi * 2 + 1] = vx * rotS + vy * rotC + ty
            } else {
                out[vi * 2] = vx
                out[vi * 2 + 1] = vy
            }
        }
        return out
    }
}
