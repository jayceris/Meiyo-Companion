package site.meiyo.host

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipFile

/** Imports a Meiyo zip (full folder or patch) into the bot directory, never overwriting live data. */
object Importer {
    private fun keep(rel: String, dest: File): Boolean {
        if (!dest.exists()) return false
        return rel.startsWith(".env") || rel == ".panel-control.json" || rel.startsWith("data/") || rel.startsWith("logs/")
    }

    fun import(ctx: Context, uri: Uri, log: (String) -> Unit): Boolean {
        val tmp = File(ctx.cacheDir, "import.zip")
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            val root = Paths.bot(ctx).also { it.mkdirs() }
            val rootPath = root.canonicalPath + File.separator
            ZipFile(tmp).use { zip ->
                val names = zip.entries().asSequence().map { it.name.replace('\\', '/') }.filter { it.isNotEmpty() }.toList()
                val tops = names.map { it.substringBefore('/') }.toSet()
                val strip = if (tops.size == 1 && names.any { it.contains('/') }) tops.first() + "/" else ""
                var n = 0; var skipped = 0
                for (e in zip.entries()) {
                    if (e.isDirectory) continue
                    var rel = e.name.replace('\\', '/').removePrefix(strip)
                    if (rel.isEmpty() || rel.contains("/.bin/") || rel.startsWith("__MACOSX")) continue
                    val dest = File(root, rel)
                    if (!dest.canonicalPath.startsWith(rootPath)) { log("Skipped unsafe path: $rel"); continue }
                    if (keep(rel, dest)) { skipped++; continue }
                    dest.parentFile?.mkdirs()
                    zip.getInputStream(e).use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                    n++
                    if (n % 1000 == 0) log("…$n files")
                }
                log("Imported $n files, kept $skipped existing (.env, data, logs).")
            }
            if (!Paths.hasBot(ctx)) log("Warning: src/index.js not found after import.")
            return true
        } catch (t: Throwable) { log("Import failed: ${t.message}"); return false }
        finally { tmp.delete() }
    }
}
