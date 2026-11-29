package com.spotiflac.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import io.flutter.embedding.android.FlutterFragment

/**
 * Translucent overlay activity hosting SpotiFLAC's cached FlutterEngine so the existing
 * download provider and quality bottom sheet opens directly over external apps without
 * surfacing AID's full workspace.
 */
class SpotiFLACFloatingSheetActivity : FragmentActivity() {

    private lateinit var delegate: MainActivity
    private lateinit var safLauncher: ActivityResultLauncher<Intent>
    private var containerId: Int = 0
    private var rootLayout: FrameLayout? = null
    private var webViewContainer: FrameLayout? = null
    private var verificationWebView: WebView? = null
    private var expectedAuthHost: String? = null
    private var currentCornerRadiusPx: Float = 0f
    private var webViewActive: Boolean = false
    private var grantDelivered: Boolean = false
    private var closing = false
    private var activeRequestId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        SpotiFLACBridge.suspendMainWorkspaceForOverlay()
        SpotiFLACBridge.registerOverlayActivity(this)

        delegate = SpotiFLACBridge.getOrCreateDelegate(this)
        safLauncher = delegate.registerSafTreeLauncher(this)
        delegate.bindUiHost(this, safLauncher)
        delegate.initializeEngine()

        val root = FrameLayout(this).apply {
            id = View.generateViewId()
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        rootLayout = root
        containerId = root.id
        setContentView(root)

        val fragment = supportFragmentManager.findFragmentByTag(OVERLAY_FRAGMENT_TAG)
        if (fragment == null) {
            supportFragmentManager.beginTransaction()
                .replace(containerId, delegate.createOverlayFragment(), OVERLAY_FRAGMENT_TAG)
                .commitNowAllowingStateLoss()
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    delegate.popFlutterRoute()
                }
            },
        )

        dispatchTrackIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(SpotiFLACBridge.EXTRA_RESUME_OVERLAY_ONLY, false)) {
            if (!closing && !isFinishing && !isDestroyed) {
                delegate.bindUiHost(this, safLauncher)
                delegate.intent = intent
            }
            return
        }
        val payload = extractPayload(intent) ?: return
        // If this singleTask instance is already finishing, queue a clean relaunch
        // once onDestroy finishes instead of dispatching into a dying Activity.
        if (closing || isFinishing || isDestroyed) {
            SpotiFLACBridge.queueOverlayRelaunch(payload)
            return
        }
        delegate.bindUiHost(this, safLauncher)
        delegate.intent = intent
        if (!delegate.isActiveDelegate()) {
            delegate.initializeEngine()
        }
        dispatchPayload(payload)
    }

    override fun onResume() {
        super.onResume()
        delegate.bindUiHost(this, safLauncher)
        delegate.setWorkspaceActive(true)
        verificationWebView?.onResume()
    }

    override fun onPause() {
        verificationWebView?.onPause()
        super.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        findOverlayFragment()?.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        findOverlayFragment()?.onActivityResult(requestCode, resultCode, data)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        findOverlayFragment()?.onUserLeaveHint()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        findOverlayFragment()?.onTrimMemory(level)
    }

    override fun onDestroy() {
        destroyVerificationWebViewImmediate()
        SpotiFLACBridge.unregisterOverlayActivity(this)
        val pendingRelaunch = SpotiFLACBridge.consumeOverlayRelaunch()
        if (!closing && pendingRelaunch == null) {
            SpotiFLACBridge.clearPendingOverlayDownloadRequest(activeRequestId)
            delegate.cancelOverlayDownloadSheet(activeRequestId)
        }
        delegate.unbindUiHost(this)
        SpotiFLACBridge.restoreWorkspaceBindingAfterOverlay()
        rootLayout = null
        super.onDestroy()
        if (pendingRelaunch != null) {
            SpotiFLACBridge.relaunchFloatingDownloadSheet(applicationContext, pendingRelaunch)
        }
    }

    internal fun currentRequestId(): String? = activeRequestId

    internal fun startVerificationWebView(
        url: String,
        leftPx: Int,
        topPx: Int,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
    ): Boolean {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = parsed.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false

        expectedAuthHost = host
        grantDelivered = false
        webViewActive = true

        val webView = ensureVerificationWebView()
        updateVerificationWebViewBounds(
            leftPx = leftPx,
            topPx = topPx,
            widthPx = widthPx,
            heightPx = heightPx,
            cornerRadiusPx = cornerRadiusPx,
            visible = true,
        )
        delegate.notifyVerificationWebViewState(
            state = "loading",
            progress = 10,
            url = url,
        )
        webView.loadUrl(url)
        return true
    }

    internal fun updateVerificationWebViewBounds(
        leftPx: Int,
        topPx: Int,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        visible: Boolean,
    ) {
        val root = rootLayout ?: return
        val container = webViewContainer ?: return

        var offsetX = 0
        var offsetY = 0
        val fragmentView = findOverlayFragment()?.view
        if (fragmentView != null && fragmentView.isAttachedToWindow && root.isAttachedToWindow) {
            val fragLoc = IntArray(2)
            val rootLoc = IntArray(2)
            fragmentView.getLocationInWindow(fragLoc)
            root.getLocationInWindow(rootLoc)
            offsetX = fragLoc[0] - rootLoc[0]
            offsetY = fragLoc[1] - rootLoc[1]
        }

        val clampedW = widthPx.coerceAtLeast(1)
        val clampedH = heightPx.coerceAtLeast(1)
        val lp = (container.layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(clampedW, clampedH)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.width = clampedW
        lp.height = clampedH
        lp.leftMargin = offsetX + leftPx
        lp.topMargin = offsetY + topPx
        container.layoutParams = lp

        if (currentCornerRadiusPx != cornerRadiusPx) {
            currentCornerRadiusPx = cornerRadiusPx
        }
        container.visibility = if (visible && webViewActive && widthPx > 1 && heightPx > 1) {
            View.VISIBLE
        } else {
            View.GONE
        }
        container.invalidateOutline()
    }

    internal fun reloadVerificationWebView() {
        val webView = verificationWebView ?: return
        grantDelivered = false
        delegate.notifyVerificationWebViewState(state = "loading", progress = 10)
        webView.reload()
    }

    internal fun stopVerificationWebView() {
        destroyVerificationWebViewImmediate()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureVerificationWebView(): WebView {
        verificationWebView?.let { existing ->
            return existing
        }
        val root = rootLayout
            ?: throw IllegalStateException("Overlay root layout unavailable")

        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, currentCornerRadiusPx)
                }
            }
            clipToOutline = true
            visibility = View.GONE
        }
        val webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                loadsImagesAutomatically = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            val bridge = MornyeGrantJsBridge()
            addJavascriptInterface(bridge, "MornyeGrant")
            addJavascriptInterface(bridge, "SpotiflacGrant")

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (!webViewActive) return
                    delegate.notifyVerificationWebViewState(
                        state = "progress",
                        progress = newProgress,
                        url = view?.url,
                    )
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return true
                    if (scheme == "spotiflac") {
                        if (isTrustedChallengeOrigin(view?.url)) {
                            deliverGrantPayload(uri.toString())
                        }
                        return true
                    }
                    if (scheme == "https") {
                        return false
                    }
                    // Block http:// cleartext or external app-hopping schemes inside verification.
                    return true
                }

                override fun onPageStarted(
                    view: WebView?,
                    url: String?,
                    favicon: android.graphics.Bitmap?,
                ) {
                    if (!webViewActive) return
                    delegate.notifyVerificationWebViewState(
                        state = "loading",
                        progress = 15,
                        url = url,
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!webViewActive) return
                    delegate.notifyVerificationWebViewState(
                        state = "ready",
                        progress = 100,
                        url = url,
                    )
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (!webViewActive || request?.isForMainFrame != true) return
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Verification page failed to load"
                    delegate.notifyVerificationWebViewState(
                        state = "error",
                        errorMessage = desc,
                        errorCode = error?.errorCode,
                        url = request.url?.toString(),
                    )
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?,
                ) {
                    if (!webViewActive || request?.isForMainFrame != true) return
                    val code = errorResponse?.statusCode ?: return
                    if (code < 400) return
                    delegate.notifyVerificationWebViewState(
                        state = "error",
                        errorMessage = "Verification server returned HTTP $code",
                        errorCode = code,
                        url = request.url?.toString(),
                    )
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?,
                ) {
                    handler?.cancel()
                    if (!webViewActive) return
                    delegate.notifyVerificationWebViewState(
                        state = "error",
                        errorMessage = "Secure TLS connection could not be verified",
                        errorCode = error?.primaryError,
                        url = error?.url,
                    )
                }
            }
        }

        container.addView(webView)
        root.addView(container)
        webViewContainer = container
        verificationWebView = webView
        return webView
    }

    private fun destroyVerificationWebViewImmediate() {
        webViewActive = false
        expectedAuthHost = null
        grantDelivered = false
        val webView = verificationWebView
        val container = webViewContainer
        verificationWebView = null
        webViewContainer = null
        if (webView != null) {
            try {
                webView.stopLoading()
                webView.removeJavascriptInterface("MornyeGrant")
                webView.removeJavascriptInterface("SpotiflacGrant")
                webView.webChromeClient = WebChromeClient()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.destroy()
            } catch (_: Exception) {}
        }
        if (container != null) {
            try {
                (container.parent as? ViewGroup)?.removeView(container)
            } catch (_: Exception) {}
        }
    }

    private fun isTrustedChallengeOrigin(urlString: String?): Boolean {
        val expectedHost = expectedAuthHost ?: return false
        val parsed = urlString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        val host = parsed.host?.lowercase() ?: return false
        return host == expectedHost
    }

    private fun deliverGrantPayload(rawPayload: String) {
        if (grantDelivered || !webViewActive) return
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return
        grantDelivered = true
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {}
        delegate.notifyVerificationGrant(trimmed)
    }

    private inner class MornyeGrantJsBridge {
        @JavascriptInterface
        fun postMessage(value: String?) {
            val payload = value?.trim().orEmpty()
            if (payload.isEmpty()) return
            runOnUiThread {
                if (isFinishing || isDestroyed || !webViewActive) return@runOnUiThread
                val currentUrl = verificationWebView?.url
                if (!isTrustedChallengeOrigin(currentUrl)) return@runOnUiThread
                deliverGrantPayload(payload)
            }
        }
    }

    internal fun finishOverlayFromFlutter() {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            closing = true
            finish()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    private fun dispatchTrackIntent(intent: Intent?) {
        val payload = extractPayload(intent) ?: run {
            finishOverlayFromFlutter()
            return
        }
        dispatchPayload(payload)
    }

    private fun dispatchPayload(payload: Map<String, Any?>) {
        activeRequestId = payload["requestId"] as? String
        SpotiFLACBridge.setPendingOverlayDownloadRequest(payload)
        delegate.showOverlayDownloadSheet(payload)
    }

    private fun findOverlayFragment(): FlutterFragment? {
        val existing: Fragment? = supportFragmentManager.findFragmentByTag(OVERLAY_FRAGMENT_TAG)
        return existing as? FlutterFragment
    }

    private fun extractPayload(intent: Intent?): Map<String, Any?>? {
        if (intent == null) return null
        val title = intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_TITLE)?.trim().orEmpty()
        val artist = intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_ARTIST)?.trim().orEmpty()
        if (title.isEmpty() && artist.isEmpty()) return null
        val requestId = intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_REQUEST_ID)
            ?: System.nanoTime().toString()
        val durationMs = if (intent.hasExtra(SpotiFLACBridge.EXTRA_OVERLAY_DURATION_MS)) {
            intent.getLongExtra(SpotiFLACBridge.EXTRA_OVERLAY_DURATION_MS, 0L).takeIf { it > 0L }
        } else {
            null
        }
        return hashMapOf<String, Any?>(
            "requestId" to requestId,
            "title" to title,
            "artist" to artist,
            "album" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_ALBUM),
            "isrc" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_ISRC),
            "durationMs" to durationMs,
            "artworkUrl" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_ARTWORK_URL),
            "spotifyUrl" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_SPOTIFY_URL),
            "tidalUrl" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_TIDAL_URL),
            "deezerUrl" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_DEEZER_URL),
            "appleMusicUrl" to intent.getStringExtra(SpotiFLACBridge.EXTRA_OVERLAY_APPLE_MUSIC_URL),
        )
    }

    companion object {
        private const val OVERLAY_FRAGMENT_TAG = "spotiflac_overlay_sheet_fragment"
    }
}
