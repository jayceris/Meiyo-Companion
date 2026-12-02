package site.meiyo.control

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Talks to Termux through its RUN_COMMAND intent. Needs `allow-external-apps = true` in ~/.termux/termux.properties. */
object Termux {
    const val PKG = "com.termux"
    private const val HOME = "/data/data/com.termux/files/home"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"

    fun installed(ctx: Context) = try { ctx.packageManager.getPackageInfo(PKG, 0); true } catch (_: Exception) { false }
    fun permitted(ctx: Context) = ctx.checkSelfPermission("com.termux.permission.RUN_COMMAND") == PackageManager.PERMISSION_GRANTED

    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /** Idempotent: starts the bot only when no process matches. `[s]rc` trick stops pgrep matching this very script. */
    fun script(bots: List<Cfg.Bot>): String {
        val sb = StringBuilder("export HOME=$HOME PREFIX=/data/data/com.termux/files/usr; export PATH=\$PREFIX/bin:\$PATH\n")
        sb.append("termux-wake-lock 2>/dev/null\n")
        for (b in bots) {
            val pat = if (b.match.isNotEmpty()) "[" + b.match[0] + "]" + b.match.substring(1) else b.match
            val dir = if (b.dir.startsWith("/")) b.dir else "\$HOME/" + b.dir
            sb.append("if ! pgrep -f ${q(pat)} >/dev/null 2>&1; then cd \"$dir\" 2>/dev/null && mkdir -p logs && ")
              .append("(nohup ${b.cmd} >> logs/companion.log 2>&1 &) ; fi\n")
        }
        return sb.toString()
    }

    private fun run(ctx: Context, script: String): String? {
        if (!installed(ctx)) return "Termux not installed"
        if (!permitted(ctx)) return "RUN_COMMAND permission not granted"
        return try {
            val i = Intent("com.termux.RUN_COMMAND").setClassName(PKG, "com.termux.app.RunCommandService")
                .putExtra("com.termux.RUN_COMMAND_PATH", BASH)
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", script))
                .putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME)
                .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            ctx.startForegroundService(i)
            null
        } catch (t: Throwable) { "Termux call failed: ${t.message}" }
    }

    /** Starts the dashboard bridge (idempotent: the starter script checks for a running one). */
    fun ensureBridge(ctx: Context): String = run(ctx,
        "export HOME=$HOME PREFIX=/data/data/com.termux/files/usr; export PATH=\$PREFIX/bin:\$PATH\ntermux-wake-lock 2>/dev/null\nbash \"\$HOME/meiyo/termux/meiyo-control-start.sh\"\n"
    ) ?: "bridge start requested"

    fun ensureBots(ctx: Context, bots: List<Cfg.Bot>): String {
        if (bots.isEmpty()) return "No extra bots"
        return run(ctx, script(bots)) ?: "Checked ${bots.size} extra bot(s)"
    }
}
