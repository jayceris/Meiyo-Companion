package site.meiyo.host

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.widget.*
import rikka.shizuku.Shizuku
import java.io.File

class MainActivity : Activity() {
    private lateinit var cfg: Cfg
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var actLog: TextView
    private lateinit var aiSwitch: Switch
    private lateinit var pauseAll: Switch
    private lateinit var pausedEdit: EditText
    private val ui = Handler(Looper.getMainLooper())
    private var showTask = false
    private var resumed = false
    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ -> ui.post { refresh() } }
    private val binderListener = Shizuku.OnBinderReceivedListener { ui.post { refresh() } }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun say(s: String) = runOnUiThread { actLog.append(s + "\n") }
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }
    private fun head(t: String) = TextView(this).apply { text = t; textSize = 16f; setPadding(0, dp(18), 0, dp(4)) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        cfg = Cfg(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(24)) }
        status = TextView(this).apply { textSize = 14f; setTextIsSelectable(true) }
        actLog = TextView(this).apply { textSize = 12f; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true) }
        logView = TextView(this).apply { textSize = 11f; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true) }

        root.addView(TextView(this).apply { text = "Meiyo Host"; textSize = 22f })
        root.addView(status)

        root.addView(head("Bot"))
        root.addView(btn("Import Meiyo zip (full folder or patch)") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 41)
        })
        root.addView(btn("Edit .env") { editEnv() })
        root.addView(btn("Start") { cfg.run = true; HostService.ensure(this); say("Start requested."); refresh() })
        root.addView(btn("Stop") { cfg.run = false; Nodes.stop(this); say("Stopped."); refresh() })
        root.addView(btn("Restart") { Nodes.stop(this); cfg.run = true; HostService.ensure(this); say("Restart requested (the watchdog starts it within ${cfg.intervalSec}s)."); refresh() })
        root.addView(btn("Register slash commands (deploy-commands.js)") {
            if (!Paths.hasBot(this)) say("Import the bot first.") else { Nodes.runTask(this, script = "deploy-commands.js"); showTask = true; say("Task started; see the task output below.") }
        })

        root.addView(head("Panel (writes .panel-control.json, read live by the bot)"))
        aiSwitch = Switch(this).apply { text = "AI chat enabled" }
        pauseAll = Switch(this).apply { text = "Pause ALL commands" }
        pausedEdit = EditText(this).apply { hint = "Paused commands, comma separated"; inputType = InputType.TYPE_CLASS_TEXT }
        root.addView(aiSwitch); root.addView(pauseAll); root.addView(pausedEdit)
        root.addView(btn("Apply panel settings") {
            val cmds = pausedEdit.text.toString().split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            PanelControl.write(this, PanelControl.State(aiSwitch.isChecked, pauseAll.isChecked, cmds)); say("Panel settings saved.")
        })
        val msgEdit = EditText(this).apply { hint = "Message to show in the bot's terminal log" }
        root.addView(msgEdit)
        root.addView(btn("Send to bot terminal ([PANEL] line)") {
            val t = msgEdit.text.toString().trim(); if (t.isNotEmpty()) { PanelControl.send(this, t); msgEdit.setText(""); say("Sent.") }
        })

        root.addView(head("Live output"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btn("Bot log") { showTask = false; pollLog() }); row.addView(btn("Task output") { showTask = true; pollLog() })
        root.addView(row)
        root.addView(logView)

        root.addView(head("Keep alive (HyperOS / Android)"))
        root.addView(btn("Grant Shizuku access") { grantShizuku() })
        root.addView(btn("Open Shizuku app") { packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { startActivity(it) } ?: say("Shizuku not installed.") })
        root.addView(btn("Apply Shizuku tweaks now") { Thread { Tweaks.apply(this) { say(it) }; ui.post { refresh() } }.start() })
        root.addView(btn("Battery: allow unrestricted") { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) })
        root.addView(btn("HyperOS: open Autostart screen") { openAutostart() })
        root.addView(btn("App settings") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) })
        root.addView(btn("Run runtime self-test (Node + TLS)") { Nodes.runTask(this, asset = "selftest.js"); showTask = true; say("Self-test started; see Task output.") })

        root.addView(head("Activity"))
        root.addView(actLog)
        setContentView(ScrollView(this).apply { addView(root) })

        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListener(binderListener)
        if (cfg.run) HostService.ensure(this)
    }

    override fun onResume() { super.onResume(); resumed = true; loadPanel(); refresh(); pollLog() }
    override fun onPause() { resumed = false; super.onPause() }
    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener); Shizuku.removeBinderReceivedListener(binderListener)
        super.onDestroy()
    }

    private fun loadPanel() {
        val s = PanelControl.read(this)
        aiSwitch.isChecked = s.aiEnabled; pauseAll.isChecked = s.commandsPaused; pausedEdit.setText(s.pausedCommands.joinToString(", "))
    }

    private fun refresh() {
        fun m(ok: Boolean) = if (ok) "✓" else "✗"
        val pid = Nodes.pid(this)
        val ignoring = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val shizukuUp = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        status.text = "Bot imported: ${m(Paths.hasBot(this))}   .env present: ${m(File(Paths.bot(this), ".env").exists())}\n" +
            "Bot running: ${m(pid != null)}${if (pid != null) " (PID $pid)" else ""}   keep running: ${m(cfg.run)}\n" +
            "Shizuku running: ${m(shizukuUp)}   permission: ${m(Sh.ready())}   battery unrestricted: ${m(ignoring)}"
        if (resumed) ui.postDelayed({ if (resumed) refresh() }, 3000)
    }

    private fun pollLog() {
        Thread {
            val f = if (showTask) Paths.taskLog(this) else Paths.log(this)
            val text = try { f.takeIf { it.exists() }?.let { x -> x.readText().takeLast(8000) } ?: "(no output yet)" } catch (t: Throwable) { "(unreadable: ${t.message})" }
            runOnUiThread { logView.text = text }
        }.start()
        if (resumed) ui.postDelayed({ if (resumed) pollLog() }, 2500)
    }

    private fun editEnv() {
        val f = File(Paths.bot(this), ".env")
        val et = EditText(this).apply {
            typeface = android.graphics.Typeface.MONOSPACE; textSize = 12f; minLines = 8
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(try { f.readText() } catch (_: Throwable) { "" })
        }
        AlertDialog.Builder(this).setTitle(".env (stored only in this app's private storage)").setView(et)
            .setPositiveButton("Save") { _, _ -> f.parentFile?.mkdirs(); f.writeText(et.text.toString()); say(".env saved. Restart the bot to apply."); refresh() }
            .setNegativeButton("Cancel", null).show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 41 && res == RESULT_OK && data?.data != null) {
            say("Importing…")
            Thread { Importer.import(this, data.data!!) { say(it) }; ui.post { refresh(); loadPanel() } }.start()
        }
    }

    private fun grantShizuku() {
        try {
            if (!Shizuku.pingBinder()) { say("Shizuku is not running. Open Shizuku and start it."); return }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) { say("Already granted."); return }
            Shizuku.requestPermission(100)
        } catch (t: Throwable) { say("Shizuku: ${t.message}") }
    }

    private fun openAutostart() {
        for (c in listOf(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")))
            try { startActivity(Intent().setComponent(c)); return } catch (_: Throwable) {}
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        say("Couldn't open Autostart directly: Security > Permissions > Autostart > enable Meiyo Host.")
    }
}
