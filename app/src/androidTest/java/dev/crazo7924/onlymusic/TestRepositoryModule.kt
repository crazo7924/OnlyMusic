/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.PlaylistPage
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.data.di.RepositoryModule
import dev.crazo7924.onlymusic.data.repository.MusicRepository
import dev.crazo7924.onlymusic.data.repository.QueueRepository
import dev.crazo7924.onlymusic.data.repository.RecentsRepository
import dev.crazo7924.onlymusic.data.repository.SavedQueueState
import dev.crazo7924.onlymusic.data.repository.SearchHistoryRepository
import dev.crazo7924.onlymusic.extractor.di.ExtractorModule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Singleton

@Suppress("TooManyFunctions")
class FakeMusicRepository : MusicRepository {
    var loadMediaUriLambda: suspend (String?) -> Result<MediaListItem> =
        { Result.failure(Exception("Not stubbed")) }
    var mediaFlowLambda: (String?) -> Flow<Result<MediaListItem>> = { flowOf() }
    var loadPlaylistLambda: suspend (String?) -> Result<PlaylistPage> =
        { Result.success(PlaylistPage(emptyList())) }
    var loadAutoPlaylistLambda: suspend (String?) -> Result<PlaylistPage> =
        { Result.success(PlaylistPage(emptyList())) }
    var loadMorePlaylistItemsLambda: suspend (PlaylistPageState) -> Result<PlaylistPage> =
        { Result.success(PlaylistPage(emptyList())) }
    var saveQueueLambda: suspend (List<MediaListItem>, Int, Long) -> Unit = { _, _, _ -> }
    var getSavedQueueLambda: suspend () -> SavedQueueState? = { null }
    var getRecentSongsLambda: () -> Flow<List<MediaListItem>> = { flowOf(emptyList()) }
    var saveToRecentsLambda: suspend (MediaListItem) -> Unit = { }
    var getSearchSuggestionsLambda: suspend (String) -> Result<List<String>> =
        { Result.success(emptyList()) }
    var getRecentQueriesLambda: () -> Flow<List<String>> = { flowOf(emptyList()) }
    var recentQueryActionLambda: suspend (String) -> Unit = { }

    fun resetDefaults() {
        loadMediaUriLambda = { Result.failure(Exception("Not stubbed")) }
        mediaFlowLambda = { flowOf() }
        loadPlaylistLambda = { Result.success(PlaylistPage(emptyList())) }
        loadAutoPlaylistLambda = { Result.success(PlaylistPage(emptyList())) }
        loadMorePlaylistItemsLambda = { Result.success(PlaylistPage(emptyList())) }
        saveQueueLambda = { _, _, _ -> }
        getSavedQueueLambda = { null }
        getRecentSongsLambda = { flowOf(emptyList()) }
        saveToRecentsLambda = { }
        getSearchSuggestionsLambda = { Result.success(emptyList()) }
        getRecentQueriesLambda = { flowOf(emptyList()) }
        recentQueryActionLambda = { }
    }

    override suspend fun loadMediaUri(uri: String?): Result<MediaListItem> =
        loadMediaUriLambda(uri)

    override suspend fun loadPlaylistUri(uri: String?): Result<PlaylistPage> =
        loadPlaylistLambda(uri)

    override suspend fun loadAutoPlaylistUri(uri: String?): Result<PlaylistPage> =
        loadAutoPlaylistLambda(uri)

    override suspend fun loadMorePlaylistItems(
        currentPageState: PlaylistPageState,
    ): Result<PlaylistPage> = loadMorePlaylistItemsLambda(currentPageState)

    override suspend fun saveQueue(items: List<MediaListItem>, activeIndex: Int, positionMs: Long) =
        saveQueueLambda(items, activeIndex, positionMs)

    override suspend fun getSavedQueue(): SavedQueueState? = getSavedQueueLambda()

    override fun getRecentSongs(): Flow<List<MediaListItem>> = getRecentSongsLambda()

    override suspend fun saveToRecents(mediaListItem: MediaListItem) =
        saveToRecentsLambda(mediaListItem)

    override fun search(query: String): Flow<Result<MediaListItem>> =
        mediaFlowLambda(query)

    override suspend fun getSearchSuggestions(query: String): Result<List<String>> =
        getSearchSuggestionsLambda(query)

    override fun getRecentQueries(): Flow<List<String>> = getRecentQueriesLambda()

    override suspend fun addRecentQuery(query: String) = recentQueryActionLambda(query)

    override suspend fun deleteRecentQuery(query: String) = recentQueryActionLambda(query)
}

@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [RepositoryModule::class, ExtractorModule::class]
)
object TestRepositoryModule {
    val fakeMusicRepository = FakeMusicRepository()

    @Provides
    @Singleton
    fun provideMusicRepository(): MusicRepository = fakeMusicRepository

    @Provides
    @Singleton
    fun provideMediaRepository(musicRepository: MusicRepository): MediaRepository = musicRepository

    @Provides
    @Singleton
    fun provideSearchRepository(musicRepository: MusicRepository): SearchRepository = musicRepository

    @Provides
    @Singleton
    fun provideSearchHistoryRepository(musicRepository: MusicRepository): SearchHistoryRepository =
        musicRepository

    @Provides
    @Singleton
    fun provideRecentsRepository(musicRepository: MusicRepository): RecentsRepository = musicRepository

    @Provides
    @Singleton
    fun provideQueueRepository(musicRepository: MusicRepository): QueueRepository = musicRepository
}
