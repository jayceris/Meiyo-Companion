package site.meiyo.control

import android.content.Context

/** Everything Shizuku is used for: stop Android / HyperOS from freezing or killing us, Termux and Shizuku. */
object Tweaks {
    val protectedPkgs = listOf("com.termux", "com.termux.api", "com.termux.boot", "moe.shizuku.privileged.api")

    fun apply(ctx: Context, log: (String) -> Unit): Boolean {
        if (!Sh.ready()) { log("Shizuku is not running or permission not granted."); return false }
        val pkgs = listOf(ctx.packageName) + protectedPkgs
        var failed = 0
        fun step(label: String, cmd: String, optional: Boolean = false) {
            val r = Sh.run(cmd)
            val ok = r.code == 0 && !r.out.contains("Exception") && !r.out.contains("Unknown")
            if (!ok && !optional) failed++
            log((if (ok) "ok   " else if (optional) "skip " else "FAIL ") + label + if (!ok && r.out.isNotEmpty()) " -> " + r.out.lines().first().take(90) else "")
        }
        for (p in pkgs) {
            step("$p: battery whitelist", "cmd deviceidle whitelist +$p", optional = p != ctx.packageName)
            step("$p: RUN_IN_BACKGROUND", "cmd appops set $p RUN_IN_BACKGROUND allow", optional = true)
            step("$p: RUN_ANY_IN_BACKGROUND", "cmd appops set $p RUN_ANY_IN_BACKGROUND allow", optional = true)
            step("$p: START_FOREGROUND", "cmd appops set $p START_FOREGROUND allow", optional = true)
            step("$p: WAKE_LOCK", "cmd appops set $p WAKE_LOCK allow", optional = true)
            step("$p: standby bucket active", "am set-standby-bucket $p active", optional = true)
            step("$p: HyperOS autostart (op 10008)", "cmd appops set $p 10008 allow", optional = true)
        }
        // Android 12+ "phantom process killer" kills Termux child processes (node) once >32 exist.
        step("phantom killer: raise limit", "device_config put activity_manager max_phantom_processes 2147483647", optional = true)
        step("phantom killer: stop monitoring", "settings put global settings_enable_monitor_phantom_procs false", optional = true)
        step("keep device_config from reverting", "device_config set_sync_disabled_for_tests persistent", optional = true)
        // Android 14+ cached-app freezer.
        step("app freezer off", "settings put global cached_apps_freezer disabled", optional = true)
        log(if (failed == 0) "Done." else "Done with $failed required step(s) failed.")
        return failed == 0
    }
}
