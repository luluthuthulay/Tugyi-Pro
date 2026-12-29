package io.nekohasekai.sagernet.tugyi

import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.ToolbarFragment
import io.nekohasekai.sagernet.ui.VpnRequestActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/**
 * Tugyi Pro home, redesign 2026-11-05 (Hsu: change to the design he sent).
 *
 * Blue gradient header with a big power button, live Download/Upload
 * speed in Mbps, world map, and SG/JP/US selector pill.
 *
 * Home shows ONLY SG, JP, US. No node list, no IPs, no node names here.
 * Tap a country = connect immediately to that country's best live node.
 * Tapping another country while connected stops the old tunnel and
 * starts the new country's best node. The power button disconnects
 * when connected, and connects to the selected country when not.
 * If a whole country has no live node, show that and do NOT auto-switch
 * to another country.
 *
 * In-country failover: if the best node fails to reach Connected within
 * the watch window, the fragment tries the next node, same country only.
 *
 * Lowest-ping first (Hsu, 2026-11-05 13:48): the app ping-checks each
 * country's list in the background (TugyiPing, NekoBox UrlTest) - n/a
 * nodes are dropped, ms nodes are kept sorted by lowest ping. A tap
 * connects to the lowest-ping node; if it breaks, the next lowest-ping
 * node is tried, up to 5 nodes. If no ping ranking exists yet (first
 * run), the engine's order (#1, #2, ...) is used instead.
 * A manual tap cancels any in-flight failover watch.
 *
 * Live speed: MainActivity forwards cbSpeedUpdate (bytes/s, 1s interval
 * since the v1.0.1 speedInterval fix) to this fragment, which shows
 * Download/Upload in Mbps. When disconnected the speed shows "--".
 */
class TugyiHomeFragment : ToolbarFragment(R.layout.tugyi_home) {

    companion object {
        /** Home layout reference height: Hsu's phone is 857dp
         * tall (2400px / 2.8). The uniform-shrink scale is
         * screenHeightDp / this. */
        private const val HOME_REF_HEIGHT_DP = 857f
        /** Clamp the shrink/grow so an extreme screen (a very
         * short phone, a foldable) never makes the UI unusable. */
        private const val HOME_SCALE_MIN = 0.70f
        private const val HOME_SCALE_MAX = 1.10f
        /** Idle watch (Hsu, 2026-11-06): while Connected, check
         * every 5s; if no traffic at all flows for 30s, verify
         * with trafficOk() and fail over if the node is dead. */
        private const val IDLE_CHECK_MS = 5_000L
        private const val IDLE_TRIGGER_MS = 30_000L
        /** Open-time ping check runs once per app process (Hsu,
         * 2026-11-06): on a fresh launch it always checks, so
         * "Checking nodes" appears on open; hiding the app and
         * reopening it (background not cleared, same process)
         * must NOT check again. A companion var resets only when
         * the process dies, which is exactly "background
         * cleared". */
        private var openCheckDone = false
    }

    private lateinit var connStatusView: TextView
    private lateinit var pingView: TextView
    private lateinit var downloadView: TextView
    private lateinit var uploadView: TextView
    private lateinit var downloadUnitView: TextView
    private lateinit var uploadUnitView: TextView
    private lateinit var countryPill: TextView
    private lateinit var checkingText: TextView
    private lateinit var powerBtn: ImageButton
    private lateinit var routeMap: TugyiRouteMapView
    private var watchJob: Job? = null
    private var session = 0L
    private var selectedCountry = TugyiCountry.SG
    private var idleWatchJob: Job? = null
    private var switchJob: Job? = null
    private var checkingJob: Job? = null
    private var checkingAnim: AnimatorSet? = null
    private var spinAnim: ObjectAnimator? = null
    private lateinit var duTodayView: TextView
    private lateinit var duMonthView: TextView
    private lateinit var duTotalView: TextView
    private var lastTrafficAt = 0L

    // In-app update strip (Hsu, 2026-11-08, v1.0.29): Phoenix-style.
    // The strip shows only when a newer Tugyi release exists.
    private lateinit var updateStrip: LinearLayout
    private lateinit var updateTitleView: TextView
    private lateinit var updateSubtitleView: TextView
    private lateinit var updateBtn: TextView
    private lateinit var updateCancelBtn: TextView
    private lateinit var updateRetryBtn: TextView
    private lateinit var updateCloseBtn: TextView
    private lateinit var updateProgressBar: ProgressBar
    private var updateJob: Job? = null
    private var updatePhase = UpdatePhase.IDLE
    private var latestRelease: TugyiUpdateService.ReleaseInfo? = null
    private var pendingApk: File? = null
    private var installRequest: File? = null

    private enum class UpdatePhase { IDLE, AVAILABLE, DOWNLOADING, READY, ERROR }

    private val connect = registerForActivityResult(VpnRequestActivity.StartService()) {
        if (it) setStatus("VPN permission denied")
    }

    // One-time "allow installs from this app" grant: on return,
    // install the waiting APK if the grant now exists.
    private val installGrant =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (requireContext().packageManager.canRequestPackageInstalls()) {
                pendingApk?.let { launchInstaller(it) }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Exactly like the design Hsu sent (2026-11-05): the blue
        // header is at the very top, so the pink NekoBox appbar is
        // hidden on this home. The header has its own hamburger menu.
        view.findViewById<View>(R.id.appbar)?.visibility = View.GONE
        // Screen fit (Hsu, 2026-11-06): the app is edge-to-edge
        // (targetSdk 35), so with the v1.0.16 bottom-anchored
        // layout the Developed line ended up UNDER the phone's
        // bottom keys. Pad the bottom of the home by the
        // navigation bar inset, so the pill + Developed stay
        // above the keys. Only the bottom is inset - the blue
        // header keeps drawing behind the status bar, like before.
        // No fitsSystemWindows is set anywhere in the layouts, so
        // the insets reach this view.
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val navBar =
                insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, navBar)
            insets
        }
        view.findViewById<ImageButton>(R.id.tugyi_menu_btn).setOnClickListener {
            (activity as? MainActivity)?.binding?.drawerLayout
                ?.openDrawer(GravityCompat.START)
        }
        connStatusView = view.findViewById(R.id.tugyi_conn_status)
        pingView = view.findViewById(R.id.tugyi_ping)
        downloadView = view.findViewById(R.id.tugyi_download)
        uploadView = view.findViewById(R.id.tugyi_upload)
        downloadUnitView = view.findViewById(R.id.tugyi_download_unit)
        uploadUnitView = view.findViewById(R.id.tugyi_upload_unit)
        countryPill = view.findViewById(R.id.tugyi_country_pill)
        checkingText = view.findViewById(R.id.tugyi_checking_text)
        duTodayView = view.findViewById(R.id.tugyi_du_today)
        duMonthView = view.findViewById(R.id.tugyi_du_month)
        duTotalView = view.findViewById(R.id.tugyi_du_total)
        updateStrip = view.findViewById(R.id.tugyi_update_strip)
        updateTitleView = view.findViewById(R.id.tugyi_update_title)
        updateSubtitleView = view.findViewById(R.id.tugyi_update_subtitle)
        updateBtn = view.findViewById(R.id.tugyi_update_btn)
        updateCancelBtn = view.findViewById(R.id.tugyi_update_cancel_btn)
        updateRetryBtn = view.findViewById(R.id.tugyi_update_retry_btn)
        updateCloseBtn = view.findViewById(R.id.tugyi_update_close_btn)
        updateProgressBar = view.findViewById(R.id.tugyi_update_progress)
        updateBtn.setOnClickListener { startUpdate() }
        updateCancelBtn.setOnClickListener { cancelUpdate() }
        updateRetryBtn.setOnClickListener { startUpdate() }
        updateCloseBtn.setOnClickListener { closeUpdate() }
        powerBtn = view.findViewById(R.id.tugyi_power_btn)
        // Drop shadow under the power button, in BOTH states
        // (Hsu, 2026-11-07, "Shadaw": the shadow goes on the
        // green ring too). The layout already gives the button
        // elevation 8dp, but on Hsu's phone no shadow showed
        // under it. An explicit oval outline makes the elevation
        // render a soft circular shadow under the button, red
        // and green alike. Set once here; it survives the ring
        // background being replaced by setPowerRingColor().
        powerBtn.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        routeMap = view.findViewById(R.id.tugyi_map)
        // Uniform shrink (Hsu, 2026-11-06): the WHOLE Home UI
        // shrinks/grows uniformly on smaller/bigger phones. Applied
        // once per fresh inflation, before the first layout.
        applyHomeUiScale(view)
        // Tapping the country pill opens the region list as a
        // bottom sheet that slides up from the bottom (Hsu, 2026-11-05).
        // Singapore is default.
        countryPill.setOnClickListener { showRegionSheet() }
        // Tapping the power button OR the Connected/Disconnected
        // status text toggles the connection (Hsu, 2026-11-05:
        // tapping Connected did nothing because only the power
        // button had a click listener).
        powerBtn.setOnClickListener { toggleConnection() }
        connStatusView.setOnClickListener { toggleConnection() }
        selectCountry(selectedCountry)
        refreshConnectionStatus()
        refreshDataUsage()
    }

    // Uniform shrink (Hsu, 2026-11-06): the WHOLE Home UI must
    // shrink/grow uniformly on smaller/bigger phones - not just
    // the map. The layout is authored for Hsu's phone (857dp
    // tall). Scale every fixed size (heights, margins, paddings,
    // text sizes) by screenHeightDp / 857, clamped to [0.70,
    // 1.10]. The map view (0dp + weight 1) takes the proportional
    // leftover space, so it keeps its ~29% share on every phone.
    // match_parent (-1), wrap_content (-2) and 0dp (weight) are
    // <= 0 and left alone. This is the same idea as Intuit's
    // sdp/ssp library, but keyed to screen HEIGHT: sdp keys to
    // width, which does not fix our problem (a small phone is 25%
    // shorter but only 7% narrower than Hsu's). Applied once per
    // fresh inflation in onViewCreated, so it never compounds.
    private fun applyHomeUiScale(root: View) {
        val dm = resources.displayMetrics
        val screenHdp = dm.heightPixels / dm.density
        val scale = (screenHdp / HOME_REF_HEIGHT_DP)
            .coerceIn(HOME_SCALE_MIN, HOME_SCALE_MAX)
        routeMap.uiScale = scale
        if (kotlin.math.abs(scale - 1f) < 0.005f) return
        scaleViewTree(root, scale)
    }

    private fun scaleViewTree(v: View, scale: Float) {
        // Text size (px, already includes the user's font scale).
        if (v is TextView) {
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, v.textSize * scale)
        }
        // Fixed pixel sizes and margins. match_parent, wrap_content
        // and 0dp (weight) are <= 0 and untouched.
        val lp = v.layoutParams
        if (lp != null) {
            if (lp.width > 0) lp.width = (lp.width * scale).toInt()
            if (lp.height > 0) lp.height = (lp.height * scale).toInt()
            if (lp is ViewGroup.MarginLayoutParams) {
                lp.leftMargin = (lp.leftMargin * scale).toInt()
                lp.topMargin = (lp.topMargin * scale).toInt()
                lp.rightMargin = (lp.rightMargin * scale).toInt()
                lp.bottomMargin = (lp.bottomMargin * scale).toInt()
            }
            v.layoutParams = lp
        }
        v.setPadding(
            (v.paddingLeft * scale).toInt(),
            (v.paddingTop * scale).toInt(),
            (v.paddingRight * scale).toInt(),
            (v.paddingBottom * scale).toInt()
        )
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) scaleViewTree(v.getChildAt(i), scale)
        }
    }

    override fun onResume() {
        super.onResume()
        // Auto-pull on open, and keep polling while the app is open.
        // This never touches a live tunnel (see TugyiAutoPull).
        TugyiAutoPull.checkNow()
        TugyiAutoPull.startWhileOpen()
        // Background ping-check on open (Hsu, 2026-11-27: first open
        // was far too slow). Old behaviour tested ALL 4 countries
        // at once on every open (40 sing-box tests), so the selected
        // country's check queued behind 30 tests the user did not
        // need yet. New behaviour: only the selected country is
        // tested on open. Other countries are tested when the user
        // switches to them (onCountryTapped / switchRegion force a
        // test) or when AutoPull finds a new list for them, and a
        // ranking under 30 minutes old is reused on switch.
        // Idle only, n/a dropped, ms kept lowest-ping first.
        // (TugyiPing.testAllAsync stays for a manual full refresh.)
        // In-app update (Hsu, 2026-11-08, v1.0.29): check GitHub
        // latest on every open; the strip shows only when a newer
        // Tugyi release exists.
        checkForUpdate()
        // Ping-gate on open (Hsu, 2026-11-06): check ms FIRST and
        // only allow VPN on once the check is stable, so the app
        // never connects to a dead node. While the check runs the
        // user is told (the "Nodes are being checked.." line on
        // the home, plus a "Checking nodes…" toast). Only when
        // disconnected - while connected the tunnel is already live.
        // CORRECTION 2 (Hsu, 2026-11-06): the forced open-time
        // check runs ONCE per app process. Hiding the app and
        // reopening it (background not cleared, same process)
        // must NOT check again - the first check's result still
        // stands. Only a fresh launch (background cleared /
        // process killed) checks again.
        TugyiLog.i("Tugyi home open ${TugyiUpdateService.TUGYI_VERSION_TAG} country=${selectedCountry.code} state=${DataStore.serviceState}")
        if (!DataStore.serviceState.connected && !openCheckDone) {
            openCheckDone = true
            TugyiPing.testCountryAsync(selectedCountry, force = true)
            ensurePingReady(selectedCountry)
        }
        // Ping-check notice (Hsu, 2026-11-06): the "Checking
        // nodes…" toast vanished after ~2s, so nobody could tell
        // whether the check was done. While this home is visible,
        // keep the on-screen "Nodes are being checked.." line up
        // as long as the selected country's test is running; it
        // disappears the moment the check finishes.
        setCheckingVisible(TugyiPing.isTesting(selectedCountry))
        checkingJob?.cancel()
        checkingJob = runOnDefaultDispatcher {
            while (true) {
                val testing = TugyiPing.isTesting(selectedCountry)
                onMainDispatcher { setCheckingVisible(testing) }
                delay(500)
            }
        }
        // Live speed from MainActivity (1s updates).
        // Fix for the v1.0.2/v1.0.4 build failure: onMainDispatcher is
        // a suspend function and cannot be called from this plain
        // lambda. Post to the main thread instead.
        (activity as? MainActivity)?.onTugyiSpeedUpdate = { txRate, rxRate, txTotal, rxTotal ->
            TugyiDataUsage.addSessionTotals(txTotal, rxTotal)
            activity?.runOnUiThread {
                showSpeed(txRate, rxRate)
                refreshDataUsage()
            }
        }
        refreshConnectionStatus()
        refreshDataUsage()
        // Place the map dots at the REAL location (phone's real
        // location when disconnected, exit location when connected).
        // The IP itself is NOT shown on the home anymore
        // (Hsu, 2026-11-06: remove the IP line).
        refreshMapLocation()
        // Watch the live tunnel: if traffic stops and the node is
        // dead, fail over to the next node (Hsu, 2026-11-06).
        startIdleWatch()
    }

    override fun onPause() {
        checkingJob?.cancel()
        stopCheckingAnim()
        stopPowerSpin()
        TugyiDataUsage.persist()
        if (switchJob?.isActive == true) {
            switchJob?.cancel()
            // A region switch was still checking: put the pill back
            // to the country whose tunnel is live.
            TugyiPing.connectedCountry()?.let { selectCountry(it) }
        }
        idleWatchJob?.cancel()
        (activity as? MainActivity)?.onTugyiSpeedUpdate = null
        TugyiAutoPull.stopWhileOpen()
        super.onPause()
    }

    override fun onDestroyView() {
        idleWatchJob?.cancel()
        watchJob?.cancel()
        switchJob?.cancel()
        checkingJob?.cancel()
        updateJob?.cancel()
        stopCheckingAnim()
        stopPowerSpin()
        super.onDestroyView()
    }

    // The home has no status line (design, Hsu 2026-11-05): short
    // messages go out as a toast instead of extra text on screen.
    private fun setStatus(text: String) {
        activity?.runOnUiThread {
            Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
        }
    }

    // ============================================================
    //  In-app update strip (Hsu, 2026-11-08, v1.0.29): the
    //  Phoenix-VPN update function, adapted for Tugyi. The strip
    //  shows only when a newer Tugyi release exists, while
    //  downloading, or on error. One tap on UPDATE downloads the
    //  arm64 APK in the app (never the browser) and hands it to
    //  the system installer. A completed download is kept, so an
    //  install error or cancel never forces a re-download: the
    //  next UPDATE tap installs the kept file directly.
    // ============================================================

    /** Check GitHub latest on every open (Phoenix: no throttle).
     * Shows the strip only when a newer release exists. */
    private fun checkForUpdate() {
        if (updatePhase == UpdatePhase.DOWNLOADING ||
            updatePhase == UpdatePhase.READY
        ) return
        // Already showing this version's update: no re-check.
        if (updatePhase == UpdatePhase.AVAILABLE && latestRelease != null) return
        updateJob?.cancel()
        updateJob = runOnDefaultDispatcher {
            val ctx = activity?.applicationContext ?: return@runOnDefaultDispatcher
            val info = TugyiUpdateService.fetchLatest(ctx)
                .getOrNull() ?: return@runOnDefaultDispatcher
            val installed = TugyiUpdateService.TUGYI_VERSION_TAG.removePrefix("v")
            if (!TugyiUpdateService.isNewer(info.version, installed)) {
                return@runOnDefaultDispatcher
            }
            latestRelease = info
            onMainDispatcher {
                if (updatePhase == UpdatePhase.IDLE ||
                    updatePhase == UpdatePhase.ERROR
                ) {
                    showUpdateAvailable(info)
                }
            }
        }
    }

    private fun showUpdateAvailable(info: TugyiUpdateService.ReleaseInfo) {
        if (!::updateStrip.isInitialized) return
        updatePhase = UpdatePhase.AVAILABLE
        updateTitleView.text = "v${info.version} update available"
        updateSubtitleView.text = "App keeps working — update when ready"
        updateBtn.visibility = View.VISIBLE
        updateCancelBtn.visibility = View.GONE
        updateRetryBtn.visibility = View.GONE
        updateCloseBtn.visibility = View.GONE
        updateProgressBar.visibility = View.GONE
        updateStrip.visibility = View.VISIBLE
    }

    /** UPDATE tap: install a kept download when it matches the
     * latest release; otherwise download with progress, keep the
     * completed APK, then hand off to the installer. */
    private fun startUpdate() {
        val info = latestRelease ?: return
        if (updatePhase == UpdatePhase.DOWNLOADING) return
        updatePhase = UpdatePhase.DOWNLOADING
        updateTitleView.text = "v${info.version} update available"
        updateSubtitleView.text = "Downloading… Connecting…"
        updateBtn.visibility = View.GONE
        updateCancelBtn.visibility = View.VISIBLE
        updateRetryBtn.visibility = View.GONE
        updateCloseBtn.visibility = View.GONE
        updateProgressBar.visibility = View.VISIBLE
        updateProgressBar.progress = 0
        updateJob?.cancel()
        updateJob = runOnDefaultDispatcher {
            val app = activity?.applicationContext ?: return@runOnDefaultDispatcher
            val kept = TugyiUpdateService.keptRecord(app)
            if (kept != null && kept.version != info.version) {
                // A kept APK for an older release is dead weight.
                TugyiUpdateService.deleteKeptApk(app)
            } else if (kept != null) {
                val f = File(TugyiUpdateService.updatesDir(app), kept.name)
                val valid = f.exists() && f.length() == kept.size &&
                    TugyiUpdateService.sha256(f) == kept.sha256
                if (valid) {
                    pendingApk = f
                    onMainDispatcher { onUpdateReady(f) }
                    return@runOnDefaultDispatcher
                }
                // Corrupt kept file: drop it, fall through to download.
                TugyiUpdateService.deleteKeptApk(app)
            }
            val result = TugyiUpdateService.download(
                app, info, TugyiUpdateService.updatesDir(app)
            ) { pct ->
                activity?.runOnUiThread {
                    if (updatePhase == UpdatePhase.DOWNLOADING) {
                        updateSubtitleView.text = "Downloading… $pct%"
                        updateProgressBar.progress = pct
                    }
                }
            }
            val file = result.getOrNull()
            if (file != null) {
                pendingApk = file
                val sha = TugyiUpdateService.sha256(file)
                if (sha != null) {
                    TugyiUpdateService.saveKeptRecord(
                        app,
                        TugyiUpdateService.KeptApk(
                            info.version, file.name, file.length(), sha
                        )
                    )
                }
                onMainDispatcher { onUpdateReady(file) }
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Download failed"
                onMainDispatcher { showUpdateError(info, msg) }
            }
        }
    }

    private fun onUpdateReady(file: File) {
        updatePhase = UpdatePhase.READY
        if (::updateStrip.isInitialized) updateStrip.visibility = View.GONE
        installRequest = file
        launchInstaller(file)
    }

    private fun showUpdateError(info: TugyiUpdateService.ReleaseInfo, msg: String) {
        if (!::updateStrip.isInitialized) return
        updatePhase = UpdatePhase.ERROR
        updateTitleView.text = "v${info.version} update available"
        updateSubtitleView.text = msg
        updateBtn.visibility = View.GONE
        updateCancelBtn.visibility = View.GONE
        updateRetryBtn.visibility = View.VISIBLE
        updateCloseBtn.visibility = View.VISIBLE
        updateProgressBar.visibility = View.GONE
        updateStrip.visibility = View.VISIBLE
    }

    private fun cancelUpdate() {
        updateJob?.cancel()
        // A cancelled download leaves only a .tmp partial — drop it.
        // A completed kept APK is never touched by a cancel.
        val dir = TugyiUpdateService.updatesDir(requireContext())
        dir.listFiles()?.forEach {
            if (it.isFile && it.name.endsWith(".tmp")) it.delete()
        }
        val info = latestRelease
        if (info != null) showUpdateAvailable(info) else closeUpdate()
    }

    /** Close without recording a dismissal (e.g. after an error). */
    private fun closeUpdate() {
        updatePhase = UpdatePhase.IDLE
        if (::updateStrip.isInitialized) updateStrip.visibility = View.GONE
    }

    /**
     * Hand a downloaded update APK to the system installer. If the
     * one-time "allow installs from this app" grant is missing,
     * open the system grant screen; the grant callback retries
     * the install on return.
     */
    private fun launchInstaller(file: File) {
        val context = requireContext()
        if (!context.packageManager.canRequestPackageInstalls()) {
            installRequest = file
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:" + context.packageName)
            }
            installGrant.launch(intent)
            return
        }
        installRequest = null
        val uri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // v1.0.37 (Hsu field 2026-12-28): the MIUI installer
            // (com.miui.packageinstaller) ignores the intent grant
            // flag and dies with "Permission Denial: opening
            // provider ... FileProvider ... not exported". The
            // ClipData URI + explicit per-package grants below are
            // the forms MIUI honours.
            clipData = android.content.ClipData.newRawUri("", uri)
        }
        // Grant explicitly to every installer we can name, not
        // only query results: MIUI's installer must hold the grant
        // before it opens the provider (Hsu field 2026-12-29,
        // v1.0.43 -> v1.0.44 in-app update still denied).
        val targets = mutableSetOf(
            "com.miui.packageinstaller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )
        try {
            val handlers = context.packageManager.queryIntentActivities(
                intent, PackageManager.MATCH_DEFAULT_ONLY
            )
            for (h in handlers) targets.add(h.activityInfo.packageName)
        } catch (_: Exception) {
        }
        var granted = 0
        for (pkg in targets) {
            try {
                context.grantUriPermission(
                    pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                granted++
            } catch (_: Exception) {
            }
        }
        TugyiLog.i("Tugyi installer launch granted=$granted/${targets.size}")
        runCatching { startActivity(intent) }.onFailure {
            setStatus("Could not open installer")
            latestRelease?.let { showUpdateAvailable(it) }
        }
    }

    /** Ping-check notice (Hsu, 2026-11-06): "Nodes are being
     * checked.. please wait.." stays on screen while the
     * selected country's ping test runs, and disappears the
     * moment the check finishes - so the user can SEE whether
     * the check is done. Must run on the main thread.
     * Alert style (Hsu, 2026-11-07, "အကုန်ထည့်"): while it is
     * up, the line is animated all three ways at once so the
     * user cannot miss it - it fades bright/dim, its colour
     * pulses amber <-> red, and it rises up and settles back
     * down, repeating every second until the check finishes.
     * The animation is stopped and the line reset the moment
     * the check finishes, and also when the home is hidden. */
    private fun setCheckingVisible(visible: Boolean) {
        if (!::checkingText.isInitialized) return
        if (visible) {
            checkingText.visibility = View.VISIBLE
            updatePowerSpin()
            if (checkingAnim?.isRunning == true) return
            // Pop-in entrance (Hsu, v1.0.25): the line pops in
            // (scale 0.8 -> 1.0 + fade) when it appears, then the
            // alert animation takes over. One sequential set:
            // pop first, alert after, so a hide cancels both
            // together. Pivot is set after layout - the view was
            // GONE, so its size is 0 until the next layout pass.
            checkingText.alpha = 0f
            checkingText.scaleX = 0.8f
            checkingText.scaleY = 0.8f
            checkingText.post {
                if (!::checkingText.isInitialized) return@post
                if (checkingText.visibility != View.VISIBLE) return@post
                if (checkingAnim?.isRunning == true) return@post
                checkingText.pivotX = checkingText.width / 2f
                checkingText.pivotY = checkingText.height / 2f
                val pop = AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(checkingText, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(checkingText, View.SCALE_X, 0.8f, 1f),
                        ObjectAnimator.ofFloat(checkingText, View.SCALE_Y, 0.8f, 1f)
                    )
                    duration = 250L
                }
                val risePx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 10f, resources.displayMetrics
                )
                val fade = ObjectAnimator.ofFloat(checkingText, View.ALPHA, 1f, 0.3f, 1f).apply {
                    duration = 1000L
                    repeatCount = ValueAnimator.INFINITE
                }
                val colour = ValueAnimator.ofObject(
                    ArgbEvaluator(),
                    Color.parseColor("#FF8F00"), Color.parseColor("#D32F2F"),
                    Color.parseColor("#FF8F00")
                ).apply {
                    duration = 1000L
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener { checkingText.setTextColor(it.animatedValue as Int) }
                }
                val rise = ObjectAnimator.ofFloat(
                    checkingText, View.TRANSLATION_Y, 0f, -risePx, 0f
                ).apply {
                    duration = 1000L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }
                val alert = AnimatorSet().apply {
                    playTogether(fade, colour, rise)
                }
                checkingAnim = AnimatorSet().apply {
                    playSequentially(pop, alert)
                    start()
                }
            }
        } else {
            stopCheckingAnim()
            checkingText.visibility = View.GONE
            updatePowerSpin()
        }
    }

    /** Stop the checking-line alert animation and put the line
     * back to its plain state (full alpha, no offset, amber). */
    private fun stopCheckingAnim() {
        checkingAnim?.cancel()
        checkingAnim = null
        if (::checkingText.isInitialized) {
            checkingText.alpha = 1f
            checkingText.translationY = 0f
            checkingText.scaleX = 1f
            checkingText.scaleY = 1f
            checkingText.setTextColor(Color.parseColor("#FF8F00"))
        }
    }

    /** Power-button ring (Hsu, 2026-11-07, v1.0.25): red while
     * disconnected, green while connected - the same colours as
     * the status dot (ring green #43A047 is the mockup's green).
     * Amber while connecting was not specified by Hsu; it matches
     * the "Connecting…" dot already in the app. The ring is a 5dp
     * stroke just outside the white button, like the mockup: an
     * outer oval in the ring colour with a white oval inset by
     * the stroke width on top of it. */
    private fun setPowerRing(state: BaseService.State) {
        val ringColor = when (state) {
            BaseService.State.Connected -> Color.parseColor("#43A047")
            BaseService.State.Connecting -> Color.parseColor("#FFC107")
            else -> Color.parseColor("#D32F2F")
        }
        setPowerRingColor(ringColor)
    }

    private fun setPowerRingColor(ringColor: Int) {
        if (!::powerBtn.isInitialized) return
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 5f, resources.displayMetrics
        ).toInt()
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ringColor)
        }
        val inner = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        }
        val layers = LayerDrawable(arrayOf(ring, inner))
        layers.setLayerInset(1, strokePx, strokePx, strokePx, strokePx)
        powerBtn.background = layers
    }

    /** Power-button spin (Hsu, 2026-11-07, v1.0.25): the button
     * spins ONLY while a ms check runs AND the tunnel is
     * disconnected - the app-open check. It stops the moment the
     * check finishes or the tunnel connects, so during a region
     * switch check (old tunnel still Connected) it never spins. */
    private fun updatePowerSpin() {
        if (!::powerBtn.isInitialized) return
        val shouldSpin = ::checkingText.isInitialized &&
            checkingText.visibility == View.VISIBLE &&
            !DataStore.serviceState.connected
        if (shouldSpin) {
            if (spinAnim?.isRunning == true) return
            spinAnim = ObjectAnimator.ofFloat(powerBtn, View.ROTATION, 0f, 360f).apply {
                duration = 1000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                start()
            }
        } else {
            stopPowerSpin()
        }
    }

    private fun stopPowerSpin() {
        spinAnim?.cancel()
        spinAnim = null
        if (::powerBtn.isInitialized) powerBtn.rotation = 0f
    }

    /** Data usage (Hsu, 2026-11-07, v1.0.25): three small
     * numbers above "Location" - Today / This Month / Total.
     * Counters start at 0 on first use and only grow. */
    private fun refreshDataUsage() {
        if (!::duTodayView.isInitialized) return
        duTodayView.text = TugyiDataUsage.format(TugyiDataUsage.todayBytes())
        duMonthView.text = TugyiDataUsage.format(TugyiDataUsage.monthBytes())
        duTotalView.text = TugyiDataUsage.format(TugyiDataUsage.totalBytes())
    }

    private fun countryLabel(country: TugyiCountry): String =
        "${country.flag} ${country.fullName}"

    private fun selectCountry(country: TugyiCountry) {
        selectedCountry = country
        // Move the map destination dot to this country.
        if (::routeMap.isInitialized) {
            routeMap.destination = TugyiRouteMapView.placeOf(country)
        }
        if (::countryPill.isInitialized) countryPill.text = countryLabel(country)
    }

    /**
     * Region list as a bottom sheet (Hsu, 2026-11-05): tapping the
     * country pill slides the sheet up from the bottom of the screen.
     * Rows are built from TugyiCountry.all(), so a region added later
     * appears here with no UI change. Screen fit: the sheet is capped
     * at 60% of the screen height and its list scrolls inside it.
     */
    private fun showRegionSheet() {
        // Light sheet: BottomSheetDialog's default theme is DARK, so
        // on Hsu's phone the sheet came out dark with dark text
        // (2026-11-05 screenshot). Force the light Material theme.
        val dialog = BottomSheetDialog(
            requireContext(),
            com.google.android.material.R.style.Theme_Design_Light_BottomSheetDialog
        )
        val sheet = LayoutInflater.from(requireContext())
            .inflate(R.layout.tugyi_region_sheet, null)
        val list = sheet.findViewById<LinearLayout>(R.id.tugyi_region_list)
        for (country in TugyiCountry.all()) {
            val row = LayoutInflater.from(requireContext())
                .inflate(R.layout.tugyi_region_row, list, false)
            row.findViewById<TextView>(R.id.tugyi_row_flag).text = country.code
            row.findViewById<TextView>(R.id.tugyi_row_name).text =
                countryLabel(country)
            row.findViewById<TextView>(R.id.tugyi_row_check).visibility =
                if (country == selectedCountry) View.VISIBLE else View.GONE
            row.setOnClickListener {
                dialog.dismiss()
                selectCountry(country)
                onCountryTapped(country)
            }
            list.addView(row)
        }
        dialog.setContentView(sheet)
        dialog.behavior.maxHeight =
            (resources.displayMetrics.heightPixels * 0.6).toInt()
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    // Status dot colour, like the design: green = connected,
    // red = disconnected, amber = connecting. The dot is coloured,
    // the text stays white. (On Hsu's phone 2026-11-05 the dot was
    // white, not red.)
    private fun setConnStatus(text: String, dotColor: Int) {
        if (!::connStatusView.isInitialized) return
        val s = SpannableString("● $text")
        s.setSpan(
            ForegroundColorSpan(dotColor), 0, 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        connStatusView.text = s
        // Ring follows the status text (Hsu, 2026-11-07, v1.0.26
        // fix: after a tap-disconnect the status said
        // "Disconnected" but the ring stayed green). The ring
        // must never disagree with the status: every direct
        // setConnStatus("Disconnected") call - tap disconnect,
        // idle-watch no-live-node, failover end - turns the ring
        // red too. The dot colour already encodes the state, so
        // the ring colour is mapped from it (Connected dot
        // #4CAF50 -> ring green #43A047, the mockup's green;
        // amber and red are the same for dot and ring).
        val ringColor = when (dotColor) {
            Color.parseColor("#4CAF50") -> Color.parseColor("#43A047")
            else -> dotColor
        }
        setPowerRingColor(ringColor)
        updatePowerSpin()
    }

    // Power button and Connected/Disconnected status text do the
    // same thing: connect when disconnected, disconnect when
    // connected (tap a country to switch country while connected).
    private fun toggleConnection() {
        if (DataStore.serviceState.canStop) {
            TugyiLog.i("Tugyi tap disconnect state=${DataStore.serviceState}")
            // Connecting OR Connected: this tap means DISCONNECT.
            // (Bug fix, Hsu 2026-11-06: the old code checked
            // state.connected, and Connecting.connected is false,
            // so a tap during "Connecting…" started a NEW connect.)
            session++
            idleWatchJob?.cancel()
            watchJob?.cancel()
            switchJob?.cancel()
            SagerNet.stopService()
            // Set the Disconnected UI DIRECTLY. stopService() only
            // sends an async CLOSE broadcast, so the state still
            // reads Connected right after it - refreshConnectionStatus()
            // would re-set the green "Connected" label (the old bug).
            setDisconnectedUi()
            // Back to the phone's real location (map origin dot).
            refreshMapLocation()
            setStatus("Disconnected")
        } else {
            onCountryTapped(selectedCountry)
        }
    }

    /** The Disconnected look, set directly (the same as
     * refreshConnectionStatus()'s disconnected branch). Used when
     * a tap disconnects: the service state has not updated yet, so
     * a refresh here would wrongly re-show "Connected". */
    private fun setDisconnectedUi() {
        setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
        if (::powerBtn.isInitialized) powerBtn.setImageResource(R.drawable.tugyi_power_off)
        if (::countryPill.isInitialized) countryPill.setTextColor(Color.parseColor("#9E9E9E"))
        if (::routeMap.isInitialized) routeMap.connected = false
        // ms is "--" here, NOT refreshPing(): the service state
        // still reads Connected right after stopService() (async),
        // so refreshPing() would show the old node's stale ms
        // (Hsu's 2026-11-07 screenshot: Disconnected with 145 ms).
        // The ring is set by setConnStatus() above (v1.0.26).
        if (::pingView.isInitialized) pingView.text = "--"
        showSpeed(0, 0)
    }

    // Idle watch (Hsu, 2026-11-06: "watch; when it goes idle and
    // disconnects, reconnect"): while a tunnel is Connected, watch
    // the live speed (1s updates from MainActivity). If no traffic
    // at all flows for IDLE_TRIGGER_MS, verify with trafficOk()
    // (ipinfo, then generate_204). If traffic still flows it was
    // only idle - reset the timer and stay on this node. If the
    // node is really dead, fail over to the next node in the SAME
    // country (up to 5), exactly like the connect-time no-traffic
    // failover; if none is left, disconnect with "no live node".
    // WG Tunnel has the same idea as "Seamless Recovery", but it
    // watches the WireGuard handshake age (stale after 210s) -
    // Tugyi has no WireGuard handshake (sing-box VLESS/Hy2/SS),
    // so this watches real traffic instead. The check itself is
    // harmless: a false alarm only costs one tiny fetch, never a
    // failover, because failover needs trafficOk() to actually fail.
    // Runs only while this home screen is visible ("while using");
    // a manual tap cancels it via the session.
    private fun startIdleWatch() {
        idleWatchJob?.cancel()
        idleWatchJob = runOnDefaultDispatcher {
            val mySession = session
            lastTrafficAt = System.currentTimeMillis()
            while (mySession == session) {
                delay(IDLE_CHECK_MS)
                if (mySession != session) return@runOnDefaultDispatcher
                if (!DataStore.serviceState.connected) continue
                if (System.currentTimeMillis() - lastTrafficAt < IDLE_TRIGGER_MS) continue
                if (TugyiIpInfo.trafficOk()) {
                    lastTrafficAt = System.currentTimeMillis()
                    continue
                }
                TugyiLog.w("Tugyi idle-watch: no traffic and trafficOk failed, node dead")
                // Dead node - but re-check the session first: a
                // manual tap during the check must win over this
                // failover.
                if (mySession != session) return@runOnDefaultDispatcher
                val country = TugyiPing.connectedCountry() ?: continue
                val ranked = TugyiPing.rankedIds(country)
                val ids = TugyiEngine.profileIds(country)
                // Same order as a tap: ranked first, fresh unranked
                // nodes after them (see onCountryTapped).
                val order = if (ranked.isNotEmpty()) ranked + (ids - ranked) else ids
                TugyiLog.i("Tugyi ${country.code} connect order size=${order.size} ranked=${ranked.size} profiles=${ids.size}")
                val current = order.indexOf(DataStore.selectedProxy)
                val next = if (current >= 0) current + 1 else 0
                if (next < order.size && next < 5) {
                    val nextSession = ++session
                    onMainDispatcher {
                        setStatus("${country.code}: no traffic, trying next node…")
                    }
                    SagerNet.stopService()
                    delay(900)
                    connectToOrder(country, order, next, nextSession)
                } else {
                    ++session
                    SagerNet.stopService()
                    // Emergency (Hsu, 2026-11-27 22:05): the tunnel
                    // was live, every node in this country is now
                    // down - wake the engine NOW for fresh nodes,
                    // bypassing the normal 30-minute rule.
                    TugyiEngineRefresh.wakeEngineEmergency(country)
                    onMainDispatcher {
                        setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                        setStatus("${country.code}: no live node")
                    }
                }
                return@runOnDefaultDispatcher
            }
        }
    }

    private fun refreshConnectionStatus() {
        if (!::connStatusView.isInitialized) return
        setPowerRing(DataStore.serviceState)
        when (DataStore.serviceState) {
            BaseService.State.Connected -> {
                TugyiPing.connectedCountry()?.let { selectCountry(it) }
                setConnStatus("Connected", Color.parseColor("#4CAF50"))
                // Connected vs Disconnected must look clearly
                // different (Hsu, 2026-11-05, design pictures):
                // blue power symbol + dark country name when
                // connected, grey power symbol + grey country name
                // when disconnected. The map destination dot also
                // only shows when connected (see TugyiRouteMapView).
                if (::powerBtn.isInitialized) powerBtn.setImageResource(R.drawable.tugyi_power)
                if (::countryPill.isInitialized) countryPill.setTextColor(Color.parseColor("#212121"))
                // Show the route Myanmar -> connected country on the map.
                if (::routeMap.isInitialized) routeMap.connected = true
                refreshPing()
                // NO "Connected: <CODE>" toast here (Hsu, 2026-11-06):
                // this runs on every onResume, so the pill popped up
                // every time he came back to the app. The home screen
                // itself already shows Connected (green dot + text).
            }
            BaseService.State.Connecting -> {
                setConnStatus("Connecting…", Color.parseColor("#FFC107"))
            }
            else -> {
                setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                if (::powerBtn.isInitialized) powerBtn.setImageResource(R.drawable.tugyi_power_off)
                if (::countryPill.isInitialized) countryPill.setTextColor(Color.parseColor("#9E9E9E"))
                if (::routeMap.isInitialized) routeMap.connected = false
                refreshPing()
                showSpeed(0, 0)
            }
        }
        updatePowerSpin()
    }

    /**
     * Last measured ms for the connected node, on the home screen
     * under the country pill (Hsu, 2026-11-05). The value is the
     * background ping test's result (TugyiPing writes profile.ping);
     * the connected country's own list is not re-tested while its
     * tunnel is live, so this is the node's last known ms. DB read
     * runs off the main thread, like refreshMapLocation().
     */
    private fun refreshPing() {
        if (!::pingView.isInitialized) return
        if (!DataStore.serviceState.connected) {
            pingView.text = "--"
            return
        }
        runOnDefaultDispatcher {
            val ms = runCatching {
                ProfileManager.getProfile(DataStore.selectedProxy)?.ping ?: 0
            }.getOrDefault(0)
            onMainDispatcher {
                if (!::pingView.isInitialized) return@onMainDispatcher
                pingView.text = if (ms > 0) "$ms ms" else "--"
            }
        }
    }

    /**
     * Fetch the real IP ONLY to place the map dots at the real
     * location. Disconnected: phone's real location (Myanmar) ->
     * origin dot. Connected: exit node's real location -> the map
     * destination dot moves to the real exit location, so a node
     * that actually exits via China shows China. The IP itself is
     * NOT displayed anywhere on the home (Hsu, 2026-11-06: the IP
     * line was removed). On failure the previous dots are kept.
     * TugyiIpInfo.trafficOk() (the failover check) is separate
     * and untouched.
     */
    private fun refreshMapLocation() {
        runOnDefaultDispatcher {
            val info = TugyiIpInfo.fetch() ?: return@runOnDefaultDispatcher
            onMainDispatcher {
                if (!::routeMap.isInitialized) return@onMainDispatcher
                val place = TugyiRouteMapView.Place(info.lon, info.lat)
                if (DataStore.serviceState.connected) {
                    // Real exit location, not the assumed country.
                    routeMap.destination = place
                } else {
                    // Real origin location.
                    routeMap.origin = place
                    routeMap.destination =
                        TugyiRouteMapView.placeOf(selectedCountry)
                }
            }
        }
    }

    private fun showSpeed(txRate: Long, rxRate: Long) {
        if (!::downloadView.isInitialized) return
        if (!DataStore.serviceState.connected) {
            downloadView.text = "--"
            uploadView.text = "--"
            downloadUnitView.text = "mbps"
            uploadUnitView.text = "mbps"
            return
        }
        // Any traffic at all resets the idle-watch timer.
        if (txRate + rxRate > 0) lastTrafficAt = System.currentTimeMillis()
        setSpeed(downloadView, downloadUnitView, rxRate)
        setSpeed(uploadView, uploadUnitView, txRate)
    }

    private fun setSpeed(valueView: TextView, unitView: TextView, bytesPerSec: Long) {
        // Live speed, 1s interval. Mbps when >= 1 Mbps, else KB/s, so
        // a small upload (tens of KB/s while browsing) shows a real
        // number instead of rounding to 0.0 Mbps and looking dead
        // (Hsu, 2026-11-05: "Download ပဲပြတယ် upload မပြ").
        val mbps = bytesPerSec * 8.0 / 1_000_000.0
        if (mbps >= 1.0) {
            valueView.text = String.format(Locale.US, "%.1f", mbps)
            unitView.text = "mbps"
        } else {
            valueView.text = String.format(Locale.US, "%.0f", bytesPerSec / 1000.0)
            unitView.text = "KB/s"
        }
    }

    // Ping-gate (Hsu, 2026-11-06: "App opens -> check ms first;
    // only allow VPN on once it is stable; tell the user while the
    // ping is running"): a connect is only allowed once this
    // country's ping ranking is settled. Ready means: the user is
    // already on this country (the live tunnel proves a node
    // works), or there is nothing to test yet (the tap will say
    // "no live node" itself), or a test finished recently AND no
    // test is running right now.
    private fun isPingReady(country: TugyiCountry): Boolean {
        if (TugyiPing.connectedCountry() == country) return true
        if (TugyiEngine.profileIds(country).isEmpty()) return true
        // Cached-best-first (Hsu, 2026-11-27: took all the Pro
        // advice, Hiddify's selected-first + cached-result rule):
        // a FRESH ranking (< 30 min) with a live node is proof
        // enough to connect NOW, even while a background re-test
        // is running - the re-test only refreshes the ranking for
        // next time. This narrows the 2026-11-06 no-connect-while-
        // pinging rule: it still applies when there is NO ranking
        // or the ranking is stale, so the app never connects to
        // an untested node. It does NOT apply to a ranking that
        // was proven live minutes ago.
        if (TugyiPing.isRankingFresh(country) &&
            TugyiPing.rankedIds(country).isNotEmpty()) return true
        // Hsu, 2026-11-06 (narrowed 2026-11-27, see above): with
        // NO ranking, or a stale one, VPN must NOT connect while
        // the ping is running - the new check has to finish first.
        if (TugyiPing.isTesting(country)) return false
        return TugyiPing.isRankingFresh(country)
    }

    /** Returns true when this country's ping ranking is settled.
     * When not ready it starts (or waits for) the test, tells the
     * user "Checking nodes…", and refuses the tap - the next tap
     * after the test settles connects. So the app never connects
     * to a dead node. */
    private fun ensurePingReady(country: TugyiCountry): Boolean {
        if (isPingReady(country)) return true
        setStatus("Checking nodes…")
        TugyiPing.testCountryAsync(country, force = true)
        return false
    }

    private fun onCountryTapped(country: TugyiCountry) {
        // Region switch while connected (Hsu, 2026-11-06): keep the
        // current tunnel live while the new country's ping is
        // checked. Only stop it once the new country has a live
        // node; if the new country's check finds no live node, the
        // pill goes back to the old country by itself and the old
        // tunnel stays up.
        val current = TugyiPing.connectedCountry()
        if (current != null && current != country) {
            switchRegion(country, current)
            return
        }
        // Ping-gate: do not connect while the open-time ping check
        // for this country is still running.
        if (!ensurePingReady(country)) {
            TugyiLog.w("Tugyi tap ${country.code} refused by ping-gate testing=${TugyiPing.isTesting(country)} fresh=${TugyiPing.isRankingFresh(country)} ranked=${TugyiPing.rankedIds(country).size}")
            return
        }
        // A new tap cancels any previous failover watch.
        session++
        val mySession = session
        idleWatchJob?.cancel()
        watchJob?.cancel()
        switchJob?.cancel()
        selectCountry(country)
        TugyiLog.i("Tugyi tap connect ${country.code}")
        setConnStatus("Connecting…", Color.parseColor("#FFC107"))
        setStatus("Connecting ${country.code}…")
        startConnect(country, mySession)
    }

    // Switch to another region while a tunnel is live (Hsu,
    // 2026-11-06: "SG ကနေ US ပြောင်းရင် SG ကို ဆက်ချိတ်ထား,
    // pill ထဲမှာ US ပြထား, US ping စစ်, အကောင်းဆုံးကိုချိတ်,
    // ping မအောင်ရင် pill ထဲမှာ SG ကို auto ပြန်ပြ, US
    // မအောင်မြင်ကြောင်းပြော, SG ဆက်ချိတ်").
    // The pill shows the new country right away, but the old tunnel
    // is NOT stopped until the new country's ping check proves a
    // live node exists. If the check finds no live node, the pill
    // goes back to the old country by itself, the user is told the
    // new country failed, and the old tunnel never stopped.
    private fun switchRegion(newCountry: TugyiCountry, oldCountry: TugyiCountry) {
        // Nothing to check: no profiles for the new country yet.
        if (TugyiEngine.profileIds(newCountry).isEmpty()) {
            setStatus("${newCountry.code}: no live node")
            return
        }
        session++
        val mySession = session
        idleWatchJob?.cancel()
        watchJob?.cancel()
        switchJob?.cancel()
        selectCountry(newCountry)
        setStatus("Checking ${newCountry.code} nodes…")
        switchJob = runOnDefaultDispatcher {
            // Wait for the new country's ping ranking to settle
            // (a test takes at most ~10s: 10 nodes, 5s timeout
            // each, all at once; 20s is the safe bound). Start the
            // test if none is running; a test already running is
            // left alone. Do not proceed while a test is still
            // running, even when an old ranking is fresh.
            var waited = 0
            while (waited < 20_000 && mySession == session) {
                if (TugyiPing.isRankingFresh(newCountry) &&
                    !TugyiPing.isTesting(newCountry)
                ) break
                TugyiPing.testCountryAsync(newCountry, force = true)
                delay(500)
                waited += 500
            }
            if (mySession != session) return@runOnDefaultDispatcher
            val ranked = TugyiPing.rankedIds(newCountry)
            TugyiLog.i("Tugyi switch ${oldCountry.code}->${newCountry.code} ranked=${ranked.size} waited=${waited}ms")
            if (ranked.isEmpty()) {
                // No live node in the new country: go back to the
                // old country by itself, say the new one failed,
                // and the old tunnel stays up - it was never stopped.
                onMainDispatcher {
                    if (mySession == session) {
                        selectCountry(oldCountry)
                        setStatus("${newCountry.code}: no live node")
                    }
                }
                return@runOnDefaultDispatcher
            }
            // Live node exists: now stop the old tunnel and connect
            // the new country, lowest-ping first.
            onMainDispatcher {
                if (mySession == session) {
                    setConnStatus("Connecting…", Color.parseColor("#FFC107"))
                    setStatus("Connecting ${newCountry.code}…")
                }
            }
            if (mySession != session) return@runOnDefaultDispatcher
            startConnect(newCountry, mySession)
        }
    }

    /** Stop the live tunnel if any, then connect this country in
     * lowest-ping-first order (ranked + fresh unranked), with the
     * connect watch failing over in-country. Called by
     * onCountryTapped and by switchRegion once the new country is
     * proven live. */
    private fun startConnect(country: TugyiCountry, mySession: Long) {
        runOnDefaultDispatcher {
            try {
                // Apply a pending auto-pull list first, but only if idle.
                // If a tunnel is live, stop it first, then apply, then connect.
                if (DataStore.serviceState.connected) {
                    SagerNet.stopService()
                    delay(900)
                }
                if (TugyiEngine.isPending(country)) {
                    TugyiEngine.applyUpdateIfIdle(country)
                }
                TugyiEngine.ensureGroup(country)
                var ids = TugyiEngine.profileIds(country)
                if (ids.isEmpty()) {
                    // First run, or the engine list changed: load the group now.
                    TugyiEngine.applyUpdateIfIdle(country)
                    ids = TugyiEngine.profileIds(country)
                }
                if (ids.isEmpty()) {
                    TugyiLog.w("Tugyi ${country.code} no profiles loaded, cannot connect")
                    onMainDispatcher {
                        setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                        setStatus("${country.code}: no live node")
                    }
                    return@runOnDefaultDispatcher
                }
                // Lowest-ping first: use the background ping ranking if
                // it exists, otherwise the engine's order. n/a nodes
                // are already dropped from the ping ranking.
                val ranked = TugyiPing.rankedIds(country)
                if (ranked.isEmpty()) {
                    if (TugyiPing.isRankingFresh(country)) {
                        // Hsu field 2026-12-28: "Node တွေက မပျက်ဘူး
                        // code error" - he was right. This branch
                        // refused the connect AND never reset the
                        // Connecting UI, so the home stayed on
                        // Connecting forever until an off/on toggle.
                        // A ping test where EVERY node fails is the
                        // all-dead case (phone network moment, e.g.
                        // test ran during an update install), not
                        // proof the nodes are dead. Fall through and
                        // connect in engine order like first run:
                        // the watch verifies real traffic and fails
                        // over in-country, so a truly dead node is
                        // still never kept.
                        TugyiLog.w("Tugyi ${country.code} ranking fresh but empty, connecting in engine order")
                        TugyiPing.testCountryAsync(country, force = true)
                    }
                    // No ranking yet (first run): start a background
                    // test for the next tap, and connect now in the
                    // engine's order - the connect watch still
                    // verifies real traffic and fails over.
                    TugyiPing.testCountryAsync(country)
                }
                // Fresh nodes the ping has not ranked yet go after
                // the ranked ones, so a list rotation never hides
                // them: if the ranked nodes fail, the fresh ones are
                // still tried instead of reporting "no live node"
                // (Hsu, 2026-11-06).
                val order = if (ranked.isNotEmpty()) ranked + (ids - ranked) else ids
                // Connect to the lowest-ping node, with in-country
                // failover handled by watch.
                connectToOrder(country, order, 0, mySession)
            } catch (e: Exception) {
                TugyiLog.e("Tugyi startConnect ${country.code} failed: ${e.javaClass.simpleName}: ${e.message}")
                onMainDispatcher {
                    setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                    setStatus("${country.code}: ${e.message}")
                }
            }
        }
    }

    private suspend fun connectToOrder(
        country: TugyiCountry, order: List<Long>, index: Int, mySession: Long
    ) {
        val id = order.getOrNull(index) ?: run {
            onMainDispatcher {
                setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                setStatus("${country.code}: no live node")
            }
            return
        }
        val groupId = TugyiEngine.groupId(country) ?: run {
            onMainDispatcher {
                setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                setStatus("${country.code}: no live node")
            }
            return
        }
        TugyiLog.i("Tugyi connect ${country.code} node ${index + 1}/${order.size} id=$id")
        TugyiEngine.selectProfileById(groupId, id)
        onMainDispatcher {
            if (mySession == session) {
                setStatus("Connecting ${country.code} (node ${index + 1})…")
                connect.launch(null)
            }
        }
        // Watch for a successful connection, then fail over in-country
        // to the next lowest-ping node (up to 5 tries, same country).
        watchJob = runOnDefaultDispatcher {
            var waited = 0
            while (waited < 30_000 && mySession == session) {
                delay(500)
                waited += 500
                val state = DataStore.serviceState
                if (state == BaseService.State.Connected) {
                    // "Connected" only means the tunnel started - it
                    // does NOT prove traffic flows. A node can show
                    // Connected yet open nothing (Hsu, 2026-11-05).
                    // Verify real traffic through the tunnel first;
                    // if none flows, fail over to the next node in
                    // the SAME country instead of staying stuck.
                    val traffic = TugyiIpInfo.trafficOk()
                    TugyiLog.i("Tugyi ${country.code} node ${index + 1} Connected trafficOk=$traffic")
                    if (!traffic) {
                        if (index + 1 < order.size && index + 1 < 5) {
                            onMainDispatcher {
                                setStatus("${country.code}: connected but no traffic, trying next node…")
                            }
                            SagerNet.stopService()
                            delay(900)
                            connectToOrder(country, order, index + 1, mySession)
                        } else {
                            SagerNet.stopService()
                            // Emergency: all 5 tried nodes connected
                            // but carried no traffic - the country
                            // is down, wake the engine now.
                            TugyiEngineRefresh.wakeEngineEmergency(country)
                            onMainDispatcher {
                                setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                                setStatus("${country.code}: no live node")
                            }
                        }
                        return@runOnDefaultDispatcher
                    }
                    onMainDispatcher {
                        selectCountry(country)
                        refreshConnectionStatus()
                        // Move the map destination dot to the REAL
                        // exit location (may differ from the tapped
                        // country, e.g. China).
                        refreshMapLocation()
                        // Re-arm the idle watch for this new tunnel.
                        startIdleWatch()
                    }
                    return@runOnDefaultDispatcher
                }
                if (state == BaseService.State.Stopped) {
                    TugyiLog.w("Tugyi ${country.code} node ${index + 1} Stopped after ${waited}ms")
                    // This node broke. Try the next one in the SAME country.
                    if (index + 1 < order.size && index + 1 < 5) {
                        onMainDispatcher { setStatus("${country.code}: trying next node…") }
                        connectToOrder(country, order, index + 1, mySession)
                    } else {
                        // Emergency: all 5 tried nodes broke - the
                        // country is down, wake the engine now.
                        TugyiEngineRefresh.wakeEngineEmergency(country)
                        onMainDispatcher {
                            setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                            setStatus("${country.code}: no live node")
                        }
                    }
                    return@runOnDefaultDispatcher
                }
            }
            // Watch window expired (Hsu field 2026-12-28: stuck
            // on Connecting, only an off/on toggle connected):
            // the state stayed Connecting for the whole 30s and
            // the old code just exited the watch, leaving the UI
            // stuck on Connecting forever with no failover. Treat
            // a hung Connecting exactly like a broken node: stop,
            // try the next node in the same country (up to 5),
            // else no live node.
            if (mySession == session) {
                TugyiLog.w("Tugyi connect ${country.code} node ${index + 1} stuck Connecting 30s, failing over")
                if (index + 1 < order.size && index + 1 < 5) {
                    onMainDispatcher { setStatus("${country.code}: trying next node…") }
                    SagerNet.stopService()
                    delay(900)
                    connectToOrder(country, order, index + 1, mySession)
                } else {
                    SagerNet.stopService()
                    TugyiEngineRefresh.wakeEngineEmergency(country)
                    onMainDispatcher {
                        setConnStatus("Disconnected", Color.parseColor("#D32F2F"))
                        setStatus("${country.code}: no live node")
                    }
                }
            }
        }
    }
}
