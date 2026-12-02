package site.meiyo.control

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Client for the existing Termux dashboard bridge (termux/meiyo-control-server.js on 127.0.0.1:8765). */
object Bridge {
    private const val BASE = "http://127.0.0.1:8765"
    data class Status(val online: Boolean, val pid: Int?)

    private fun call(path: String, post: Boolean): String {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 3000; c.readTimeout = 8000
            if (post) { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close() }
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    /** null = bridge unreachable. */
    fun status(): Status? = try {
        val j = JSONObject(call("/api/status", false))
        Status(j.optBoolean("online"), if (j.isNull("pid")) null else j.optInt("pid"))
    } catch (_: Throwable) { null }

    fun start(): String? = try { JSONObject(call("/api/start", true)).optString("message") } catch (_: Throwable) { null }
}
