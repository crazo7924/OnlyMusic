/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonObject
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.PlaylistPage

internal class YoutubeMusicApi(
    private val client: InnertubeClient,
) {
    suspend fun searchSongs(query: String): List<MediaListItem> {
        val body = JsonObject().apply {
            put("query", query)
            put("params", SEARCH_SONGS_PARAMS)
        }
        return InnertubeParsers.parseSearchSongs(client.post(ENDPOINT_SEARCH, body))
    }

    suspend fun loadRadio(videoId: String): PlaylistPage {
        val playlistId = "$RADIO_PLAYLIST_PREFIX$videoId"
        val body = JsonObject().apply {
            put("videoId", videoId)
            put("playlistId", playlistId)
        }
        return InnertubeParsers.parseRadioPage(
            response = client.post(ENDPOINT_NEXT, body),
            videoId = videoId,
            playlistId = playlistId,
        )
    }

    suspend fun loadPlaylist(playlistId: String): PlaylistPage {
        val browseId = if (playlistId.startsWith(BROWSE_PLAYLIST_PREFIX)) {
            playlistId
        } else {
            "$BROWSE_PLAYLIST_PREFIX$playlistId"
        }
        val body = JsonObject().apply {
            put("browseId", browseId)
        }
        return InnertubeParsers.parsePlaylistPage(
            response = client.post(ENDPOINT_BROWSE, body),
            playlistId = playlistId,
        )
    }

    suspend fun loadMore(pageState: InnertubePageState): PlaylistPage {
        val body = JsonObject().apply {
            put("continuation", pageState.continuation)
        }
        return when (pageState.endpoint) {
            ContinuationEndpoint.NEXT -> InnertubeParsers.parseRadioPage(
                response = client.post(ENDPOINT_NEXT, body),
                videoId = pageState.videoId,
                playlistId = pageState.playlistId,
            )

            ContinuationEndpoint.BROWSE -> InnertubeParsers.parsePlaylistPage(
                response = client.post(ENDPOINT_BROWSE, body),
                playlistId = pageState.playlistId,
            )
        }
    }

    companion object {
        private const val ENDPOINT_SEARCH = "search"
        private const val ENDPOINT_NEXT = "next"
        private const val ENDPOINT_BROWSE = "browse"
        private const val SEARCH_SONGS_PARAMS = "EgWKAQIIAWoKEAMQBBAJEAoQBQ=="
        private const val RADIO_PLAYLIST_PREFIX = "RDAMVM"
        private const val BROWSE_PLAYLIST_PREFIX = "VL"
    }
}
