package com.kodanima.shared.studio3d

/**
 * Pure-Kotlin 3D data models shared identically by Android (`:app`), Windows, and Linux (`:desktop-app`).
 * Zero `android.*` / `java.awt.*` dependencies.
 */
data class SharedVec2(val u: Float = 0f, val v: Float = 0f)

data class SharedVec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: SharedVec3): SharedVec3 = SharedVec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: SharedVec3): SharedVec3 = SharedVec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float): SharedVec3 = SharedVec3(x * s, y * s, z * s)
}

data class Shared3DFace(
    val indices: IntArray,
    val uvIndices: IntArray = indices
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is Shared3DFace && indices.contentEquals(other.indices) && uvIndices.contentEquals(other.uvIndices))
    override fun hashCode(): Int = 31 * indices.contentHashCode() + uvIndices.contentHashCode()
}

data class Shared3DMesh(
    val name: String,
    val vertices: List<SharedVec3>,
    val uvs: List<SharedVec2>,
    val faces: List<Shared3DFace>
)

enum class Shared3DPrimitiveKind(val id: String, val labelPt: String) {
    CUBE("CUBE", "Cubo"),
    SPHERE("SPHERE", "Esfera"),
    CYLINDER("CYLINDER", "Cilindro"),
    CONE("CONE", "Cone"),
    PLANE("PLANE", "Plano"),
    TORUS("TORUS", "Torus"),
    PYRAMID("PYRAMID", "Pirâmide")
}

enum class Shared3DShadingMode(val id: String, val labelPt: String) {
    SOLID_SHADED("SOLID_SHADED", "Sombreado"),
    SOLID_WIRE("SOLID_WIRE", "Sólido + Grade"),
    WIREFRAME("WIREFRAME", "Aramado"),
    NORMALS("NORMALS", "Normais")
}

enum class Shared3DTransformTool(val id: String, val labelPt: String) {
    ORBIT("ORBIT", "Órbita"),
    MOVE("MOVE", "Mover"),
    ROTATE("ROTATE", "Girar"),
    SCALE("SCALE", "Escalar")
}

data class Shared3DMaterial(
    val baseColorArgb: Int = 0xFF987EDC.toInt(),
    val metallic: Float = 0.15f,
    val roughness: Float = 0.45f,
    val doubleSided: Boolean = false
)

data class Shared3DObject(
    val id: String,
    var name: String,
    val primitiveKind: String = Shared3DPrimitiveKind.CUBE.id,
    var mesh: Shared3DMesh,
    var posX: Float = 0f,
    var posY: Float = 0f,
    var posZ: Float = 0f,
    var rotXDeg: Float = 0f,
    var rotYDeg: Float = 0f,
    var rotZDeg: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
    var scaleZ: Float = 1f,
    var visible: Boolean = true,
    var material: Shared3DMaterial = Shared3DMaterial()
)

data class Shared3DCamera(
    var yawDeg: Float = 38f,
    var pitchDeg: Float = 24f,
    var distance: Float = 6.5f,
    var targetX: Float = 0f,
    var targetY: Float = 0.4f,
    var targetZ: Float = 0f,
    var fovDeg: Float = 45f
)

data class Shared3DLight(
    var azimuthDeg: Float = 48f,
    var elevationDeg: Float = 52f,
    var intensity: Float = 1.0f,
    var ambient: Float = 0.24f
)

data class SharedProjectedTriangle(
    val objectId: String,
    val x0: Float, val y0: Float,
    val x1: Float, val y1: Float,
    val x2: Float, val y2: Float,
    val avgDepth: Float,
    val fillArgb: Int,
    val strokeArgb: Int
)
