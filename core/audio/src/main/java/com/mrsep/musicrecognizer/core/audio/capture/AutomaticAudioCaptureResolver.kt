package com.mrsep.musicrecognizer.core.audio.capture

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.mrsep.musicrecognizer.core.domain.preferences.AudioCaptureMode

/** Resolves Auto without opening two recorders at once. */
object AutomaticAudioCaptureResolver {
    fun resolve(context: Context): AudioCaptureMode {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return AudioCaptureMode.Microphone
        val audioManager = context.getSystemService(AudioManager::class.java)
            ?: return AudioCaptureMode.Microphone
        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val externalOutput = outputDevices.any { it.type in EXTERNAL_MEDIA_OUTPUT_TYPES }
        if (!externalOutput) {
            return AudioCaptureMode.Microphone
        }
        return AudioCaptureMode.Device
    }

    private val EXTERNAL_MEDIA_OUTPUT_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_DOCK,
    )
}
