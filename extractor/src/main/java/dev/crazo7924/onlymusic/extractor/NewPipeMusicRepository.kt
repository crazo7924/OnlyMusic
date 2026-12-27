/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor

import android.util.Log
import androidx.core.net.toUri
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.PlaylistPage
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeMixPlaylistExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeMusicSearchExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeSuggestionExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubePlaylistLinkHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import javax.inject.Inject
import javax.inject.Singleton

private const val MILLIS_PER_SECOND = 1000L

@Singleton
class NewPipeMusicRepository @Inject constructor() : MediaRepository, SearchRepository {

    private data class PagingState(
        val extractor: ListExtractor<out InfoItem>,
        val page: ListExtractor.InfoItemsPage<out InfoItem>,
    ) : PlaylistPageState

    init {
        NewPipe.init(DownloaderImpl)
        YoutubeParsingHelper.setConsentAccepted(true)
    }

    override fun search(query: String): Flow<Result<MediaListItem>> =
        flow {
            val linkHandler = YoutubeSearchQueryHandlerFactory.getInstance().fromQuery(
                query,
                listOf(MUSIC_SONGS),
                ""
            )
            val extractor = YoutubeMusicSearchExtractor(
                ServiceList.YouTube,
                linkHandler
            )

            Log.d(TAG, "search: About to call fetchPage()")
            val fetchPageResult = runCatchingCancellable {
                extractor.fetchPage()
            }

            fetchPageResult.onFailure {
                Log.e(TAG, "search fetch error: $it")
                emit(Result.failure(it))
                return@flow
            }

            val itemsResult = runCatchingCancellable {
                extractor.initialPage.items
            }

            val items = itemsResult.getOrElse {
                Log.e(TAG, "search failure: $it")
                emit(Result.failure(it))
                return@flow
            }

            Log.d(TAG, "search results count: ${items.size}")
            if (items.isEmpty()) Log.w(TAG, "No results")
            items.forEach { item ->
                if (item !is StreamInfoItem) {
                    emit(Result.failure(IllegalStateException("Got an unexpected InfoItem type in search results")))
                } else {
                    emit(Result.success(item.toMediaListItem()))
                }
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
                            id = extractVideoId(loaded.url),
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
            val youtubeService = ServiceList.YouTube
            val playListExtractor = runCatchingCancellable {
                youtubeService.getPlaylistExtractor(uri)
            }.getOrElse {
                return@withContext Result.failure(it)
            }

            val initialPage = runCatchingCancellable {
                playListExtractor.fetchPage()
                playListExtractor.initialPage
            }.getOrElse {
                Log.e(TAG, "loadPlaylistUri fetch error: $it")
                return@withContext Result.failure(it)
            }

            Result.success(
                PlaylistPage(
                    items = initialPage.items.map { it.toMediaListItem() },
                    nextPageState = if (initialPage.hasNextPage()) {
                        PagingState(playListExtractor, initialPage)
                    } else {
                        null
                    },
                )
            )
        }

    override suspend fun loadAutoPlaylistUri(uri: String?): Result<PlaylistPage> =
        withContext(Dispatchers.IO) {
            if (uri.isNullOrBlank()) return@withContext Result.success(PlaylistPage(emptyList()))

            val id = extractVideoId(uri)
            if (id.isEmpty()) return@withContext Result.success(PlaylistPage(emptyList()))

            val youtubeService = ServiceList.YouTube
            val playListExtractor = runCatchingCancellable {
                YoutubeMixPlaylistExtractor(
                    youtubeService,
                    YoutubePlaylistLinkHandlerFactory.getInstance().fromUrl(
                        "https://music.youtube.com/watch?v=$id&list=RD$id"
                    )
                )
            }.getOrElse {
                Log.e(TAG, "loadAutoPlaylistUri init error: $it")
                return@withContext Result.failure(it)
            }

            val initialPage = runCatchingCancellable {
                playListExtractor.fetchPage()
                playListExtractor.initialPage
            }.getOrElse {
                Log.e(TAG, "loadAutoPlaylistUri fetch error: $it")
                return@withContext Result.failure(it)
            }

            Result.success(
                PlaylistPage(
                    items = initialPage.items.map { it.toMediaListItem() },
                    nextPageState = if (initialPage.hasNextPage()) {
                        PagingState(playListExtractor, initialPage)
                    } else {
                        null
                    },
                )
            )
        }

    override suspend fun loadMorePlaylistItems(
        currentPageState: PlaylistPageState,
    ): Result<PlaylistPage> =
        withContext(Dispatchers.IO) {
            val current = currentPageState as? PagingState
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Unsupported PlaylistPageState implementation")
                )
            if (!current.page.hasNextPage()) {
                return@withContext Result.success(PlaylistPage(emptyList()))
            }

            val nextPage = runCatchingCancellable {
                current.extractor.getPage(current.page.nextPage)
            }.getOrElse {
                Log.e(TAG, "loadMorePlaylistItems error: $it")
                return@withContext Result.failure(it)
            }

            Result.success(
                PlaylistPage(
                    items = nextPage.items.filterIsInstance<StreamInfoItem>().map { it.toMediaListItem() },
                    nextPageState = if (nextPage.hasNextPage()) {
                        current.copy(page = nextPage)
                    } else {
                        null
                    },
                )
            )
        }

    private fun StreamInfoItem.toMediaListItem(): MediaListItem = MediaListItem(
        id = extractVideoId(url),
        title = name,
        artist = uploaderName,
        infoType = infoType.toMediaInfoType(),
        thumbnailUri = selectBestThumbnail(thumbnails),
        mediaUri = url, // watch page URL; resolved lazily at playback time
        duration = duration.coerceAtLeast(0L) * MILLIS_PER_SECOND,
    )

    private fun InfoType.toMediaInfoType(): MediaInfoType = when (this) {
        InfoType.PLAYLIST -> MediaInfoType.PLAYLIST
        InfoType.CHANNEL -> MediaInfoType.CHANNEL
        else -> MediaInfoType.STREAM
    }

    override suspend fun getSearchSuggestions(query: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val extractor = YoutubeSuggestionExtractor(ServiceList.YouTube)
                extractor.suggestionList(query)
            }
        }

    private fun extractVideoId(url: String): String {
        val parsed = runCatching { url.toUri() }.getOrNull()
        val fromParam = parsed?.getQueryParameter("v")
        if (!fromParam.isNullOrBlank()) return fromParam
        val host = parsed?.host.orEmpty()
        if (host.contains("youtu.be")) {
            return parsed?.lastPathSegment.orEmpty()
        }
        return url.substringAfter("?v=", "").substringBefore("&").ifBlank { url }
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
