package app.olauncher.ui.coded

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.olauncher.R
import java.io.File

object CodedHomeStore {
    private const val ROOT = "coded-home"
    private const val INDEX = "index.html"
    private const val ASSET_ROOT = "coded-home"

    fun root(context: Context): File = File(context.filesDir, ROOT).apply { mkdirs() }

    fun indexFile(context: Context): File = File(root(context), INDEX)

    fun ensureSeeded(context: Context) {
        val dir = root(context)
        if (!File(dir, INDEX).exists()) {
            copyAsset(context, "$ASSET_ROOT/$INDEX", File(dir, INDEX))
        }
    }

    fun readIndex(context: Context): String {
        ensureSeeded(context)
        return indexFile(context).readText()
    }

    fun writeIndex(context: Context, text: String) {
        root(context).mkdirs()
        indexFile(context).writeText(text)
    }

    fun reset(context: Context) {
        root(context).deleteRecursively()
        root(context).mkdirs()
        ensureSeeded(context)
    }

    fun importHtml(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val displayName = queryDisplayName(context, uri)
        val mime = resolver.getType(uri)?.lowercase()
        val nameLooksHtml = displayName.endsWith(".html", ignoreCase = true) ||
            displayName.endsWith(".htm", ignoreCase = true) ||
            displayName.endsWith(".xhtml", ignoreCase = true)
        val mimeLooksHtml = mime == "text/html" || mime == "application/xhtml+xml"
        if (!nameLooksHtml && !mimeLooksHtml) {
            error(context.getString(R.string.coded_home_html_only))
        }

        val dir = root(context).canonicalFile
        val index = File(dir, INDEX)
        val backup = File(dir, "$INDEX.bak")
        val temp = File.createTempFile("index-", ".html.tmp", dir)
        try {
            var bytes = 0L
            resolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        bytes += read
                    }
                }
            } ?: error(context.getString(R.string.coded_home_empty))
            if (bytes == 0L) error(context.getString(R.string.coded_home_empty))
            if (!looksLikeHtml(temp)) error(context.getString(R.string.coded_home_invalid))

            if (index.exists()) index.copyTo(backup, overwrite = true)
            if (!temp.renameTo(index)) {
                if (index.exists() && !index.delete()) error(context.getString(R.string.coded_home_error))
                if (!temp.renameTo(index)) {
                    temp.copyTo(index, overwrite = true)
                }
            }
            val previous = index.lastModified()
            val now = System.currentTimeMillis()
            index.setLastModified(if (now > previous) now else previous + 1000L)
            return displayName
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun readApi(context: Context): String {
        return context.assets.open("$ASSET_ROOT/API.txt").bufferedReader().use { it.readText() }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        var name = ""
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0) {
                        val value = cursor.getString(column)
                        if (!value.isNullOrBlank()) name = value
                    }
                }
            }
        }
        return name.ifBlank {
            uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.takeIf { it.isNotBlank() }
                ?: "coded-home.html"
        }
    }

    private fun looksLikeHtml(file: File): Boolean {
        val sample = file.inputStream().bufferedReader().use { reader ->
            val buffer = CharArray(8192)
            val read = reader.read(buffer)
            if (read > 0) String(buffer, 0, read) else ""
        }.lowercase()
        return sample.contains("<html") || sample.contains("<!doctype html")
    }

    private fun copyAsset(context: Context, asset: String, target: File) {
        target.parentFile?.mkdirs()
        context.assets.open(asset).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
}
