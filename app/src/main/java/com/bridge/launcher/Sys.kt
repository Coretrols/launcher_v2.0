package com.bridge.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.util.Log
import android.view.View
import java.net.Inet4Address
import java.net.NetworkInterface

/** Utilidades de sistema: launchers, apps, red y efectos de foco. */
object Sys {

    private const val TAG = "BridgeLauncher"

    enum class PkgState { ENABLED, DISABLED, NOT_INSTALLED }

    data class NetInfo(val ip: String?, val type: String?)

    // ------------------------------------------------------------------
    //  HOME / launchers
    // ------------------------------------------------------------------

    fun homeIntent(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    /** Paquete que Android usará como HOME ahora mismo ("android" = sin predeterminado). */
    fun currentHomePackage(ctx: Context): String? = try {
        ctx.packageManager
            .resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    } catch (e: Exception) {
        null
    }

    fun isDefaultHome(ctx: Context): Boolean = currentHomePackage(ctx) == ctx.packageName

    fun packageState(ctx: Context, pkg: String): PkgState = try {
        when (ctx.packageManager.getApplicationEnabledSetting(pkg)) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> PkgState.DISABLED
            else -> PkgState.ENABLED
        }
    } catch (e: IllegalArgumentException) {
        PkgState.NOT_INSTALLED
    }

    // ------------------------------------------------------------------
    //  Apps
    // ------------------------------------------------------------------

    /** Primero la versión Android TV (Leanback); si no existe, la versión móvil. */
    fun launchIntentFor(ctx: Context, pkg: String): Intent? = try {
        ctx.packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: ctx.packageManager.getLaunchIntentForPackage(pkg)
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo resolver el intent de $pkg", e)
        null
    }

    fun appLabel(ctx: Context, pkg: String): String? = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        null
    }

    fun appIcon(ctx: Context, pkg: String): Drawable? = try {
        ctx.packageManager.getApplicationIcon(pkg)
    } catch (e: Exception) {
        null
    }

    /** Intenta arrancar cada intent en orden; devuelve true con el primero que funcione. */
    fun startFirst(ctx: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                return true
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No encontrado: $intent")
            } catch (e: SecurityException) {
                Log.w(TAG, "Sin permiso: $intent", e)
            }
        }
        return false
    }

    fun openAndroidSettings(ctx: Context): Boolean = startFirst(
        ctx,
        listOf(
            Intent(Settings.ACTION_SETTINGS),
            Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.MainSettings"),
            Intent(Settings.ACTION_WIFI_SETTINGS)
        )
    )

    fun originalLauncherIntents(ctx: Context, pkg: String, activity: String): List<Intent> {
        val pm = ctx.packageManager
        return listOfNotNull(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(pkg, activity),
            try { pm.getLeanbackLaunchIntentForPackage(pkg) } catch (e: Exception) { null },
            try { pm.getLaunchIntentForPackage(pkg) } catch (e: Exception) { null }
        )
    }

    // ------------------------------------------------------------------
    //  Red
    // ------------------------------------------------------------------

    fun localNetwork(ctx: Context): NetInfo {
        try {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val network = cm?.activeNetwork
            if (cm != null && network != null) {
                val ip = cm.getLinkProperties(network)?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                    ?.hostAddress
                if (ip != null) {
                    val caps = cm.getNetworkCapabilities(network)
                    val type = when {
                        caps == null -> null
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                        else -> null
                    }
                    return NetInfo(ip, type)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "ConnectivityManager falló", e)
        }

        // Plan B: recorrer interfaces de red
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                val addr = ni.inetAddresses.toList().firstOrNull { it is Inet4Address } ?: continue
                val type = when {
                    ni.name.startsWith("eth") -> "Ethernet"
                    ni.name.startsWith("wlan") -> "Wi-Fi"
                    else -> ni.name
                }
                return NetInfo(addr.hostAddress, type)
            }
        } catch (e: Exception) {
            Log.w(TAG, "NetworkInterface falló", e)
        }
        return NetInfo(null, null)
    }

    // ------------------------------------------------------------------
    //  UI: zoom suave al recibir el foco del D-Pad
    // ------------------------------------------------------------------

    fun enableFocusZoom(view: View, scale: Float = 1.04f) {
        view.setOnFocusChangeListener { v, hasFocus ->
            val s = if (hasFocus) scale else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(140).start()
            v.elevation = if (hasFocus) 12f else 0f
        }
    }
}
