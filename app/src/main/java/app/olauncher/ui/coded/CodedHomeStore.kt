package app.olauncher.ui.coded

import android.content.Context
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

    fun readApi(context: Context): String {
        return context.assets.open("$ASSET_ROOT/API.txt").bufferedReader().use { it.readText() }
    }

    private fun copyAsset(context: Context, asset: String, target: File) {
        target.parentFile?.mkdirs()
        context.assets.open(asset).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
}
