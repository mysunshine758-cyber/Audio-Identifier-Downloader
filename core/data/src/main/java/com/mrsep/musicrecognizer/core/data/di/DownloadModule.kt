package com.mrsep.musicrecognizer.core.data.di

import com.mrsep.musicrecognizer.core.data.download.AndroidAudioDownloadStorage
import com.mrsep.musicrecognizer.core.data.download.AndroidAudioPlayabilityChecker
import com.mrsep.musicrecognizer.core.data.download.AudioDownloadManagerImpl
import com.mrsep.musicrecognizer.core.data.download.AudioDownloadStorage
import com.mrsep.musicrecognizer.core.data.download.AudioPlayabilityChecker
import com.mrsep.musicrecognizer.core.data.download.DirectHttpsDownloadProvider
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadManager
import com.mrsep.musicrecognizer.core.domain.download.AudioDownloadProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Suppress("unused")
@Module
@InstallIn(SingletonComponent::class)
internal interface DownloadModule {

    @Binds
    @IntoSet
    fun bindDirectHttpsProvider(impl: DirectHttpsDownloadProvider): AudioDownloadProvider

    @Binds
    @Singleton
    fun bindAudioDownloadStorage(impl: AndroidAudioDownloadStorage): AudioDownloadStorage

    @Binds
    @Singleton
    fun bindAudioPlayabilityChecker(impl: AndroidAudioPlayabilityChecker): AudioPlayabilityChecker

    @Binds
    @Singleton
    fun bindAudioDownloadManager(impl: AudioDownloadManagerImpl): AudioDownloadManager
}
