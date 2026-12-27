/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data

import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.data.db.SongWithArtists

fun SongWithArtists.toMediaListItem(): MediaListItem {
    val artistRefs = this.artists.map { ArtistRef(id = it.browseId, name = it.name) }
    return MediaListItem(
        id = this.song.songId,
        title = this.song.title,
        artist = artistRefs.joinToString { it.name },
        infoType = MediaInfoType.STREAM, // It is always a Song
        thumbnailUri = this.song.artworkUri?.toString(),
        mediaUri = this.song.uri.toString(),
        duration = this.song.duration,
        artists = artistRefs,
    )
}
