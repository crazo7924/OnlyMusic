/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.data.repository

import android.util.Log
import androidx.room.withTransaction
import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.resolvedArtists
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.core.ytMusicUri
import dev.crazo7924.onlymusic.data.db.Artist
import dev.crazo7924.onlymusic.data.db.ArtistDao
import dev.crazo7924.onlymusic.data.db.OnlyMusicDatabase
import dev.crazo7924.onlymusic.data.db.PlaylistDao
import dev.crazo7924.onlymusic.data.db.PlaylistSongsCrossRef
import dev.crazo7924.onlymusic.data.db.QueueStateDao
import dev.crazo7924.onlymusic.data.db.QueueStateEntity
import dev.crazo7924.onlymusic.data.db.SearchHistoryDao
import dev.crazo7924.onlymusic.data.db.SearchHistoryEntity
import dev.crazo7924.onlymusic.data.db.Song
import dev.crazo7924.onlymusic.data.db.SongArtistCrossRef
import dev.crazo7924.onlymusic.data.db.SongDao
import dev.crazo7924.onlymusic.data.toMediaListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

@Suppress("LongParameterList")
@Singleton
class CachingMusicRepository @Inject constructor(
    private val database: OnlyMusicDatabase,
    private val mediaRepository: MediaRepository,
    private val searchRepository: SearchRepository,
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val queueStateDao: QueueStateDao,
) : MusicRepository,
    MediaRepository by mediaRepository,
    SearchRepository by searchRepository {

    private suspend fun upsertSongWithArtist(mediaListItem: MediaListItem): Song {
        val song = Song(
            songId = mediaListItem.id,
            title = mediaListItem.title ?: "",
            uri = mediaListItem.ytMusicUri(),
            artworkUri = mediaListItem.thumbnailUri?.let { runCatching { URI.create(it) }.getOrNull() },
            duration = mediaListItem.duration ?: 0L,
        )
        songDao.upsertSong(song)

        artistDao.deleteSongArtistCrossRefs(song.songId)
        mediaListItem.resolvedArtists().forEach { artistRef ->
            val artist = resolveOrInsertArtist(artistRef) ?: return@forEach
            artistDao.insertSongArtistCrossRef(
                SongArtistCrossRef(
                    songId = song.songId,
                    artistId = artist.artistId,
                )
            )
        }
        return song
    }

    private suspend fun resolveOrInsertArtist(artistRef: ArtistRef): Artist? {
        val browseId = artistRef.id?.takeIf { it.isNotBlank() }
        if (browseId != null) {
            val byBrowseId = artistDao.getArtistByBrowseId(browseId)
            if (byBrowseId != null) {
                if (byBrowseId.name != artistRef.name && artistDao.getArtistByName(artistRef.name) == null) {
                    artistDao.updateArtistName(byBrowseId.artistId, artistRef.name)
                }
                return artistDao.getArtistByBrowseId(browseId)
            }
            val byName = artistDao.getArtistByName(artistRef.name)
            if (byName != null) {
                if (byName.browseId == null) {
                    artistDao.updateArtistBrowseId(byName.artistId, browseId)
                }
                return artistDao.getArtistByName(artistRef.name)
            }
            artistDao.insertArtist(Artist(name = artistRef.name, browseId = browseId))
            return artistDao.getArtistByBrowseId(browseId) ?: artistDao.getArtistByName(artistRef.name)
        }
        artistDao.insertArtist(Artist(name = artistRef.name))
        return artistDao.getArtistByName(artistRef.name)
    }

    override suspend fun saveToRecents(mediaListItem: MediaListItem) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val recentPlaylistId = playlistDao.getRecentPlaylistId()
                ?: playlistDao.upsertInternalPlaylist("recent")

            val song = upsertSongWithArtist(mediaListItem)
            playlistDao.upsertSongToPlaylist(
                PlaylistSongsCrossRef(
                    playlistId = recentPlaylistId,
                    songId = song.songId,
                    addedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    override suspend fun saveQueue(items: List<MediaListItem>, activeIndex: Int, positionMs: Long) =
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val queuePlaylistId = playlistDao.getQueuePlaylistId()
                    ?: playlistDao.upsertInternalPlaylist("queue")

                playlistDao.clearPlaylistSongs(queuePlaylistId)

                if (items.isEmpty()) {
                    queueStateDao.clearQueueState()
                    return@withTransaction
                }

                val clampedIndex = activeIndex.coerceIn(0, items.lastIndex)
                queueStateDao.upsertQueueState(
                    QueueStateEntity(
                        activeIndex = clampedIndex,
                        positionMs = positionMs.coerceAtLeast(0L),
                    )
                )

                val now = System.currentTimeMillis()
                items.forEachIndexed { index, mediaListItem ->
                    val song = upsertSongWithArtist(mediaListItem)
                    playlistDao.upsertSongToPlaylist(
                        PlaylistSongsCrossRef(
                            playlistId = queuePlaylistId,
                            songId = song.songId,
                            position = index,
                            addedAt = now,
                        )
                    )
                }
            }
        }

    override suspend fun getSavedQueue(): SavedQueueState? = withContext(Dispatchers.IO) {
        val items = playlistDao.getQueueSongsOrdered().map { it.toMediaListItem() }
        if (items.isEmpty()) return@withContext null

        val state = queueStateDao.getQueueState()
        SavedQueueState(
            items = items,
            activeIndex = (state?.activeIndex ?: 0).coerceIn(0, items.lastIndex),
            positionMs = (state?.positionMs ?: 0L).coerceAtLeast(0L),
        )
    }

    override fun getRecentSongs(): Flow<List<MediaListItem>> {
        Log.d(TAG, "getRecentSongs: about to fetch")
        return playlistDao.getRecentSongsOrdered().map { songList ->
            val songs = songList.map { it.toMediaListItem() }
            Log.d(TAG, "getRecentSongs: ${songs.size} found")
            songs
        }.flowOn(Dispatchers.IO)
    }

    override fun getRecentQueries(): Flow<List<String>> {
        return searchHistoryDao.getRecentQueries()
    }

    override suspend fun addRecentQuery(query: String) {
        if (query.isNotBlank()) {
            withContext(Dispatchers.IO) {
                searchHistoryDao.insertOrUpdateQuery(
                    SearchHistoryEntity(
                        query = query.trim(),
                        timestamp = System.currentTimeMillis(),
                    )
                )
            }
        }
    }

    override suspend fun deleteRecentQuery(query: String) {
        withContext(Dispatchers.IO) {
            searchHistoryDao.deleteQuery(query)
        }
    }

    companion object {
        private const val TAG: String = "CachingMusicRepository"
    }
}
