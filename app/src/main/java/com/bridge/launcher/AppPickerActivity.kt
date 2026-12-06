package com.bridge.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Lista únicamente las aplicaciones de consumo y de terceros instaladas
 * (YouTube, Xuper, Netflix, apps instaladas por el usuario, etc.),
 * ocultando las apps internas del sistema.
 *
 * Modos:
 *  - MODE_PICK (por defecto): selecciona la app de autoarranque.
 *  - MODE_LAUNCH: actúa como Cajón de apps integrado para lanzar apps de consumo.
 */
class AppPickerActivity : Activity() {

    companion object {
        const val EXTRA_SELECTED_PACKAGE = "selected_package"
        const val EXTRA_MODE = "mode"
        const val MODE_PICK = "pick"
        const val MODE_LAUNCH = "launch"

        /**
         * Apps de consumo populares que suelen venir preinstaladas en /system o /vendor
         * en los TV Box y SÍ deben mostrarse.
         */
        private val CONSUMER_SYSTEM_ALLOWLIST = setOf(
            "com.google.android.youtube.tv",
            "com.google.android.youtube",
            "com.google.android.youtube.tvmusic",
            "com.google.android.youtube.tvkids",
            "com.google.android.apps.youtube.music",
            "com.google.android.apps.youtube.kids",
            "com.netflix.ninja",
            "com.netflix.mediaclient",
            "com.amazon.amazonvideo.livingroom",
            "com.amazon.avod.thirdpartyclient",
            "com.disney.disneyplus",
            "com.wbd.stream",
            "com.hbo.hbonow",
            "com.spotify.tv.android",
            "com.spotify.music",
            "tv.twitch.android.app",
            "com.crunchyroll.crunchyroid",
            "com.apple.atve.androidtv.appletv",
            "com.cbs.ott",
            "com.vix.android",
            "tv.pluto.android",
            "com.tubitv",
            "com.plexapp.android",
            "org.xbmc.kodi",
            "org.videolan.vlc",
            "com.android.chrome"
        )

        /** Paquetes de sistema o utilidades del TV Box que nunca se listan como consumo. */
        private val BLOCKED_PACKAGES = setOf(
            "com.google.android.tvlauncher",
            "com.google.android.leanbacklauncher",
            "com.google.android.apps.tv.launcherx",
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.vending",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.katniss",
            "com.google.android.inputmethod.latin",
            "com.swe.myapplication",
            "com.android.documentsui",
            "com.android.music",
            "com.android.gallery3d",
            "com.android.deskclock",
            "com.android.calculator2",
            "com.android.contacts",
            "com.android.calendar"
        )

        private val BLOCKED_PREFIXES = listOf(
            "com.softwinner.",
            "com.allwinner.",
            "com.android.providers.",
            "com.android.systemui",
            "com.android.launcher",
            "com.google.android.tv.remote",
            "com.google.android.tts",
            "com.google.android.webview",
            "com.google.android.packageinstaller"
        )
    }

    private data class AppEntry(
        val packageName: String,
        val label: String,
        val icon: Drawable?,
        val isLeanback: Boolean
    )

    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var loadingView: ProgressBar
    private lateinit var emptyView: TextView
    private lateinit var listView: ListView

    private lateinit var currentTarget: String
    private var isLaunchMode = false
    private var entries: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)

        isLaunchMode = intent.getStringExtra(EXTRA_MODE) == MODE_LAUNCH
        currentTarget = Prefs(this).targetPackage

        titleView = findViewById(R.id.picker_title)
        subtitleView = findViewById(R.id.picker_subtitle)
        loadingView = findViewById(R.id.picker_loading)
        emptyView = findViewById(R.id.picker_empty)
        listView = findViewById(R.id.picker_list)

        titleView.setText(if (isLaunchMode) R.string.picker_drawer_title else R.string.picker_title)

        listView.setOnItemClickListener { _, _, position, _ ->
            val selected = entries.getOrNull(position) ?: return@setOnItemClickListener
            if (isLaunchMode) {
                val launch = Sys.launchIntentFor(this, selected.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    try {
                        startActivity(launch)
                        return@setOnItemClickListener
                    } catch (_: Exception) {
                    }
                }
                Toast.makeText(this, getString(R.string.error_target, selected.label), Toast.LENGTH_SHORT).show()
            } else {
                val result = Intent().putExtra(EXTRA_SELECTED_PACKAGE, selected.packageName)
                setResult(RESULT_OK, result)
                finish()
            }
        }

        loadInstalledApps()
    }

    private fun isConsumerApp(pkg: String, appInfo: ApplicationInfo?): Boolean {
        if (pkg == packageName) return false
        if (pkg in BLOCKED_PACKAGES) return false
        if (BLOCKED_PREFIXES.any { pkg.startsWith(it) }) return false

        // Apps de consumo conocidas (YouTube, Netflix, Prime, Disney+, Chrome, etc.)
        // incluso si vinieron preinstaladas en /system.
        if (pkg in CONSUMER_SYSTEM_ALLOWLIST) return true

        val flags = appInfo?.flags ?: return true
        val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0

        // Todas las apps instaladas por el usuario / terceros (Xuper, IPTV, etc.)
        if (!isSystem) return true

        // Para otras apps preinstaladas en /system: solo mostrar si declaran
        // explícitamente categoría de video, audio o juegos (y no son paquetes internos).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            val isGenericInternal = pkg.startsWith("com.android.") ||
                pkg.startsWith("com.google.android.") ||
                pkg.startsWith("android.")
            if (!isGenericInternal) {
                val cat = appInfo.category
                if (cat == ApplicationInfo.CATEGORY_VIDEO ||
                    cat == ApplicationInfo.CATEGORY_AUDIO ||
                    cat == ApplicationInfo.CATEGORY_GAME
                ) {
                    return true
                }
            }
        }

        return false
    }

    private fun loadInstalledApps() {
        Thread {
            val pm = packageManager
            val byPkg = LinkedHashMap<String, AppEntry>()

            // 1. Apps de Android TV (Leanback)
            val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            for (ri in pm.queryIntentActivities(leanbackIntent, 0)) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (byPkg.containsKey(pkg) || !isConsumerApp(pkg, ai.applicationInfo)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
                val icon = try { ri.loadIcon(pm) } catch (_: Exception) { Sys.appIcon(this, pkg) }
                byPkg[pkg] = AppEntry(pkg, label, icon, isLeanback = true)
            }

            // 2. Apps móviles / sideloaded (CATEGORY_LAUNCHER)
            val mobileIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            for (ri in pm.queryIntentActivities(mobileIntent, 0)) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (byPkg.containsKey(pkg) || !isConsumerApp(pkg, ai.applicationInfo)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
                val icon = try { ri.loadIcon(pm) } catch (_: Exception) { Sys.appIcon(this, pkg) }
                byPkg[pkg] = AppEntry(pkg, label, icon, isLeanback = false)
            }

            val sorted = byPkg.values.sortedWith(
                compareByDescending<AppEntry> { it.packageName == currentTarget }
                    .thenBy { it.label.lowercase() }
            )

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                entries = sorted
                loadingView.visibility = View.GONE

                if (sorted.isEmpty()) {
                    emptyView.visibility = View.VISIBLE
                    subtitleView.text = getString(R.string.picker_empty)
                } else {
                    subtitleView.text = getString(
                        if (isLaunchMode) R.string.picker_drawer_count else R.string.picker_count,
                        sorted.size
                    )
                    listView.adapter = AppAdapter()
                    listView.visibility = View.VISIBLE
                    listView.requestFocus()
                    listView.setSelection(0)
                }
            }
        }.start()
    }

    private inner class AppAdapter : BaseAdapter() {
        private val inflater = LayoutInflater.from(this@AppPickerActivity)

        override fun getCount(): Int = entries.size
        override fun getItem(position: Int): AppEntry = entries[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_app, parent, false)
            val entry = entries[position]

            val iconView = view.findViewById<ImageView>(R.id.item_icon)
            val nameView = view.findViewById<TextView>(R.id.item_name)
            val pkgView = view.findViewById<TextView>(R.id.item_pkg)
            val typeBadge = view.findViewById<TextView>(R.id.item_badge_type)
            val currentBadge = view.findViewById<TextView>(R.id.item_badge_current)

            iconView.setImageDrawable(entry.icon ?: getDrawable(R.drawable.ic_launcher))
            nameView.text = entry.label
            pkgView.text = entry.packageName

            typeBadge.text = getString(
                if (entry.isLeanback) R.string.picker_badge_tv else R.string.picker_badge_mobile
            )
            typeBadge.backgroundTintList = ColorStateList.valueOf(
                getColor(if (entry.isLeanback) R.color.notice_info_bg else R.color.neutral)
            )

            currentBadge.visibility =
                if (!isLaunchMode && entry.packageName == currentTarget) View.VISIBLE else View.GONE

            return view
        }
    }
}
