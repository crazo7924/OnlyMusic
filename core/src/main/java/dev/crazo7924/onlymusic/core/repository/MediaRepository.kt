/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.core.repository

import dev.crazo7924.onlymusic.core.MediaListItem
/**
 * Opaque pagination handle returned by [MediaRepository] and passed back to load the next page.
 */
interface PlaylistPageState

data class PlaylistPage(
    val items: List<MediaListItem>,
    val nextPageState: PlaylistPageState? = null,
)

interface MediaRepository {
    suspend fun loadMediaUri(uri: String?): Result<MediaListItem>
    suspend fun loadPlaylistUri(uri: String?): Result<PlaylistPage>
    suspend fun loadAutoPlaylistUri(uri: String?): Result<PlaylistPage>
    suspend fun loadMorePlaylistItems(currentPageState: PlaylistPageState): Result<PlaylistPage>
}
