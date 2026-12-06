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

/**
 * Selector dinámico de aplicaciones instaladas (Android TV / Leanback y móviles).
 * Navegable 100% con el D-Pad del control remoto.
 */
class AppPickerActivity : Activity() {

    companion object {
        const val EXTRA_SELECTED_PACKAGE = "selected_package"
    }

    private data class AppEntry(
        val packageName: String,
        val label: String,
        val icon: Drawable?,
        val isLeanback: Boolean
    )

    private lateinit var subtitleView: TextView
    private lateinit var loadingView: ProgressBar
    private lateinit var emptyView: TextView
    private lateinit var listView: ListView

    private lateinit var currentTarget: String
    private var entries: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)

        currentTarget = Prefs(this).targetPackage

        subtitleView = findViewById(R.id.picker_subtitle)
        loadingView = findViewById(R.id.picker_loading)
        emptyView = findViewById(R.id.picker_empty)
        listView = findViewById(R.id.picker_list)

        listView.setOnItemClickListener { _, _, position, _ ->
            val selected = entries.getOrNull(position) ?: return@setOnItemClickListener
            val result = Intent().putExtra(EXTRA_SELECTED_PACKAGE, selected.packageName)
            setResult(RESULT_OK, result)
            finish()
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
                    subtitleView.text = getString(R.string.picker_count, sorted.size)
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

            currentBadge.visibility = if (entry.packageName == currentTarget) View.VISIBLE else View.GONE

            return view
        }
    }
}
