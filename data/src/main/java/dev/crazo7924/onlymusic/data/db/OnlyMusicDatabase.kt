/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.net.URI
import java.util.UUID

@Database(
    version = 4,
    exportSchema = true,
    entities = [
        Playlist::class,
        Song::class,
        Artist::class,
        PlaylistSongsCrossRef::class,
        SongArtistCrossRef::class,
        SearchHistoryEntity::class,
        QueueStateEntity::class,
    ]
)
@TypeConverters(Converters::class)
abstract class OnlyMusicDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun songDao(): SongDao
    abstract fun artistDao(): ArtistDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun queueStateDao(): QueueStateDao
}

class Converters {
    @TypeConverter
    fun uriToString(uri: URI?): String? {
        return uri?.toString()
    }

    @TypeConverter
    fun stringToURI(uri: String?): URI? {
        return uri?.let { URI(it) }
    }

    @TypeConverter
    fun uuidToString(uuid: UUID?): String? {
        return uuid?.toString()
    }

    @TypeConverter
    fun stringToUUID(uuid: String?): UUID? {
        return uuid?.let { UUID.fromString(it) }
    }
}
