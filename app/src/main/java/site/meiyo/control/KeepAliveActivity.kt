package site.meiyo.control

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.*
import rikka.shizuku.Shizuku

class KeepAliveActivity : Activity() {
    private lateinit var cfg: Cfg
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread { refresh() } }
    private val binderListener = Shizuku.OnBinderReceivedListener { runOnUiThread { refresh() } }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun log(s: String) = runOnUiThread { logView.append(s + "\n") }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply { text = label; isAllCaps = false; setOnClickListener { onClick() } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        cfg = Cfg(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(24)) }
        status = TextView(this).apply { textSize = 15f; setTextIsSelectable(true) }
        logView = TextView(this).apply { textSize = 12f; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true) }
        val botsEdit = EditText(this).apply {
            setText(cfg.bots); textSize = 13f; typeface = android.graphics.Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; minLines = 2
            hint = "folder|process match|start command"
        }
        val intervalEdit = EditText(this).apply { setText(cfg.intervalSec.toString()); inputType = InputType.TYPE_CLASS_NUMBER; hint = "check interval (s)" }

        root.addView(TextView(this).apply { text = "Meiyo Keep-Alive"; textSize = 22f })
        root.addView(status)
        root.addView(label("Extra bots, optional (one per line: folder in Termux home | process match | start command). Meiyo itself is handled through the dashboard bridge."))
        root.addView(botsEdit)
        root.addView(label("Check interval, seconds (15–3600)"))
        root.addView(intervalEdit)
        root.addView(CheckBox(this).apply {
            text = "Restart Meiyo if it is found stopped (undoes Stop from the dashboard)"
            isChecked = cfg.supervise; setOnCheckedChangeListener { _, v -> cfg.supervise = v }
        })
        root.addView(button("Save settings") {
            cfg.bots = botsEdit.text.toString(); cfg.intervalSec = intervalEdit.text.toString().toIntOrNull() ?: 60
            log("Saved. Restart the keep-alive service to apply."); refresh()
        })
        root.addView(section("1 · Permissions"))
        root.addView(button("Grant Shizuku access") { grantShizuku() })
        root.addView(button("Grant Termux RUN_COMMAND + notifications") { requestPerms() })
        root.addView(button("Open Shizuku app") { openPkg("moe.shizuku.privileged.api") })
        root.addView(section("2 · Anti-kill"))
        root.addView(button("Apply Shizuku tweaks now") { Thread { Tweaks.apply(this) { log(it) }; runOnUiThread { refresh() } }.start() })
        root.addView(button("Battery: ask for 'no restrictions'") { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) })
        root.addView(button("HyperOS: open Autostart screen") { openAutostart() })
        root.addView(button("Open this app's settings") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) })
        root.addView(section("3 · Run"))
        root.addView(button("Start keep-alive service") { KeepAliveService.start(this); log("Service started."); refresh() })
        root.addView(button("Stop keep-alive service") { KeepAliveService.stop(this); log("Service stopped."); refresh() })
        root.addView(button("Check bridge and bot now") {
            Thread {
                val st = Bridge.status()
                log(if (st == null) "Bridge not reachable on 127.0.0.1:8765 (starts via Termux: bash ~/meiyo/termux/meiyo-control-start.sh)"
                    else if (st.online) "Bridge ok, bot online (PID ${st.pid})" else "Bridge ok, bot stopped")
            }.start()
        })
        root.addView(button("Copy Termux setup line") {
            val line = "mkdir -p ~/.termux && grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties; termux-reload-settings"
            getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("termux", line))
            log("Copied. Paste it once into Termux, then restart Termux.")
        })
        root.addView(section("Log"))
        root.addView(logView)
        setContentView(ScrollView(this).apply { addView(root) })

        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListener(binderListener)
    }

    private fun label(t: String) = TextView(this).apply { text = t; textSize = 12f; setPadding(0, dp(10), 0, 0) }
    private fun section(t: String) = TextView(this).apply { text = t; textSize = 16f; setPadding(0, dp(18), 0, dp(4)) }

    override fun onResume() { super.onResume(); refresh() }
    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener); Shizuku.removeBinderReceivedListener(binderListener)
        super.onDestroy()
    }

    private fun refresh() {
        val shizukuUp = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        val ignoring = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        fun m(ok: Boolean) = if (ok) "✓" else "✗"
        status.text = """
            Shizuku running: ${m(shizukuUp)}   permission: ${m(Sh.ready())}
            Termux installed: ${m(Termux.installed(this))}   RUN_COMMAND: ${m(Termux.permitted(this))}
            Battery unrestricted: ${m(ignoring)}
            Keep-alive enabled: ${m(cfg.enabled)}   bots: ${cfg.parsedBots().size}
        """.trimIndent()
    }

    private fun grantShizuku() {
        try {
            if (!Shizuku.pingBinder()) { log("Shizuku is not running. Open Shizuku and start it (Wireless debugging or root)."); return }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) { log("Already granted."); return }
            Shizuku.requestPermission(100)
        } catch (t: Throwable) { log("Shizuku: ${t.message}") }
    }

    private fun requestPerms() {
        val p = mutableListOf("com.termux.permission.RUN_COMMAND")
        if (Build.VERSION.SDK_INT >= 33) p += android.Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(p.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); refresh() }

    private fun openPkg(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) startActivity(i) else log("$pkg is not installed.")
    }

    private fun openAutostart() {
        val tries = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity"))
        for (c in tries) try { startActivity(Intent().setComponent(c)); return } catch (_: Throwable) {}
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        log("Couldn't open the Autostart list directly. In Security > Permissions > Autostart enable Meiyo Companion and Termux.")
    }
}
