/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor

import android.util.Log
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.PlaylistPage
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.extractor.innertube.InnertubeClient
import dev.crazo7924.onlymusic.extractor.innertube.InnertubePageState
import dev.crazo7924.onlymusic.extractor.innertube.InnertubeParsers
import dev.crazo7924.onlymusic.extractor.innertube.YoutubeMusicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeSuggestionExtractor
import javax.inject.Inject
import javax.inject.Singleton

private const val MILLIS_PER_SECOND = 1000L

@Singleton
class NewPipeMusicRepository internal constructor(
    private val api: YoutubeMusicApi,
    initializeNewPipe: Boolean,
) : MediaRepository, SearchRepository {

    @Inject
    constructor() : this(
        api = YoutubeMusicApi(InnertubeClient(DownloaderImpl.sharedHttpClient)),
        initializeNewPipe = true,
    )

    init {
        if (initializeNewPipe) {
            NewPipe.init(DownloaderImpl)
            YoutubeParsingHelper.setConsentAccepted(true)
        }
    }

    override fun search(query: String): Flow<Result<MediaListItem>> =
        flow {
            Log.d(TAG, "search: Querying WEB_REMIX for '$query'")
            val items = runCatchingCancellable {
                api.searchSongs(query)
            }.getOrElse {
                Log.e(TAG, "search error: $it")
                emit(Result.failure(it))
                return@flow
            }

            Log.d(TAG, "search results count: ${items.size}")
            if (items.isEmpty()) Log.w(TAG, "No results")
            items.forEach { item ->
                emit(Result.success(item))
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun loadMediaUri(uri: String?): Result<MediaListItem> =
        withContext(Dispatchers.IO) {
            if (uri.isNullOrBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Media URI is null or blank"))
            }

            val extractor = runCatchingCancellable {
                ServiceList.YouTube.getStreamExtractor(uri).also { it.fetchPage() }
            }

            return@withContext extractor.fold(
                onSuccess = { loaded ->
                    Log.d(
                        TAG,
                        "loadMediaUri: Successfully extracted ${loaded.url}. Now parsing..."
                    )
                    val mediaUri = (
                        loaded.audioStreams.maxByOrNull { it.bitrate }
                            ?: loaded.videoStreams.maxByOrNull { it.bitrate }
                        )?.content
                    if (mediaUri == null) {
                        return@fold Result.failure(Exception("No playable streams found"))
                    }
                    Result.success(
                        MediaListItem(
                            id = InnertubeParsers.extractVideoId(loaded.url).ifBlank { loaded.url },
                            title = loaded.name,
                            artist = loaded.uploaderName.substringBefore(" - "),
                            infoType = MediaInfoType.STREAM,
                            thumbnailUri = selectBestThumbnail(loaded.thumbnails),
                            mediaUri = mediaUri,
                            duration = loaded.length.coerceAtLeast(0L) * MILLIS_PER_SECOND
                        )
                    )
                },
                onFailure = {
                    Result.failure(it)
                }
            )
        }

    override suspend fun loadPlaylistUri(uri: String?): Result<PlaylistPage> =
        withContext(Dispatchers.IO) {
            if (uri.isNullOrBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Playlist URI is null or blank"))
            }
            val playlistId = InnertubeParsers.extractPlaylistId(uri)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Could not extract playlist ID from URI: $uri")
                )

            runCatchingCancellable {
                api.loadPlaylist(playlistId)
            }.onFailure {
                Log.e(TAG, "loadPlaylistUri error: $it")
            }
        }

    override suspend fun loadAutoPlaylistUri(uri: String?): Result<PlaylistPage> =
        withContext(Dispatchers.IO) {
            if (uri.isNullOrBlank()) return@withContext Result.success(PlaylistPage(emptyList()))

            val id = InnertubeParsers.extractVideoId(uri)
            if (id.isEmpty()) return@withContext Result.success(PlaylistPage(emptyList()))

            runCatchingCancellable {
                api.loadRadio(id)
            }.onFailure {
                Log.e(TAG, "loadAutoPlaylistUri error: $it")
            }
        }

    override suspend fun loadMorePlaylistItems(
        currentPageState: PlaylistPageState,
    ): Result<PlaylistPage> =
        withContext(Dispatchers.IO) {
            val current = currentPageState as? InnertubePageState
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Unsupported PlaylistPageState implementation")
                )

            runCatchingCancellable {
                api.loadMore(current)
            }.onFailure {
                Log.e(TAG, "loadMorePlaylistItems error: $it")
            }
        }

    override suspend fun getSearchSuggestions(query: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val extractor = YoutubeSuggestionExtractor(ServiceList.YouTube)
                extractor.suggestionList(query)
            }
        }

    private fun selectBestThumbnail(thumbnails: List<Image>): String? =
        thumbnails.maxByOrNull { image -> image.height }?.url

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    companion object {
        private const val TAG = "NewPipeMusicRepository"
    }
}
