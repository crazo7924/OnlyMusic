/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.extractor.YoutubeMusicRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ExtractorModule {

    @Binds
    @Singleton
    abstract fun bindMediaRepository(
        youtubeMusicRepository: YoutubeMusicRepository,
    ): MediaRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(
        youtubeMusicRepository: YoutubeMusicRepository,
    ): SearchRepository
}
