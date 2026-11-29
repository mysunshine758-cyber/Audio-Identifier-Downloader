package com.spotiflac.app

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.ryanheise.audioservice.AudioServicePlugin
import io.flutter.embedding.android.FlutterFragment
import java.lang.ref.WeakReference

/**
 * Public entry point used by AID's Application and MainActivity to host the complete SpotiFLAC
 * Flutter/Rust experience inside an isolated boundary, plus translucent overlay sheet hosting.
 */
object SpotiFLACBridge {
    const val EXTRA_OPEN_WORKSPACE = "com.aid.audioidentifier.extra.OPEN_WORKSPACE"
    const val WORKSPACE_SPOTIFLAC = "spotiflac"
    const val FRAGMENT_TAG = "spotiflac_embedded_fragment"
    private const val DEFAULT_HOST_ACTIVITY_CLASS = "com.mrsep.musicrecognizer.presentation.MainActivity"

    internal const val EXTRA_OVERLAY_REQUEST_ID = "aid_overlay_request_id"
    internal const val EXTRA_OVERLAY_TITLE = "aid_overlay_title"
    internal const val EXTRA_OVERLAY_ARTIST = "aid_overlay_artist"
    internal const val EXTRA_OVERLAY_ALBUM = "aid_overlay_album"
    internal const val EXTRA_OVERLAY_ISRC = "aid_overlay_isrc"
    internal const val EXTRA_OVERLAY_DURATION_MS = "aid_overlay_duration_ms"
    internal const val EXTRA_OVERLAY_ARTWORK_URL = "aid_overlay_artwork_url"
    internal const val EXTRA_OVERLAY_SPOTIFY_URL = "aid_overlay_spotify_url"
    internal const val EXTRA_OVERLAY_TIDAL_URL = "aid_overlay_tidal_url"
    internal const val EXTRA_OVERLAY_DEEZER_URL = "aid_overlay_deezer_url"
    internal const val EXTRA_OVERLAY_APPLE_MUSIC_URL = "aid_overlay_apple_music_url"
    internal const val EXTRA_RESUME_OVERLAY_ONLY = "aid_resume_overlay_only"

    @Volatile
    private var hostActivityClassName: String = DEFAULT_HOST_ACTIVITY_CLASS

    @Volatile
    private var sharedEngineDelegate: MainActivity? = null

    @Volatile
    private var activeWorkspaceHost: WeakReference<HostController>? = null

    @Volatile
    private var activeOverlaySheet: WeakReference<SpotiFLACFloatingSheetActivity>? = null

    @Volatile
    private var pendingOverlayPayload: Map<String, Any?>? = null

    @Volatile
    private var pendingOverlayRelaunchPayload: Map<String, Any?>? = null

    @Synchronized
    internal fun getOrCreateDelegate(context: Context): MainActivity {
        val existing = sharedEngineDelegate
        if (existing != null) return existing
        return MainActivity(context.applicationContext ?: context).also {
            sharedEngineDelegate = it
        }
    }

    fun initializeApplication(
        application: Application,
        mainActivityClass: Class<out FragmentActivity>,
    ) {
        hostActivityClassName = mainActivityClass.name
        AppCrashReporter.initialize(application)
        AudioServicePlugin.setFlutterEngineArguments(flutterRendererShellArgs())
        cleanupLegacyFlutterDebugArtifacts(application)
    }

    private fun cleanupLegacyFlutterDebugArtifacts(context: Context) {
        if (io.flutter.BuildConfig.DEBUG) return
        Thread(
            {
                try {
                    val flutterDataDir = context.getDir("flutter", Context.MODE_PRIVATE)
                    val debugArtifactNames = setOf(
                        "kernel_blob.bin",
                        "isolate_snapshot_data",
                        "vm_snapshot_data",
                    )
                    flutterDataDir.listFiles()?.forEach { entry ->
                        if (entry.isFile &&
                            (entry.name in debugArtifactNames ||
                                entry.name.startsWith("res_timestamp-"))
                        ) {
                            entry.delete()
                        }
                    }
                } catch (_: Exception) {
                }
            },
            "aid-flutter-cleanup",
        ).start()
    }

    internal fun createMainActivityIntent(context: Context): Intent {
        return Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(context.packageName, hostActivityClassName)
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_OPEN_WORKSPACE, WORKSPACE_SPOTIFLAC)
        }
    }

    fun createFloatingDownloadSheetIntent(
        context: Context,
        title: String,
        artist: String,
        album: String?,
        isrc: String?,
        durationMs: Long?,
        artworkUrl: String?,
        spotifyUrl: String?,
        tidalUrl: String?,
        deezerUrl: String?,
        appleMusicUrl: String?,
    ): Intent {
        return Intent(context, SpotiFLACFloatingSheetActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(EXTRA_OVERLAY_REQUEST_ID, System.nanoTime().toString())
            putExtra(EXTRA_OVERLAY_TITLE, title)
            putExtra(EXTRA_OVERLAY_ARTIST, artist)
            album?.let { putExtra(EXTRA_OVERLAY_ALBUM, it) }
            isrc?.let { putExtra(EXTRA_OVERLAY_ISRC, it) }
            durationMs?.let { putExtra(EXTRA_OVERLAY_DURATION_MS, it) }
            artworkUrl?.let { putExtra(EXTRA_OVERLAY_ARTWORK_URL, it) }
            spotifyUrl?.let { putExtra(EXTRA_OVERLAY_SPOTIFY_URL, it) }
            tidalUrl?.let { putExtra(EXTRA_OVERLAY_TIDAL_URL, it) }
            deezerUrl?.let { putExtra(EXTRA_OVERLAY_DEEZER_URL, it) }
            appleMusicUrl?.let { putExtra(EXTRA_OVERLAY_APPLE_MUSIC_URL, it) }
        }
    }

    fun shouldSwitchToSpotiFlac(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getStringExtra(EXTRA_OPEN_WORKSPACE) == WORKSPACE_SPOTIFLAC) return true
        if (intent.action == VerificationNotificationIntent.ACTION) return true
        if (intent.hasExtra(PlayerWidgetProvider.COMMAND)) return true
        return intent.data?.scheme == "spotiflac"
    }

    internal fun suspendMainWorkspaceForOverlay() {
        activeWorkspaceHost?.get()?.suspendFragmentForOverlay()
    }

    internal fun registerOverlayActivity(activity: SpotiFLACFloatingSheetActivity) {
        activeOverlaySheet = WeakReference(activity)
    }

    internal fun unregisterOverlayActivity(activity: SpotiFLACFloatingSheetActivity) {
        if (activeOverlaySheet?.get() === activity) {
            activeOverlaySheet = null
        }
    }

    internal fun activeOverlayActivity(): SpotiFLACFloatingSheetActivity? {
        return activeOverlaySheet?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    }

    fun hasActiveOverlaySheet(): Boolean = activeOverlayActivity() != null

    fun resumeActiveOverlaySheet(context: Context): Boolean {
        if (!hasActiveOverlaySheet()) return false
        val resumeIntent = Intent(context, SpotiFLACFloatingSheetActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(EXTRA_RESUME_OVERLAY_ONLY, true)
        }
        return try {
            context.startActivity(resumeIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    internal fun getCompetingCallbackHandlers(context: Context): List<Map<String, String>> {
        val pm = context.packageManager
        val probeIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("spotiflac://session-grant?state=probe&grant=probe"),
        ).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    probeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        } catch (_: Exception) {
            emptyList()
        }
        val selfPkg = context.packageName
        val seenPackages = HashSet<String>()
        val results = ArrayList<Map<String, String>>()
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == selfPkg || !seenPackages.add(pkg)) continue
            val label = try {
                info.loadLabel(pm).toString().trim().ifEmpty { pkg }
            } catch (_: Exception) {
                pkg
            }
            results.add(mapOf("packageName" to pkg, "label" to label))
        }
        return results
    }

    internal fun setPendingOverlayDownloadRequest(payload: Map<String, Any?>) {
        pendingOverlayPayload = payload
    }

    internal fun consumePendingOverlayDownloadRequest(): Map<String, Any?>? {
        val current = pendingOverlayPayload
        pendingOverlayPayload = null
        return current
    }

    internal fun clearPendingOverlayDownloadRequest(requestId: String? = null) {
        if (requestId == null || pendingOverlayPayload?.get("requestId") == requestId) {
            pendingOverlayPayload = null
        }
    }

    internal fun queueOverlayRelaunch(payload: Map<String, Any?>) {
        pendingOverlayRelaunchPayload = payload
    }

    internal fun consumeOverlayRelaunch(): Map<String, Any?>? {
        val current = pendingOverlayRelaunchPayload
        pendingOverlayRelaunchPayload = null
        return current
    }

    internal fun relaunchFloatingDownloadSheet(context: Context, payload: Map<String, Any?>) {
        val relaunchIntent = createFloatingDownloadSheetIntent(
            context = context,
            title = payload["title"] as? String ?: "",
            artist = payload["artist"] as? String ?: "",
            album = payload["album"] as? String,
            isrc = payload["isrc"] as? String,
            durationMs = (payload["durationMs"] as? Number)?.toLong(),
            artworkUrl = payload["artworkUrl"] as? String,
            spotifyUrl = payload["spotifyUrl"] as? String,
            tidalUrl = payload["tidalUrl"] as? String,
            deezerUrl = payload["deezerUrl"] as? String,
            appleMusicUrl = payload["appleMusicUrl"] as? String,
        ).apply {
            (payload["requestId"] as? String)?.let { putExtra(EXTRA_OVERLAY_REQUEST_ID, it) }
        }
        try {
            context.startActivity(relaunchIntent)
        } catch (_: Exception) {}
    }

    internal fun closeActiveOverlaySheet(requestId: String? = null) {
        clearPendingOverlayDownloadRequest(requestId)
        val sheet = activeOverlaySheet?.get()
        if (requestId == null || sheet?.currentRequestId() == requestId) {
            sheet?.finishOverlayFromFlutter()
        }
    }

    class HostController internal constructor(
        private val activity: FragmentActivity,
        private val delegate: MainActivity,
        private val safLauncher: androidx.activity.result.ActivityResultLauncher<Intent>,
    ) {
        private var attachedContainerId: Int = 0
        private var lastWorkspaceActive: Boolean = false
        private var hasCompletedInitialAttach: Boolean = false

        fun ensureFragmentAttached(containerId: Int) {
            attachedContainerId = containerId
            hasCompletedInitialAttach = true
            val fm = activity.supportFragmentManager
            val existing = fm.findFragmentByTag(FRAGMENT_TAG)
            if (existing == null) {
                val fragment = delegate.createFragment()
                fm.beginTransaction()
                    .replace(containerId, fragment, FRAGMENT_TAG)
                    .commitNowAllowingStateLoss()
            }
        }

        internal fun suspendFragmentForOverlay() {
            if (activity.isDestroyed || activity.isFinishing) return
            val fm = activity.supportFragmentManager
            val existing = fm.findFragmentByTag(FRAGMENT_TAG) ?: return
            try {
                fm.beginTransaction()
                    .remove(existing)
                    .commitNowAllowingStateLoss()
            } catch (_: Exception) {}
        }

        fun onHostResumed() {
            if (hasActiveOverlaySheet()) {
                return
            }
            delegate.bindUiHost(activity, safLauncher)
            if (!delegate.isActiveDelegate()) {
                delegate.initializeEngine()
            }
            // Only re-attach the hidden main SpotiFLAC fragment when the SpotiFLAC tab is
            // active (or once at cold start so EagerInitialization runs). Skipping re-attach on
            // Audile avoids fragment detach/reattach thrash around floating download sheets.
            if (attachedContainerId != 0 && (lastWorkspaceActive || !hasCompletedInitialAttach)) {
                ensureFragmentAttached(attachedContainerId)
            }
            delegate.setWorkspaceActive(lastWorkspaceActive)
        }

        internal fun rebindSafHostIfAlive() {
            if (!activity.isDestroyed && !activity.isFinishing) {
                delegate.bindUiHost(activity, safLauncher)
            }
        }

        fun setWorkspaceActive(active: Boolean) {
            lastWorkspaceActive = active
            if (active && attachedContainerId != 0 && !hasActiveOverlaySheet()) {
                ensureFragmentAttached(attachedContainerId)
            }
            delegate.setWorkspaceActive(active)
        }

        fun popFlutterRoute() {
            delegate.popFlutterRoute()
        }

        fun onNewIntent(intent: Intent?) {
            if (intent != null) {
                delegate.intent = intent
            }
            delegate.handleIncomingIntent(intent)
        }

        fun onRequestPermissionsResult(
            requestCode: Int,
            permissions: Array<out String>,
            grantResults: IntArray,
        ) {
            @Suppress("DEPRECATION")
            findFlutterFragment()?.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }

        @Suppress("DEPRECATION")
        fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
            findFlutterFragment()?.onActivityResult(requestCode, resultCode, data)
        }

        fun onUserLeaveHint() {
            findFlutterFragment()?.onUserLeaveHint()
        }

        fun onTrimMemory(level: Int) {
            findFlutterFragment()?.onTrimMemory(level)
        }

        fun onDestroy() {
            if (activeWorkspaceHost?.get() === this) {
                activeWorkspaceHost = null
            }
            delegate.unbindUiHost(activity)
            if (activity.isFinishing &&
                activeOverlaySheet?.get() == null &&
                !DownloadService.isServiceRunning()
            ) {
                delegate.destroy()
            }
        }

        private fun findFlutterFragment(): FlutterFragment? {
            val fragment: Fragment? = activity.supportFragmentManager.findFragmentByTag(FRAGMENT_TAG)
            return fragment as? FlutterFragment
        }
    }

    internal fun restoreWorkspaceBindingAfterOverlay() {
        activeWorkspaceHost?.get()?.rebindSafHostIfAlive()
    }

    fun createController(activity: FragmentActivity, initialIntent: Intent?): HostController {
        val hostMain = getOrCreateDelegate(activity)
        val safLauncher = hostMain.registerSafTreeLauncher(activity)
        hostMain.bindUiHost(activity, safLauncher)
        hostMain.initializeEngine()
        hostMain.handleIncomingIntent(initialIntent)
        return HostController(activity, hostMain, safLauncher).also {
            activeWorkspaceHost = WeakReference(it)
        }
    }
}
