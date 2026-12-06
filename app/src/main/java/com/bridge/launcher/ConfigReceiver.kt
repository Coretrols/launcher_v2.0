package com.bridge.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Preconfiguración por ADB sin usar el control remoto.
 * Protegido con android.permission.DUMP: solo shell (adb) o root pueden enviarlo.
 *
 * adb shell am broadcast -f 0x20 -n com.bridge.launcher/.ConfigReceiver \
 *     -a com.bridge.launcher.CONFIGURE --es target com.android.mgstv --ei delay 2 --ez enabled true
 */
class ConfigReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)

        intent.getStringExtra("target")?.takeIf { it.isNotBlank() }?.let { prefs.targetPackage = it }
        if (intent.hasExtra("delay")) prefs.delaySeconds = intent.getIntExtra("delay", Prefs.DEFAULT_DELAY)
        if (intent.hasExtra("enabled")) prefs.enabled = intent.getBooleanExtra("enabled", true)

        val summary = "OK enabled=${prefs.enabled} target=${prefs.targetPackage} delay=${prefs.delaySeconds}s " +
            "installed=${Sys.launchIntentFor(context, prefs.targetPackage) != null}"
        Log.i("BridgeLauncher", "ConfigReceiver: $summary")
        if (isOrderedBroadcast) {
            resultCode = 1
            resultData = summary
        }
    }
}
