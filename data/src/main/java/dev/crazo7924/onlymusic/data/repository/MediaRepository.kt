/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.repository

import dev.crazo7924.onlymusic.core.MediaListItem
import kotlinx.coroutines.flow.Flow

interface MediaRepository {
    suspend fun loadMediaUri(uri: String?): Result<MediaListItem>
    fun loadPlaylistUri(uri: String?): Flow<Result<MediaListItem>>
    fun loadAutoPlaylistUri(uri: String?): Flow<Result<MediaListItem>>
    fun loadMorePlaylistItems(): Flow<Result<MediaListItem>>
}
