package site.meiyo.host

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.system.exitProcess

private fun notif(ctx: Context, text: String): Notification {
    ctx.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel("host", "Meiyo Host", NotificationManager.IMPORTANCE_LOW))
    val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(ctx, "host").setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle("Meiyo Host").setContentText(text).setOngoing(true).setContentIntent(open).build()
}

/** Runs the bot in its own process (":node"). When Node exits, the process dies and HostService starts a fresh one. */
class NodeService : Service() {
    private var started = false
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(2, notif(this, "Bot process running"))
        if (!started) {
            started = true
            Thread({
                val rc = try { NodeRunner.run(this, "src/index.js") } catch (t: Throwable) { android.util.Log.e("MEIYO", "node failed", t); 1 }
                android.util.Log.i("MEIYO", "node exited rc=$rc")
                exitProcess(rc)
            }, "node-main").apply { priority = Thread.NORM_PRIORITY; start() }
        }
        return START_NOT_STICKY
    }
}

/** One-off Node script (":task" process), e.g. registering slash commands. The process exits afterwards. */
class TaskService : Service() {
    private var started = false
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(3, notif(this, "Running task…"))
        if (!started) {
            started = true
            val script = intent?.getStringExtra("script") ?: intent?.getStringExtra("asset")?.let { a ->
                val f = File(filesDir, "tasks/$a"); f.parentFile?.mkdirs()
                assets.open(a).use { i -> f.outputStream().use { o -> i.copyTo(o) } }; f.absolutePath
            }
            if (script == null) { exitProcess(0) }
            Thread({
                val rc = try { NodeRunner.run(this, script) } catch (t: Throwable) { android.util.Log.e("MEIYO", "task failed", t); 1 }
                android.util.Log.i("MEIYO", "task exited rc=$rc")
                exitProcess(rc)
            }, "node-task").start()
        }
        return START_NOT_STICKY
    }
}

/** Main process: 24/7 supervisor. Wake + Wi-Fi lock, restarts the bot process, re-applies Shizuku tweaks. */
class HostService : Service() {
    private lateinit var cfg: Cfg
    private lateinit var thread: HandlerThread
    private lateinit var h: Handler
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var lastTweaks = 0L
    private var lastStart = 0L
    @Volatile private var running = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        cfg = Cfg(this)
        thread = HandlerThread("meiyo-watchdog").also { it.start() }
        h = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notif(this, "Starting…"))
        if (!running) {
            running = true
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meiyo:host").apply { setReferenceCounted(false); acquire() }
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
            if (Sh.ready() && now - lastTweaks > 30 * 60_000L) { Tweaks.apply(this@HostService) {}; lastTweaks = now; note = "tweaks re-applied · " }
            val ctx = this@HostService
            val msg = when {
                !Paths.hasBot(ctx) -> "No bot imported yet"
                !cfg.run -> "Bot stopped"
                else -> {
                    val pid = Nodes.pid(ctx)
                    if (pid != null) "Bot running (PID $pid)"
                    else if (now - lastStart > 20_000L) { lastStart = now; try { Nodes.start(ctx); "Starting bot…" } catch (t: Throwable) { "Start failed: ${t.message}" } }
                    else "Starting bot…"
                }
            }
            val shiz = if (Sh.ready()) "Shizuku ✓" else "Shizuku ✗"
            (getSystemService(NotificationManager::class.java)).notify(1, notif(ctx, "$note$msg · $shiz · " + SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())))
            h.postDelayed(this, cfg.intervalSec * 1000L)
        }
    }

    private fun scheduleRestart() {
        val pi = PendingIntent.getBroadcast(this, 1, Intent(this, BootReceiver::class.java).setAction("site.meiyo.host.RESTART"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 5000, pi)
    }

    override fun onTaskRemoved(rootIntent: Intent?) { if (cfg.run) scheduleRestart() }

    override fun onDestroy() {
        running = false
        h.removeCallbacksAndMessages(null); thread.quitSafely()
        wake?.takeIf { it.isHeld }?.release(); wifi?.takeIf { it.isHeld }?.release()
        if (cfg.run) scheduleRestart()
        super.onDestroy()
    }

    companion object {
        fun ensure(c: Context) = c.startForegroundService(Intent(c, HostService::class.java))
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Cfg(c).run) try { HostService.ensure(c) } catch (_: Throwable) {}
    }
}
