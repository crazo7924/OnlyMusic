/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

import java.util.UUID

@Dao
interface ArtistDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtist(artist: Artist)

    @Query("SELECT * FROM Artist WHERE name = :name LIMIT 1")
    suspend fun getArtistByName(name: String): Artist?

    @Query("SELECT * FROM Artist WHERE browseId = :browseId LIMIT 1")
    suspend fun getArtistByBrowseId(browseId: String): Artist?

    @Query("UPDATE Artist SET browseId = :browseId WHERE artistId = :artistId")
    suspend fun updateArtistBrowseId(artistId: UUID, browseId: String)

    @Query("UPDATE Artist SET name = :name WHERE artistId = :artistId")
    suspend fun updateArtistName(artistId: UUID, name: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongArtistCrossRef(crossRef: SongArtistCrossRef)

    @Query("DELETE FROM SongArtistCrossRef WHERE songId = :songId")
    suspend fun deleteSongArtistCrossRefs(songId: String)
}
