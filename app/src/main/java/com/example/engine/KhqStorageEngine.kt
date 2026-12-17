package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.model.Layer
import com.example.model.MangaBrushType
import com.example.model.MangaFontAsset
import com.example.model.MangaGuides
import com.example.model.MangaLayerExtras
import com.example.model.MangaLooseText
import com.example.model.MangaOrientation
import com.example.model.MangaPage
import com.example.model.MangaPageMode
import com.example.model.MangaPaperStyle
import com.example.model.MangaProject
import com.example.model.MangaReadingDirection
import com.example.model.MangaScreentoneType
import com.example.model.MangaUnit
import com.example.model.ProjectType
import com.example.model.SpeechBalloon
import com.example.model.VectorPanelFrame
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.UUID

data class KhqSavedProjectEntry(
    val file: File,
    val project: MangaProject,
    val pageCount: Int,
    val sizeBytes: Long
) {
    val formattedSize: String
        get() = when {
            sizeBytes < 1024L -> "$sizeBytes B"
            sizeBytes < 1024L * 1024L -> "${sizeBytes / 1024L} KB"
            else -> String.format(java.util.Locale.US, "%.1f MB", sizeBytes / (1024f * 1024f))
        }
}

/**
 * Atomic `.khq` ZIP container serializer/deserializer for Kodanima Manga/Comic Studio.
 * Uses Rust `NativeRustBridge.packKhqZip` / `unpackKhqZip` with automatic pure-Kotlin ZIP fallback
 * and crash-safe `temp -> fsync -> atomic rename` persistence.
 */
object KhqStorageEngine {
    private const val TAG = "KhqStorageEngine"
    private const val KHQ_DIR_NAME = "khq_projects"
    const val KHQ_EXTENSION = ".khq"

    fun getKhqDirectory(context: Context): File {
        return File(context.filesDir, KHQ_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getFontCacheDirectory(context: Context): File {
        return File(context.filesDir, "manga_fonts").apply {
            if (!exists()) mkdirs()
        }
    }

    fun resolveProjectFile(context: Context, projectId: String): File {
        val safeId = projectId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(getKhqDirectory(context), "$safeId$KHQ_EXTENSION")
    }

    fun buildManifestJson(project: MangaProject): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("projectType", ProjectType.MANGA.name)
        root.put("id", project.id)
        root.put("name", project.name)
        root.put("pageMode", project.pageMode.id)
        root.put("readingDirection", project.readingDirection.id)
        root.put("orientation", project.orientation.id)
        root.put("unit", project.unit.id)
        root.put("dpi", project.dpi)
        root.put("paperStyle", project.paperStyle.id)
        root.put("guides", project.guides.toJson())
        root.put("activePageIndex", project.activePageIndex)
        root.put("activeMangaBrush", project.activeMangaBrush.id)
        root.put("crispOneBitInk", project.crispOneBitInk)
        root.put("halftoneLpi", project.halftoneLpi.toDouble())
        root.put("hatchSpacingPx", project.hatchSpacingPx.toDouble())
        root.put("speedLineCenterX", project.speedLineCenterX.toDouble())
        root.put("speedLineCenterY", project.speedLineCenterY.toDouble())
        root.put("stabilizerLevel", project.stabilizerLevel)
        root.put("screentoneType", project.screentoneType.id)
        root.put("screentoneDensity", project.screentoneDensity.toDouble())
        root.put("screentoneAngleDeg", project.screentoneAngleDeg.toDouble())
        root.put("screentoneIntensity", project.screentoneIntensity.toDouble())
        root.put("speedLineCount", project.speedLineCount)
        root.put("speedLineThicknessPx", project.speedLineThicknessPx.toDouble())
        root.put("speedLineIntensity", project.speedLineIntensity.toDouble())
        root.put("createdAt", project.createdAt)
        root.put("updatedAt", project.updatedAt)
        root.put("pageIds", JSONArray(project.pages.map { it.id }))

        project.paperBackground?.let { pb ->
            root.put("paperBackground", FileImportExportManager.canvasBackgroundToJson(pb))
        }

        val fontsArr = JSONArray()
        for (f in project.embeddedFonts) {
            fontsArr.put(f.toJson())
        }
        root.put("embeddedFonts", fontsArr)
        return root.toString()
    }

    fun pageToJson(page: MangaPage): String {
        val obj = JSONObject()
        obj.put("id", page.id)
        obj.put("pageNumber", page.pageNumber)
        obj.put("widthPx", page.widthPx)
        obj.put("heightPx", page.heightPx)
        obj.put("activeLayerIndex", page.activeLayerIndex)

        val layersArr = JSONArray()
        page.layers.forEach { layersArr.put(FileImportExportManager.layerToJson(it)) }
        obj.put("layers", layersArr)

        val panelsArr = JSONArray()
        page.panels.forEach { panelsArr.put(it.toJson()) }
        obj.put("panels", panelsArr)

        val balloonsArr = JSONArray()
        page.balloons.forEach { balloonsArr.put(it.toJson()) }
        obj.put("balloons", balloonsArr)

        val looseArr = JSONArray()
        page.looseTexts.forEach { looseArr.put(it.toJson()) }
        obj.put("looseTexts", looseArr)

        val extrasArr = JSONArray()
        page.layerExtras.values.forEach { extrasArr.put(it.toJson()) }
        obj.put("layerExtras", extrasArr)

        return obj.toString()
    }

    fun jsonToPage(rawJson: String, fallbackIdx: Int = 0): MangaPage {
        val obj = JSONObject(rawJson)

        val layers = ArrayList<Layer>()
        val lArr = obj.optJSONArray("layers")
        if (lArr != null) {
            for (i in 0 until lArr.length()) {
                val lo = lArr.optJSONObject(i) ?: continue
                layers.add(FileImportExportManager.jsonToLayer(lo, i, "Camada"))
            }
        }
        if (layers.isEmpty()) {
            layers.add(Layer(name = "Arte Final"))
        }

        val panels = ArrayList<VectorPanelFrame>()
        val pArr = obj.optJSONArray("panels")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                val po = pArr.optJSONObject(i) ?: continue
                panels.add(VectorPanelFrame.fromJson(po))
            }
        }

        val balloons = ArrayList<SpeechBalloon>()
        val bArr = obj.optJSONArray("balloons")
        if (bArr != null) {
            for (i in 0 until bArr.length()) {
                val bo = bArr.optJSONObject(i) ?: continue
                balloons.add(SpeechBalloon.fromJson(bo))
            }
        }

        val looseTexts = ArrayList<MangaLooseText>()
        val ltArr = obj.optJSONArray("looseTexts")
        if (ltArr != null) {
            for (i in 0 until ltArr.length()) {
                val lto = ltArr.optJSONObject(i) ?: continue
                looseTexts.add(MangaLooseText.fromJson(lto))
            }
        }

        val layerExtras = LinkedHashMap<String, MangaLayerExtras>()
        val exArr = obj.optJSONArray("layerExtras")
        if (exArr != null) {
            for (i in 0 until exArr.length()) {
                val exo = exArr.optJSONObject(i) ?: continue
                val parsed = MangaLayerExtras.fromJson(exo)
                if (parsed.layerId.isNotBlank()) {
                    layerExtras[parsed.layerId] = parsed
                }
            }
        }

        return MangaPage(
            id = obj.optString("id", UUID.randomUUID().toString()),
            pageNumber = obj.optInt("pageNumber", fallbackIdx + 1).coerceAtLeast(1),
            widthPx = obj.optInt("widthPx", 2480).coerceIn(128, 8192),
            heightPx = obj.optInt("heightPx", 3508).coerceIn(128, 8192),
            layers = layers,
            panels = panels,
            balloons = balloons,
            activeLayerIndex = obj.optInt("activeLayerIndex", 0).coerceIn(0, (layers.size - 1).coerceAtLeast(0)),
            looseTexts = looseTexts,
            layerExtras = layerExtras
        )
    }

    fun packToBytes(project: MangaProject): ByteArray {
        val manifest = buildManifestJson(project)
        val pages = project.pages.map { pageToJson(it) }
        val fonts = project.embeddedFonts.mapNotNull { font ->
            if (font.base64Bytes.isNotBlank()) {
                runCatching {
                    val decoded = Base64.getDecoder().decode(font.base64Bytes)
                    val entryFileName = font.entryName.removePrefix("fonts/").ifBlank { "${font.name}.ttf" }
                    entryFileName to decoded
                }.getOrNull()
            } else {
                null
            }
        }
        return NativeRustBridge.packKhqZip(manifest, pages, fonts.toMap())
    }

    fun unpackFromBytes(zipBytes: ByteArray): MangaProject? {
        val unpacked = NativeRustBridge.unpackKhqZip(zipBytes) ?: return null
        val (manifestRaw, pagesRaw) = unpacked
        return runCatching {
            val root = JSONObject(manifestRaw)
            val pType = root.optString("projectType", ProjectType.MANGA.name)
            if (!pType.equals(ProjectType.MANGA.name, ignoreCase = true)) return@runCatching null

            val pages = pagesRaw.mapIndexed { idx, pJson ->
                jsonToPage(pJson, fallbackIdx = idx)
            }.ifEmpty {
                listOf(MangaPage())
            }

            val fontsArr = root.optJSONArray("embeddedFonts")
            val fonts = ArrayList<MangaFontAsset>()
            if (fontsArr != null) {
                for (i in 0 until fontsArr.length()) {
                    val fo = fontsArr.optJSONObject(i) ?: continue
                    fonts.add(MangaFontAsset.fromJson(fo))
                }
            }

            MangaProject(
                id = root.optString("id", UUID.randomUUID().toString()),
                name = root.optString("name", "Mangá / HQ"),
                projectType = ProjectType.MANGA,
                pageMode = MangaPageMode.fromId(root.optString("pageMode")),
                unit = MangaUnit.fromId(root.optString("unit")),
                dpi = root.optInt("dpi", 300).coerceIn(72, 1200),
                orientation = MangaOrientation.fromId(root.optString("orientation")),
                readingDirection = MangaReadingDirection.fromId(root.optString("readingDirection")),
                paperStyle = MangaPaperStyle.fromId(root.optString("paperStyle")),
                guides = MangaGuides.fromJson(root.optJSONObject("guides")),
                activePageIndex = root.optInt("activePageIndex", 0).coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                pages = pages,
                embeddedFonts = fonts,
                activeMangaBrush = MangaBrushType.fromId(root.optString("activeMangaBrush")),
                crispOneBitInk = root.optBoolean("crispOneBitInk", false),
                halftoneLpi = root.optDouble("halftoneLpi", 60.0).toFloat().coerceIn(10f, 150f),
                hatchSpacingPx = root.optDouble("hatchSpacingPx", 10.0).toFloat().coerceIn(3f, 48f),
                speedLineCenterX = root.optDouble("speedLineCenterX", 0.5).toFloat().coerceIn(0f, 1f),
                speedLineCenterY = root.optDouble("speedLineCenterY", 0.5).toFloat().coerceIn(0f, 1f),
                stabilizerLevel = root.optInt("stabilizerLevel", 4).coerceIn(0, 10),
                screentoneType = MangaScreentoneType.fromId(root.optString("screentoneType")),
                screentoneDensity = root.optDouble("screentoneDensity", 0.45).toFloat().coerceIn(0.05f, 0.95f),
                screentoneAngleDeg = root.optDouble("screentoneAngleDeg", 45.0).toFloat().coerceIn(-180f, 180f),
                screentoneIntensity = root.optDouble("screentoneIntensity", 0.85).toFloat().coerceIn(0.05f, 1f),
                speedLineCount = root.optInt("speedLineCount", 36).coerceIn(4, 240),
                speedLineThicknessPx = root.optDouble("speedLineThicknessPx", 3.2).toFloat().coerceIn(0.5f, 24f),
                speedLineIntensity = root.optDouble("speedLineIntensity", 0.85).toFloat().coerceIn(0.1f, 1f),
                paperBackground = root.optJSONObject("paperBackground")?.let {
                    FileImportExportManager.jsonToCanvasBackground(it)
                },
                createdAt = root.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = root.optLong("updatedAt", System.currentTimeMillis())
            )
        }.onFailure {
            Log.e(TAG, "unpackFromBytes failed: ${it.message}")
        }.getOrNull()
    }

    /**
     * Crash-safe atomic `.khq` write: `tempFile -> flush + fd.sync() -> atomic rename`.
     */
    fun saveProjectAtomic(context: Context, project: MangaProject): File? {
        val updatedProject = project.copy(
            projectType = ProjectType.MANGA,
            updatedAt = System.currentTimeMillis()
        )
        val zipBytes = packToBytes(updatedProject)
        if (zipBytes.isEmpty()) return null
        val target = resolveProjectFile(context, updatedProject.id)
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            FileOutputStream(temp).use { fos ->
                fos.write(zipBytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (target.exists() && !target.delete()) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            } else if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target
        } catch (e: Exception) {
            Log.e(TAG, "saveProjectAtomic failed: ${e.message}")
            runCatching { temp.delete() }
            null
        }
    }

    fun loadProjectFromFile(file: File): MangaProject? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            unpackFromBytes(file.readBytes())
        }.getOrNull()
    }

    fun listSavedKhqProjects(context: Context): List<KhqSavedProjectEntry> {
        val dir = getKhqDirectory(context)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(KHQ_EXTENSION, ignoreCase = true) }
            ?: return emptyList()
        return files.mapNotNull { f ->
            val proj = loadProjectFromFile(f) ?: return@mapNotNull null
            KhqSavedProjectEntry(
                file = f,
                project = proj,
                pageCount = proj.pages.size,
                sizeBytes = f.length()
            )
        }.sortedByDescending { it.project.updatedAt }
    }

    fun deleteKhqProject(context: Context, projectId: String): Boolean {
        val target = resolveProjectFile(context, projectId)
        return !target.exists() || target.delete()
    }

    fun importKhqFromUri(context: Context, uri: Uri): MangaProject? {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val parsed = unpackFromBytes(bytes) ?: return null
        val cleanName = resolveDisplayName(context, uri)?.removeSuffix(KHQ_EXTENSION)?.ifBlank { null }
            ?: parsed.name
        val restored = parsed.copy(name = cleanName, updatedAt = System.currentTimeMillis())
        saveProjectAtomic(context, restored)
        return restored
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }
}

/**
 * Sparse LRU page-cache & page-CRUD coordinator so multi-page Manga projects
 * NEVER hold all page raster buffers simultaneously in RAM.
 */
class MangaPageManager(
    private val maxCachedPages: Int = 3
) {
    private val pagePreviewBitmaps = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size > maxCachedPages.coerceIn(1, 6) && eldest != null) {
                KodanimaBitmapPool.release(eldest.value)
                return true
            }
            return false
        }
    }

    @Synchronized
    fun getCachedPageBitmap(pageId: String): Bitmap? = pagePreviewBitmaps[pageId]?.takeIf { !it.isRecycled }

    @Synchronized
    fun putCachedPageBitmap(pageId: String, bmp: Bitmap) {
        val prev = pagePreviewBitmaps.put(pageId, bmp)
        if (prev != null && prev !== bmp) {
            KodanimaBitmapPool.release(prev)
        }
    }

    @Synchronized
    fun invalidatePage(pageId: String) {
        pagePreviewBitmaps.remove(pageId)?.let { KodanimaBitmapPool.release(it) }
    }

    @Synchronized
    fun evictAllExcept(keepPageIds: Set<String>) {
        val iterator = pagePreviewBitmaps.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in keepPageIds) {
                KodanimaBitmapPool.release(entry.value)
                iterator.remove()
            }
        }
    }

    @Synchronized
    fun clear() {
        pagePreviewBitmaps.values.forEach { KodanimaBitmapPool.release(it) }
        pagePreviewBitmaps.clear()
    }

    fun addPage(project: MangaProject, insertAfterActive: Boolean = true): MangaProject {
        val ref = project.activePage
        val insertAt = if (insertAfterActive) {
            (project.activePageIndex + 1).coerceIn(0, project.pages.size)
        } else {
            project.pages.size
        }
        val newPage = MangaPage(
            id = UUID.randomUUID().toString(),
            pageNumber = insertAt + 1,
            widthPx = ref.widthPx,
            heightPx = ref.heightPx,
            layers = listOf(Layer(name = "Balões / Arte-Final"), Layer(name = "Rascunho"))
        )
        val mutable = project.pages.toMutableList()
        mutable.add(insertAt, newPage)
        val reindexed = mutable.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        return project.copy(
            pages = reindexed,
            activePageIndex = insertAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun duplicatePage(project: MangaProject, pageIndex: Int): MangaProject {
        val src = project.pages.getOrNull(pageIndex) ?: return project
        val layerIdRemap = LinkedHashMap<String, String>()
        val newLayers = src.layers.map { layer ->
            val newId = UUID.randomUUID().toString()
            layerIdRemap[layer.id] = newId
            layer.copy(
                id = newId,
                strokes = layer.strokes.map { it.copy(id = UUID.randomUUID().toString()) }
            )
        }
        val panelIdRemap = LinkedHashMap<String, String>()
        val newPanels = src.panels.map { p ->
            val newPid = UUID.randomUUID().toString()
            panelIdRemap[p.id] = newPid
            p.copy(id = newPid)
        }
        val newExtras = LinkedHashMap<String, MangaLayerExtras>()
        src.layerExtras.forEach { (oldLayerId, extras) ->
            val remappedLayerId = layerIdRemap[oldLayerId] ?: oldLayerId
            newExtras[remappedLayerId] = extras.copy(
                layerId = remappedLayerId,
                parentFolderId = extras.parentFolderId?.let { layerIdRemap[it] ?: it },
                ownerPanelId = extras.ownerPanelId?.let { panelIdRemap[it] ?: it }
            )
        }
        val dup = src.copy(
            id = UUID.randomUUID().toString(),
            layers = newLayers,
            panels = newPanels,
            balloons = src.balloons.map { it.copy(id = UUID.randomUUID().toString()) },
            looseTexts = src.looseTexts.map { it.copy(id = UUID.randomUUID().toString()) },
            layerExtras = newExtras
        )
        val mutable = project.pages.toMutableList()
        val insertAt = (pageIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertAt, dup)
        val reindexed = mutable.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        return project.copy(
            pages = reindexed,
            activePageIndex = insertAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun reorderPages(project: MangaProject, fromIndex: Int, toIndex: Int): MangaProject {
        if (fromIndex !in project.pages.indices || toIndex !in project.pages.indices || fromIndex == toIndex) {
            return project
        }
        val mutable = project.pages.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val activeId = project.activePage.id
        val reindexed = mutable.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        val nextActive = reindexed.indexOfFirst { it.id == activeId }.takeIf { it >= 0 } ?: 0
        return project.copy(
            pages = reindexed,
            activePageIndex = nextActive,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun deletePage(project: MangaProject, pageIndex: Int): MangaProject {
        if (project.pages.size <= 1 || pageIndex !in project.pages.indices) return project
        val removed = project.pages[pageIndex]
        invalidatePage(removed.id)
        val mutable = project.pages.toMutableList()
        mutable.removeAt(pageIndex)
        val reindexed = mutable.mapIndexed { idx, p -> p.copy(pageNumber = idx + 1) }
        val nextIdx = pageIndex.coerceIn(0, reindexed.lastIndex)
        return project.copy(
            pages = reindexed,
            activePageIndex = nextIdx,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun navigateToPage(project: MangaProject, targetIndex: Int): MangaProject {
        if (project.pages.isEmpty()) return project
        val clamped = targetIndex.coerceIn(0, project.pages.lastIndex)
        val keepIds = buildSet {
            add(project.pages[clamped].id)
            if (clamped - 1 in project.pages.indices) add(project.pages[clamped - 1].id)
            if (clamped + 1 in project.pages.indices) add(project.pages[clamped + 1].id)
        }
        evictAllExcept(keepIds)
        return project.copy(activePageIndex = clamped)
    }
}
