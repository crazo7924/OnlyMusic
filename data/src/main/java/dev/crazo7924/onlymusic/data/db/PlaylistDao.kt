/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.net.URI
import java.util.UUID

@Suppress("TooManyFunctions")
@Dao
interface PlaylistDao {
    @Transaction
    @Query("Select * from Playlist where name = 'liked' and playlistType = 'INTERNAL'")
    fun getLikedSongs(): Flow<PlaylistWithSongs?>

    @Transaction
    @Query("Select * from Playlist where name = 'recent' and playlistType = 'INTERNAL'")
    fun getRecentSongs(): Flow<PlaylistWithSongs?>

    @Transaction
    @Query(
        """
        SELECT Song.* FROM Song
        INNER JOIN PlaylistSongsCrossRef ON Song.songId = PlaylistSongsCrossRef.songId
        INNER JOIN Playlist ON Playlist.playlistId = PlaylistSongsCrossRef.playlistId
        WHERE Playlist.name = 'recent' AND Playlist.playlistType = 'INTERNAL'
        ORDER BY PlaylistSongsCrossRef.addedAt DESC
        """
    )
    fun getRecentSongsOrdered(): Flow<List<SongWithArtists>>

    @Query("Select playlistId from Playlist where name = 'recent' and playlistType = 'INTERNAL'")
    suspend fun getRecentPlaylistId(): UUID?

    @Query("Select playlistId from Playlist where name = 'liked' and playlistType = 'INTERNAL'")
    suspend fun getLikedPlaylistId(): UUID?

    @Transaction
    @Query("Select * from Playlist where name = 'queue' and playlistType = 'INTERNAL'")
    suspend fun getQueueSongs(): PlaylistWithSongs?

    @Transaction
    @Query(
        """
        SELECT Song.* FROM Song
        INNER JOIN PlaylistSongsCrossRef ON Song.songId = PlaylistSongsCrossRef.songId
        INNER JOIN Playlist ON Playlist.playlistId = PlaylistSongsCrossRef.playlistId
        WHERE Playlist.name = 'queue' AND Playlist.playlistType = 'INTERNAL'
        ORDER BY PlaylistSongsCrossRef.position ASC
        """
    )
    suspend fun getQueueSongsOrdered(): List<SongWithArtists>

    @Query("Select playlistId from Playlist where name = 'queue' and playlistType = 'INTERNAL'")
    suspend fun getQueuePlaylistId(): UUID?

    @Query("Select playlistId from Playlist where name = :name and playlistType = 'INTERNAL'")
    suspend fun getInternalPlaylistId(name: String): UUID?

    @Query("Delete from PlaylistSongsCrossRef where playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: UUID)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylist(playlist: Playlist)

    @Upsert
    suspend fun upsertPlaylist(playlist: Playlist)

    @Transaction
    suspend fun upsertInternalPlaylist(name: String, uri: URI? = null): UUID {
        var playlistId = getInternalPlaylistId(name)
        if (playlistId == null) {
            val newId = UUID.randomUUID()
            insertPlaylist(
                Playlist(
                    playlistId = newId,
                    name = name,
                    uri = uri,
                    playlistType = PlaylistType.INTERNAL,
                )
            )
            playlistId = newId
        }
        return playlistId
    }

    @Transaction
    suspend fun upsertInternalPlaylists() {
        upsertInternalPlaylist("liked")
        upsertInternalPlaylist("recent")
        upsertInternalPlaylist("queue")
    }

    @Upsert
    suspend fun upsertSongToPlaylist(playlistSongsCrossRef: PlaylistSongsCrossRef)

    @Transaction
    @Query("Select * from Playlist where playlistId = :id")
    fun getPlaylist(id: UUID): Flow<PlaylistWithSongs?>
}
