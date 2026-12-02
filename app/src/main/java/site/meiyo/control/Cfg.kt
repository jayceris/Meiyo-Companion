package site.meiyo.control

import android.content.Context

/** Settings. bots = EXTRA bots (optional), one per line: `folder|process-match|start command` (folder is relative to Termux home). */
class Cfg(ctx: Context) {
    private val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    var bots: String
        get() = sp.getString("bots", "")!!
        set(v) = sp.edit().putString("bots", v).apply()
    var intervalSec: Int
        get() = sp.getInt("interval", 60)
        set(v) = sp.edit().putInt("interval", v.coerceIn(15, 3600)).apply()
    /** Restart the Meiyo bot through the dashboard bridge when it is found stopped. */
    var supervise: Boolean
        get() = sp.getBoolean("supervise", true)
        set(v) = sp.edit().putBoolean("supervise", v).apply()
    /** Service should be running (start on boot, restart after kill). */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    data class Bot(val dir: String, val match: String, val cmd: String)
    fun parsedBots(): List<Bot> = bots.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { l -> l.split("|", limit = 3).map { it.trim() }.takeIf { it.size == 3 && it.all { s -> s.isNotEmpty() } }?.let { Bot(it[0], it[1], it[2]) } }
}
