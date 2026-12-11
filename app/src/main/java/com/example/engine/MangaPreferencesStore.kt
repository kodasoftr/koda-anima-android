package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.MangaFontAsset
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64

/**
 * Isolated preferences & SAF folder discovery helper for Manga Studio Mode
 * (fonts directory + export directory + LAN font SHA-256 persistence).
 */
object MangaPreferencesStore {

    private const val PREFS_NAME = "kodanima_manga_studio_prefs"
    private const val KEY_FONTS_TREE_URI = "manga_fonts_tree_uri"
    private const val KEY_EXPORT_TREE_URI = "manga_export_tree_uri"
    private const val KEY_LAST_EXPORT_FORMAT = "manga_last_export_format"

    fun getFontsTreeUri(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FONTS_TREE_URI, null)
            ?.takeIf { it.isNotBlank() }

    fun setFontsTreeUri(context: Context, uriString: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FONTS_TREE_URI, uriString ?: "")
            .apply()
    }

    fun getExportTreeUri(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EXPORT_TREE_URI, null)
            ?.takeIf { it.isNotBlank() }

    fun setExportTreeUri(context: Context, uriString: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EXPORT_TREE_URI, uriString ?: "")
            .apply()
    }

    fun getLastExportFormat(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_EXPORT_FORMAT, "PNG") ?: "PNG"

    fun setLastExportFormat(context: Context, format: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_EXPORT_FORMAT, format)
            .apply()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun discoverLocalFonts(context: Context, embeddedFonts: List<MangaFontAsset> = emptyList()): List<MangaFontAsset> {
        val byKey = LinkedHashMap<String, MangaFontAsset>()

        // 1. Project-embedded fonts
        for (f in embeddedFonts) {
            val key = f.sha256.ifBlank { f.entryName.ifBlank { f.name } }
            byKey[key] = f
        }

        // 2. App-internal `filesDir/manga_fonts/` cache
        val dir = KhqStorageEngine.getFontCacheDirectory(context)
        dir.listFiles { f ->
            f.isFile && (f.name.endsWith(".ttf", ignoreCase = true) || f.name.endsWith(".otf", ignoreCase = true))
        }?.forEach { file ->
            runCatching {
                val bytes = file.readBytes()
                if (bytes.isNotEmpty()) {
                    val hash = sha256Hex(bytes)
                    val entry = "fonts/${file.name}"
                    if (!byKey.containsKey(hash) && !byKey.containsKey(entry)) {
                        byKey[hash] = MangaFontAsset(
                            name = file.nameWithoutExtension,
                            entryName = entry,
                            sha256 = hash,
                            sourceUri = Uri.fromFile(file).toString()
                        )
                    }
                }
            }
        }

        // 3. Optional persisted SAF custom fonts folder
        val treeRaw = getFontsTreeUri(context)
        if (!treeRaw.isNullOrBlank()) {
            runCatching {
                val treeUri = Uri.parse(treeRaw)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
                )
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(0) ?: continue
                        val displayName = cursor.getString(1) ?: continue
                        val lower = displayName.lowercase()
                        if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) continue
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val bytes = context.contentResolver.openInputStream(docUri)?.use { it.readBytes() }
                            ?: continue
                        if (bytes.isEmpty()) continue
                        val hash = sha256Hex(bytes)
                        if (!byKey.containsKey(hash)) {
                            val cleanName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                            val cachedFile = File(dir, cleanName)
                            if (!cachedFile.exists()) {
                                FileOutputStream(cachedFile).use { it.write(bytes) }
                            }
                            byKey[hash] = MangaFontAsset(
                                name = displayName.substringBeforeLast('.'),
                                entryName = "fonts/$cleanName",
                                sha256 = hash,
                                sourceUri = docUri.toString()
                            )
                        }
                    }
                }
            }
        }

        return byKey.values.sortedBy { it.name.lowercase() }
    }

    fun persistSyncedFont(context: Context, fileName: String, fontBytes: ByteArray): MangaFontAsset? {
        if (fontBytes.isEmpty()) return null
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".ttf", true) || it.endsWith(".otf", true)) it else "$it.ttf" }
        val dir = KhqStorageEngine.getFontCacheDirectory(context)
        val outFile = File(dir, safeName)
        return runCatching {
            FileOutputStream(outFile).use { it.write(fontBytes) }
            val hash = sha256Hex(fontBytes)
            MangaFontAsset(
                name = outFile.nameWithoutExtension,
                entryName = "fonts/$safeName",
                base64Bytes = Base64.getEncoder().encodeToString(fontBytes),
                sha256 = hash,
                sourceUri = Uri.fromFile(outFile).toString()
            )
        }.getOrNull()
    }
}
