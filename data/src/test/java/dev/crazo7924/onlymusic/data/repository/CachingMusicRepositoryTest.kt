/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.data.db.OnlyMusicDatabase
import dev.crazo7924.onlymusic.data.di.DatabaseModule
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CachingMusicRepositoryTest {

    private lateinit var database: OnlyMusicDatabase
    private lateinit var repository: CachingMusicRepository
    private val mediaRepository: MediaRepository = mockk()
    private val searchRepository: SearchRepository = mockk()

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OnlyMusicDatabase::class.java)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        DatabaseModule.seedInternalPlaylists(db)
                    }
                }
            )
            .build()

        repository = CachingMusicRepository(
            database = database,
            mediaRepository = mediaRepository,
            searchRepository = searchRepository,
            playlistDao = database.playlistDao(),
            songDao = database.songDao(),
            artistDao = database.artistDao(),
            searchHistoryDao = database.searchHistoryDao(),
            queueStateDao = database.queueStateDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `search returns results from remote without saving to recents`() = runTest {
        val query = "test query"
        val remoteItem = createItem("1", "Remote Song", "Artist")
        every { searchRepository.search(query) } returns flowOf(Result.success(remoteItem))

        val results = repository.search(query).toList()

        assertEquals(1, results.size)
        assertEquals(remoteItem, results[0].getOrNull())
        assertEquals(emptyList<MediaListItem>(), repository.getRecentSongs().first())
    }

    @Test
    fun `saveToRecents stores items most recent first and deduplicates artists`() = runTest {
        val song1 = createItem("s1", "First Song", "Shared Artist")
        val song2 = createItem("s2", "Second Song", "Shared Artist")

        repository.saveToRecents(song1)
        Thread.sleep(5)
        repository.saveToRecents(song2)

        val recent = repository.getRecentSongs().first()
        assertEquals(listOf("s2", "s1"), recent.map { it.id })
        assertEquals(listOf("Shared Artist", "Shared Artist"), recent.map { it.artist })

        // Re-playing song1 moves it back to the top
        Thread.sleep(5)
        repository.saveToRecents(song1)
        val reordered = repository.getRecentSongs().first()
        assertEquals(listOf("s1", "s2"), reordered.map { it.id })

        // Only one Artist row exists for "Shared Artist"
        val artistCount = database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM Artist WHERE name = 'Shared Artist'")
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
        assertEquals(1, artistCount)
    }

    @Test
    fun `saveQueue preserves exact order and restores activeIndex and positionMs`() = runTest {
        val items = listOf(
            createItem("z-last-alpha", "Song Z", "Artist 1"),
            createItem("a-first-alpha", "Song A", "Artist 2"),
            createItem("m-mid-alpha", "Song M", "Artist 1"),
        )

        repository.saveQueue(items, activeIndex = 1, positionMs = 42_500L)

        val savedQueue = repository.getSavedQueue()
        assertNotNull(savedQueue)
        assertEquals(1, savedQueue?.activeIndex)
        assertEquals(42_500L, savedQueue?.positionMs)
        assertEquals(
            listOf("z-last-alpha", "a-first-alpha", "m-mid-alpha"),
            savedQueue?.items?.map { it.id },
        )
    }

    @Test
    fun `saveQueue with empty list clears queue state`() = runTest {
        repository.saveQueue(listOf(createItem("s1", "Song 1", "Artist")), activeIndex = 0, positionMs = 1000L)
        repository.saveQueue(emptyList(), activeIndex = 0, positionMs = 0L)

        assertNull(repository.getSavedQueue())
        assertNull(database.queueStateDao().getQueueState())
    }

    @Test
    fun `recent queries add retrieve and delete in descending timestamp order`() = runTest {
        repository.addRecentQuery(" rock music ")
        Thread.sleep(5)
        repository.addRecentQuery("jazz")

        assertEquals(listOf("jazz", "rock music"), repository.getRecentQueries().first())

        repository.deleteRecentQuery("rock music")
        assertEquals(listOf("jazz"), repository.getRecentQueries().first())
    }

    @Test
    fun `saveToRecents stores multiple artists and replaces stale links`() = runTest {
        val song = createItem("jnXLjwBduvg", "FEEL NOTHING", "The Plot In You").copy(
            artists = listOf(ArtistRef(id = "UC3rg3I7OgjcT8lqydbj4Geg", name = "The Plot In You")),
        )
        repository.saveToRecents(song)

        val collab = song.copy(
            artist = "Artist A, Artist B",
            artists = listOf(
                ArtistRef(id = "UC_A", name = "Artist A"),
                ArtistRef(id = "UC_B", name = "Artist B"),
            ),
        )
        repository.saveToRecents(collab)

        val saved = repository.getRecentSongs().first().single()
        assertEquals(
            setOf(
                ArtistRef(id = "UC_A", name = "Artist A"),
                ArtistRef(id = "UC_B", name = "Artist B"),
            ),
            saved.artists.toSet(),
        )
    }

    @Test
    fun `saveToRecents deduplicates artist by browseId and backfills legacy row`() = runTest {
        val legacySong = createItem("s1", "Song 1", "The Plot In You")
        repository.saveToRecents(legacySong)

        val withBrowseId = legacySong.copy(
            artists = listOf(ArtistRef(id = "UC3rg3I7OgjcT8lqydbj4Geg", name = "The Plot In You")),
        )
        repository.saveToRecents(withBrowseId)

        val renamed = legacySong.copy(
            id = "s2",
            title = "Song 2",
            artist = "The Plot In You Official",
            artists = listOf(ArtistRef(id = "UC3rg3I7OgjcT8lqydbj4Geg", name = "The Plot In You Official")),
        )
        repository.saveToRecents(renamed)

        val artistCount = database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM Artist WHERE browseId = 'UC3rg3I7OgjcT8lqydbj4Geg'")
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
        assertEquals(1, artistCount)
        val stored = database.artistDao().getArtistByBrowseId("UC3rg3I7OgjcT8lqydbj4Geg")
        assertEquals("The Plot In You Official", stored?.name)
    }

    private fun createItem(id: String, title: String, artist: String) = MediaListItem(
        id = id,
        title = title,
        artist = artist,
        infoType = MediaInfoType.STREAM,
        thumbnailUri = "http://thumb/$id",
        mediaUri = "https://music.youtube.com/watch?v=$id",
        duration = 2000L,
    )
}
