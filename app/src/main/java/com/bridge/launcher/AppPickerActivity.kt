package com.bridge.launcher

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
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
 * Lista todas las aplicaciones instaladas (Android TV / Leanback y móviles).
 * Funciona en dos modos:
 *  - MODE_PICK (por defecto): selecciona la app de autoarranque.
 *  - MODE_LAUNCH: actúa como Cajón de apps integrado para lanzar cualquier app
 *    cuando el launcher original de Google está deshabilitado.
 */
class AppPickerActivity : Activity() {

    companion object {
        const val EXTRA_SELECTED_PACKAGE = "selected_package"
        const val EXTRA_MODE = "mode"
        const val MODE_PICK = "pick"
        const val MODE_LAUNCH = "launch"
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

    private fun loadInstalledApps() {
        Thread {
            val pm = packageManager
            val byPkg = LinkedHashMap<String, AppEntry>()

            // 1. Apps de Android TV (Leanback)
            val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            for (ri in pm.queryIntentActivities(leanbackIntent, 0)) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == packageName || byPkg.containsKey(pkg)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
                val icon = try { ri.loadIcon(pm) } catch (_: Exception) { Sys.appIcon(this, pkg) }
                byPkg[pkg] = AppEntry(pkg, label, icon, isLeanback = true)
            }

            // 2. Apps móviles / sideloaded (CATEGORY_LAUNCHER)
            val mobileIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            for (ri in pm.queryIntentActivities(mobileIntent, 0)) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == packageName || byPkg.containsKey(pkg)) continue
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
