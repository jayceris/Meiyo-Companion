package site.meiyo.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Cfg(c).enabled) try { c.startForegroundService(Intent(c, KeepAliveService::class.java)) } catch (_: Throwable) {}
    }
}
