package site.meiyo.host

import android.content.Context
import android.content.Intent
import java.io.File
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

object Paths {
    fun bot(ctx: Context) = File(ctx.filesDir, "meiyo")
    fun log(ctx: Context) = File(bot(ctx), "logs/meiyo-live.log")
    fun taskLog(ctx: Context) = File(bot(ctx), "logs/task.log")
    fun pidFile(ctx: Context) = File(bot(ctx), "logs/meiyo.pid")
    fun hasBot(ctx: Context) = File(bot(ctx), "src/index.js").exists()
}

class Cfg(ctx: Context) {
    private val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    /** User wants the bot running (start on boot, restart after crash). */
    var run: Boolean
        get() = sp.getBoolean("run", false)
        set(v) = sp.edit().putBoolean("run", v).apply()
    var intervalSec: Int
        get() = sp.getInt("interval", 15)
        set(v) = sp.edit().putInt("interval", v.coerceIn(5, 600)).apply()
}

/** The Meiyo-Panel contract: the bot reads <bot>/.panel-control.json and mirrors logs/panel-to-meiyo.log. */
object PanelControl {
    data class State(val aiEnabled: Boolean, val commandsPaused: Boolean, val pausedCommands: List<String>)
    private fun file(ctx: Context) = File(Paths.bot(ctx), ".panel-control.json")

    fun read(ctx: Context): State = try {
        val j = JSONObject(file(ctx).readText())
        val arr = j.optJSONArray("pausedCommands") ?: JSONArray()
        State(j.optBoolean("aiEnabled", true), j.optBoolean("commandsPaused", false), (0 until arr.length()).map { arr.getString(it) })
    } catch (_: Throwable) { State(true, false, emptyList()) }

    fun write(ctx: Context, s: State) {
        val f = file(ctx); f.parentFile?.mkdirs()
        val j = JSONObject().put("commandsPaused", s.commandsPaused).put("pausedCommands", JSONArray(s.pausedCommands))
            .put("aiEnabled", s.aiEnabled).put("updatedAt", Instant.now().toString())
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(j.toString(2)); tmp.renameTo(f)
    }

    fun send(ctx: Context, line: String) {
        val f = File(Paths.bot(ctx), "logs/panel-to-meiyo.log"); f.parentFile?.mkdirs()
        f.appendText(line.replace('\n', ' ') + "\n")
    }
}

object Nodes {
    /** PID of the live bot process (written by scripts/panel-bridge.js), or null. */
    fun pid(ctx: Context): Int? {
        val p = try { Paths.pidFile(ctx).readText().trim().toInt() } catch (_: Throwable) { return null }
        val cmd = try { File("/proc/$p/cmdline").readText() } catch (_: Throwable) { return null }
        return if (cmd.startsWith(ctx.packageName + ":node")) p else null
    }
    fun alive(ctx: Context) = pid(ctx) != null

    fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, NodeService::class.java))

    fun stop(ctx: Context) {
        ctx.stopService(Intent(ctx, NodeService::class.java))
        pid(ctx)?.let { android.os.Process.killProcess(it) }
    }

    fun runTask(ctx: Context, script: String? = null, asset: String? = null) {
        val i = Intent(ctx, TaskService::class.java)
        script?.let { i.putExtra("script", it) }; asset?.let { i.putExtra("asset", it) }
        ctx.startForegroundService(i)
    }
}
