package com.mrsep.musicrecognizer.feature.recognition.service

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Parcelable
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.mrsep.musicrecognizer.core.audio.audiorecord.AudioCaptureConfig
import com.mrsep.musicrecognizer.core.audio.audiorecord.AudioRecordingControllerFactory
import com.mrsep.musicrecognizer.core.common.di.ApplicationScope
import com.mrsep.musicrecognizer.core.domain.preferences.PreferencesRepository
import com.mrsep.musicrecognizer.core.domain.recognition.RecognitionInteractor
import com.mrsep.musicrecognizer.core.domain.recognition.model.RecognitionResult
import com.mrsep.musicrecognizer.core.domain.recognition.model.RecognitionStatus
import com.mrsep.musicrecognizer.core.domain.track.TrackRepository
import com.mrsep.musicrecognizer.core.domain.track.model.Track
import com.mrsep.musicrecognizer.feature.recognition.di.MainScreenStatusHolder
import com.mrsep.musicrecognizer.feature.recognition.di.WidgetStatusHolder
import com.mrsep.musicrecognizer.feature.recognition.MutableRecognitionStatusHolder
import com.mrsep.musicrecognizer.feature.recognition.service.ServiceNotificationHelper.Companion.NOTIFICATION_ID_STATUS
import com.mrsep.musicrecognizer.feature.recognition.service.floating.FloatingWindowController
import com.mrsep.musicrecognizer.feature.recognition.widget.RecognitionWidget
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import kotlinx.parcelize.Parcelize
import java.util.UUID
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mrsep.musicrecognizer.core.common.util.checkPermissionsGranted
import com.mrsep.musicrecognizer.core.domain.preferences.AudioCaptureMode
import com.mrsep.musicrecognizer.core.domain.preferences.UserPreferences
import com.mrsep.musicrecognizer.feature.recognition.di.FloatingButtonStatusHolder
import com.mrsep.musicrecognizer.feature.recognition.scheduler.TrackArtworkPrefetchWorker
import com.mrsep.musicrecognizer.feature.recognition.service.RecognitionControlActivity.Companion.getRequiredPermissionsForRecognition
import com.mrsep.musicrecognizer.feature.recognition.service.ext.prefetchArtworkAndGenerateSeedColor
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Provider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "RecognitionControlService"

@AndroidEntryPoint
@OptIn(ExperimentalCoroutinesApi::class)
class RecognitionControlService : Service() {

    @Inject
    lateinit var recognitionInteractor: RecognitionInteractor

    @Inject
    lateinit var audioRecordingControllerFactory: AudioRecordingControllerFactory

    @Inject
    @MainScreenStatusHolder
    internal lateinit var screenStatusHolder: MutableRecognitionStatusHolder

    @Inject
    @WidgetStatusHolder
    internal lateinit var widgetStatusHolder: MutableRecognitionStatusHolder

    @Inject
    @FloatingButtonStatusHolder
    internal lateinit var floatingButtonStatusHolder: MutableRecognitionStatusHolder

    @Inject
    lateinit var trackRepository: TrackRepository

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    internal lateinit var resultNotificationHelper: ResultNotificationHelper

    @Inject
    internal lateinit var serviceNotificationHelper: ServiceNotificationHelper

    @Inject
    internal lateinit var floatingWindowControllerProvider: Provider<FloatingWindowController>

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    private val appContext get() = applicationContext

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val actionReceiver = ActionBroadcastReceiver()

    private val mediaProjectionManager by lazy {
        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    private var recognitionJob: Job? = null
    private val isRecognitionJobCompleted get() = recognitionJob?.isCompleted ?: true

    private var cancelRecognitionJob: Job? = null
    private val isCancelRecognitionJobCompleted get() = cancelRecognitionJob?.isCompleted ?: true

    private var isStartedForeground = false
    private var latestStartId = 0
    private var floatingButtonMonitorJob: Job? = null
    private var temporarySessionWatcherJob: Job? = null
    private var temporarySessionEndJob: Job? = null
    private var floatingContinuityJob: Job? = null
    private val isTemporaryFloatingSessionActive = MutableStateFlow(false)
    private val isFloatingContinuitySessionActive = MutableStateFlow(false)

    // Hold mode keeps the service in running state with an ongoing ready notification, waiting for new requests
    private var isHoldModeActive = false

    private var mediaProjection: MediaProjection? = null
    private val mediaProjectionCallback = object : MediaProjection.Callback() {
        override fun onStop() = onCancelRecognition()
    }

    private val soundLevelCurrentFlow = MutableStateFlow(flowOf(0f))
    private val soundLevelState = soundLevelCurrentFlow
        .transformLatest { emitAll(it) }
        .stateIn(
            scope = serviceScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = 0f
        )

    override fun onCreate() {
        super.onCreate() // Required by hilt injection
        registerActionReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        latestStartId = startId
        when (intent?.action) {
            // Any recognition launch must be performed either from a visible activity or widget,
            // or from a notification or another pending action that allows microphone access for the service
            ACTION_LAUNCH_RECOGNITION -> run {
                if (!isRecognitionJobCompleted || !isCancelRecognitionJobCompleted) return@run
                val audioCaptureServiceMode = IntentCompat.getParcelableExtra(
                    intent,
                    KEY_AUDIO_CAPTURE_SERVICE_MODE,
                    AudioCaptureServiceMode::class.java
                )
                requireNotNull(audioCaptureServiceMode) { "Audio capture mode is not specified" }
                val launchFloatingSession = intent.getBooleanExtra(EXTRA_FLOATING_SESSION, false)
                val floatingOnBackground = intent.getBooleanExtra(EXTRA_FLOATING_ON_BACKGROUND, false)
                temporarySessionEndJob?.cancel()
                temporarySessionWatcherJob?.cancel()
                floatingContinuityJob?.cancel()
                val canDrawOverlays = Settings.canDrawOverlays(appContext)
                isTemporaryFloatingSessionActive.value =
                    launchFloatingSession && canDrawOverlays
                isFloatingContinuitySessionActive.value =
                    floatingOnBackground && !launchFloatingSession
                Log.i(
                    TAG,
                    "ACTION_LAUNCH_RECOGNITION mode=$audioCaptureServiceMode launchFloatingSession=$launchFloatingSession floatingOnBackground=$floatingOnBackground canDrawOverlays=$canDrawOverlays tempActive=${isTemporaryFloatingSessionActive.value}",
                )
                when (audioCaptureServiceMode) {
                    AudioCaptureServiceMode.Microphone -> {
                        startForegroundWithType(false)
                    }

                    is AudioCaptureServiceMode.Device -> {
                        val mediaProjection = audioCaptureServiceMode.mediaProjectionData != null
                        check(!mediaProjection || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            "AudioPlaybackCapture API is available on Android 10+"
                        }
                        startForegroundWithType(mediaProjection)
                    }
                    is AudioCaptureServiceMode.Auto -> {
                        val mediaProjection = audioCaptureServiceMode.mediaProjectionData != null
                        check(!mediaProjection || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            "AudioPlaybackCapture API is available on Android 10+"
                        }
                        startForegroundWithType(mediaProjection)
                    }
                }
                if (!isStartedForeground) {
                    isTemporaryFloatingSessionActive.value = false
                    isFloatingContinuitySessionActive.value = false
                    return@run
                }
                onLaunchRecognition(audioCaptureServiceMode)
            }

            // Start with null intent is considered as restart of sticky service with hold mode on
            null,
            ACTION_HOLD_MODE_ON -> run {
                temporarySessionEndJob?.cancel()
                isHoldModeActive = true
                if (!isRecognitionJobCompleted || !isCancelRecognitionJobCompleted) return@run
                if (!isStartedForeground) startForegroundWithType(false)
            }

            else -> error("Unknown service start intent")
        }
        return if (isHoldModeActive && isStartedForeground) START_STICKY else START_NOT_STICKY
    }

    override fun onBind(intent: Intent): Binder {
        return when (intent.action) {
            ACTION_BIND_MAIN_SCREEN -> object : MainScreenBinder() {
                override val soundLevel = soundLevelState
            }

            else -> error("Unknown service bind intent")
        }
    }

    override fun onDestroy() {
        isTemporaryFloatingSessionActive.value = false
        isFloatingContinuitySessionActive.value = false
        unregisterReceiver(actionReceiver)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerActionReceiver() {
        ContextCompat.registerReceiver(
            this,
            actionReceiver,
            IntentFilter().apply {
                addAction(LOCAL_ACTION_CANCEL_RECOGNITION)
                addAction(LOCAL_ACTION_STOP_HOLD_MODE)
                addAction(LOCAL_ACTION_DISABLE_SERVICE)
                addAction(LOCAL_ACTION_DISMISS_TEMPORARY_FLOATING_SESSION)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    // Can be called even if the service is already in foreground state to change service type.
    // We must drop mediaProjection type after each recognition to allow sticky FGS restart.
    private fun startForegroundWithType(mediaProjection: Boolean) {
        val initialNotification = getInitialForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID_STATUS,
                    initialNotification,
                    if (mediaProjection) {
                        FOREGROUND_SERVICE_TYPE_MICROPHONE.or(FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        FOREGROUND_SERVICE_TYPE_MICROPHONE
                    }
                )
            } else {
                startForeground(NOTIFICATION_ID_STATUS, initialNotification)
            }
            isStartedForeground = true
            if (floatingButtonMonitorJob == null) {
                manageFloatingWindow()
            }
        } catch (e: SecurityException) {
            val msg = "Foreground service cannot start due to denied permissions"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            Log.w(TAG, msg, e)
            stopSelf()
            isStartedForeground = false
            return
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException) {
                val msg = "Foreground service cannot start from the background"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                Log.e(TAG, msg, e)
                stopSelf()
                isStartedForeground = false
                return
            }
            throw e
        }
    }

    private fun getInitialForegroundNotification(): Notification {
        return when (val status = recognitionInteractor.status.value) {
            RecognitionStatus.Ready,
            is RecognitionStatus.Done -> {
                serviceNotificationHelper.buildReadyNotification()
            }
            is RecognitionStatus.Recognizing -> {
                serviceNotificationHelper.buildListeningNotification(status.extraTime)
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun manageFloatingWindow() {
        var currentFloatingWindowController: FloatingWindowController? = null
        floatingButtonMonitorJob = serviceScope.launch {
            try {
                val persistentFloatingFlow = preferencesRepository.userPreferencesFlow
                    .map { it.floatingButtonEnabled }
                    .distinctUntilChanged()
                    .debounce { enabled -> if (enabled) 500.milliseconds else Duration.ZERO }
                combine(
                    persistentFloatingFlow,
                    isTemporaryFloatingSessionActive,
                    isFloatingButtonAllowed,
                ) { persistentEnabled, temporaryActive, allowed ->
                    (persistentEnabled || temporaryActive) &&
                            allowed &&
                            Settings.canDrawOverlays(appContext)
                }
                    .distinctUntilChanged()
                    .collect { showFloatingWindow ->
                        Log.i(
                            TAG,
                            "manageFloatingWindow show=$showFloatingWindow tempActive=${isTemporaryFloatingSessionActive.value} allowed=${isFloatingButtonAllowed.value}",
                        )
                        if (showFloatingWindow) {
                            currentFloatingWindowController?.destroy()
                            currentFloatingWindowController = floatingWindowControllerProvider
                                .get()
                                .apply { show() }
                        } else {
                            currentFloatingWindowController?.destroy()
                            currentFloatingWindowController = null
                        }
                    }
            } finally {
                currentFloatingWindowController?.destroy()
                currentFloatingWindowController = null
            }
        }
    }

    private fun startFloatingContinuityObserver() {
        floatingContinuityJob?.cancel()
        floatingContinuityJob = serviceScope.launch {
            var sawForeground = !isFloatingButtonAllowed.value
            isFloatingButtonAllowed.collectLatest { allowed ->
                if (!allowed) {
                    sawForeground = true
                    return@collectLatest
                }
                if (!sawForeground) {
                    delay(250.milliseconds)
                }
                if (!isFloatingContinuitySessionActive.value ||
                    isRecognitionJobCompleted ||
                    !isFloatingButtonAllowed.value ||
                    !Settings.canDrawOverlays(appContext)
                ) {
                    return@collectLatest
                }
                val preferences = preferencesRepository.userPreferencesFlow.first()
                if (!preferences.floatingButtonEnabled && !isTemporaryFloatingSessionActive.value) {
                    isTemporaryFloatingSessionActive.value = true
                }
                isHoldModeActive = shouldKeepHoldModeActive(preferences)
                Log.i(
                    TAG,
                    "Promoted active home recognition to floating bubble persistent=${preferences.floatingButtonEnabled} tempActive=${isTemporaryFloatingSessionActive.value}",
                )
            }
        }
    }

    private fun onLaunchRecognition(audioCaptureServiceMode: AudioCaptureServiceMode) {
        if (!isRecognitionJobCompleted || !isCancelRecognitionJobCompleted) return
        cancelRecognitionJob = null
        recognitionJob = serviceScope.launch {
            var deliveredResultToFloatingWindow = false
            try {
                recognitionInteractor.cancelAndJoin()
                val preferences = preferencesRepository.userPreferencesFlow.first()
                // Recognition can be launched from detached notification, floating button, or QS tile
                isHoldModeActive = shouldKeepHoldModeActive(preferences)
                val captureConfig = when (audioCaptureServiceMode) {
                    AudioCaptureServiceMode.Microphone -> AudioCaptureConfig.Microphone
                    is AudioCaptureServiceMode.Device -> if (audioCaptureServiceMode.mediaProjectionData != null) {
                        mediaProjectionManager.getMediaProjection(
                            Activity.RESULT_OK,
                            audioCaptureServiceMode.mediaProjectionData
                        )?.run {
                            mediaProjection = this
                            registerCallback(mediaProjectionCallback, Handler(appContext.mainLooper))
                            AudioCaptureConfig.Device(this, UUID.randomUUID().toString())
                        }
                    } else {
                        AudioCaptureConfig.Device(null, null)
                    }

                    is AudioCaptureServiceMode.Auto -> if (audioCaptureServiceMode.mediaProjectionData != null) {
                        mediaProjectionManager.getMediaProjection(
                            Activity.RESULT_OK,
                            audioCaptureServiceMode.mediaProjectionData
                        )?.run {
                            mediaProjection = this
                            registerCallback(mediaProjectionCallback, Handler(appContext.mainLooper))
                            AudioCaptureConfig.Auto(this, UUID.randomUUID().toString())
                        }
                    } else {
                        AudioCaptureConfig.Auto(null, null)
                    }
                }
                if (captureConfig == null) return@launch
                val recorderController = audioRecordingControllerFactory.getAudioController(captureConfig)

                soundLevelCurrentFlow.update { recorderController.soundLevel }

                if (isFloatingContinuitySessionActive.value) {
                    startFloatingContinuityObserver()
                }
                // We didn't start prerecording for Device sound source, so we can't get boost for Device/Auto config
                val usePrerecordingBuffer = captureConfig is AudioCaptureConfig.Microphone
                recognitionInteractor.launchRecognition(recorderController, usePrerecordingBuffer)
                recognitionInteractor.status.transformWhile { status ->
                    emit(status)
                    status !is RecognitionStatus.Done
                }.collect { status ->
                    when (status) {
                        RecognitionStatus.Ready -> {} // NO-OP

                        is RecognitionStatus.Recognizing -> {
                            resultNotificationHelper.cancelUnsuccessfulBackgroundAndForegroundResults()
                            screenStatusHolder.updateStatus(status)
                            widgetStatusHolder.updateStatus(status)
                            floatingButtonStatusHolder.updateStatus(status)
                            requestWidgetsUpdate()
                            requestQuickTileUpdate()
                            serviceNotificationHelper.notifyListeningStatus(status.extraTime)
                        }

                        is RecognitionStatus.Done -> {
                            val continuitySessionActive = isFloatingContinuitySessionActive.value
                            floatingContinuityJob?.cancel()
                            floatingContinuityJob = null
                            isFloatingContinuitySessionActive.value = false

                            val usedAudioCaptureMode = audioCaptureServiceMode.toCaptureMode()
                            preferencesRepository.setLastUsedAudioCaptureMode(usedAudioCaptureMode)
                            val recognitionResult = status.result
                            if (recognitionResult is RecognitionResult.Success) {
                                prepareTrackImages(recognitionResult.track)
                            }
                            val updatedPreferences = preferencesRepository.userPreferencesFlow.first()
                            val canDrawOverlays = Settings.canDrawOverlays(appContext)
                            if (continuitySessionActive &&
                                isFloatingButtonAllowed.value &&
                                canDrawOverlays &&
                                !updatedPreferences.floatingButtonEnabled &&
                                !isTemporaryFloatingSessionActive.value
                            ) {
                                isTemporaryFloatingSessionActive.value = true
                            }
                            val canUseFloatingOverlay = (updatedPreferences.floatingButtonEnabled ||
                                    isTemporaryFloatingSessionActive.value) &&
                                    canDrawOverlays
                            val preferFloatingOverlay = canUseFloatingOverlay && isFloatingButtonAllowed.value
                            val isScreenUpdated = if (preferFloatingOverlay) {
                                false
                            } else {
                                screenStatusHolder.updateStatusIfObserving(status)
                            }
                            if (isScreenUpdated) {
                                isTemporaryFloatingSessionActive.value = false
                                floatingButtonStatusHolder.updateStatus(RecognitionStatus.Ready)
                                widgetStatusHolder.updateStatus(RecognitionStatus.Ready)
                                resultNotificationHelper.notifyForegroundResult(status.result, usedAudioCaptureMode)
                                Log.i(TAG, "Done routed to MainScreen (in-app)")
                            } else {
                                if (canUseFloatingOverlay &&
                                    isFloatingButtonAllowed.value &&
                                    !floatingButtonStatusHolder.isStatusObserving.first()
                                ) {
                                    // Wait briefly if overlay windows are still mounting on cold starts, transitions, or instant errors.
                                    withTimeoutOrNull(2_500.milliseconds) {
                                        combine(
                                            floatingButtonStatusHolder.isStatusObserving,
                                            isFloatingButtonAllowed,
                                        ) { observing, allowed -> observing || !allowed }.first { it }
                                    }
                                }
                                val canDeliverFloatingNow = canUseFloatingOverlay && isFloatingButtonAllowed.value
                                val isFloatingButtonUpdated = canDeliverFloatingNow &&
                                        floatingButtonStatusHolder.updateStatusIfObserving(status)
                                val isFallbackScreenUpdated = if (!isFloatingButtonUpdated && !isFloatingButtonAllowed.value) {
                                    screenStatusHolder.updateStatusIfObserving(status)
                                } else {
                                    false
                                }
                                if (isFallbackScreenUpdated) {
                                    isTemporaryFloatingSessionActive.value = false
                                    floatingButtonStatusHolder.updateStatus(RecognitionStatus.Ready)
                                    widgetStatusHolder.updateStatus(RecognitionStatus.Ready)
                                    resultNotificationHelper.notifyForegroundResult(status.result, usedAudioCaptureMode)
                                    Log.i(TAG, "Done routed to MainScreen after foreground return")
                                } else {
                                    deliveredResultToFloatingWindow = isFloatingButtonUpdated
                                    if (!isFloatingButtonUpdated) {
                                        isTemporaryFloatingSessionActive.value = false
                                        floatingButtonStatusHolder.updateStatus(RecognitionStatus.Ready)
                                    }
                                    screenStatusHolder.updateStatus(RecognitionStatus.Ready)
                                    if (hasActiveWidgets()) {
                                        widgetStatusHolder.updateStatus(status)
                                    } else {
                                        widgetStatusHolder.updateStatus(RecognitionStatus.Ready)
                                    }
                                    if (isFloatingButtonUpdated) {
                                        resultNotificationHelper.notifyForegroundResult(status.result, usedAudioCaptureMode)
                                    } else {
                                        resultNotificationHelper.notifyBackgroundResult(status.result, usedAudioCaptureMode)
                                    }
                                    Log.i(
                                        TAG,
                                        "Done routing floatingUpdated=$isFloatingButtonUpdated canUseOverlay=$canUseFloatingOverlay preferFloating=$preferFloatingOverlay persistent=${updatedPreferences.floatingButtonEnabled} tempActive=${isTemporaryFloatingSessionActive.value} allowed=${isFloatingButtonAllowed.value}",
                                    )
                                }
                            }
                            isHoldModeActive = shouldKeepHoldModeActive(updatedPreferences)
                            Log.i(TAG, "Post-Done isHoldModeActive=$isHoldModeActive tempActive=${isTemporaryFloatingSessionActive.value}")
                            if (deliveredResultToFloatingWindow && isTemporaryFloatingSessionActive.value) {
                                watchTemporaryFloatingResultDismissal(coroutineContext[Job])
                            }
                            requestWidgetsUpdate()
                            requestQuickTileUpdate()
                            recognitionInteractor.resetFinalStatus()
                        }
                    }
                }
            } finally {
                floatingContinuityJob?.cancel()
                floatingContinuityJob = null
                isFloatingContinuitySessionActive.value = false
                stopMediaProjection()
                soundLevelCurrentFlow.update { flowOf(0f) }
                if (!deliveredResultToFloatingWindow) {
                    withContext(NonCancellable) {
                        if (isTemporaryFloatingSessionActive.value && cancelRecognitionJob == null) {
                            isTemporaryFloatingSessionActive.value = false
                            val latestPreferences = preferencesRepository.userPreferencesFlow.first()
                            isHoldModeActive = shouldKeepHoldModeActive(latestPreferences)
                            if (!isHoldModeActive) {
                                scheduleTemporaryFloatingSessionEnd()
                            }
                        }
                    }
                }
            }

            if (isHoldModeActive) {
                startForegroundWithType(false)
            } else if (temporarySessionEndJob == null || temporarySessionEndJob?.isCompleted == true) {
                stopSelf(latestStartId)
            }
        }
    }

    // Try to fetch at least one image so there is something to show on the screen/notification/widget,
    // also compute themeSeedColor to avoid a color transition when opening the track screen
    private suspend fun prepareTrackImages(track: Track) = withContext(Dispatchers.Default) {
        val thumbUrl = track.artworkThumbUrl
        val artworkUrl = track.artworkUrl

        when {
            thumbUrl == null && artworkUrl == null -> Unit

            thumbUrl != null && artworkUrl == null -> {
                prefetchArtworkAndGenerateSeedColor(thumbUrl) { seedColor ->
                    trackRepository.setThemeSeedColor(track.id, seedColor)
                }
            }

            thumbUrl == null && artworkUrl != null -> {
                prefetchArtworkAndGenerateSeedColor(artworkUrl) { seedColor ->
                    trackRepository.setThemeSeedColor(track.id, seedColor)
                }
            }

            // When both URLs are available, wait only for thumb to avoid delaying the success result delivery
            thumbUrl != null && artworkUrl != null -> {
                val thumbPrefetchAsync = async {
                    prefetchArtworkAndGenerateSeedColor(thumbUrl) { seedColor ->
                        trackRepository.setThemeSeedColor(track.id, seedColor)
                    }
                }

                val workManager = WorkManager.getInstance(appContext)
                val workerName = TrackArtworkPrefetchWorker.buildUniqueWorkerName(track.id)
                workManager.enqueueUniqueWork(
                    workerName,
                    ExistingWorkPolicy.KEEP,
                    TrackArtworkPrefetchWorker.buildRequest(track.id, artworkUrl),
                )

                val thumbPrefetched = thumbPrefetchAsync.await()
                if (!thumbPrefetched) {
                    // Don't wait if the worker hasn't started yet for some reason
                    // Otherwise, we wait for the image download to finish
                    workManager.getWorkInfosForUniqueWorkFlow(workerName)
                        .map { infos -> infos.lastOrNull()?.state }
                        .transform { state ->
                            when {
                                state == WorkInfo.State.ENQUEUED -> emit(Unit)
                                state?.isFinished == true -> emit(Unit)
                            }
                        }
                        .first()
                }
            }
        }
    }

    private fun shouldKeepHoldModeActive(preferences: UserPreferences): Boolean {
        return preferences.notificationServiceEnabled ||
                ((preferences.floatingButtonEnabled || isTemporaryFloatingSessionActive.value) &&
                        Settings.canDrawOverlays(appContext))
    }

    private fun watchTemporaryFloatingResultDismissal(finishedRecognitionJob: Job?) {
        temporarySessionWatcherJob?.cancel()
        temporarySessionWatcherJob = serviceScope.launch {
            floatingButtonStatusHolder.status.first { it is RecognitionStatus.Ready }
            finishedRecognitionJob?.join()
            Log.i(TAG, "Temporary floating result dismissed; tempActive=${isTemporaryFloatingSessionActive.value}")
            if (!isTemporaryFloatingSessionActive.value) return@launch
            scheduleTemporaryFloatingSessionEnd()
        }
    }

    private fun scheduleTemporaryFloatingSessionEnd() {
        temporarySessionEndJob?.cancel()
        temporarySessionEndJob = serviceScope.launch {
            isTemporaryFloatingSessionActive.value = false
            val preferences = preferencesRepository.userPreferencesFlow.first()
            isHoldModeActive = shouldKeepHoldModeActive(preferences)
            Log.i(TAG, "Scheduling temporary session end isHoldModeActive=$isHoldModeActive")
            if (isHoldModeActive) return@launch
            delay(FLOATING_EXIT_STOP_DELAY)
            if (!isHoldModeActive &&
                !isTemporaryFloatingSessionActive.value &&
                isRecognitionJobCompleted &&
                isCancelRecognitionJobCompleted
            ) {
                Log.i(TAG, "Stopping service after temporary floating session exit")
                stopSelf(latestStartId)
            }
        }
    }

    private fun onDismissTemporaryFloatingSession() {
        if (!isTemporaryFloatingSessionActive.value) return
        temporarySessionWatcherJob?.cancel()
        if (!isRecognitionJobCompleted) {
            onCancelRecognition()
        } else {
            scheduleTemporaryFloatingSessionEnd()
        }
    }

    private fun onCancelRecognition() {
        if (isRecognitionJobCompleted) return
        if (!isCancelRecognitionJobCompleted) return
        temporarySessionWatcherJob?.cancel()
        temporarySessionEndJob?.cancel()
        floatingContinuityJob?.cancel()
        floatingContinuityJob = null
        cancelRecognitionJob = serviceScope.launch {
            val hadTemporaryFloatingBubble = isTemporaryFloatingSessionActive.value
            isTemporaryFloatingSessionActive.value = false
            isFloatingContinuitySessionActive.value = false
            soundLevelCurrentFlow.update { flowOf(0f) }
            recognitionJob?.cancelAndJoin()
            recognitionJob = null
            recognitionInteractor.cancelAndJoin()
            stopMediaProjection()
            screenStatusHolder.updateStatus(RecognitionStatus.Ready)
            widgetStatusHolder.updateStatus(RecognitionStatus.Ready)
            floatingButtonStatusHolder.updateStatus(RecognitionStatus.Ready)
            requestWidgetsUpdate()
            requestQuickTileUpdate()

            val preferences = preferencesRepository.userPreferencesFlow.first()
            isHoldModeActive = shouldKeepHoldModeActive(preferences)
            if (isHoldModeActive) {
                startForegroundWithType(false)
            } else if (hadTemporaryFloatingBubble) {
                scheduleTemporaryFloatingSessionEnd()
            } else {
                stopSelf(latestStartId)
            }
        }
    }

    private fun stopMediaProjection() {
        mediaProjection?.unregisterCallback(mediaProjectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    private suspend fun hasActiveWidgets(): Boolean {
        return GlanceAppWidgetManager(appContext)
            .getGlanceIds(RecognitionWidget::class.java)
            .isNotEmpty()
    }

    private suspend fun requestWidgetsUpdate() {
        RecognitionWidget().updateAll(appContext)
    }

    private fun requestQuickTileUpdate() {
        OneTimeRecognitionTileService.requestListeningState(appContext)
    }

    private inner class ActionBroadcastReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {

                LOCAL_ACTION_CANCEL_RECOGNITION -> onCancelRecognition()

                LOCAL_ACTION_STOP_HOLD_MODE -> {
                    isHoldModeActive = isTemporaryFloatingSessionActive.value &&
                            Settings.canDrawOverlays(appContext)
                    if (isHoldModeActive || !isRecognitionJobCompleted || !isCancelRecognitionJobCompleted) {
                        return
                    }
                    stopSelf(latestStartId)
                }

                LOCAL_ACTION_DISABLE_SERVICE -> {
                    temporarySessionWatcherJob?.cancel()
                    temporarySessionEndJob?.cancel()
                    floatingContinuityJob?.cancel()
                    floatingContinuityJob = null
                    isTemporaryFloatingSessionActive.value = false
                    isFloatingContinuitySessionActive.value = false
                    isHoldModeActive = false
                    if (!isRecognitionJobCompleted) onCancelRecognition()
                    appScope.launch {
                        cancelRecognitionJob?.join()
                        stopSelf(latestStartId)
                    }
                }

                LOCAL_ACTION_DISMISS_TEMPORARY_FLOATING_SESSION -> onDismissTemporaryFloatingSession()

                else -> error("Unknown intent action")
            }
        }
    }

    abstract class MainScreenBinder : Binder() {
        // TODO Consider to use binders to distribute recognition status
//        abstract val status: StateFlow<RecognitionStatus>
        abstract val soundLevel: StateFlow<Float>
    }

    companion object {
        // Actions that require service to start if it is not yet
        private const val ACTION_LAUNCH_RECOGNITION = "com.mrsep.musicrecognizer.service.action.launch_recognition"
        private const val ACTION_HOLD_MODE_ON = "com.mrsep.musicrecognizer.service.action.hold_mode_on"

        private const val ACTION_BIND_MAIN_SCREEN = "com.mrsep.musicrecognizer.service.action.bind_main_screen"

        // Local broadcast actions to control running service
        private const val LOCAL_ACTION_CANCEL_RECOGNITION = "com.mrsep.musicrecognizer.service.action.local.cancel_recognition"
        private const val LOCAL_ACTION_STOP_HOLD_MODE = "com.mrsep.musicrecognizer.service.action.local.stop_hold_mode"
        private const val LOCAL_ACTION_DISABLE_SERVICE = "com.mrsep.musicrecognizer.service.action.local.disable_service"
        private const val LOCAL_ACTION_DISMISS_TEMPORARY_FLOATING_SESSION =
            "com.mrsep.musicrecognizer.service.action.local.dismiss_temporary_floating_session"

        private const val KEY_AUDIO_CAPTURE_SERVICE_MODE = "KEY_AUDIO_CAPTURE_SERVICE_MODE"
        private const val EXTRA_FLOATING_SESSION = "EXTRA_FLOATING_SESSION"
        private const val EXTRA_FLOATING_ON_BACKGROUND = "EXTRA_FLOATING_ON_BACKGROUND"
        private val FLOATING_EXIT_STOP_DELAY = 500.milliseconds

        // Default to 'true' so it can be shown even if the activity has never been launched (shortcut launches)
        val isFloatingButtonAllowed = MutableStateFlow(true)

        fun startRecognition(
            context: Context,
            audioCaptureServiceMode: AudioCaptureServiceMode,
            floatingSession: Boolean = false,
            floatingOnBackground: Boolean = false,
        ) {
            context.startForegroundService(
                Intent(context, RecognitionControlService::class.java)
                    .setAction(ACTION_LAUNCH_RECOGNITION)
                    .putExtra(KEY_AUDIO_CAPTURE_SERVICE_MODE, audioCaptureServiceMode)
                    .putExtra(EXTRA_FLOATING_SESSION, floatingSession)
                    .putExtra(EXTRA_FLOATING_ON_BACKGROUND, floatingOnBackground)
            )
        }

        fun startRecognitionWithPermissionFlow(
            context: Context,
            audioCaptureMode: AudioCaptureMode,
            useAltDeviceSoundSource: Boolean,
            floatingSession: Boolean = false,
        ) {
            val skipMediaProjectionRequest = when (audioCaptureMode) {
                AudioCaptureMode.Microphone -> true
                AudioCaptureMode.Device,
                AudioCaptureMode.Auto -> useAltDeviceSoundSource
            }
            val hasOverlayIfNeeded = !floatingSession || Settings.canDrawOverlays(context)
            val skipPermissionsRequests = skipMediaProjectionRequest &&
                    hasOverlayIfNeeded &&
                    context.checkPermissionsGranted(getRequiredPermissionsForRecognition())
            if (skipPermissionsRequests) {
                val captureMode = audioCaptureMode.toServiceMode(null)
                startRecognition(context, captureMode, floatingSession = floatingSession)
            } else {
                val recognitionIntent = RecognitionControlActivity.startRecognitionWithPermissionRequestIntent(
                    context = context,
                    audioCaptureMode = audioCaptureMode,
                    floatingSession = floatingSession,
                )
                context.startActivity(recognitionIntent)
            }
        }

        fun dismissTemporaryFloatingSession(context: Context) {
            context.sendBroadcast(
                Intent(LOCAL_ACTION_DISMISS_TEMPORARY_FLOATING_SESSION)
                    .setPackage(context.packageName)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }

        fun cancelRecognition(context: Context) {
            context.sendBroadcast(cancelRecognitionBroadcastIntent(context))
        }

        fun cancelRecognitionPendingIntent(context: Context): PendingIntent {
            return PendingIntent.getBroadcast(
                context,
                0,
                cancelRecognitionBroadcastIntent(context),
                PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun cancelRecognitionBroadcastIntent(context: Context): Intent {
            return Intent(LOCAL_ACTION_CANCEL_RECOGNITION)
                .setPackage(context.packageName)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        }

        fun bindMainScreenIntent(context: Context): Intent {
            return Intent(context, RecognitionControlService::class.java)
                .setAction(ACTION_BIND_MAIN_SCREEN)
        }

        fun startHoldMode(context: Context, fromBackground: Boolean) {
            if (fromBackground) {
                ServiceNotificationHelper(context).notifyDetachedReadyStatusIfServiceStopped()
            } else {
                context.startForegroundService(
                    Intent(context, RecognitionControlService::class.java)
                        .setAction(ACTION_HOLD_MODE_ON)
                )
            }
        }

        fun stopHoldMode(context: Context) {
            ServiceNotificationHelper(context).cancelDetachedReadyStatus()
            context.sendBroadcast(
                Intent(LOCAL_ACTION_STOP_HOLD_MODE)
                    .setPackage(context.packageName)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }

        fun stopServiceGracefully(context: Context) {
            context.sendBroadcast(
                Intent(LOCAL_ACTION_DISABLE_SERVICE)
                    .setPackage(context.packageName)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }
    }
}

@Parcelize
sealed class AudioCaptureServiceMode : Parcelable {
    data object Microphone : AudioCaptureServiceMode()
    data class Device(val mediaProjectionData: Intent?) : AudioCaptureServiceMode()
    data class Auto(val mediaProjectionData: Intent?) : AudioCaptureServiceMode()
}

private fun AudioCaptureServiceMode.toCaptureMode() = when (this) {
    AudioCaptureServiceMode.Microphone -> AudioCaptureMode.Microphone
    is AudioCaptureServiceMode.Device -> AudioCaptureMode.Device
    is AudioCaptureServiceMode.Auto -> AudioCaptureMode.Auto
}
