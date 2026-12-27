/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.core

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.net.URI

private const val EXTRA_ARTIST_IDS = "dev.crazo7924.onlymusic.extra.ARTIST_IDS"
private const val EXTRA_ARTIST_NAMES = "dev.crazo7924.onlymusic.extra.ARTIST_NAMES"

enum class MediaInfoType {
    STREAM,
    PLAYLIST,
    CHANNEL,
}

data class ArtistRef(
    val id: String? = null,
    val name: String,
)

data class MediaListItem(
    val id: String,
    val title: String?,
    val artist: String? = null,
    val infoType: MediaInfoType,
    val thumbnailUri: String?,
    val mediaUri: String? = null,
    val duration: Long? = 0L,
    val artists: List<ArtistRef> = emptyList(),
)

fun MediaListItem.resolvedArtists(): List<ArtistRef> =
    if (artists.isNotEmpty()) {
        artists
    } else {
        artist?.takeIf { it.isNotBlank() }?.let { listOf(ArtistRef(name = it)) }.orEmpty()
    }

fun MediaListItem.toMediaItem(): MediaItem {
    val mediaItemBuilder = MediaItem.Builder()
    val mediaMetadataBuilder = MediaMetadata.Builder()
    val displayArtist = artist ?: artists.takeIf { it.isNotEmpty() }?.joinToString { it.name }
    mediaItemBuilder.setMediaId(id)
    mediaMetadataBuilder.setArtist(displayArtist)
    mediaMetadataBuilder.setTitle(title)
    mediaMetadataBuilder.setArtworkUri(thumbnailUri?.toUri())
    mediaMetadataBuilder.setDurationMs(duration)
    if (artists.isNotEmpty()) {
        val extras = Bundle().apply {
            putStringArrayList(EXTRA_ARTIST_IDS, ArrayList(artists.map { it.id.orEmpty() }))
            putStringArrayList(EXTRA_ARTIST_NAMES, ArrayList(artists.map { it.name }))
        }
        mediaMetadataBuilder.setExtras(extras)
    }
    mediaItemBuilder.setMediaMetadata(mediaMetadataBuilder.build())
    mediaItemBuilder.setUri(mediaUri?.toUri())
    return mediaItemBuilder.build()
}

fun MediaItem.toMediaListItem(): MediaListItem {
    val extras = this.mediaMetadata.extras
    val ids = extras?.getStringArrayList(EXTRA_ARTIST_IDS).orEmpty()
    val names = extras?.getStringArrayList(EXTRA_ARTIST_NAMES).orEmpty()
    val artists = if (names.isNotEmpty()) {
        names.mapIndexedNotNull { index, name ->
            name.takeIf { it.isNotBlank() }?.let {
                ArtistRef(
                    id = ids.getOrNull(index)?.takeIf { id -> id.isNotBlank() },
                    name = it,
                )
            }
        }
    } else {
        emptyList()
    }
    val displayArtist = this.mediaMetadata.artist?.toString()
        ?: artists.takeIf { it.isNotEmpty() }?.joinToString { it.name }
    return MediaListItem(
        id = this.mediaId,
        title = this.mediaMetadata.title?.toString(),
        artist = displayArtist,
        infoType = MediaInfoType.STREAM,
        thumbnailUri = this.mediaMetadata.artworkUri?.toString(),
        mediaUri = this.localConfiguration?.uri?.toString(),
        duration = this.mediaMetadata.durationMs,
        artists = artists,
    )
}

fun MediaListItem.ytMusicUri(): URI {
    return URI.create("https://music.youtube.com/watch?v=${this.id}")
}
