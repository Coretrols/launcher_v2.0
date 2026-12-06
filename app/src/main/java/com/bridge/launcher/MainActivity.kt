package com.bridge.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * BridgeLauncher v2:
 *  - Modo HOME (al encender o pulsar HOME):
 *      * ACTIVO   -> espera `delaySeconds` y lanza la app elegida (Leanback o móvil) con reintentos.
 *      * INACTIVO -> lanza automáticamente el launcher original (`com.google.android.tvlauncher`).
 *      * Pulsar cualquier tecla durante la espera cancela y muestra el panel de configuración.
 *  - Modo Panel (al abrir desde el cajón de apps o al cancelar):
 *      * Control Activo/Inactivo, selector de app, tiempo de espera, preconfiguración asistida,
 *        panel de información del TV Box (modelo, Android, IP local) y accesos rápidos.
 */
class MainActivity : Activity() {

    companion object {
        private const val TAG = "BridgeLauncher"
        private const val REQ_PICK_APP = 1001
        private const val RETRY_DELAY_MS = 2_000L
        private const val MAX_ATTEMPTS = 30
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs

    private lateinit var originalLauncherPackage: String
    private lateinit var originalLauncherActivity: String

    // Contenedores principales
    private lateinit var dashboardRoot: View
    private lateinit var splashRoot: View

    // Cabecera y avisos
    private lateinit var badgeService: TextView
    private lateinit var badgeHome: TextView
    private lateinit var noticeBar: TextView
    private lateinit var cardSetupBanner: LinearLayout

    // Tarjetas interactivas
    private lateinit var cardToggle: LinearLayout
    private lateinit var toggleValue: TextView
    private lateinit var toggleHint: TextView
    private lateinit var togglePill: TextView

    private lateinit var cardApp: LinearLayout
    private lateinit var targetAppIcon: ImageView
    private lateinit var targetAppName: TextView
    private lateinit var targetAppPkg: TextView

    private lateinit var cardDelay: LinearLayout
    private lateinit var delayValue: TextView

    // Panel de información del sistema
    private lateinit var infoService: TextView
    private lateinit var infoHome: TextView
    private lateinit var infoOrigLauncher: TextView
    private lateinit var infoModel: TextView
    private lateinit var infoAndroid: TextView
    private lateinit var infoIp: TextView
    private lateinit var infoAdb: TextView

    // Accesos rápidos
    private lateinit var btnTestApp: Button
    private lateinit var btnOriginalLauncher: Button
    private lateinit var btnSettings: Button
    private lateinit var btnPreconfigure: Button

    // Vista de autoarranque (splash)
    private lateinit var splashIcon: ImageView
    private lateinit var splashTitle: TextView
    private lateinit var splashSubtitle: TextView
    private lateinit var btnSplashPanel: Button

    // Estado en memoria
    private var inAutoLaunchFlow = false
    private var launchCancelled = false
    private var autoRunPending = false
    private var attempts = 0
    private var remainingSeconds = 0
    private var setupInProgress = false
    private var firstRunPromptShown = false

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (!inAutoLaunchFlow || launchCancelled || isFinishing) return
            if (remainingSeconds > 0) {
                val pkg = prefs.targetPackage
                val label = Sys.appLabel(this@MainActivity, pkg) ?: pkg
                splashTitle.text = getString(R.string.splash_launching_app, label, remainingSeconds)
                splashSubtitle.text = pkg
                remainingSeconds--
                handler.postDelayed(this, 1_000L)
            } else {
                tryLaunchTarget()
            }
        }
    }

    private val retryTargetRunnable = Runnable { tryLaunchTarget() }
    private val launchOriginalRunnable = Runnable { performAutoOriginalLauncher() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        originalLauncherPackage = getString(R.string.original_launcher_package)
        originalLauncherActivity = getString(R.string.original_launcher_activity)

        bindViews()
        wireActions()

        // Solo autoarranca si nos invocan como HOME (encendido / botón Home).
        // Si el usuario abre el icono desde el cajón de apps, entra al panel directamente.
        autoRunPending = isHomeLaunch(intent)
    }

    private fun bindViews() {
        dashboardRoot = findViewById(R.id.dashboard_root)
        splashRoot = findViewById(R.id.splash_root)

        badgeService = findViewById(R.id.badge_service)
        badgeHome = findViewById(R.id.badge_home)
        noticeBar = findViewById(R.id.notice_bar)
        cardSetupBanner = findViewById(R.id.card_setup_banner)

        cardToggle = findViewById(R.id.card_toggle)
        toggleValue = findViewById(R.id.toggle_value)
        toggleHint = findViewById(R.id.toggle_hint)
        togglePill = findViewById(R.id.toggle_pill)

        cardApp = findViewById(R.id.card_app)
        targetAppIcon = findViewById(R.id.target_app_icon)
        targetAppName = findViewById(R.id.target_app_name)
        targetAppPkg = findViewById(R.id.target_app_pkg)

        cardDelay = findViewById(R.id.card_delay)
        delayValue = findViewById(R.id.delay_value)

        infoService = findViewById(R.id.info_service)
        infoHome = findViewById(R.id.info_home)
        infoOrigLauncher = findViewById(R.id.info_orig_launcher)
        infoModel = findViewById(R.id.info_model)
        infoAndroid = findViewById(R.id.info_android)
        infoIp = findViewById(R.id.info_ip)
        infoAdb = findViewById(R.id.info_adb)

        btnTestApp = findViewById(R.id.btn_test_app)
        btnOriginalLauncher = findViewById(R.id.btn_original_launcher)
        btnSettings = findViewById(R.id.btn_settings)
        btnPreconfigure = findViewById(R.id.btn_preconfigure)

        splashIcon = findViewById(R.id.splash_icon)
        splashTitle = findViewById(R.id.splash_title)
        splashSubtitle = findViewById(R.id.splash_subtitle)
        btnSplashPanel = findViewById(R.id.btn_splash_panel)
    }

    private fun wireActions() {
        listOf(
            cardSetupBanner, cardToggle, cardApp, cardDelay,
            btnTestApp, btnOriginalLauncher, btnSettings, btnPreconfigure, btnSplashPanel
        ).forEach { Sys.enableFocusZoom(it, 1.03f) }

        cardSetupBanner.setOnClickListener { runGuidedPreconfiguration() }

        cardToggle.setOnClickListener {
            prefs.enabled = !prefs.enabled
            clearNotice()
            refreshDashboard()
        }

        cardApp.setOnClickListener {
            startActivityForResult(Intent(this, AppPickerActivity::class.java), REQ_PICK_APP)
        }

        cardDelay.setOnClickListener {
            prefs.nextDelay()
            refreshDashboard()
        }

        btnTestApp.setOnClickListener { launchTargetNow(fromUser = true) }
        btnOriginalLauncher.setOnClickListener { openOriginalLauncher(fromUser = true) }
        btnSettings.setOnClickListener { openSettings() }
        btnPreconfigure.setOnClickListener { runGuidedPreconfiguration() }

        btnSplashPanel.setOnClickListener { enterDashboard() }
    }

    private fun isHomeLaunch(i: Intent?): Boolean =
        i?.action == Intent.ACTION_MAIN && i.hasCategory(Intent.CATEGORY_HOME)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeLaunch(intent)) {
            // Al pulsar HOME (desde la app objetivo o Ajustes), rearma el flujo automático.
            autoRunPending = true
            launchCancelled = false
        } else {
            autoRunPending = false
            enterDashboard()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDashboard()

        if (autoRunPending && !launchCancelled) {
            autoRunPending = false
            startAutoFlow()
        } else if (!inAutoLaunchFlow) {
            showDashboardView()
            maybeShowFirstRunDialog()
        }
    }

    override fun onPause() {
        super.onPause()
        cancelScheduledTasks()
    }

    override fun onDestroy() {
        cancelScheduledTasks()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_APP && resultCode == RESULT_OK) {
            val pkg = data?.getStringExtra(AppPickerActivity.EXTRA_SELECTED_PACKAGE)
            if (!pkg.isNullOrBlank()) {
                prefs.targetPackage = pkg
                val label = Sys.appLabel(this, pkg) ?: pkg
                Toast.makeText(this, getString(R.string.picker_selected_toast, label), Toast.LENGTH_SHORT).show()
                clearNotice()
                refreshDashboard()
                cardApp.requestFocus()
            }
        }
    }

    // ------------------------------------------------------------------
    //  Flujo automático (al arrancar / pulsar HOME)
    // ------------------------------------------------------------------

    private fun startAutoFlow() {
        cancelScheduledTasks()
        inAutoLaunchFlow = true
        launchCancelled = false
        attempts = 0

        dashboardRoot.visibility = View.GONE
        splashRoot.visibility = View.VISIBLE

        if (prefs.enabled) {
            val pkg = prefs.targetPackage
            val label = Sys.appLabel(this, pkg) ?: pkg
            splashIcon.setImageDrawable(Sys.appIcon(this, pkg) ?: getDrawable(R.drawable.ic_launcher))
            splashSubtitle.text = pkg

            val delaySec = prefs.delaySeconds
            if (delaySec <= 0) {
                splashTitle.text = getString(R.string.splash_launching_app_now, label)
                handler.post(retryTargetRunnable)
            } else {
                remainingSeconds = delaySec
                handler.post(countdownRunnable)
            }
        } else {
            // Estado INACTIVO: abre automáticamente el launcher original del sistema.
            splashIcon.setImageDrawable(
                Sys.appIcon(this, originalLauncherPackage) ?: getDrawable(R.drawable.ic_launcher)
            )
            splashTitle.text = getString(R.string.splash_launching_home)
            splashSubtitle.text = originalLauncherPackage
            // Breve pausa de 600 ms para que cualquier tecla permita entrar al panel.
            handler.postDelayed(launchOriginalRunnable, 600L)
        }
    }

    private fun tryLaunchTarget() {
        if (!inAutoLaunchFlow || launchCancelled || isFinishing) return
        attempts++

        val pkg = prefs.targetPackage
        val intent = Sys.launchIntentFor(this, pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            try {
                Log.i(TAG, "Autoarranque -> $pkg (intento $attempts)")
                inAutoLaunchFlow = false
                startActivity(intent)
                return
            } catch (e: Exception) {
                Log.e(TAG, "Error al lanzar $pkg", e)
            }
        } else {
            Log.w(TAG, "$pkg aún no disponible (intento $attempts/$MAX_ATTEMPTS)")
        }

        if (attempts < MAX_ATTEMPTS) {
            val label = Sys.appLabel(this, pkg) ?: pkg
            splashTitle.text = getString(R.string.splash_retrying, label, attempts, MAX_ATTEMPTS)
            splashSubtitle.text = pkg
            handler.postDelayed(retryTargetRunnable, RETRY_DELAY_MS)
        } else {
            enterDashboard(
                notice = getString(R.string.notice_app_missing, pkg),
                noticeColor = getColor(R.color.notice_warn_bg)
            )
        }
    }

    private fun performAutoOriginalLauncher() {
        if (!inAutoLaunchFlow || launchCancelled || isFinishing) return
        val state = Sys.packageState(this, originalLauncherPackage)
        if (state == Sys.PkgState.ENABLED) {
            val intents = Sys.originalLauncherIntents(this, originalLauncherPackage, originalLauncherActivity)
            if (Sys.startFirst(this, intents)) {
                inAutoLaunchFlow = false
                return
            }
        }
        // Si el launcher original está deshabilitado, abrimos el Cajón de apps integrado
        // para poder usar el TV Box normalmente sin depender de ADB.
        inAutoLaunchFlow = false
        openAppDrawer()
    }

    private fun enterDashboard(notice: String? = null, noticeColor: Int = getColor(R.color.notice_info_bg)) {
        launchCancelled = true
        inAutoLaunchFlow = false
        cancelScheduledTasks()
        showDashboardView()
        if (notice != null) showNotice(notice, noticeColor)
        refreshDashboard()
    }

    private fun showDashboardView() {
        splashRoot.visibility = View.GONE
        dashboardRoot.visibility = View.VISIBLE
        if (currentFocus == null || !currentFocus!!.isShown) {
            if (cardSetupBanner.visibility == View.VISIBLE) {
                cardSetupBanner.requestFocus()
            } else {
                cardToggle.requestFocus()
            }
        }
    }

    private fun cancelScheduledTasks() {
        handler.removeCallbacks(countdownRunnable)
        handler.removeCallbacks(retryTargetRunnable)
        handler.removeCallbacks(launchOriginalRunnable)
    }

    // ------------------------------------------------------------------
    //  Actualización del panel principal
    // ------------------------------------------------------------------

    private fun refreshDashboard() {
        val enabled = prefs.enabled
        val isHome = Sys.isDefaultHome(this)
        val currentHome = Sys.currentHomePackage(this)
        val origState = Sys.packageState(this, originalLauncherPackage)
        val targetPkg = prefs.targetPackage
        val targetInstalled = Sys.launchIntentFor(this, targetPkg) != null

        // Badges de cabecera
        badgeService.text = getString(if (enabled) R.string.badge_active else R.string.badge_inactive)
        badgeService.backgroundTintList = ColorStateList.valueOf(
            getColor(if (enabled) R.color.ok else R.color.warn)
        )

        badgeHome.text = getString(if (isHome) R.string.badge_home_ok else R.string.badge_home_missing)
        badgeHome.backgroundTintList = ColorStateList.valueOf(
            getColor(if (isHome) R.color.accent else R.color.danger)
        )

        // Banner de preconfiguración asistida
        cardSetupBanner.visibility = if (isHome) View.GONE else View.VISIBLE

        // Tarjeta 1: Estado Activo/Inactivo
        toggleValue.text = getString(if (enabled) R.string.card_service_on else R.string.card_service_off)
        toggleValue.setTextColor(getColor(if (enabled) R.color.ok else R.color.warn))
        toggleHint.text = getString(if (enabled) R.string.card_service_hint_on else R.string.card_service_hint_off)
        togglePill.text = if (enabled) "ON" else "OFF"
        togglePill.backgroundTintList = ColorStateList.valueOf(
            getColor(if (enabled) R.color.ok else R.color.neutral)
        )
        togglePill.setTextColor(getColor(if (enabled) R.color.text_on_accent else R.color.text_primary))

        // Tarjeta 2: App de inicio
        val appLabel = Sys.appLabel(this, targetPkg)
        targetAppName.text = appLabel ?: targetPkg
        targetAppPkg.text = if (targetInstalled) {
            "$targetPkg · ${getString(R.string.card_app_hint)}"
        } else {
            "$targetPkg · ${getString(R.string.card_app_not_installed)}"
        }
        targetAppPkg.setTextColor(getColor(if (targetInstalled) R.color.text_secondary else R.color.danger))
        targetAppIcon.setImageDrawable(Sys.appIcon(this, targetPkg) ?: getDrawable(R.drawable.ic_launcher))

        // Tarjeta 3: Tiempo de espera
        val delay = prefs.delaySeconds
        delayValue.text = if (delay == 0) {
            getString(R.string.card_delay_immediate)
        } else {
            getString(R.string.card_delay_seconds, delay)
        }

        // Panel de información del sistema
        infoService.text = getString(
            R.string.info_service_row,
            getString(if (enabled) R.string.badge_active else R.string.badge_inactive)
        )
        val homeDisplay = when {
            isHome -> "BridgeLauncher ✓"
            currentHome == null || currentHome == "android" -> getString(R.string.info_home_none)
            else -> currentHome
        }
        infoHome.text = getString(R.string.info_home_row, homeDisplay)

        val origStateLabel = when (origState) {
            Sys.PkgState.ENABLED -> getString(R.string.info_state_enabled)
            Sys.PkgState.DISABLED -> getString(R.string.info_state_disabled)
            Sys.PkgState.NOT_INSTALLED -> getString(R.string.info_state_missing)
        }
        infoOrigLauncher.text = getString(R.string.info_orig_launcher_row, origStateLabel)
        btnOriginalLauncher.setText(
            if (origState == Sys.PkgState.DISABLED) R.string.btn_app_drawer else R.string.btn_original_launcher
        )

        val modelStr = buildModelName()
        infoModel.text = getString(R.string.info_model_row, modelStr)
        infoAndroid.text = getString(R.string.info_android_row, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)

        val net = Sys.localNetwork(this)
        if (net.ip != null) {
            val suffix = if (net.type != null) " (${net.type})" else ""
            infoIp.text = getString(R.string.info_ip_row, "${net.ip}$suffix")
            infoAdb.text = getString(R.string.info_adb_hint, net.ip)
            infoAdb.visibility = View.VISIBLE
        } else {
            infoIp.text = getString(R.string.info_ip_row, getString(R.string.info_no_network))
            infoAdb.visibility = View.GONE
        }
    }

    private fun buildModelName(): String {
        val mfr = Build.MANUFACTURER?.trim().orEmpty()
        val mdl = Build.MODEL?.trim().orEmpty()
        return when {
            mfr.isEmpty() -> mdl
            mdl.startsWith(mfr, ignoreCase = true) -> mdl
            else -> "$mfr $mdl"
        }
    }

    private fun showNotice(message: String, bgColor: Int) {
        noticeBar.text = message
        noticeBar.backgroundTintList = ColorStateList.valueOf(bgColor)
        noticeBar.visibility = View.VISIBLE
    }

    private fun clearNotice() {
        noticeBar.visibility = View.GONE
    }

    // ------------------------------------------------------------------
    //  Preconfiguración asistida (root su -> plan B selector del sistema)
    // ------------------------------------------------------------------

    private fun maybeShowFirstRunDialog() {
        if (firstRunPromptShown || prefs.firstRunDone || Sys.isDefaultHome(this)) return
        firstRunPromptShown = true
        prefs.firstRunDone = true

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.dialog_first_run_title)
            .setMessage(R.string.dialog_first_run_msg)
            .setPositiveButton(R.string.dialog_setup_now) { _, _ -> runGuidedPreconfiguration() }
            .setNegativeButton(R.string.dialog_later, null)
            .show()
    }

    private fun runGuidedPreconfiguration() {
        if (setupInProgress) return
        if (Sys.isDefaultHome(this)) {
            showNotice(getString(R.string.notice_setup_ok), getColor(R.color.notice_ok_bg))
            return
        }

        setupInProgress = true
        showNotice(getString(R.string.notice_setup_running), getColor(R.color.notice_info_bg))

        Thread {
            val hasRoot = RootShell.isRootAvailable()
            if (hasRoot) {
                val component = "$packageName/.MainActivity"
                RootShell.exec(
                    listOf(
                        "cmd package set-home-activity $component",
                        "cmd role add-role-holder android.app.role.HOME $packageName"
                    )
                )
            }
            val nowHome = Sys.isDefaultHome(this)
            val origStillEnabled = Sys.packageState(this, originalLauncherPackage) == Sys.PkgState.ENABLED

            runOnUiThread {
                setupInProgress = false
                refreshDashboard()
                when {
                    nowHome -> showNotice(getString(R.string.notice_setup_ok), getColor(R.color.notice_ok_bg))
                    hasRoot && origStillEnabled -> promptDisableOriginalWithRoot()
                    else -> {
                        showNotice(getString(R.string.notice_setup_fallback), getColor(R.color.notice_info_bg))
                        promptSystemHomeSelector()
                    }
                }
            }
        }.start()
    }

    private fun promptDisableOriginalWithRoot() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.dialog_force_title)
            .setMessage(getString(R.string.dialog_force_msg, originalLauncherPackage))
            .setPositiveButton(R.string.dialog_disable_orig) { _, _ ->
                setupInProgress = true
                showNotice(getString(R.string.notice_setup_running), getColor(R.color.notice_info_bg))
                Thread {
                    RootShell.exec(
                        listOf(
                            "pm disable-user --user 0 $originalLauncherPackage",
                            "cmd package set-home-activity $packageName/.MainActivity"
                        )
                    )
                    val ok = Sys.isDefaultHome(this)
                    runOnUiThread {
                        setupInProgress = false
                        refreshDashboard()
                        if (ok) {
                            showNotice(getString(R.string.notice_setup_ok), getColor(R.color.notice_ok_bg))
                        } else {
                            promptSystemHomeSelector()
                        }
                    }
                }.start()
            }
            .setNegativeButton(R.string.dialog_open_selector) { _, _ -> openSystemHomeSelector() }
            .setNeutralButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun promptSystemHomeSelector() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.dialog_guide_title)
            .setMessage(R.string.dialog_guide_msg)
            .setPositiveButton(R.string.dialog_open_selector) { _, _ -> openSystemHomeSelector() }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun openSystemHomeSelector() {
        val candidates = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent.createChooser(Sys.homeIntent(), getString(R.string.dialog_guide_title)),
            Intent(Settings.ACTION_SETTINGS)
        )
        if (!Sys.startFirst(this, candidates)) {
            showNotice(getString(R.string.error_home_selector), getColor(R.color.notice_warn_bg))
        }
    }

    // ------------------------------------------------------------------
    //  Acciones rápidas y salidas de emergencia
    // ------------------------------------------------------------------

    private fun launchTargetNow(fromUser: Boolean) {
        val pkg = prefs.targetPackage
        val intent = Sys.launchIntentFor(this, pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            try {
                startActivity(intent)
                return
            } catch (e: Exception) {
                Log.e(TAG, "Error lanzando $pkg", e)
            }
        }
        if (fromUser) {
            Toast.makeText(this, getString(R.string.error_target, pkg), Toast.LENGTH_LONG).show()
        }
    }

    private fun openSettings() {
        if (!Sys.openAndroidSettings(this)) {
            Toast.makeText(this, R.string.error_settings, Toast.LENGTH_LONG).show()
        }
    }

    private fun openAppDrawer() {
        startActivity(
            Intent(this, AppPickerActivity::class.java)
                .putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_LAUNCH)
        )
    }

    private fun openOriginalLauncher(fromUser: Boolean) {
        val state = Sys.packageState(this, originalLauncherPackage)
        if (state == Sys.PkgState.DISABLED) {
            if (fromUser) {
                openAppDrawer()
            } else {
                enterDashboard(
                    notice = getString(R.string.notice_orig_disabled, originalLauncherPackage),
                    noticeColor = getColor(R.color.notice_warn_bg)
                )
            }
            return
        }
        val intents = Sys.originalLauncherIntents(this, originalLauncherPackage, originalLauncherActivity)
        if (!Sys.startFirst(this, intents)) {
            Toast.makeText(this, R.string.error_launcher, Toast.LENGTH_LONG).show()
        }
    }

    private fun promptEnableOriginalLauncher() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.dialog_enable_orig_title)
            .setMessage(getString(R.string.dialog_enable_orig_msg, originalLauncherPackage))
            .setPositiveButton(R.string.dialog_try_enable) { _, _ ->
                Thread {
                    val res = RootShell.exec(listOf("pm enable $originalLauncherPackage"))
                    val nowEnabled = Sys.packageState(this, originalLauncherPackage) == Sys.PkgState.ENABLED
                    runOnUiThread {
                        refreshDashboard()
                        if (res.success && nowEnabled) {
                            openOriginalLauncher(fromUser = false)
                        } else {
                            showNotice(
                                getString(R.string.notice_orig_disabled, originalLauncherPackage),
                                getColor(R.color.notice_warn_bg)
                            )
                        }
                    }
                }.start()
            }
            .setNegativeButton(R.string.dialog_close, null)
            .show()
    }

    // ------------------------------------------------------------------
    //  Control remoto
    // ------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && inAutoLaunchFlow) {
            // Cualquier tecla durante la pantalla de autoarranque abre el panel de control.
            enterDashboard()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> {
                if (event.repeatCount == 0) openSettings()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                event.startTracking()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            openOriginalLauncher(fromUser = true)
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // Si somos HOME no cerramos con BACK; si se abrió desde el cajón de apps, cerramos.
            if (!event.isCanceled && !Sys.isDefaultHome(this)) {
                finish()
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}
