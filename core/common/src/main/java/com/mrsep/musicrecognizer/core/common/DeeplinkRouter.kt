package com.mrsep.musicrecognizer.core.common

import android.content.Intent

interface DeeplinkRouter {

    fun getDeepLinkIntentToTrack(trackId: String): Intent

    fun getDeepLinkIntentToLyrics(trackId: String): Intent

    fun getDeepLinkIntentToLibrary(): Intent

    fun getDeepLinkIntentToQueue(): Intent

    fun getDeepLinkIntentToBackupRestore(): Intent

    fun getDeepLinkIntentToPreferences(): Intent

    fun getDownloadSheetIntent(
        title: String,
        artist: String,
        album: String? = null,
        isrc: String? = null,
        durationMs: Long? = null,
        artworkUrl: String? = null,
        spotifyUrl: String? = null,
        tidalUrl: String? = null,
        deezerUrl: String? = null,
        appleMusicUrl: String? = null,
    ): Intent
}
