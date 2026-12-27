/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.repository

import android.util.Log
import androidx.core.net.toUri
import dev.crazo7924.onlymusic.core.DownloaderImpl
import dev.crazo7924.onlymusic.core.MediaListItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

private const val CHUNK_SIZE = 5
private const val MILLIS_PER_SECOND = 1000L

@Singleton
class NewPipeMusicRepository @Inject constructor() : MediaRepository, SearchRepository {

    private var currentExtractor: ListExtractor<out InfoItem>? = null
    private var currentPage: ListExtractor.InfoItemsPage<out InfoItem>? = null

    init {
        NewPipe.init(DownloaderImpl)
        YoutubeParsingHelper.setConsentAccepted(true)
    }

    override suspend fun search(query: String): Flow<Result<MediaListItem>> =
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
                    emit(
                        Result.success(
                            MediaListItem(
                                id = extractVideoId(item.url),
                                title = item.name,
                                artist = item.uploaderName,
                                infoType = item.infoType,
                                thumbnailUri = selectBestThumbnail(item.thumbnails),
                                mediaUri = item.url, // not actual media uri so that search results show up quickly
                                duration = item.duration.coerceAtLeast(0L) * MILLIS_PER_SECOND
                            )
                        )
                    )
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
                            infoType = InfoType.STREAM,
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

    override suspend fun loadPlaylistUri(uri: String?): Flow<Result<MediaListItem>> = flow {
        val youtubeService = ServiceList.YouTube
        val initOutcome = runCatchingCancellable { youtubeService.getPlaylistExtractor(uri) }
        val playListExtractor = initOutcome.getOrElse {
            emit(Result.failure(it))
            return@flow
        }

        val outcome = runCatchingCancellable { playListExtractor.fetchPage() }

        outcome.onFailure {
            Log.e(TAG, "loadPlaylistUri fetch error: $it")
            emit(Result.failure(it))
            return@flow
        }

        currentExtractor = playListExtractor
        currentPage = playListExtractor.initialPage

        playListExtractor.initialPage.items.chunked(CHUNK_SIZE).forEach { batch ->
            coroutineScope {
                val deferredResults = batch.map { item ->
                    async { loadMediaUri(item.url) }
                }
                deferredResults.awaitAll().forEach { result ->
                    emit(result)
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun loadAutoPlaylistUri(uri: String?): Flow<Result<MediaListItem>> =
        flow {
            if (uri.isNullOrBlank()) return@flow

            val id = extractVideoId(uri)
            if (id.isEmpty()) return@flow

            val youtubeService = ServiceList.YouTube
            val initOutcome = runCatchingCancellable {
                YoutubeMixPlaylistExtractor(
                    youtubeService,
                    YoutubePlaylistLinkHandlerFactory.getInstance().fromUrl(
                        "https://music.youtube.com/watch?v=$id&list=RD$id"
                    )
                )
            }
            val playListExtractor = initOutcome.getOrElse {
                Log.e(TAG, "loadAutoPlaylistUri init error: $it")
                emit(Result.failure(it))
                return@flow
            }

            val outcome = runCatchingCancellable { playListExtractor.fetchPage() }
            outcome.onFailure {
                Log.e(TAG, "loadAutoPlaylistUri fetch error: $it")
                emit(Result.failure(it))
                return@flow
            }

            currentExtractor = playListExtractor
            currentPage = playListExtractor.initialPage

            playListExtractor.initialPage.items.chunked(CHUNK_SIZE).forEach { batch ->
                coroutineScope {
                    val deferredResults = batch.map { item ->
                        async { loadMediaUri(item.url) }
                    }
                    deferredResults.awaitAll().forEach { result ->
                        emit(result)
                    }
                }
            }
        }.flowOn(Dispatchers.IO)

    override suspend fun loadMorePlaylistItems(): Flow<Result<MediaListItem>> =
        flow {
            val extractor = currentExtractor ?: return@flow
            val page = currentPage ?: return@flow

            if (!page.hasNextPage()) return@flow

            val outcome = runCatchingCancellable { extractor.getPage(page.nextPage) }
            val nextPage = outcome.getOrElse {
                Log.e(TAG, "loadMorePlaylistItems error: $it")
                emit(Result.failure(it))
                return@flow
            }

            currentPage = nextPage

            nextPage.items.chunked(CHUNK_SIZE).forEach { batch ->
                coroutineScope {
                    val deferredResults = batch.map { item ->
                        async { loadMediaUri(item.url) }
                    }
                    deferredResults.awaitAll().forEach { result ->
                        emit(result)
                    }
                }
            }
        }.flowOn(Dispatchers.IO)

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
