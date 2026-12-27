/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.crazo7924.onlymusic.data.db.ArtistDao
import dev.crazo7924.onlymusic.data.db.OnlyMusicDatabase
import dev.crazo7924.onlymusic.data.db.PlaylistDao
import dev.crazo7924.onlymusic.data.db.QueueStateDao
import dev.crazo7924.onlymusic.data.db.SearchHistoryDao
import dev.crazo7924.onlymusic.data.db.SongDao
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Suppress("MaxLineLength")
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `SongArtistCrossRef` (`songId` TEXT NOT NULL, `artistId` TEXT NOT NULL, PRIMARY KEY(`songId`, `artistId`))"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_SongArtistCrossRef_artistId` ON `SongArtistCrossRef` (`artistId`)"
            )
        }
    }

    @Suppress("MaxLineLength")
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`query`))"
            )
        }
    }

    @Suppress("MaxLineLength")
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `PlaylistSongsCrossRef` ADD COLUMN `position` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE `PlaylistSongsCrossRef` ADD COLUMN `addedAt` INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `queue_state` (`id` INTEGER NOT NULL, `activeIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO `SongArtistCrossRef` (`songId`, `artistId`)
                SELECT scr.`songId`, (
                    SELECT a2.`artistId` FROM `Artist` a2 WHERE a2.`name` = a1.`name` ORDER BY a2.`artistId` LIMIT 1
                )
                FROM `SongArtistCrossRef` scr
                INNER JOIN `Artist` a1 ON a1.`artistId` = scr.`artistId`
                WHERE a1.`artistId` != (
                    SELECT a2.`artistId` FROM `Artist` a2 WHERE a2.`name` = a1.`name` ORDER BY a2.`artistId` LIMIT 1
                )
                """.trimIndent()
            )
            db.execSQL(
                "DELETE FROM `SongArtistCrossRef` WHERE `artistId` NOT IN (SELECT MIN(`artistId`) FROM `Artist` GROUP BY `name`)"
            )
            db.execSQL(
                "DELETE FROM `Artist` WHERE `artistId` NOT IN (SELECT MIN(`artistId`) FROM `Artist` GROUP BY `name`)"
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_Artist_name` ON `Artist` (`name`)"
            )
            db.execSQL(
                "UPDATE `Playlist` SET `uri` = NULL WHERE `name` = 'queue' AND `playlistType` = 'INTERNAL'"
            )
        }
    }

    @Suppress("MaxLineLength")
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `Artist` ADD COLUMN `browseId` TEXT"
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_Artist_browseId` ON `Artist` (`browseId`)"
            )
        }
    }

    internal fun seedInternalPlaylists(db: SupportSQLiteDatabase) {
        listOf("liked", "recent", "queue").forEach { name ->
            db.execSQL(
                """
                INSERT INTO `Playlist` (`playlistId`, `name`, `uri`, `playlistType`)
                SELECT ?, ?, NULL, 'INTERNAL'
                WHERE NOT EXISTS (
                    SELECT 1 FROM `Playlist` WHERE `name` = ? AND `playlistType` = 'INTERNAL'
                )
                """.trimIndent(),
                arrayOf(UUID.randomUUID().toString(), name, name),
            )
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): OnlyMusicDatabase {
        return Room.databaseBuilder(
            context,
            OnlyMusicDatabase::class.java,
            "only-music-database",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        seedInternalPlaylists(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        seedInternalPlaylists(db)
                    }
                }
            )
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()
    }

    @Provides
    fun providePlaylistDao(database: OnlyMusicDatabase): PlaylistDao {
        return database.playlistDao()
    }

    @Provides
    fun provideSongDao(database: OnlyMusicDatabase): SongDao {
        return database.songDao()
    }

    @Provides
    fun provideArtistDao(database: OnlyMusicDatabase): ArtistDao {
        return database.artistDao()
    }

    @Provides
    fun provideSearchHistoryDao(database: OnlyMusicDatabase): SearchHistoryDao {
        return database.searchHistoryDao()
    }

    @Provides
    fun provideQueueStateDao(database: OnlyMusicDatabase): QueueStateDao {
        return database.queueStateDao()
    }
}
