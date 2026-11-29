package com.spotiflac.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import com.ryanheise.audioservice.AudioServicePlugin
import io.flutter.embedding.android.FlutterFragment
import io.flutter.embedding.android.RenderMode
import io.flutter.embedding.android.TransparencyMode
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterShellArgs
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.lang.ref.WeakReference
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Isolated adapter matching SpotiFLAC's upstream `MainActivity` host contract so all upstream
 * extension files (`MainActivitySafCalls`, `MainActivityServiceCalls`, etc.) compile untouched
 * while running inside AID's `FragmentActivity`.
 */
class MainActivity(
    appContext: Context,
) : ContextWrapper(appContext.applicationContext ?: appContext) {

    private val CHANNEL = "com.spotiflac.app/backend"
    private val OVERLAY_CHANNEL = "com.spotiflac.app/overlay_download"
    private val LARGE_JSON_RESULT_FILE_KEY = "__json_file"
    private val LARGE_JSON_RESULT_FILE_THRESHOLD_BYTES = 256 * 1024

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal var backendChannel: MethodChannel? = null
    internal var audioOutputChannel: MethodChannel? = null
    internal var concertCalendarChannel: MethodChannel? = null
    internal var overlayChannel: MethodChannel? = null
    internal val coreBackend: CoreBackend by lazy { createCoreBackend(applicationContext) }

    private val nativeBackendMethods = setOf(
        "setScreenAwake",
        "getBackendImplementations",
        "ensureInstallMarker",
        "prepareRuntimeState",
        "downloadByStrategy",
        "runPostProcessingV2",
        "readAudioMetadata",
        "readFileMetadata",
        "checkHiResAuthenticity",
        "editFileMetadata",
        "reEnrichFile",
        "setLibraryCoverCacheDir",
        "scanLibraryFolderToNDJSONFile",
        "scanLibraryFolderIncremental",
        "scanSafTreeToNDJSONFile",
        "scanSafTreeIncremental",
        "getLibraryScanProgress",
        "getLibraryScanExitInfo",
        "getPendingAppCrash",
        "getLatestAppCrash",
        "markAppCrashShown",
        "dismissAppCrash",
        "recordAppRuntimeError",
        "cancelLibraryScan",
        "pauseLibraryScan",
        "resumeLibraryScan",
        "parseCueSheet",
        "pickSafTree",
        "readSetupFolderSelection",
        "acknowledgeSetupFolderSelection",
        "processPendingExtensionCallbacks",
        "safExists",
        "safExistsBatch",
        "isSafTreeAccessible",
        "probeSafTreeReadAccess",
        "safDelete",
        "safStat",
        "resolveSafFile",
        "inspectSafFiles",
        "safCopyToTemp",
        "safOpenPlaybackLease",
        "safClosePlaybackLease",
        "openContentUri",
        "shareContentUri",
        "getSafFileModTimes",
        "safCreateFromPath",
        "safCreateIfAbsentFromPath",
        "safCreateUniqueFromPath",
        "safCreateCollisionAwareFromPath",
        "writeTempToSaf",
        "writeSafSidecarLrc",
        "downloadCoverToFile",
        "extractCoverToFile",
        "rewriteSplitArtistTags",
        "writeM4AFreeformTags",
        "ensureAC4Config",
        "writeAC4Metadata",
        "releaseMemory",
        "releaseMemoryUnderPressure",
        "startDownloadService",
        "stopDownloadService",
        "updateDownloadServiceProgress",
        "isDownloadServiceRunning",
        "startBackgroundWork",
        "updateBackgroundWork",
        "stopBackgroundWork",
        "startNativeDownloadWorker",
        "appendNativeDownloadWorkerRequests",
        "finishNativeDownloadWorkerPreparation",
        "acknowledgeNativeDownloadWorkerItems",
        "pauseNativeDownloadWorker",
        "resumeNativeDownloadWorker",
        "cancelNativeDownloadWorker",
        "getNativeDownloadWorkerSnapshot",
        "consumeVerificationNotification",
        "showVerificationNotification",
        "cancelVerificationNotification",
        "getCompetingCallbackHandlers",
        "exitApp",
    )

    private var libraryStorageReceiver: BroadcastReceiver? = null
    internal val pendingSessionGrantEvents = mutableListOf<Map<String, Any>>()
    internal var pendingVerificationNotification: String? = null
    internal val setupFolderPickerStore by lazy {
        SetupFolderPickerStore(getSharedPreferences("setup_folder_picker", Context.MODE_PRIVATE))
    }
    internal val safScanLock = Any()
    internal var safScanProgress = SafScanProgress()
    internal var downloadProgressStreamJob: Job? = null
    internal var downloadProgressConnection: AtomicReference<CoreDownloadProgress?>? = null
    internal var downloadProgressEventSink: EventChannel.EventSink? = null
    internal var lastDownloadProgressPayload: String? = null
    internal var lastDownloadProgressSeq = 0L
    internal var libraryScanProgressStreamJob: Job? = null
    internal var libraryScanProgressEventSink: EventChannel.EventSink? = null
    internal var lastLibraryScanProgressPayload: String? = null
    internal var flutterBackCallback: OnBackPressedCallback? = null
    internal val playbackLeaseLock = Any()
    internal val playbackLeases = LinkedHashMap<String, ParcelFileDescriptor>()
    @Volatile internal var safScanCancel = false
    @Volatile internal var safScanPaused = false
    @Volatile internal var safScanActive = false

    private var isWorkspaceActive: Boolean = false
    private var configuredEngine: FlutterEngine? = null
    private var boundActivityRef: WeakReference<FragmentActivity>? = null
    private var boundSafTreeLauncher: ActivityResultLauncher<Intent>? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var cachedIntent: Intent = Intent()

    internal val hostActivity: FragmentActivity
        get() = boundActivityRef?.get()
            ?: throw IllegalStateException("No foreground host activity currently attached")

    internal val safTreeLauncher: ActivityResultLauncher<Intent>
        get() = boundSafTreeLauncher
            ?: throw IllegalStateException("No foreground activity launcher available for folder picker")

    internal val window: Window
        get() = hostActivity.window

    internal val windowOrNull: Window?
        get() = boundActivityRef?.get()?.window

    internal var intent: Intent
        get() = boundActivityRef?.get()?.intent ?: cachedIntent
        set(value) {
            cachedIntent = value
            boundActivityRef?.get()?.intent = value
        }

    internal val isFinishing: Boolean
        get() = boundActivityRef?.get()?.isFinishing ?: false

    internal fun registerSafTreeLauncher(activity: FragmentActivity): ActivityResultLauncher<Intent> {
        return activity.activityResultRegistry.register(
            "spotiflac_saf_tree",
            activity,
            ActivityResultContracts.StartActivityForResult(),
        ) { activityResult ->
            handleSafTreeResult(activityResult)
        }
    }

    internal fun bindUiHost(
        activity: FragmentActivity,
        safLauncher: ActivityResultLauncher<Intent>,
    ) {
        boundActivityRef = WeakReference(activity)
        boundSafTreeLauncher = safLauncher
    }

    internal fun unbindUiHost(activity: FragmentActivity) {
        if (boundActivityRef?.get() === activity) {
            boundActivityRef = null
            boundSafTreeLauncher = null
            closeAllSafPlaybackLeases()
        }
    }

    override fun startActivity(intent: Intent?) {
        val activity = boundActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity != null) {
            activity.startActivity(intent)
        } else if (intent != null) {
            val launchIntent = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            super.startActivity(launchIntent)
        }
    }

    internal fun runOnUiThread(action: Runnable) {
        val activity = boundActivityRef?.get()
        if (activity != null && !activity.isDestroyed) {
            activity.runOnUiThread(action)
        } else {
            mainHandler.post(action)
        }
    }

    internal fun finishAndRemoveTask() {
        boundActivityRef?.get()?.finishAndRemoveTask()
    }

    data class SafScanProgress(
        var totalFiles: Int = 0,
        var scannedFiles: Int = 0,
        var currentFile: String = "",
        var errorCount: Int = 0,
        var progressPct: Double = 0.0,
        var isComplete: Boolean = false,
        var failures: List<Pair<String, String>> = emptyList(),
    )

    companion object {
        internal val extensionAuthCallbacks = ExtensionAuthCallbacks()
        internal var pendingSafTreeResult: MethodChannel.Result? = null
        @Volatile
        internal var activeDelegate: WeakReference<MainActivity>? = null
    }

    internal fun isActiveDelegate(): Boolean = activeDelegate?.get() === this

    class OverlayFlutterFragment : FlutterFragment() {
        override fun getFlutterShellArgs(): FlutterShellArgs {
            val args = super.getFlutterShellArgs()
            for (argument in flutterRendererShellArgs()) {
                args.add(argument)
            }
            return args
        }
    }

    class ImpellerAwareFlutterFragment : FlutterFragment() {
        override fun getFlutterShellArgs(): FlutterShellArgs {
            val args = super.getFlutterShellArgs()
            for (argument in flutterRendererShellArgs()) {
                args.add(argument)
            }
            return args
        }

        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View? {
            val flutterView = super.onCreateView(inflater, container, savedInstanceState) ?: return null
            // Consume only top status-bar / display-cutout insets at the host container level so
            // SpotiFLAC renders flush beneath AID's persistent workspace switcher bar while keeping
            // navigation-bar and IME bottom insets intact.
            val wrapper = object : FrameLayout(requireContext()) {
                override fun dispatchApplyWindowInsets(
                    insets: android.view.WindowInsets,
                ): android.view.WindowInsets {
                    val compat = WindowInsetsCompat.toWindowInsetsCompat(insets, this)
                    val cutout = compat.getInsets(WindowInsetsCompat.Type.displayCutout())
                    val stripped = WindowInsetsCompat.Builder(compat)
                        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.NONE)
                        .setInsets(
                            WindowInsetsCompat.Type.displayCutout(),
                            Insets.of(cutout.left, 0, cutout.right, cutout.bottom),
                        )
                        .build()
                        .toWindowInsets() ?: insets
                    return super.dispatchApplyWindowInsets(stripped)
                }
            }
            wrapper.addView(
                flutterView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            return wrapper
        }
    }

    internal fun createFragment(): ImpellerAwareFlutterFragment {
        val cachedEngineId = AudioServicePlugin.getFlutterEngineId()
        return FlutterFragment.CachedEngineFragmentBuilder(
            ImpellerAwareFlutterFragment::class.java,
            cachedEngineId,
        )
            .renderMode(RenderMode.texture)
            .transparencyMode(TransparencyMode.opaque)
            .handleDeeplinking(false)
            .shouldAttachEngineToActivity(true)
            .destroyEngineWithFragment(false)
            .shouldAutomaticallyHandleOnBackPressed(false)
            .build()
    }

    internal fun createOverlayFragment(): OverlayFlutterFragment {
        val cachedEngineId = AudioServicePlugin.getFlutterEngineId()
        return FlutterFragment.CachedEngineFragmentBuilder(
            OverlayFlutterFragment::class.java,
            cachedEngineId,
        )
            .renderMode(RenderMode.texture)
            .transparencyMode(TransparencyMode.transparent)
            .handleDeeplinking(false)
            .shouldAttachEngineToActivity(true)
            .destroyEngineWithFragment(false)
            .shouldAutomaticallyHandleOnBackPressed(false)
            .build()
    }

    internal fun initializeEngine(): FlutterEngine {
        val hostContext: Context = boundActivityRef?.get() ?: applicationContext
        val engine = AudioServicePlugin.getFlutterEngine(hostContext)
        if (configuredEngine !== engine || !isActiveDelegate()) {
            configureFlutterEngine(engine)
            configuredEngine = engine
        }
        return engine
    }

    internal fun showOverlayDownloadSheet(payload: Map<String, Any?>) {
        overlayChannel?.invokeMethod("showOverlayDownloadSheet", payload)
    }

    internal fun cancelOverlayDownloadSheet(requestId: String? = null) {
        val args = requestId?.let { mapOf("requestId" to it) }
        overlayChannel?.invokeMethod("cancelOverlayDownloadSheet", args)
    }

    internal fun notifyVerificationGrant(payload: String) {
        runOnUiThread {
            overlayChannel?.invokeMethod(
                "onVerificationGrantReceived",
                mapOf("payload" to payload),
            )
        }
    }

    internal fun notifyVerificationWebViewState(
        state: String,
        progress: Int? = null,
        errorMessage: String? = null,
        errorCode: Int? = null,
        url: String? = null,
    ) {
        val args = HashMap<String, Any?>(5).apply {
            put("state", state)
            if (progress != null) put("progress", progress)
            if (errorMessage != null) put("errorMessage", errorMessage)
            if (errorCode != null) put("errorCode", errorCode)
            if (url != null) put("url", url)
        }
        runOnUiThread {
            overlayChannel?.invokeMethod("onVerificationWebViewState", args)
        }
    }

    private fun handleShowVerificationNotification(
        call: io.flutter.plugin.common.MethodCall,
        result: MethodChannel.Result,
    ) {
        val extensionId = call.argument<String>("extensionId")?.trim().orEmpty()
        val itemId = call.argument<String>("itemId")?.trim().orEmpty()
        val title = call.argument<String>("title")?.trim().takeUnless { it.isNullOrEmpty() }
            ?: "Verification required"
        val body = call.argument<String>("body")?.trim().takeUnless { it.isNullOrEmpty() }
            ?: "Tap to complete verification and resume downloads"

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "download_alerts_v1",
                "Download Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Important download status and actions that need attention"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            4,
            VerificationNotificationIntent.create(this, extensionId, itemId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, "download_alerts_v1")
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ERROR)

        try {
            manager.notify(4, builder.build())
            result.success(true)
        } catch (e: SecurityException) {
            android.util.Log.w("SpotiFLAC", "Verification alert permission denied: ${e.message}")
            result.success(false)
        }
    }

    private fun handleCancelVerificationNotification(result: MethodChannel.Result) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.cancel(4)
        } catch (_: Exception) {}
        result.success(null)
    }

    internal fun setWorkspaceActive(active: Boolean) {
        isWorkspaceActive = active
        configuredEngine?.lifecycleChannel?.let { channel ->
            if (active) {
                channel.appIsResumed()
            } else {
                channel.appIsPaused()
            }
        }
    }

    internal fun popFlutterRoute() {
        configuredEngine?.navigationChannel?.popRoute()
    }

    internal fun handleIncomingIntent(intent: Intent?) {
        handleVerificationNotificationIntent(intent)
        handleExtensionOAuthIntent(intent)
        PlayerWidgetBridge.handleIntent(intent)
    }

    private fun parseJsonValue(value: Any?): Any? {
        return when (value) {
            null, JSONObject.NULL -> null
            is JSONObject -> {
                val map = LinkedHashMap<String, Any?>()
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    map[key] = parseJsonValue(value.opt(key))
                }
                map
            }
            is JSONArray -> {
                val list = ArrayList<Any?>()
                for (i in 0 until value.length()) {
                    list.add(parseJsonValue(value.opt(i)))
                }
                list
            }
            is Number, is Boolean, is String -> value
            else -> value.toString()
        }
    }

    internal fun parseJsonPayload(payload: String): Any {
        return try {
            parseJsonValue(JSONTokener(payload).nextValue()) ?: payload
        } catch (_: Exception) {
            payload
        }
    }

    internal fun bridgeJsonResult(payload: String): Any {
        val definitelySmall = payload.length * 3 < LARGE_JSON_RESULT_FILE_THRESHOLD_BYTES
        val definitelyLarge = payload.length >= LARGE_JSON_RESULT_FILE_THRESHOLD_BYTES
        if (definitelySmall ||
            (!definitelyLarge &&
                payload.toByteArray(Charsets.UTF_8).size < LARGE_JSON_RESULT_FILE_THRESHOLD_BYTES)
        ) {
            return payload
        }

        return try {
            val file = File(cacheDir, "bridge_json_${System.nanoTime()}.json")
            file.writeText(payload, Charsets.UTF_8)
            mapOf(LARGE_JSON_RESULT_FILE_KEY to file.absolutePath)
        } catch (e: Exception) {
            android.util.Log.w(
                "SpotiFLAC",
                "Failed to spill large bridge JSON result to file: ${e.message}",
            )
            payload
        }
    }

    internal inner class SpillJsonWriter {
        val file = File(cacheDir, "bridge_json_${System.nanoTime()}.json")
        private val writer = file.bufferedWriter(Charsets.UTF_8)

        fun raw(fragment: String) = writer.write(fragment)

        fun result(): Any {
            writer.close()
            if (file.length() < LARGE_JSON_RESULT_FILE_THRESHOLD_BYTES) {
                val payload = file.readText(Charsets.UTF_8)
                file.delete()
                return payload
            }
            return mapOf(LARGE_JSON_RESULT_FILE_KEY to file.absolutePath)
        }

        fun abandon() {
            try { writer.close() } catch (_: Exception) {}
            try { file.delete() } catch (_: Exception) {}
        }
    }

    private fun sweepStaleCacheFiles() {
        scope.launch(Dispatchers.IO) {
            try {
                val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
                cacheDir.listFiles()?.forEach { file ->
                    val stale = file.isFile &&
                        file.lastModified() < cutoff &&
                        (file.name.startsWith("bridge_json_") ||
                            file.name.startsWith("saf_") ||
                            file.name.startsWith("native_saf_") ||
                            file.name.startsWith("ms_"))
                    if (stale) file.delete()
                }
            } catch (_: Exception) {}
        }
    }

    internal fun reportLibraryScanError(path: String, operation: String, message: String) {
        android.util.Log.e("SpotiFLAC", "Library scan: $operation [$path]: $message")
        recordSafScanFailure(path, message)
        val payload = mapOf(
            "path" to path,
            "operation" to operation,
            "message" to message,
        )
        runOnUiThread {
            backendChannel?.invokeMethod("libraryScanError", payload)
        }
    }

    internal fun destroy() {
        if (isFinishing) {
            val pending = pendingSafTreeResult
            pendingSafTreeResult = null
            pending?.success(null)
        }
        val ownsActiveChannels = activeDelegate?.get() === this
        if (ownsActiveChannels) {
            concertCalendarChannel?.setMethodCallHandler(null)
            audioOutputChannel?.setMethodCallHandler(null)
            backendChannel?.setMethodCallHandler(null)
            overlayChannel?.setMethodCallHandler(null)
            stopDownloadProgressStream()
            stopLibraryScanProgressStream()
            activeDelegate = null
        }
        concertCalendarChannel = null
        audioOutputChannel = null
        backendChannel = null
        overlayChannel = null
        flutterBackCallback?.remove()
        flutterBackCallback = null
        libraryStorageReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {}
        }
        libraryStorageReceiver = null
        closeAllSafPlaybackLeases()
        configuredEngine = null
    }

    private fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        activeDelegate = WeakReference(this)
        PlayerWidgetBridge.attach(this, flutterEngine)
        val selectedBackend = coreBackend
        sweepStaleCacheFiles()

        if (flutterBackCallback == null) {
            flutterBackCallback = object : OnBackPressedCallback(isWorkspaceActive) {
                override fun handleOnBackPressed() {
                    flutterEngine.navigationChannel.popRoute()
                }
            }
        }

        val messenger = flutterEngine.dartExecutor.binaryMessenger
        if (!flutterEngine.plugins.has(LocalNetworkPlugin::class.java)) {
            flutterEngine.plugins.add(LocalNetworkPlugin())
        }
        if (!flutterEngine.plugins.has(UsbBitPerfectPlugin::class.java)) {
            flutterEngine.plugins.add(UsbBitPerfectPlugin())
        }
        if (!flutterEngine.plugins.has(MusicHapticsPlugin::class.java)) {
            flutterEngine.plugins.add(MusicHapticsPlugin())
        }
        registerConcertCalendarChannel(messenger)
        registerAudioOutputChannel(messenger)
        registerProgressStreams(messenger)

        val overlayMethodChannel = MethodChannel(messenger, OVERLAY_CHANNEL)
        overlayChannel = overlayMethodChannel
        overlayMethodChannel.setMethodCallHandler { call, result ->
            when (call.method) {
                "consumePendingOverlayDownloadRequest" -> {
                    result.success(SpotiFLACBridge.consumePendingOverlayDownloadRequest())
                }
                "closeOverlayDownloadSheet" -> {
                    val requestId = call.argument<String>("requestId")
                    SpotiFLACBridge.closeActiveOverlaySheet(requestId)
                    result.success(null)
                }
                "startVerificationWebView" -> {
                    val sheet = SpotiFLACBridge.activeOverlayActivity()
                    val url = call.argument<String>("url")?.trim().orEmpty()
                    val left = call.argument<Number>("left")?.toInt() ?: 0
                    val top = call.argument<Number>("top")?.toInt() ?: 0
                    val width = call.argument<Number>("width")?.toInt() ?: 0
                    val height = call.argument<Number>("height")?.toInt() ?: 0
                    val cornerRadiusPx = call.argument<Number>("cornerRadiusPx")?.toFloat() ?: 0f
                    if (sheet == null || url.isEmpty()) {
                        result.success(false)
                    } else {
                        result.success(
                            sheet.startVerificationWebView(
                                url = url,
                                leftPx = left,
                                topPx = top,
                                widthPx = width,
                                heightPx = height,
                                cornerRadiusPx = cornerRadiusPx,
                            ),
                        )
                    }
                }
                "updateVerificationWebViewBounds" -> {
                    val sheet = SpotiFLACBridge.activeOverlayActivity()
                    if (sheet != null) {
                        val left = call.argument<Number>("left")?.toInt() ?: 0
                        val top = call.argument<Number>("top")?.toInt() ?: 0
                        val width = call.argument<Number>("width")?.toInt() ?: 0
                        val height = call.argument<Number>("height")?.toInt() ?: 0
                        val cornerRadiusPx = call.argument<Number>("cornerRadiusPx")?.toFloat() ?: 0f
                        val visible = call.argument<Boolean>("visible") ?: true
                        sheet.updateVerificationWebViewBounds(
                            leftPx = left,
                            topPx = top,
                            widthPx = width,
                            heightPx = height,
                            cornerRadiusPx = cornerRadiusPx,
                            visible = visible,
                        )
                    }
                    result.success(null)
                }
                "reloadVerificationWebView" -> {
                    SpotiFLACBridge.activeOverlayActivity()?.reloadVerificationWebView()
                    result.success(null)
                }
                "stopVerificationWebView" -> {
                    SpotiFLACBridge.activeOverlayActivity()?.stopVerificationWebView()
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }

        val channel = MethodChannel(messenger, CHANNEL)
        backendChannel = channel
        registerLibraryStorageReceiver()
        if (pendingSessionGrantEvents.isNotEmpty()) {
            val events = pendingSessionGrantEvents.toList()
            pendingSessionGrantEvents.clear()
            for (event in events) {
                channel.invokeMethod("extensionSessionGrantCompleted", event)
            }
        }

        channel.setMethodCallHandler { call, result ->
            scope.launch {
                try {
                    if (call.method !in nativeBackendMethods && dispatchBackendApplication(call, result)) {
                        return@launch
                    }
                    when (call.method) {
                        "processPendingExtensionCallbacks" -> {
                            processPendingExtensionCallbacks()
                            result.success(null)
                        }
                        "setScreenAwake" -> {
                            if (windowOrNull == null) {
                                result.success(null)
                            } else {
                                handleSetScreenAwake(call, result)
                            }
                        }
                        "consumeVerificationNotification" -> handleConsumeVerificationNotification(call, result)
                        "showVerificationNotification" -> handleShowVerificationNotification(call, result)
                        "cancelVerificationNotification" -> handleCancelVerificationNotification(result)
                        "getCompetingCallbackHandlers" -> {
                            result.success(SpotiFLACBridge.getCompetingCallbackHandlers(this@MainActivity))
                        }
                        "ensureInstallMarker" -> handleEnsureInstallMarker(call, result)
                        "prepareRuntimeState" -> handlePrepareRuntimeState(call, result, selectedBackend)
                        "exitApp" -> handleExitApp(call, result)
                        "downloadByStrategy" -> handleDownloadByStrategy(call, result)
                        "getBackendImplementations" -> handleGetBackendImplementations(call, result)
                        "pickSafTree" -> launchSafTreePicker(call, result)
                        "readSetupFolderSelection" -> result.success(setupFolderPickerStore.read())
                        "acknowledgeSetupFolderSelection" -> {
                            setupFolderPickerStore.acknowledge(call.argument<String>("payload") ?: "")
                            result.success(null)
                        }
                        "safExists" -> handleSafExists(call, result)
                        "safExistsBatch" -> handleSafExistsBatch(call, result)
                        "probeSafTreeReadAccess" -> handleProbeSafTreeReadAccess(call, result)
                        "isSafTreeAccessible" -> handleIsSafTreeAccessible(call, result)
                        "safDelete" -> handleSafDelete(call, result)
                        "safStat" -> handleSafStat(call, result)
                        "resolveSafFile" -> handleResolveSafFile(call, result)
                        "inspectSafFiles" -> handleInspectSafFiles(call, result)
                        "safCopyToTemp" -> handleSafCopyToTemp(call, result)
                        "safOpenPlaybackLease" -> handleSafOpenPlaybackLease(call, result)
                        "safClosePlaybackLease" -> handleSafClosePlaybackLease(call, result)
                        "safCreateFromPath" -> handleSafCreateFromPath(call, result)
                        "safCreateIfAbsentFromPath" -> handleSafCreateIfAbsentFromPath(call, result)
                        "safCreateUniqueFromPath" -> handleSafCreateUniqueFromPath(call, result)
                        "safCreateCollisionAwareFromPath" -> handleSafCreateCollisionAwareFromPath(call, result)
                        "openContentUri" -> handleOpenContentUri(call, result)
                        "shareContentUri" -> handleShareContentUri(call, result)
                        "rewriteSplitArtistTags" -> handleRewriteSplitArtistTags(call, result)
                        "readFileMetadata" -> handleReadFileMetadata(call, result)
                        "checkHiResAuthenticity" -> handleCheckHiResAuthenticity(call, result)
                        "editFileMetadata" -> handleEditFileMetadata(call, result)
                        "writeM4AFreeformTags" -> handleWriteM4AFreeformTags(call, result)
                        "ensureAC4Config" -> handleEnsureAC4Config(call, result)
                        "writeAC4Metadata" -> handleWriteAC4Metadata(call, result)
                        "writeTempToSaf" -> handleWriteTempToSaf(call, result)
                        "writeSafSidecarLrc" -> handleWriteSafSidecarLrc(call, result)
                        "downloadCoverToFile" -> handleDownloadCoverToFile(call, result)
                        "extractCoverToFile" -> handleExtractCoverToFile(call, result)
                        "reEnrichFile" -> handleReEnrichFile(call, result)
                        "startDownloadService" -> handleStartDownloadService(call, result)
                        "stopDownloadService" -> {
                            DownloadService.stop(this@MainActivity)
                            result.success(null)
                        }
                        "updateDownloadServiceProgress" -> handleUpdateDownloadServiceProgress(call, result)
                        "isDownloadServiceRunning" -> result.success(DownloadService.isServiceRunning())
                        "startBackgroundWork" -> handleStartBackgroundWork(call, result)
                        "updateBackgroundWork" -> handleUpdateBackgroundWork(call, result)
                        "stopBackgroundWork" -> {
                            BackgroundWorkService.stop(call.argument<String>("kind") ?: "")
                            result.success(null)
                        }
                        "startNativeDownloadWorker" -> handleStartNativeDownloadWorker(call, result)
                        "appendNativeDownloadWorkerRequests" -> handleAppendNativeDownloadWorkerRequests(call, result)
                        "finishNativeDownloadWorkerPreparation" -> handleFinishNativeDownloadWorkerPreparation(call, result)
                        "acknowledgeNativeDownloadWorkerItems" -> handleAcknowledgeNativeDownloadWorkerItems(call, result)
                        "pauseNativeDownloadWorker" -> {
                            DownloadService.pauseNativeQueue(this@MainActivity)
                            result.success(null)
                        }
                        "resumeNativeDownloadWorker" -> {
                            DownloadService.resumeNativeQueue(this@MainActivity)
                            result.success(null)
                        }
                        "cancelNativeDownloadWorker" -> {
                            DownloadService.cancelNativeQueue(this@MainActivity)
                            result.success(null)
                        }
                        "getNativeDownloadWorkerSnapshot" -> handleGetNativeDownloadWorkerSnapshot(call, result)
                        "releaseMemory" -> handleReleaseMemory(call, result)
                        "releaseMemoryUnderPressure" -> handleReleaseMemoryUnderPressure(call, result)
                        "runPostProcessingV2" -> handleRunPostProcessingV2(call, result)
                        "setLibraryCoverCacheDir" -> handleSetLibraryCoverCacheDir(call, result)
                        "scanLibraryFolderToNDJSONFile" -> handleScanLibraryFolderToNDJSONFile(call, result)
                        "scanLibraryFolderIncremental" -> handleScanLibraryFolderIncremental(call, result)
                        "scanSafTreeToNDJSONFile" -> handleScanSafTreeToNDJSONFile(call, result)
                        "scanSafTreeIncremental" -> handleScanSafTreeIncremental(call, result)
                        "getSafFileModTimes" -> handleGetSafFileModTimes(call, result)
                        "getLibraryScanProgress" -> handleGetLibraryScanProgress(call, result)
                        "getLibraryScanExitInfo" -> handleGetLibraryScanExitInfo(call, result)
                        "getPendingAppCrash" -> result.success(kotlinx.coroutines.withContext(Dispatchers.IO) { AppCrashReporter.pendingReport() })
                        "getLatestAppCrash" -> result.success(kotlinx.coroutines.withContext(Dispatchers.IO) { AppCrashReporter.pendingReport(noticeOnly = false) })
                        "markAppCrashShown" -> {
                            val id = call.argument<String>("id") ?: ""
                            kotlinx.coroutines.withContext(Dispatchers.IO) { AppCrashReporter.markReportShown(id) }
                            result.success(null)
                        }
                        "dismissAppCrash" -> {
                            val id = call.argument<String>("id") ?: ""
                            kotlinx.coroutines.withContext(Dispatchers.IO) { AppCrashReporter.dismissReport(id) }
                            result.success(null)
                        }
                        "recordAppRuntimeError" -> {
                            val error = call.argument<String>("error") ?: ""
                            val stack = call.argument<String>("stack") ?: ""
                            val logs = call.argument<String>("logs") ?: ""
                            kotlinx.coroutines.withContext(Dispatchers.IO) { AppCrashReporter.recordRuntimeError(error, stack, logs) }
                            result.success(null)
                        }
                        "cancelLibraryScan" -> handleCancelLibraryScan(call, result)
                        "pauseLibraryScan" -> handlePauseLibraryScan(call, result)
                        "resumeLibraryScan" -> handleResumeLibraryScan(call, result)
                        "readAudioMetadata" -> handleReadAudioMetadata(call, result)
                        "parseCueSheet" -> handleParseCueSheet(call, result)
                        else -> result.notImplemented()
                    }
                } catch (e: Exception) {
                    result.error(
                        ForegroundServiceStartPolicy.errorCode(e),
                        e.message,
                        null,
                    )
                }
            }
        }
    }

    private fun registerLibraryStorageReceiver() {
        if (libraryStorageReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                backendChannel?.invokeMethod(
                    "libraryStorageChanged",
                    mapOf("action" to (intent?.action ?: "")),
                )
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        libraryStorageReceiver = receiver
    }
}
