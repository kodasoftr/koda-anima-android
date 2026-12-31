package com.kodanima.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kodanima.shared.studio3d.Shared3DCamera
import com.kodanima.shared.studio3d.Shared3DFormats
import com.kodanima.shared.studio3d.Shared3DLight
import com.kodanima.shared.studio3d.Shared3DMaterial
import com.kodanima.shared.studio3d.Shared3DMath
import com.kodanima.shared.studio3d.Shared3DMeshLibrary
import com.kodanima.shared.studio3d.Shared3DObject
import com.kodanima.shared.studio3d.Shared3DPrimitiveKind
import com.kodanima.shared.studio3d.Shared3DShadingMode
import com.kodanima.shared.studio3d.SharedMaterialNodeGraph
import com.kodanima.shared.studio3d.SharedProjectedTriangle
import com.kodanima.shared.studio3d.SharedShaderPattern
import com.kodanima.shared.studio3d.SharedTextureCanvas
import com.kodanima.shared.studio3d.SharedVec3
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Polygon
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.math.roundToInt

private fun Saved3DObjectState.toRuntimeObject(): Shared3DObject {
    val objText = customObjText
    val mesh = if (!objText.isNullOrBlank()) {
        Shared3DMeshLibrary.parseObj(objText, name)
    } else {
        val kind = Shared3DPrimitiveKind.entries.firstOrNull { it.id == primitiveKind } ?: Shared3DPrimitiveKind.CUBE
        Shared3DMeshLibrary.createPrimitive(kind)
    }
    return Shared3DObject(
        id = id,
        name = name,
        primitiveKind = primitiveKind,
        mesh = mesh,
        posX = posX, posY = posY, posZ = posZ,
        rotXDeg = rotXDeg, rotYDeg = rotYDeg, rotZDeg = rotZDeg,
        scaleX = scaleX, scaleY = scaleY, scaleZ = scaleZ,
        visible = visible,
        material = Shared3DMaterial(baseColorArgb = colorArgb, metallic = metallic, roughness = roughness)
    )
}

private fun syncStateFromRuntime(state: Saved3DObjectState, obj: Shared3DObject) {
    state.name = obj.name
    state.posX = obj.posX; state.posY = obj.posY; state.posZ = obj.posZ
    state.rotXDeg = obj.rotXDeg; state.rotYDeg = obj.rotYDeg; state.rotZDeg = obj.rotZDeg
    state.scaleX = obj.scaleX; state.scaleY = obj.scaleY; state.scaleZ = obj.scaleZ
    state.visible = obj.visible
    state.colorArgb = obj.material.baseColorArgb
    state.metallic = obj.material.metallic
    state.roughness = obj.material.roughness
}

private val STUDIO3D_SWATCHES = listOf(
    0xFF987EDC.toInt(), 0xFF00E5FF.toInt(), 0xFFFF5E7E.toInt(), 0xFF00E676.toInt(),
    0xFFFFB74D.toInt(), 0xFFECEFF6.toInt(), 0xFF4FA3FF.toInt(), 0xFFE8964F.toInt()
)

private class Studio3DViewportCache(
    var lastTriangles: List<SharedProjectedTriangle> = emptyList(),
    var viewportSize: Size = Size(800f, 600f)
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopStudio3DScreen(
    project: Studio3DProject,
    palette: ResolvedPalette,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    val objects = remember(project.id) {
        mutableStateListOf<Shared3DObject>().apply {
            addAll(project.objects.map { it.toRuntimeObject() })
        }
    }
    var selectedId by remember(project.id) { mutableStateOf(objects.firstOrNull()?.id) }
    var cam by remember { mutableStateOf(Shared3DCamera()) }
    var light by remember { mutableStateOf(Shared3DLight()) }
    var shading by remember { mutableStateOf(Shared3DShadingMode.SOLID_WIRE) }
    var inspectorTab by remember { mutableIntStateOf(0) } // 0 = Transform/Mat, 1 = Pintura UV, 2 = Nós Shader
    var sceneTick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Arraste para orbitar • Shift+arraste para mover • Scroll para zoom") }
    var shiftHeld by remember { mutableStateOf(false) }
    val viewportCache = remember { Studio3DViewportCache() }
    val reusablePath = remember { Path() }
    val uvTextures = remember(project.id) {
        mutableMapOf<String, SharedTextureCanvas>().apply {
            project.objects.forEach { state ->
                val b64 = state.uvTextureBase64
                if (!b64.isNullOrBlank()) {
                    runCatching {
                        val bytes = Base64.getDecoder().decode(b64)
                        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return@runCatching
                        val canvas = SharedTextureCanvas(img.width, img.height, state.colorArgb)
                        img.getRGB(0, 0, img.width, img.height, canvas.pixels, 0, img.width)
                        put(state.id, canvas)
                    }
                } else {
                    val sg = state.shaderGraph
                    if (sg != null && sg.pattern != SharedShaderPattern.SOLID) {
                        val canvas = SharedTextureCanvas(96, 96, state.colorArgb)
                        sg.bakeToTexture(canvas)
                        put(state.id, canvas)
                    }
                }
            }
        }
    }
    val dirtyTextures = remember(project.id) { mutableSetOf<String>() }
    val shaderGraphs = remember(project.id) {
        mutableMapOf<String, SharedMaterialNodeGraph>().apply {
            project.objects.forEach { state ->
                val sg = state.shaderGraph
                put(state.id, sg ?: SharedMaterialNodeGraph(colorA = state.colorArgb, metallic = state.metallic, roughness = state.roughness))
            }
        }
    }
    var uvPaintColor by remember { mutableIntStateOf(0xFF00E5FF.toInt()) }
    var uvBrushPx by remember { mutableStateOf(6f) }

    fun getOrCreateTexture(obj: Shared3DObject): SharedTextureCanvas =
        uvTextures.getOrPut(obj.id) { SharedTextureCanvas(96, 96, obj.material.baseColorArgb) }

    fun getShaderGraph(obj: Shared3DObject): SharedMaterialNodeGraph =
        shaderGraphs.getOrPut(obj.id) {
            SharedMaterialNodeGraph(colorA = obj.material.baseColorArgb, metallic = obj.material.metallic, roughness = obj.material.roughness)
        }

    fun updateShaderGraph(obj: Shared3DObject, next: SharedMaterialNodeGraph, updateBaseColor: Boolean = false) {
        shaderGraphs[obj.id] = next
        val tex = getOrCreateTexture(obj)
        next.bakeToTexture(tex)
        dirtyTextures.add(obj.id)
        if (updateBaseColor) {
            obj.material = obj.material.copy(baseColorArgb = next.evaluateAtUv(0.5f, 0.5f))
        }
        sceneTick++
    }

    fun encodeTexturePngBase64(tex: SharedTextureCanvas): String? = runCatching {
        val img = BufferedImage(tex.width, tex.height, BufferedImage.TYPE_INT_ARGB)
        img.setRGB(0, 0, tex.width, tex.height, tex.pixels, 0, tex.width)
        val baos = ByteArrayOutputStream()
        ImageIO.write(img, "PNG", baos)
        Base64.getEncoder().encodeToString(baos.toByteArray())
    }.getOrNull()

    fun persistAll() {
        val previousTextures = project.objects.associate { it.id to it.uvTextureBase64 }
        project.objects.clear()
        objects.forEach { o ->
            val existing = Saved3DObjectState(id = o.id, primitiveKind = o.primitiveKind)
            syncStateFromRuntime(existing, o)
            existing.shaderGraph = getShaderGraph(o).copy(metallic = o.material.metallic, roughness = o.material.roughness)
            existing.uvTextureBase64 = if (o.id in dirtyTextures) {
                uvTextures[o.id]?.let { encodeTexturePngBase64(it) }
            } else {
                previousTextures[o.id]
            }
            if (o.primitiveKind == "OBJ") {
                existing.customObjText = Shared3DMeshLibrary.exportObj(o)
            }
            project.objects.add(existing)
        }
        onSave()
    }

    fun addPrimitive(kind: Shared3DPrimitiveKind) {
        val offset = (objects.size % 5 - 2) * 1.1f
        val obj = Shared3DObject(
            id = UUID.randomUUID().toString(),
            name = "${kind.labelPt} ${objects.size + 1}",
            primitiveKind = kind.id,
            mesh = Shared3DMeshLibrary.createPrimitive(kind),
            posX = offset,
            posY = 0.8f,
            material = Shared3DMaterial(baseColorArgb = STUDIO3D_SWATCHES[objects.size % STUDIO3D_SWATCHES.size])
        )
        objects.add(obj)
        selectedId = obj.id
        sceneTick++
        status = "${kind.labelPt} adicionado."
    }

    val selectedObj = objects.firstOrNull { it.id == selectedId }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        // Header bar
        Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth().height(42.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = palette.text, modifier = Modifier.size(20.dp).clickable { persistAll(); onBack() })
                Text("STUDIO 3D — ${project.name}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = palette.text)
                Spacer(Modifier.width(12.dp))
                Shared3DShadingMode.entries.forEach { m ->
                    val sel = shading == m
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp)).background(if (sel) palette.accent else palette.panelAlt)
                            .clickable { shading = m; sceneTick++ }.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(m.labelPt, fontSize = 10.5.sp, color = if (sel) palette.accentFg else palette.text)
                    }
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = {
                    DesktopStorage.chooseOpenFile("Importar Malha 3D (.obj/.stl/.ply/.fbx)", "obj", "stl", "ply", "fbx")?.let { f ->
                        if (f.length() > 32L * 1024L * 1024L) {
                            status = "Arquivo muito grande (> 32 MB) para importação direta."
                            return@let
                        }
                        val ext = f.extension.lowercase()
                        val mesh = Shared3DFormats.parseMeshByExtension(f.readText(Charsets.UTF_8), ext, f.nameWithoutExtension)
                        val obj = Shared3DObject(
                            id = UUID.randomUUID().toString(),
                            name = f.nameWithoutExtension,
                            primitiveKind = "OBJ",
                            mesh = mesh,
                            posY = 0.5f,
                            material = Shared3DMaterial(baseColorArgb = 0xFFECEFF6.toInt())
                        )
                        objects.add(obj)
                        selectedId = obj.id
                        sceneTick++
                        status = "${ext.uppercase()} importado: ${mesh.vertices.size} vértices / ${mesh.faces.size} faces"
                    }
                }) {
                    Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Importar 3D", fontSize = 10.5.sp)
                }
                if (selectedObj != null) {
                    OutlinedButton(onClick = {
                        DesktopStorage.chooseSaveFile("Exportar OBJ", "${selectedObj.name}.obj", "obj")?.let { f ->
                            f.writeText(Shared3DMeshLibrary.exportObj(selectedObj), Charsets.UTF_8)
                            status = "OBJ salvo: ${f.name}"
                        }
                    }) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("OBJ", fontSize = 10.sp)
                    }
                    OutlinedButton(onClick = {
                        DesktopStorage.chooseSaveFile("Exportar STL", "${selectedObj.name}.stl", "stl")?.let { f ->
                            f.writeText(Shared3DFormats.exportAsciiStl(selectedObj), Charsets.UTF_8)
                            status = "STL salvo: ${f.name}"
                        }
                    }) { Text("STL", fontSize = 10.sp) }
                    OutlinedButton(onClick = {
                        DesktopStorage.chooseSaveFile("Exportar PLY", "${selectedObj.name}.ply", "ply")?.let { f ->
                            f.writeText(Shared3DFormats.exportAsciiPly(selectedObj), Charsets.UTF_8)
                            status = "PLY salvo: ${f.name}"
                        }
                    }) { Text("PLY", fontSize = 10.sp) }
                }
                OutlinedButton(onClick = {
                    DesktopStorage.chooseSaveFile("Snapshot PNG 3D", "${project.name}.png", "png")?.let { f ->
                        val img = BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB)
                        val g = img.createGraphics()
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        g.color = AwtColor(0xFF10121A.toInt(), true)
                        g.fillRect(0, 0, 1280, 720)
                        val tris = Shared3DMath.buildRenderList(objects, null, cam, light, shading, 1280f, 720f, uvTextures)
                        tris.forEach { t ->
                            val poly = Polygon(intArrayOf(t.x0.roundToInt(), t.x1.roundToInt(), t.x2.roundToInt()), intArrayOf(t.y0.roundToInt(), t.y1.roundToInt(), t.y2.roundToInt()), 3)
                            if ((t.fillArgb ushr 24) > 0) {
                                g.color = AwtColor(t.fillArgb, true)
                                g.fillPolygon(poly)
                            }
                            if ((t.strokeArgb ushr 24) > 0) {
                                g.color = AwtColor(t.strokeArgb, true)
                                g.stroke = BasicStroke(1f)
                                g.drawPolygon(poly)
                            }
                        }
                        g.dispose()
                        ImageIO.write(img, "PNG", f)
                        status = "Render PNG salvo: ${f.name}"
                    }
                }) { Text("PNG", fontSize = 10.5.sp) }
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Left Outliner + Primitives
            Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(210.dp).fillMaxHeight()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Adicionar Primitiva", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Shared3DPrimitiveKind.entries.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { kind ->
                                    Row(
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(palette.panelAlt)
                                            .clickable { addPrimitive(kind) }.padding(horizontal = 6.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = palette.accent, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(kind.labelPt, fontSize = 10.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Text("Outliner (${objects.size})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.text)
                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        objects.forEach { o ->
                            val sel = o.id == selectedId
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) palette.accent.copy(alpha = 0.28f) else palette.panelAlt)
                                    .border(1.dp, if (sel) palette.accent else Color.Transparent, RoundedCornerShape(6.dp))
                                    .clickable { selectedId = o.id; sceneTick++ }
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(if (o.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = palette.text, modifier = Modifier.size(14.dp).clickable { o.visible = !o.visible; sceneTick++ })
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(o.material.baseColorArgb)))
                                Text(o.name, fontSize = 10.5.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ContentCopy, null, tint = palette.textDim, modifier = Modifier.size(13.dp).clickable {
                                    val copy = o.copy(id = UUID.randomUUID().toString(), name = "${o.name} Cópia", posX = o.posX + 0.8f, material = o.material.copy())
                                    shaderGraphs[copy.id] = getShaderGraph(o).copy()
                                    uvTextures[o.id]?.let { srcTex ->
                                        val dstTex = SharedTextureCanvas(srcTex.width, srcTex.height, o.material.baseColorArgb)
                                        srcTex.pixels.copyInto(dstTex.pixels)
                                        uvTextures[copy.id] = dstTex
                                        dirtyTextures.add(copy.id)
                                    }
                                    objects.add(copy); selectedId = copy.id; sceneTick++
                                })
                                Icon(Icons.Default.Delete, null, tint = palette.danger, modifier = Modifier.size(13.dp).clickable {
                                    objects.removeAll { it.id == o.id }
                                    uvTextures.remove(o.id)
                                    shaderGraphs.remove(o.id)
                                    dirtyTextures.remove(o.id)
                                    if (selectedId == o.id) selectedId = objects.firstOrNull()?.id
                                    sceneTick++
                                })
                            }
                        }
                    }
                    HorizontalDivider(color = palette.border)
                    Text("Câmera", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.textDim)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        listOf("Persp" to Triple(38f, 24f, 6.5f), "Frente" to Triple(0f, 0f, 7f), "Lado" to Triple(90f, 0f, 7f), "Topo" to Triple(0f, 84f, 8f)).forEach { (lbl, p) ->
                            Box(Modifier.clip(RoundedCornerShape(5.dp)).background(palette.panelAlt).clickable {
                                cam = cam.copy(yawDeg = p.first, pitchDeg = p.second, distance = p.third, targetX = 0f, targetY = 0.4f, targetZ = 0f)
                                sceneTick++
                            }.padding(horizontal = 6.dp, vertical = 3.dp)) {
                                Text(lbl, fontSize = 9.5.sp, color = palette.accent)
                            }
                        }
                    }
                }
            }

            // Center 3D Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(0xFF0D0F16))
                    .onPointerEvent(PointerEventType.Move) { evt -> shiftHeld = evt.keyboardModifiers.isShiftPressed }
                    .onPointerEvent(PointerEventType.Scroll) { evt ->
                        val dy = evt.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                        cam = cam.copy(distance = (cam.distance * (1f + dy * 0.10f)).coerceIn(1.5f, 40f))
                        sceneTick++
                    }
                    .pointerInput(project.id) {
                        detectTapGestures { pos ->
                            Shared3DMath.pickObjectAt(viewportCache.lastTriangles, pos.x, pos.y)?.let { picked ->
                                selectedId = picked
                                sceneTick++
                            }
                        }
                    }
                    .pointerInput(project.id) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            if (shiftHeld) {
                                val panScale = cam.distance * 0.002f
                                cam = cam.copy(targetX = cam.targetX - drag.x * panScale, targetY = cam.targetY + drag.y * panScale)
                            } else {
                                cam = cam.copy(yawDeg = cam.yawDeg - drag.x * 0.45f, pitchDeg = (cam.pitchDeg + drag.y * 0.35f).coerceIn(-85f, 85f))
                            }
                            sceneTick++
                        }
                    }
            ) {
                val _tick = sceneTick
                Canvas(modifier = Modifier.fillMaxSize()) {
                    viewportCache.viewportSize = size
                    // Ground grid
                    val gridColor = Color(0x2890A4AE)
                    for (i in -5..5) {
                        val a = Shared3DMath.projectWorldPoint(SharedVec3(i.toFloat(), 0f, -5f), cam, size.width, size.height)
                        val b = Shared3DMath.projectWorldPoint(SharedVec3(i.toFloat(), 0f, 5f), cam, size.width, size.height)
                        if (a != null && b != null) drawLine(if (i == 0) Color(0x8838B6FF) else gridColor, Offset(a.x, a.y), Offset(b.x, b.y), if (i == 0) 1.6f else 1f)

                        val c = Shared3DMath.projectWorldPoint(SharedVec3(-5f, 0f, i.toFloat()), cam, size.width, size.height)
                        val d = Shared3DMath.projectWorldPoint(SharedVec3(5f, 0f, i.toFloat()), cam, size.width, size.height)
                        if (c != null && d != null) drawLine(if (i == 0) Color(0x88FF5E7E) else gridColor, Offset(c.x, c.y), Offset(d.x, d.y), if (i == 0) 1.6f else 1f)
                    }

                    val tris = Shared3DMath.buildRenderList(objects, selectedId, cam, light, shading, size.width, size.height, uvTextures)
                    viewportCache.lastTriangles = tris

                    for (t in tris) {
                        reusablePath.reset()
                        reusablePath.moveTo(t.x0, t.y0)
                        reusablePath.lineTo(t.x1, t.y1)
                        reusablePath.lineTo(t.x2, t.y2)
                        reusablePath.close()
                        if ((t.fillArgb ushr 24) > 0) drawPath(reusablePath, Color(t.fillArgb))
                        if ((t.strokeArgb ushr 24) > 0) drawPath(reusablePath, Color(t.strokeArgb), style = Stroke(width = 0.9f))
                    }
                }
                Text(
                    status,
                    fontSize = 10.5.sp,
                    color = Color(0xCCFFFFFF),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Right Inspector (Transform / Material / Light / UV Map)
            Surface(color = palette.panel, border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.width(248.dp).fillMaxHeight()) {
                Column(modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("Inspetor" to 0, "Pintura UV" to 1, "Nós" to 2).forEach { (lbl, idx) ->
                            val sel = inspectorTab == idx
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable { inspectorTab = idx }.padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
                                Text(lbl, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (sel) palette.accentFg else palette.text)
                            }
                        }
                    }

                    if (inspectorTab == 1 && selectedObj != null) {
                        val _t = sceneTick
                        val tex = getOrCreateTexture(selectedObj)
                        var lastUv by remember(selectedObj.id) { mutableStateOf<Pair<Float, Float>?>(null) }
                        Text("Pintura UV (${selectedObj.mesh.name})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            STUDIO3D_SWATCHES.forEach { sw ->
                                Box(Modifier.size(18.dp).clip(CircleShape).background(Color(sw)).border(if (uvPaintColor == sw) 2.dp else 1.dp, if (uvPaintColor == sw) palette.text else palette.border, CircleShape).clickable { uvPaintColor = sw })
                            }
                        }
                        Text("Pincel UV: ${uvBrushPx.roundToInt()}px", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = uvBrushPx, onValueChange = { uvBrushPx = it }, valueRange = 2f..18f)
                        Canvas(
                            modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(8.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp))
                                .pointerInput(selectedObj.id, uvPaintColor, uvBrushPx) {
                                    detectDragGestures(
                                        onDragStart = { p ->
                                            val u = (p.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val v = 1f - (p.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            tex.paintDisc(u, v, uvBrushPx, uvPaintColor)
                                            dirtyTextures.add(selectedObj.id)
                                            lastUv = u to v
                                            sceneTick++
                                        },
                                        onDrag = { ch, _ ->
                                            ch.consume()
                                            val u = (ch.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val v = 1f - (ch.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val prev = lastUv ?: (u to v)
                                            tex.paintLine(prev.first, prev.second, u, v, uvBrushPx, uvPaintColor)
                                            dirtyTextures.add(selectedObj.id)
                                            lastUv = u to v
                                            sceneTick++
                                        },
                                        onDragEnd = { lastUv = null }
                                    )
                                }
                        ) {
                            val cellW = size.width / 24f
                            val cellH = size.height / 24f
                            for (gy in 0 until 24) {
                                for (gx in 0 until 24) {
                                    val c = tex.sampleUv((gx + 0.5f) / 24f, 1f - (gy + 0.5f) / 24f)
                                    drawRect(Color(c), Offset(gx * cellW, gy * cellH), Size(cellW + 0.6f, cellH + 0.6f))
                                }
                            }
                            for (f in selectedObj.mesh.faces) {
                                if (f.uvIndices.size < 2) continue
                                val p = Path()
                                var started = false
                                for (uvi in f.uvIndices) {
                                    val uv = selectedObj.mesh.uvs.getOrNull(uvi) ?: continue
                                    val px = uv.u * size.width
                                    val py = (1f - uv.v) * size.height
                                    if (!started) { p.moveTo(px, py); started = true } else p.lineTo(px, py)
                                }
                                if (started) { p.close(); drawPath(p, Color(0xAA00E5FF), style = Stroke(0.9f)) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { tex.fillCheckerboard(); dirtyTextures.add(selectedObj.id); sceneTick++ }, modifier = Modifier.weight(1f)) { Text("Xadrez", fontSize = 9.5.sp) }
                            OutlinedButton(onClick = {
                                DesktopStorage.chooseSaveFile("Exportar Textura UV PNG", "${selectedObj.name}_uv.png", "png")?.let { f ->
                                    val img = BufferedImage(tex.width, tex.height, BufferedImage.TYPE_INT_ARGB)
                                    img.setRGB(0, 0, tex.width, tex.height, tex.pixels, 0, tex.width)
                                    ImageIO.write(img, "PNG", f)
                                    status = "Textura UV salva: ${f.name}"
                                }
                            }, modifier = Modifier.weight(1f)) { Text("Salvar PNG", fontSize = 9.5.sp) }
                        }
                    } else if (inspectorTab == 2 && selectedObj != null) {
                        val _t = sceneTick
                        val sg = getShaderGraph(selectedObj)
                        Text("Editor de Nós Shader (Procedural)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            SharedShaderPattern.entries.forEach { pat ->
                                val sel = sg.pattern == pat
                                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (sel) palette.accent else palette.panelAlt).clickable {
                                    updateShaderGraph(selectedObj, sg.copy(pattern = pat), updateBaseColor = true)
                                }.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                    Text(pat.labelPt, fontSize = 9.sp, color = if (sel) palette.accentFg else palette.text)
                                }
                            }
                        }
                        Canvas(modifier = Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, palette.border, RoundedCornerShape(8.dp))) {
                            val cw = size.width / 18f; val ch = size.height / 10f
                            for (gy in 0 until 10) {
                                for (gx in 0 until 18) {
                                    drawRect(Color(sg.evaluateAtUv(gx / 17f, 1f - gy / 9f)), Offset(gx * cw, gy * ch), Size(cw + 0.5f, ch + 0.5f))
                                }
                            }
                        }
                        Text("Cor A", fontSize = 10.sp, color = palette.textDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            STUDIO3D_SWATCHES.forEach { sw ->
                                Box(Modifier.size(18.dp).clip(CircleShape).background(Color(sw)).border(if (sg.colorA == sw) 2.dp else 1.dp, palette.text, CircleShape).clickable {
                                    updateShaderGraph(selectedObj, sg.copy(colorA = sw), updateBaseColor = true)
                                })
                            }
                        }
                        Text("Cor B", fontSize = 10.sp, color = palette.textDim)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            STUDIO3D_SWATCHES.forEach { sw ->
                                Box(Modifier.size(18.dp).clip(CircleShape).background(Color(sw)).border(if (sg.colorB == sw) 2.dp else 1.dp, palette.text, CircleShape).clickable {
                                    updateShaderGraph(selectedObj, sg.copy(colorB = sw), updateBaseColor = true)
                                })
                            }
                        }
                        Text("Escala: ${sg.scale.roundToInt()} • Mix: ${(sg.mixFactor * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = sg.scale, onValueChange = { updateShaderGraph(selectedObj, sg.copy(scale = it)) }, valueRange = 1f..20f)
                        Slider(value = sg.mixFactor, onValueChange = { updateShaderGraph(selectedObj, sg.copy(mixFactor = it), updateBaseColor = true) }, valueRange = 0f..1f)
                    } else if (selectedObj != null) {
                        val _t = sceneTick
                        Text(selectedObj.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.text)
                        Text("Posição (X: ${"%.1f".format(selectedObj.posX)} Y: ${"%.1f".format(selectedObj.posY)} Z: ${"%.1f".format(selectedObj.posZ)})", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = selectedObj.posX, onValueChange = { selectedObj.posX = it; sceneTick++ }, valueRange = -5f..5f)
                        Slider(value = selectedObj.posY, onValueChange = { selectedObj.posY = it; sceneTick++ }, valueRange = -2f..5f)
                        Slider(value = selectedObj.posZ, onValueChange = { selectedObj.posZ = it; sceneTick++ }, valueRange = -5f..5f)

                        Text("Rotação (X: ${selectedObj.rotXDeg.roundToInt()}° Y: ${selectedObj.rotYDeg.roundToInt()}°)", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = selectedObj.rotXDeg, onValueChange = { selectedObj.rotXDeg = it; sceneTick++ }, valueRange = -180f..180f)
                        Slider(value = selectedObj.rotYDeg, onValueChange = { selectedObj.rotYDeg = it; sceneTick++ }, valueRange = -180f..180f)

                        Text("Escala (${"%.2f".format(selectedObj.scaleX)}x)", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = selectedObj.scaleX, onValueChange = { selectedObj.scaleX = it; selectedObj.scaleY = it; selectedObj.scaleZ = it; sceneTick++ }, valueRange = 0.2f..3f)

                        HorizontalDivider(color = palette.border)
                        Text("Material & Cor", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            STUDIO3D_SWATCHES.forEach { sw ->
                                Box(
                                    Modifier.size(20.dp).clip(CircleShape).background(Color(sw))
                                        .border(if (selectedObj.material.baseColorArgb == sw) 2.dp else 1.dp, if (selectedObj.material.baseColorArgb == sw) palette.text else palette.border, CircleShape)
                                        .clickable {
                                            selectedObj.material = selectedObj.material.copy(baseColorArgb = sw)
                                            uvTextures.remove(selectedObj.id)
                                            dirtyTextures.add(selectedObj.id)
                                            shaderGraphs[selectedObj.id] = getShaderGraph(selectedObj).copy(colorA = sw, pattern = SharedShaderPattern.SOLID)
                                            sceneTick++
                                        }
                                )
                            }
                        }
                        Text("Metálico: ${(selectedObj.material.metallic * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = selectedObj.material.metallic, onValueChange = { selectedObj.material = selectedObj.material.copy(metallic = it); sceneTick++ }, valueRange = 0f..1f)
                        Text("Rugosidade: ${(selectedObj.material.roughness * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                        Slider(value = selectedObj.material.roughness, onValueChange = { selectedObj.material = selectedObj.material.copy(roughness = it); sceneTick++ }, valueRange = 0.05f..0.98f)
                    } else {
                        Text("Selecione ou adicione um objeto 3D.", fontSize = 11.sp, color = palette.textDim)
                    }

                    HorizontalDivider(color = palette.border)
                    Text("Iluminação Direcional", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.secondary)
                    Text("Azimute: ${light.azimuthDeg.roundToInt()}° • Elevação: ${light.elevationDeg.roundToInt()}°", fontSize = 10.sp, color = palette.textDim)
                    Slider(value = light.azimuthDeg, onValueChange = { light = light.copy(azimuthDeg = it); sceneTick++ }, valueRange = -180f..180f)
                    Slider(value = light.elevationDeg, onValueChange = { light = light.copy(elevationDeg = it); sceneTick++ }, valueRange = 5f..88f)
                    Text("Intensidade: ${(light.intensity * 100).roundToInt()}%", fontSize = 10.sp, color = palette.textDim)
                    Slider(value = light.intensity, onValueChange = { light = light.copy(intensity = it); sceneTick++ }, valueRange = 0.1f..1.8f)
                }
            }
        }
    }
}
