package com.bridge.launcher

import android.content.Context

/** Configuración persistente de BridgeLauncher (SharedPreferences). */
class Prefs(context: Context) {

    companion object {
        private const val FILE = "bridge_launcher"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_TARGET = "target_package"
        private const val KEY_DELAY = "delay_seconds"
        private const val KEY_FIRST_RUN_DONE = "first_run_done"

        const val DEFAULT_DELAY = 2
        val DELAY_OPTIONS = intArrayOf(0, 2, 5, 10, 15)
    }

    private val sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val defaultTarget = context.getString(R.string.default_target_package)

    /** true = autoarranque ACTIVO (abre la app objetivo); false = abre el launcher original. */
    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_ENABLED, value).apply()

    var targetPackage: String
        get() = sp.getString(KEY_TARGET, null)?.trim()?.removePrefix("package:")?.takeIf { it.isNotBlank() }
            ?: defaultTarget.removePrefix("package:").trim()
        set(value) = sp.edit().putString(KEY_TARGET, value.trim().removePrefix("package:")).apply()

    var delaySeconds: Int
        get() = sp.getInt(KEY_DELAY, DEFAULT_DELAY)
        set(value) = sp.edit().putInt(KEY_DELAY, value.coerceIn(0, 60)).apply()

    var firstRunDone: Boolean
        get() = sp.getBoolean(KEY_FIRST_RUN_DONE, false)
        set(value) = sp.edit().putBoolean(KEY_FIRST_RUN_DONE, value).apply()

    /** Siguiente valor de la lista de esperas (0 → 2 → 5 → 10 → 15 → 0 …). */
    fun nextDelay(): Int {
        val current = delaySeconds
        val next = DELAY_OPTIONS.firstOrNull { it > current } ?: DELAY_OPTIONS.first()
        delaySeconds = next
        return next
    }
}
