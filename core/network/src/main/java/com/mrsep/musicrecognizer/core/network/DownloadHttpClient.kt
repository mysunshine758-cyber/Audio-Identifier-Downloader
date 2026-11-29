package com.mrsep.musicrecognizer.core.network

import javax.inject.Qualifier

/**
 * Qualifier for the Ktor [io.ktor.client.HttpClient] dedicated to streaming media downloads
 * without full-body debug logging.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadHttpClient
