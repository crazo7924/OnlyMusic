/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.core

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.net.URI

enum class MediaInfoType {
    STREAM,
    PLAYLIST,
    CHANNEL,
}

data class MediaListItem(
    val id: String,
    val title: String?,
    val artist: String? = null,
    val infoType: MediaInfoType,
    val thumbnailUri: String?,
    val mediaUri: String? = null,
    val duration: Long? = 0L,
)

fun MediaListItem.toMediaItem(): MediaItem {
    val mediaItemBuilder = MediaItem.Builder()
    val mediaMetadataBuilder = MediaMetadata.Builder()
    mediaItemBuilder.setMediaId(id)
    mediaMetadataBuilder.setArtist(artist)
    mediaMetadataBuilder.setTitle(title)
    mediaMetadataBuilder.setArtworkUri(thumbnailUri?.toUri())
    mediaMetadataBuilder.setDurationMs(duration)
    mediaItemBuilder.setMediaMetadata(mediaMetadataBuilder.build())
    mediaItemBuilder.setUri(mediaUri?.toUri())
    return mediaItemBuilder.build()
}

fun MediaItem.toMediaListItem(): MediaListItem {
    return MediaListItem(
        id = this.mediaId,
        title = this.mediaMetadata.title?.toString(),
        artist = this.mediaMetadata.artist?.toString(),
        infoType = MediaInfoType.STREAM,
        thumbnailUri = this.mediaMetadata.artworkUri?.toString(),
        mediaUri = this.localConfiguration?.uri?.toString(),
        duration = this.mediaMetadata.durationMs
    )
}

fun MediaListItem.ytMusicUri(): URI {
    return URI.create("https://music.youtube.com/watch?v=${this.id}")
}
