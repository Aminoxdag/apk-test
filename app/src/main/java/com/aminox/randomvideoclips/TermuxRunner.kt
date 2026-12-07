package com.aminox.randomvideoclips

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Runs the exact clip script inside Termux through its RUN_COMMAND service. */
object TermuxRunner {
    const val PACKAGE = "com.termux"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val OUTPUT_DIR = "/storage/emulated/0/Download/MEGA Downloads"

    private const val SERVICE = "com.termux.app.RunCommandService"
    private const val BASH = "/data/data/com.termux/files/usr/bin/bash"
    private const val HOME = "/data/data/com.termux/files/home"
    private const val PLACEHOLDER = "LOCAL_URL='Video_URL'"

    /** One-time setup command the user pastes into Termux. */
    const val SETUP_COMMAND =
        "mkdir -p ~/.termux; " +
            "grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null || " +
            "echo 'allow-external-apps = true' >> ~/.termux/termux.properties; " +
            "termux-reload-settings; pkg install -y ffmpeg; termux-setup-storage"

    fun isInstalled(ctx: Context): Boolean {
        return try {
            ctx.packageManager.getPackageInfo(PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Loads assets/clip_script.sh untouched and only fills in the video URL / file name. */
    fun buildScript(ctx: Context, input: String): String {
        val raw = ctx.assets.open("clip_script.sh").bufferedReader().use { it.readText() }.trim()
        check(raw.contains(PLACEHOLDER)) { "clip_script.sh لا يحتوي $PLACEHOLDER" }
        val clean = input.replace("\r", "").replace("\n", "").trim()
        val quoted = clean.replace("'", "'\\''")
        val filled = raw.replace(PLACEHOLDER, "LOCAL_URL='$quoted'")
        return "mkdir -p \"$OUTPUT_DIR\"; $filled"
    }

    fun resultIntent(ctx: Context, action: String, requestCode: Int): PendingIntent {
        val base = Intent(action).setPackage(ctx.packageName)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
        return PendingIntent.getBroadcast(ctx, requestCode, base, flags)
    }

    fun run(ctx: Context, script: String, showTerminal: Boolean, result: PendingIntent?) {
        val intent = Intent("com.termux.RUN_COMMAND")
        intent.setClassName(PACKAGE, SERVICE)
        intent.putExtra("com.termux.RUN_COMMAND_PATH", BASH)
        intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", script))
        intent.putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME)
        intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", !showTerminal)
        if (showTerminal) intent.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        if (result != null) intent.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", result)
        ctx.startService(intent)
    }
}
