package site.meiyo.host

import android.content.Context
import android.system.Os
import java.io.File
import java.util.TimeZone

class NodeNative { external fun startNode(args: Array<String>): Int }

object NodeRunner {
    /** Blocks until Node exits. Call once per process. */
    fun run(ctx: Context, script: String, scriptArgs: List<String> = emptyList()): Int {
        System.loadLibrary("native-lib")
        System.loadLibrary("node")
        val dir = Paths.bot(ctx).also { it.mkdirs() }
        val launcher = File(ctx.filesDir, "launcher.js")
        ctx.assets.open("launcher.js").use { i -> launcher.outputStream().use { o -> i.copyTo(o) } }
        Os.setenv("MEIYO_DIR", dir.absolutePath, true)
        Os.setenv("HOME", ctx.filesDir.absolutePath, true)
        Os.setenv("TMPDIR", ctx.cacheDir.absolutePath, true)
        Os.setenv("TZ", TimeZone.getDefault().id, true)
        return NodeNative().startNode((listOf("node", launcher.absolutePath, script) + scriptArgs).toTypedArray())
    }
}
