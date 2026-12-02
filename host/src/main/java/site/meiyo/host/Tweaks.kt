package site.meiyo.host

import android.content.Context

/** Shizuku-powered anti-kill tweaks for this app (and Shizuku itself). */
object Tweaks {
    fun apply(ctx: Context, log: (String) -> Unit): Boolean {
        if (!Sh.ready()) { log("Shizuku is not running or permission not granted."); return false }
        var failed = 0
        fun step(label: String, cmd: String, optional: Boolean = false) {
            val r = Sh.run(cmd)
            val ok = r.code == 0 && !r.out.contains("Exception") && !r.out.contains("Unknown")
            if (!ok && !optional) failed++
            log((if (ok) "ok   " else if (optional) "skip " else "FAIL ") + label + if (!ok && r.out.isNotEmpty()) " -> " + r.out.lines().first().take(90) else "")
        }
        for (p in listOf(ctx.packageName, "moe.shizuku.privileged.api")) {
            step("$p: battery whitelist", "cmd deviceidle whitelist +$p", optional = p != ctx.packageName)
            step("$p: RUN_IN_BACKGROUND", "cmd appops set $p RUN_IN_BACKGROUND allow", true)
            step("$p: RUN_ANY_IN_BACKGROUND", "cmd appops set $p RUN_ANY_IN_BACKGROUND allow", true)
            step("$p: START_FOREGROUND", "cmd appops set $p START_FOREGROUND allow", true)
            step("$p: WAKE_LOCK", "cmd appops set $p WAKE_LOCK allow", true)
            step("$p: standby bucket active", "am set-standby-bucket $p active", true)
            step("$p: HyperOS autostart (op 10008)", "cmd appops set $p 10008 allow", true)
        }
        step("phantom killer: raise limit", "device_config put activity_manager max_phantom_processes 2147483647", true)
        step("phantom killer: stop monitoring", "settings put global settings_enable_monitor_phantom_procs false", true)
        step("keep device_config from reverting", "device_config set_sync_disabled_for_tests persistent", true)
        step("app freezer off", "settings put global cached_apps_freezer disabled", true)
        log(if (failed == 0) "Done." else "Done with $failed required step(s) failed.")
        return failed == 0
    }
}
