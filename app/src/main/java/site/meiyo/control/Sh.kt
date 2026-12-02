package site.meiyo.control

import rikka.shizuku.Shizuku

/** Runs shell commands as the `shell` user through Shizuku. */
object Sh {
    data class Res(val code: Int, val out: String)

    fun ready(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    // Shizuku.newProcess is private since API 13; reflection is the usual workaround.
    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            .apply { isAccessible = true }
    }

    fun run(cmd: String): Res = try {
        val p = newProcess.invoke(null, arrayOf("sh", "-c", "$cmd 2>&1"), null, null) as Process
        val out = p.inputStream.bufferedReader().readText().trim()
        Res(p.waitFor(), out)
    } catch (t: Throwable) { Res(-1, t.javaClass.simpleName + ": " + (t.message ?: "")) }
}
