/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Junction
import androidx.room.Relation
import java.util.UUID

@Entity(primaryKeys = ["playlistId", "songId"], indices = [Index(value = ["songId"])])
data class PlaylistSongsCrossRef(
    val playlistId: UUID,
    val songId: String,
    @ColumnInfo(defaultValue = "0")
    val position: Int = 0,
    @ColumnInfo(defaultValue = "0")
    val addedAt: Long = 0L,
)

data class PlaylistWithSongs(
    @Embedded val playlist: Playlist,
    @Relation(
        parentColumn = "playlistId",
        entityColumn = "songId",
        associateBy = Junction(PlaylistSongsCrossRef::class),
        entity = Song::class,
    )
    val songs: List<SongWithArtists>,
)
