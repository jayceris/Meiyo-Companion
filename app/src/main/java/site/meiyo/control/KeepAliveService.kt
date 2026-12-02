package site.meiyo.control

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.*
import java.text.SimpleDateFormat
import java.util.*

class KeepAliveService : Service() {
    private lateinit var cfg: Cfg
    private lateinit var thread: HandlerThread
    private lateinit var h: Handler
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var lastTweaks = 0L
    @Volatile private var running = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        cfg = Cfg(this)
        thread = HandlerThread("meiyo-watchdog").also { it.start() }
        h = Handler(thread.looper)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("keepalive", "Keep-alive", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg("Starting…")
        if (!running) {
            running = true
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meiyo:keepalive").apply { setReferenceCounted(false); acquire() }
            @Suppress("DEPRECATION")
            wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "meiyo:wifi").apply { setReferenceCounted(false); acquire() }
            h.post(tick)
        }
        return START_STICKY
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.currentTimeMillis()
            var note = ""
            if (Sh.ready() && now - lastTweaks > 30 * 60_000L) { Tweaks.apply(this@KeepAliveService) {}; lastTweaks = now; note = "tweaks re-applied · " }
            val ctx = this@KeepAliveService
            var st = Bridge.status()
            var r: String
            if (st == null) {
                r = Termux.ensureBridge(ctx)
                try { Thread.sleep(6000) } catch (_: InterruptedException) { return }
                st = Bridge.status()
                r = if (st == null) "bridge down: $r" else "bridge restarted"
            } else r = "bridge ok"
            if (st != null) {
                r += if (st.online) " · bot online (PID ${st.pid})"
                else if (cfg.supervise) " · bot was down: " + (Bridge.start() ?: "start failed")
                else " · bot stopped (supervision off)"
            }
            val extra = cfg.parsedBots()
            if (extra.isNotEmpty()) r += " · " + Termux.ensureBots(ctx, extra)
            val shiz = if (Sh.ready()) "Shizuku ✓" else "Shizuku ✗"
            startFg("$note$r · $shiz · " + SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()))
            h.postDelayed(this, cfg.intervalSec * 1000L)
        }
    }

    private fun startFg(text: String) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "keepalive").setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Meiyo Companion").setContentText(text).setOngoing(true).setContentIntent(open).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
    }

    private fun scheduleRestart() {
        if (!cfg.enabled) return
        val pi = PendingIntent.getBroadcast(this, 1, Intent(this, BootReceiver::class.java).setAction("site.meiyo.control.RESTART"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 5000, pi)
    }

    override fun onTaskRemoved(rootIntent: Intent?) { scheduleRestart() }

    override fun onDestroy() {
        running = false
        h.removeCallbacksAndMessages(null); thread.quitSafely()
        wake?.takeIf { it.isHeld }?.release(); wifi?.takeIf { it.isHeld }?.release()
        scheduleRestart()
        super.onDestroy()
    }

    companion object {
        fun start(c: Context) { Cfg(c).enabled = true; c.startForegroundService(Intent(c, KeepAliveService::class.java)) }
        fun stop(c: Context) { Cfg(c).enabled = false; c.stopService(Intent(c, KeepAliveService::class.java)) }
    }
}
