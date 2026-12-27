/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import dev.crazo7924.onlymusic.data.di.DatabaseModule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnlyMusicDatabaseMigrationTest {

    @Suppress("MaxLineLength")
    @Test
    fun `migration 3 to 4 validates schema deduplicates artists and preserves links`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration-test-3-to-4.db"
        context.deleteDatabase(dbName)

        // Create a v3 database using exact v3 schema SQL
        val callback = object : SupportSQLiteOpenHelper.Callback(3) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `Playlist` (`playlistId` TEXT NOT NULL, `name` TEXT NOT NULL, `uri` TEXT, `playlistType` TEXT NOT NULL, PRIMARY KEY(`playlistId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Song` (`songId` TEXT NOT NULL, `title` TEXT NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `duration` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Artist` (`artistId` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`artistId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `PlaylistSongsCrossRef` (`playlistId` TEXT NOT NULL, `songId` TEXT NOT NULL, PRIMARY KEY(`playlistId`, `songId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlaylistSongsCrossRef_songId` ON `PlaylistSongsCrossRef` (`songId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `SongArtistCrossRef` (`songId` TEXT NOT NULL, `artistId` TEXT NOT NULL, PRIMARY KEY(`songId`, `artistId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_SongArtistCrossRef_artistId` ON `SongArtistCrossRef` (`artistId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`query`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '61c9201fba94df22bdfacef79c6ddd2b')")

                // Seed duplicate artists linked to two songs + a queue playlist with legacy URI
                val queueId = "00000000-0000-0000-0000-000000000001"
                val artistId1 = "00000000-0000-0000-0000-000000000011"
                val artistId2 = "00000000-0000-0000-0000-000000000012"
                db.execSQL("INSERT INTO Playlist VALUES ('$queueId', 'queue', 'queue://1/5000', 'INTERNAL')")
                db.execSQL("INSERT INTO Song VALUES ('s1', 'Song 1', 'https://music.youtube.com/watch?v=s1', NULL, 1000)")
                db.execSQL("INSERT INTO Song VALUES ('s2', 'Song 2', 'https://music.youtube.com/watch?v=s2', NULL, 2000)")
                db.execSQL("INSERT INTO Artist VALUES ('$artistId1', 'Dup Artist')")
                db.execSQL("INSERT INTO Artist VALUES ('$artistId2', 'Dup Artist')")
                db.execSQL("INSERT INTO SongArtistCrossRef VALUES ('s1', '$artistId1')")
                db.execSQL("INSERT INTO SongArtistCrossRef VALUES ('s2', '$artistId2')")
                db.execSQL("INSERT INTO PlaylistSongsCrossRef VALUES ('$queueId', 's1')")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        helper.writableDatabase.close()

        // Open with Room v5 chaining MIGRATION_3_4 and MIGRATION_4_5 (triggers strict schema verification)
        val migratedDb = Room.databaseBuilder(context, OnlyMusicDatabase::class.java, dbName)
            .addMigrations(DatabaseModule.MIGRATION_3_4, DatabaseModule.MIGRATION_4_5)
            .build()

        try {
            val artistCount = migratedDb.openHelper.readableDatabase
                .query("SELECT COUNT(*) FROM Artist WHERE name = 'Dup Artist'")
                .use { cursor ->
                    cursor.moveToFirst()
                    cursor.getInt(0)
                }
            assertEquals(1, artistCount)

            val linkCount = migratedDb.openHelper.readableDatabase
                .query("SELECT COUNT(*) FROM SongArtistCrossRef")
                .use { cursor ->
                    cursor.moveToFirst()
                    cursor.getInt(0)
                }
            assertEquals(2, linkCount)

            val queueUri = migratedDb.openHelper.readableDatabase
                .query("SELECT uri FROM Playlist WHERE playlistId = '00000000-0000-0000-0000-000000000001'")
                .use { cursor ->
                    cursor.moveToFirst()
                    if (cursor.isNull(0)) null else cursor.getString(0)
                }
            assertNull(queueUri)

            val songs = migratedDb.playlistDao().getQueueSongsOrdered()
            assertEquals(listOf("s1"), songs.map { it.song.songId })
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Suppress("MaxLineLength")
    @Test
    fun `migration 4 to 5 adds nullable unique browseId column and preserves existing rows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration-test-4-to-5.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(4) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `Playlist` (`playlistId` TEXT NOT NULL, `name` TEXT NOT NULL, `uri` TEXT, `playlistType` TEXT NOT NULL, PRIMARY KEY(`playlistId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Song` (`songId` TEXT NOT NULL, `title` TEXT NOT NULL, `uri` TEXT NOT NULL, `artworkUri` TEXT, `duration` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `Artist` (`artistId` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`artistId`))")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_Artist_name` ON `Artist` (`name`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `PlaylistSongsCrossRef` (`playlistId` TEXT NOT NULL, `songId` TEXT NOT NULL, `position` INTEGER NOT NULL DEFAULT 0, `addedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`playlistId`, `songId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_PlaylistSongsCrossRef_songId` ON `PlaylistSongsCrossRef` (`songId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `SongArtistCrossRef` (`songId` TEXT NOT NULL, `artistId` TEXT NOT NULL, PRIMARY KEY(`songId`, `artistId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_SongArtistCrossRef_artistId` ON `SongArtistCrossRef` (`artistId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`query`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `queue_state` (`id` INTEGER NOT NULL, `activeIndex` INTEGER NOT NULL, `positionMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'd5d2e7e0105b168176afb7d7f07f6f69')")

                db.execSQL("INSERT INTO Artist VALUES ('00000000-0000-0000-0000-000000000011', 'Artist One')")
                db.execSQL("INSERT INTO Artist VALUES ('00000000-0000-0000-0000-000000000012', 'Artist Two')")
                db.execSQL("INSERT INTO Song VALUES ('s1', 'Song 1', 'https://music.youtube.com/watch?v=s1', NULL, 1000)")
                db.execSQL("INSERT INTO SongArtistCrossRef VALUES ('s1', '00000000-0000-0000-0000-000000000011')")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, OnlyMusicDatabase::class.java, dbName)
            .addMigrations(DatabaseModule.MIGRATION_4_5)
            .build()

        try {
            val artist = migratedDb.artistDao().getArtistByName("Artist One")
            assertEquals("Artist One", artist?.name)
            assertNull(artist?.browseId)

            val artistTwo = migratedDb.artistDao().getArtistByName("Artist Two")
            assertEquals("Artist Two", artistTwo?.name)
            assertNull(artistTwo?.browseId)

            val linkCount = migratedDb.openHelper.readableDatabase
                .query("SELECT COUNT(*) FROM SongArtistCrossRef WHERE songId = 's1'")
                .use { cursor ->
                    cursor.moveToFirst()
                    cursor.getInt(0)
                }
            assertEquals(1, linkCount)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
