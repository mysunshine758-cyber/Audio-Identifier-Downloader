package com.mrsep.musicrecognizer.presentation

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mrsep.musicrecognizer.core.strings.R as StringsR
import com.mrsep.musicrecognizer.core.ui.R as UiR
import com.mrsep.musicrecognizer.feature.recognition.service.OneTimeRecognitionTileService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

internal class AidSetupState(private val context: Context) {
    private val setup = context.getSharedPreferences("aid_unified_setup", Context.MODE_PRIVATE)
    private val flutter = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
    private val settingsKey = "flutter.app_settings"

    init {
        // Safely migrate interrupted 3-step onboarding state (0,1,2) into 2 steps (0,1).
        if (!setup.contains("step_v2")) {
            val legacyStep = setup.getInt("step", 0)
            val migratedStep = if (legacyStep >= 2) 1 else 0
            setup.edit()
                .putInt("step", migratedStep)
                .putBoolean("step_v2", true)
                .apply()
        }
    }

    val required: Boolean
        get() {
            if (setup.getBoolean("complete", false)) return false
            if (setup.getBoolean("started", false)) return true
            val existingInstall = File(context.noBackupFilesDir, "installation_state_v1").exists()
            return (!existingInstall && !flutter.contains(settingsKey)).also {
                if (it) setup.edit().putBoolean("started", true).apply()
            }
        }

    var tileAdded: Boolean
        get() = setup.getBoolean("tile_added", false)
        set(value) { setup.edit().putBoolean("tile_added", value).apply() }

    var step: Int
        get() = setup.getInt("step", 0).coerceIn(0, 1)
        set(value) { setup.edit().putInt("step", value.coerceIn(0, 1)).apply() }

    // Fresh installs default persistent floating bubble to OFF while keeping manual choice across steps.
    var bubbleEnabled: Boolean
        get() = setup.getBoolean("bubble", false)
        set(value) { setup.edit().putBoolean("bubble", value).apply() }

    fun requested(permission: String) = setup.getBoolean(permission, false)

    fun recordRequest(permission: String) {
        setup.edit().putBoolean(permission, true).apply()
    }

    val selectedFolder: Uri?
        get() = setup.getString("folder", null)?.let(Uri::parse)?.takeIf { uri ->
            context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
        }

    fun selectFolder(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        setup.edit().putString("folder", uri.toString()).apply()
    }

    fun folderName(uri: Uri): String =
        runCatching { DocumentsContract.getTreeDocumentId(uri).substringAfter(':') }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: uri.toString()

    fun complete() {
        skipLegacySpotiFlacSetup(createIfMissing = true)
        check(setup.edit().putBoolean("complete", true).commit())
    }

    // Write the existing SpotiFLAC settings schema before its Flutter engine reads it.
    fun skipLegacySpotiFlacSetup(createIfMissing: Boolean = false) {
        val old = flutter.getString(settingsKey, null)
        val settings = if (old == null) JSONObject() else
            runCatching { JSONObject(old) }.getOrElse { return }
        if (settings.optBoolean("isFirstLaunch", true) ||
            !settings.optBoolean("hasCompletedTutorial")
        ) {
            settings.put("isFirstLaunch", false).put("hasCompletedTutorial", true)
            if (createIfMissing || old == null) {
                val uri = selectedFolder
                val fallback = File(context.filesDir, "SpotiFLAC")
                if (uri == null) check(fallback.isDirectory || fallback.mkdirs())
                settings.put("storageMode", if (uri == null) "app" else "saf")
                    .put("downloadTreeUri", uri?.toString().orEmpty())
                    .put("downloadDirectory", uri?.let(::folderName) ?: fallback.absolutePath)
            }
            // Native setup establishes local state for this installation before Flutter starts.
            if (old == null) {
                val marker = File(context.noBackupFilesDir, "installation_state_v1")
                if (!marker.exists()) marker.writeText("created_at=${System.currentTimeMillis()}\n")
            }
            check(flutter.edit().putString(settingsKey, settings.toString()).commit())
        }
    }
}

@Composable
internal fun AidSetupScreen(activity: MainActivity, setup: AidSetupState, onComplete: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var microphone by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(activity)) }
    var notifications by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(setup.selectedFolder) }
    var added by remember { mutableStateOf(setup.tileAdded) }
    var step by remember { mutableIntStateOf(setup.step) }
    var bubble by remember { mutableStateOf(setup.bubbleEnabled && overlay) }
    var pendingBubbleEnable by remember { mutableStateOf(false) }
    var tileStatus by remember { mutableStateOf(if (added) "AID shortcut added" else "") }
    var adding by remember { mutableStateOf(false) }
    var completing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun finishOnboarding() {
        if (completing) return
        completing = true
        message = null
        scope.launch {
            try {
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "AID could not save setup. Try again."
                completing = false
            }
        }
    }

    fun refresh() {
        microphone = ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(activity)
        overlay = hasOverlay
        if (pendingBubbleEnable) {
            pendingBubbleEnable = false
            bubble = hasOverlay
            setup.bubbleEnabled = hasOverlay
            if (!hasOverlay) {
                message = "Allow Display over other apps to keep the floating bubble active outside AID."
            }
        } else if (!hasOverlay && bubble) {
            bubble = false
            setup.bubbleEnabled = false
        }
        notifications = NotificationManagerCompat.from(activity).areNotificationsEnabled()
        folder = setup.selectedFolder
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    fun requestPermission(name: String) {
        message = null
        if (setup.requested(name) && !ActivityCompat.shouldShowRequestPermissionRationale(activity, name)) {
            settingsLauncher.launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")),
            )
        } else {
            setup.recordRequest(name)
            permission.launch(name)
        }
    }

    fun requestOverlayForBubble() {
        message = null
        pendingBubbleEnable = true
        runCatching {
            settingsLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${activity.packageName}")),
            )
        }.onFailure {
            pendingBubbleEnable = false
            bubble = false
            setup.bubbleEnabled = false
            message = "Android could not open Display over other apps settings."
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        message = null
        if (uri != null) {
            runCatching { setup.selectFolder(uri) }.onFailure {
                message = "AID could not keep access to that folder. Choose another folder."
            }
        }
        refresh()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    LaunchedEffect(Unit) { refresh() }

    val tileLabel = activity.getString(StringsR.string.quick_tile_aid)
    val scroll = rememberScrollState()
    LaunchedEffect(step) {
        message = null
        scroll.scrollTo(0)
    }

    BackHandler(enabled = step == 1 && !adding && !completing) {
        setup.step = 0
        step = 0
    }

    val backgroundColor = if (step == 0) AidSetupPalette.Screen1Bg else AidSetupPalette.Screen2Bg

    AidSetupCanvasBackground(baseColor = backgroundColor) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            if (step == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(scroll)
                            .padding(top = 10.dp, bottom = 6.dp),
                    ) {
                        Screen01SetUpAidContent(
                            microphone = microphone,
                            notifications = notifications,
                            bubbleChecked = bubble && overlay,
                            folderName = folder?.let(setup::folderName),
                            message = message,
                            onRequestMicrophone = { requestPermission(Manifest.permission.RECORD_AUDIO) },
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                                        activity, Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    requestPermission(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    message = null
                                    settingsLauncher.launch(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName),
                                    )
                                }
                            },
                            onToggleBubble = { enable ->
                                if (enable) {
                                    if (Settings.canDrawOverlays(activity)) {
                                        message = null
                                        pendingBubbleEnable = false
                                        bubble = true
                                        setup.bubbleEnabled = true
                                    } else {
                                        requestOverlayForBubble()
                                    }
                                } else {
                                    message = null
                                    pendingBubbleEnable = false
                                    bubble = false
                                    setup.bubbleEnabled = false
                                }
                            },
                            onSelectFolder = { folderPicker.launch(folder) },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 12.dp),
                    ) {
                        AidPrimaryPillButton(
                            text = "Continue",
                            containerColor = AidSetupPalette.PrimaryCtaScreen1,
                            fontFamily = PlusJakartaSansFontFamily,
                            fontWeight = FontWeight.Bold,
                            minHeight = 52.dp,
                            letterSpacing = 0.4.sp,
                            onClick = {
                                setup.step = 1
                                step = 1
                            },
                        )
                    }
                }
            } else {
                val minViewportHeight = maxHeight
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scroll),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = minViewportHeight)
                            .padding(horizontal = 24.dp)
                            .padding(top = 20.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val useContinuePrimary = Build.VERSION.SDK_INT < 33 || added
                        Screen02MusicInOneTapContent(
                            tileLabel = tileLabel,
                            tileStatus = tileStatus,
                            message = message,
                            isLegacyManualSetup = Build.VERSION.SDK_INT < 33,
                        )
                        Spacer(Modifier.height(20.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            Text(
                                text = "Back",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = AidSetupPalette.BackLinkText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(
                                        enabled = !adding && !completing,
                                        role = Role.Button,
                                    ) {
                                        setup.step = 0
                                        step = 0
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                            )
                            AidPrimaryPillButton(
                                text = when {
                                    completing -> "Saving your setup…"
                                    useContinuePrimary -> "Continue"
                                    adding -> "Adding AID shortcut…"
                                    else -> "Add AID shortcut"
                                },
                                containerColor = AidSetupPalette.PrimaryCtaScreen2,
                                enabled = !adding && !completing,
                                leadingIcon = if (!useContinuePrimary) {
                                    { StitchPlusSquareIcon() }
                                } else {
                                    null
                                },
                                onClick = {
                                    if (useContinuePrimary) {
                                        finishOnboarding()
                                    } else {
                                        adding = true
                                        message = null
                                        runCatching {
                                            val statusBarManager = activity.getSystemService(StatusBarManager::class.java)
                                                ?: error("StatusBarManager unavailable")
                                            statusBarManager.requestAddTileService(
                                                ComponentName(activity, OneTimeRecognitionTileService::class.java),
                                                tileLabel,
                                                AndroidIcon.createWithResource(activity, UiR.drawable.ic_retro_microphone),
                                                activity.mainExecutor,
                                            ) { result ->
                                                adding = false
                                                when (result) {
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> {
                                                        added = true
                                                        setup.tileAdded = true
                                                        tileStatus = "AID shortcut added"
                                                        finishOnboarding()
                                                    }
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                                                        added = true
                                                        setup.tileAdded = true
                                                        tileStatus = "AID shortcut already added"
                                                    }
                                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {
                                                        tileStatus = "Shortcut addition cancelled"
                                                    }
                                                    else -> {
                                                        tileStatus = "Android could not add the shortcut. Try again."
                                                    }
                                                }
                                            }
                                        }.onFailure {
                                            adding = false
                                            tileStatus = "Android could not open the shortcut dialog."
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Screen01SetUpAidContent(
    microphone: Boolean,
    notifications: Boolean,
    bubbleChecked: Boolean,
    folderName: String?,
    message: String?,
    onRequestMicrophone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onSelectFolder: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Set up AID",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.85).sp,
            lineHeight = 32.sp,
            color = AidSetupPalette.Screen1PrimaryText,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Enable the access AID needs to recognize and download music.",
            fontFamily = PlusJakartaSansFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 20.sp,
            color = AidSetupPalette.Screen1SecondaryText,
        )
        Spacer(Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AidCompactPermissionCard(
                icon = { StitchMicrophoneIcon() },
                title = "Microphone",
                description = "Recognize music through the microphone.",
                statusText = if (microphone) "Granted" else "Not granted",
                isGranted = microphone,
                onAllowClick = onRequestMicrophone,
            )
            AidCompactPermissionCard(
                icon = { StitchBellIcon() },
                title = "Notifications",
                description = "Show recognition and download status.",
                statusText = if (notifications) "Granted" else "Not granted",
                isGranted = notifications,
                onAllowClick = onRequestNotifications,
            )
        }

        Spacer(Modifier.height(12.dp))
        AidCompactSectionHeading(title = "Outside AID")
        Spacer(Modifier.height(8.dp))
        AidCompactSwitchCard(
            title = "Floating bubble",
            description = "Keep recognition available outside AID.",
            checked = bubbleChecked,
            onCheckedChange = onToggleBubble,
        )

        Spacer(Modifier.height(12.dp))
        AidCompactSectionHeading(title = "Downloads")
        Spacer(Modifier.height(8.dp))
        AidCompactFolderCard(
            icon = { StitchFolderIcon() },
            title = "Download folder",
            description = "If skipped, downloads go to AID\u2019s private SpotiFLAC folder.",
            selectedFolderName = folderName,
            onSelectFolder = onSelectFolder,
        )

        if (message != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AidSetupPalette.ErrorText,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun Screen02MusicInOneTapContent(
    tileLabel: String,
    tileStatus: String,
    message: String?,
    isLegacyManualSetup: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AidWaveformBadge(
            barHeights = listOf(14.dp, 24.dp, 36.dp, 28.dp, 16.dp),
            badgeSize = 54.dp,
            barColor = AidSetupPalette.QsTileActiveTint,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Music in one tap",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            lineHeight = 38.sp,
            color = AidSetupPalette.Heading,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Identify music directly from your Quick Settings panel.",
            fontSize = 16.5.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 24.sp,
            color = AidSetupPalette.BodyDark,
        )
        Spacer(Modifier.height(12.dp))
        QuickSettingsPhoneIllustration(tileLabel = tileLabel)
        Spacer(Modifier.height(24.dp))
        QuickAccessInfoCard()

        if (isLegacyManualSetup) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Open Quick Settings, tap Edit, and drag the AID tile into your shortcuts.",
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = AidSetupPalette.BodyDark,
            )
        } else if (tileStatus.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = tileStatus,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = AidSetupPalette.BodyDark,
            )
        }
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = AidSetupPalette.ErrorText,
            )
        }
    }
}
