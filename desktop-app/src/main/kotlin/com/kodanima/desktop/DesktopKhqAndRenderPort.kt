package com.kodanima.desktop

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.kodanima.shared.platform.SharedAntiAliasingMode
import com.kodanima.shared.platform.SharedImageEnhancer
import com.kodanima.shared.platform.SharedKhqZipSpec
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Windows & Linux JVM port of Android's:
 * - `KhqStorageEngine` (atomic `.khq` ZIP container with `manifest.json` + `pages/page_XXXX.json`
 *   + crash-safe `temp -> fsync -> atomic rename`)
 * - `RenderEnhancementEngine` (FXAA/SMAA/TAA post-processing, frame interpolation, TIFF export)
 * - `SafExportManager` / clipboard / native file manager reveal
 */
object DesktopKhqArchive {

    private const val MAX_ARCHIVE_BYTES = 64L * 1024L * 1024L
    private const val MAX_ENTRY_BYTES = 32 * 1024 * 1024

    private fun writeProjectToZipStream(project: MangaProject, zos: ZipOutputStream) {
        val manifest = JsonObject().apply {
            addProperty("schemaVersion", SharedKhqZipSpec.SCHEMA_VERSION)
            addProperty("projectType", "MANGA")
            addProperty("id", project.id)
            addProperty("name", project.name)
            addProperty("width", project.width)
            addProperty("height", project.height)
            addProperty("dpi", project.dpi)
            addProperty("paperArgb", project.paperArgb)
            addProperty("paperTextureKind", project.paperTextureKind)
            add("pageIds", JsonArray().apply { project.pages.forEach { add(it.id) } })
        }
        zos.putNextEntry(ZipEntry(SharedKhqZipSpec.MANIFEST_ENTRY))
        zos.write(manifest.toString().toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        project.pages.forEachIndexed { idx, page ->
            zos.putNextEntry(ZipEntry(SharedKhqZipSpec.pageEntryName(idx)))
            zos.write(DesktopStorage.toCompactJson(page).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        // Include full lossless desktop snapshot for exact round-trip preservation
        zos.putNextEntry(ZipEntry(SharedKhqZipSpec.DESKTOP_PROJECT_ENTRY))
        zos.write(DesktopStorage.toCompactJson(project).toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    fun packToZipBytes(project: MangaProject): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos -> writeProjectToZipStream(project, zos) }
        return baos.toByteArray()
    }

    fun saveProjectAtomic(project: MangaProject, targetFile: File): Result<File> = runCatching {
        val parent = targetFile.parentFile ?: File(".")
        if (!parent.exists()) parent.mkdirs()
        val temp = File(parent, "${targetFile.name}.tmp")
        try {
            FileOutputStream(temp).use { fos ->
                ZipOutputStream(BufferedOutputStream(fos)).use { zos ->
                    writeProjectToZipStream(project, zos)
                }
                runCatching { fos.fd.sync() }
            }
            runCatching {
                Files.move(temp.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.onFailure {
                Files.move(temp.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            targetFile
        } catch (t: Throwable) {
            runCatching { Files.deleteIfExists(temp.toPath()) }
            throw t
        }
    }

    private fun readZipEntryBounded(zis: ZipInputStream, maxBytes: Int = MAX_ENTRY_BYTES): String? {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            baos.write(buf, 0, n)
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    fun loadProjectFromFile(file: File): MangaProject? {
        if (!file.exists() || !file.isFile || file.length() > MAX_ARCHIVE_BYTES) return null
        val header = ByteArray(4)
        val headerRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (headerRead >= 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            return unpackFromZipFile(file)?.let { DesktopStorage.sanitizeMangaProject(it) }
        }
        // Backward compatibility with legacy plain-JSON .khq files
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                DesktopStorage.fromJson(reader.readText(), MangaProject::class.java)
                    ?.let { DesktopStorage.sanitizeMangaProject(it) }
            }
        }.getOrNull()
    }

    private fun unpackFromZipFile(file: File): MangaProject? = runCatching {
        var fullDesktopJson: String? = null
        var manifestJson: String? = null
        val pageJsons = sortedMapOf<String, String>()

        ZipInputStream(BufferedInputStream(FileInputStream(file))).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
                    zis.closeEntry()
                    continue
                }
                when {
                    name == SharedKhqZipSpec.DESKTOP_PROJECT_ENTRY -> fullDesktopJson = readZipEntryBounded(zis)
                    name == SharedKhqZipSpec.MANIFEST_ENTRY -> manifestJson = readZipEntryBounded(zis)
                    name.startsWith(SharedKhqZipSpec.PAGES_DIR) && name.endsWith(".json") -> {
                        readZipEntryBounded(zis)?.let { pageJsons[name] = it }
                    }
                }
                zis.closeEntry()
            }
        }

        if (!fullDesktopJson.isNullOrBlank()) {
            return@runCatching DesktopStorage.fromJson(fullDesktopJson, MangaProject::class.java)
        }

        if (!manifestJson.isNullOrBlank()) {
            val m = DesktopStorage.fromJson(manifestJson, JsonObject::class.java) ?: return@runCatching null
            val pages = pageJsons.values.mapNotNull { pj ->
                DesktopStorage.fromJson(pj, MangaPage::class.java)
            }.toMutableList()
            if (pages.isEmpty()) pages.add(MangaPage())
            return@runCatching MangaProject(
                id = m.get("id")?.asString ?: java.util.UUID.randomUUID().toString(),
                name = m.get("name")?.asString ?: "Mangá Importado",
                width = m.get("width")?.asInt ?: 1240,
                height = m.get("height")?.asInt ?: 1754,
                dpi = m.get("dpi")?.asInt ?: 300,
                paperArgb = m.get("paperArgb")?.asInt ?: 0xFFFFFFFF.toInt(),
                paperTextureKind = m.get("paperTextureKind")?.asString ?: "none",
                pages = pages
            )
        }
        null
    }.getOrNull()
}

object DesktopImageExportPort {

    private val EMPTY_PIXELS = IntArray(0)

    fun applyAntiAliasing(
        src: BufferedImage,
        prevFramePixels: IntArray?,
        mode: SharedAntiAliasingMode
    ): Pair<BufferedImage, IntArray> {
        if (mode == SharedAntiAliasingMode.NONE) {
            return src to EMPTY_PIXELS
        }
        val w = src.width
        val h = src.height
        val srcPixels = IntArray(w * h)
        src.getRGB(0, 0, w, h, srcPixels, 0, w)
        val processed = SharedImageEnhancer.applyAntiAliasing(srcPixels, prevFramePixels, w, h, mode)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        out.setRGB(0, 0, w, h, processed, 0, w)
        return out to processed
    }

    fun writeTiff(image: BufferedImage, targetFile: File): Boolean = runCatching {
        val w = image.width
        val h = image.height
        val pixels = IntArray(w * h)
        image.getRGB(0, 0, w, h, pixels, 0, w)
        val bytes = SharedImageEnhancer.encodeArgbToTiffBytes(pixels, w, h)
        targetFile.parentFile?.mkdirs()
        targetFile.writeBytes(bytes)
        true
    }.getOrDefault(false)

    fun copyTextToClipboard(text: String): Boolean = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        true
    }.getOrDefault(false)

    fun readTextFromClipboard(): String? = runCatching {
        val cb = Toolkit.getDefaultToolkit().systemClipboard
        if (cb.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
            cb.getData(DataFlavor.stringFlavor) as? String
        } else null
    }.getOrNull()

    fun revealInFileManager(file: File): Boolean = runCatching {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.contains("win") -> {
                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
                true
            }
            os.contains("linux") -> {
                val targetDir = if (file.isDirectory) file else (file.parentFile ?: file)
                ProcessBuilder("xdg-open", targetDir.absolutePath).start()
                true
            }
            Desktop.isDesktopSupported() -> {
                val targetDir = if (file.isDirectory) file else (file.parentFile ?: file)
                Desktop.getDesktop().open(targetDir)
                true
            }
            else -> false
        }
    }.getOrDefault(false)
}
