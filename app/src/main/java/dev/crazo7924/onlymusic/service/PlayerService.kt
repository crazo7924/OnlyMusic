/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.TaskStackBuilder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.toMediaItem
import dev.crazo7924.onlymusic.core.toMediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState
import dev.crazo7924.onlymusic.data.repository.QueueRepository
import dev.crazo7924.onlymusic.data.repository.RecentsRepository
import dev.crazo7924.onlymusic.ui.main.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@AndroidEntryPoint
class PlayerService : MediaSessionService() {

    companion object {
        const val TAG = "PlayerService"

        // Custom SessionCommands
        val COMMAND_LOAD_STREAM_URI =
            SessionCommand("dev.crazo7924.onlymusic.player.LOAD_STREAM_URI", Bundle.EMPTY)
        val COMMAND_LOAD_PLAYLIST_URI =
            SessionCommand("dev.crazo7924.onlymusic.player.LOAD_PLAYLIST_URI", Bundle.EMPTY)
        val COMMAND_ENQUEUE_URI =
            SessionCommand("dev.crazo7924.onlymusic.player.ENQUEUE_URI", Bundle.EMPTY)

        val COMMAND_ENQUEUE_NEXT_URI =
            SessionCommand("dev.crazo7924.onlymusic.player.ENQUEUE_NEXT_URI", Bundle.EMPTY)
        val COMMAND_ENQUEUE_PLAYLIST_URI =
            SessionCommand("dev.crazo7924.onlymusic.player.ENQUEUE_PLAYLIST_URI", Bundle.EMPTY)

        val COMMAND_ENQUEUE_RADIO =
            SessionCommand("dev.crazo7924.onlymusic.player.START_RADIO", Bundle.EMPTY)

        val COMMAND_LOAD_MORE_QUEUE =
            SessionCommand("dev.crazo7924.onlymusic.player.LOAD_MORE_QUEUE", Bundle.EMPTY)

        // Keys for Bundle arguments
        const val KEY_URI = "KEY_URI"
        const val KEY_PLAYLIST_URI = "KEY_PLAYLIST_URI"
        const val KEY_PLAY_WHEN_READY = "KEY_PLAY_WHEN_READY"
        const val KEY_MEDIA_ID = "KEY_MEDIA_ID"
        const val KEY_TITLE = "KEY_TITLE"
        const val KEY_ARTIST = "KEY_ARTIST"
        const val KEY_THUMBNAIL_URI = "KEY_THUMBNAIL_URI"
        const val KEY_DURATION_MS = "KEY_DURATION_MS"
        const val KEY_ARTIST_IDS = "KEY_ARTIST_IDS"
        const val KEY_ARTIST_NAMES = "KEY_ARTIST_NAMES"

        fun buildStreamCommandBundle(
            item: MediaListItem,
            playWhenReady: Boolean? = null,
        ): Bundle = Bundle().apply {
            putString(KEY_URI, item.mediaUri)
            putString(KEY_MEDIA_ID, item.id)
            putString(KEY_TITLE, item.title)
            putString(KEY_ARTIST, item.artist)
            putString(KEY_THUMBNAIL_URI, item.thumbnailUri)
            item.duration?.let { putLong(KEY_DURATION_MS, it) }
            if (item.artists.isNotEmpty()) {
                putStringArrayList(KEY_ARTIST_IDS, ArrayList(item.artists.map { it.id.orEmpty() }))
                putStringArrayList(KEY_ARTIST_NAMES, ArrayList(item.artists.map { it.name }))
            }
            if (playWhenReady != null) {
                putBoolean(KEY_PLAY_WHEN_READY, playWhenReady)
            }
        }

        // Intent Extras for onStartCommand (for initial media loading)
        const val EXTRA_INITIAL_STREAM_URI = "EXTRA_INITIAL_STREAM_URI"
        const val EXTRA_INITIAL_PLAYLIST_URI = "EXTRA_INITIAL_PLAYLIST_URI"
        const val EXTRA_INITIAL_AUTO_PLAY = "EXTRA_INITIAL_AUTO_PLAY" // Boolean

        private const val SAVE_QUEUE_DEBOUNCE_MS = 1000L
    }

    private lateinit var exoPlayer: ExoPlayer

    @Inject
    lateinit var mediaRepository: MediaRepository

    @Inject
    lateinit var queueRepository: QueueRepository

    @Inject
    lateinit var recentsRepository: RecentsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val streamUrlCache = StreamUrlCache()
    private lateinit var mediaSession: MediaSession
    private lateinit var mediaSessionCallback: PlayerMediaSessionCallback
    private lateinit var customCommandHandler: PlayerCustomCommandHandler

    private var recentJob: Job? = null
    private var saveQueueJob: Job? = null
    private var currentMediaItemForRecent: MediaItem? = null

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            super.onMediaItemTransition(mediaItem, reason)
            resetRecentTimer(mediaItem)
            saveCurrentQueueState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            super.onIsPlayingChanged(isPlaying)
            if (isPlaying) {
                val currentMedia = exoPlayer.currentMediaItem
                if (recentJob == null && currentMedia != null && currentMedia != currentMediaItemForRecent) {
                    startRecentTimer(currentMedia)
                }
            } else if (!exoPlayer.playWhenReady) {
                recentJob?.cancel()
                recentJob = null
                saveCurrentQueueState()
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            super.onTimelineChanged(timeline, reason)
            saveCurrentQueueState()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            super.onPositionDiscontinuity(oldPosition, newPosition, reason)
            saveCurrentQueueState()
        }
    }

    private fun captureQueueSnapshot(): Triple<List<MediaListItem>, Int, Long>? {
        if (!::exoPlayer.isInitialized) return null
        val count = exoPlayer.mediaItemCount
        val items = ArrayList<MediaListItem>(count)
        for (i in 0 until count) {
            items.add(exoPlayer.getMediaItemAt(i).toMediaListItem())
        }
        val activeIndex = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
        val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        return Triple(items, activeIndex, positionMs)
    }

    private fun saveCurrentQueueState() {
        if (!::exoPlayer.isInitialized) return
        saveQueueJob?.cancel()
        saveQueueJob = serviceScope.launch {
            delay(SAVE_QUEUE_DEBOUNCE_MS.milliseconds)
            val snapshot = captureQueueSnapshot() ?: return@launch
            queueRepository.saveQueue(snapshot.first, snapshot.second, snapshot.third)
        }
    }

    private fun restoreQueueState() {
        serviceScope.launch {
            val savedQueue = queueRepository.getSavedQueue() ?: return@launch
            if (savedQueue.items.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    val mediaItems = savedQueue.items.map { it.toMediaItem() }
                    exoPlayer.setMediaItems(
                        mediaItems,
                        savedQueue.activeIndex.coerceIn(0, mediaItems.size - 1),
                        savedQueue.positionMs
                    )
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = false
                    Log.d(
                        TAG,
                        "Queue restored with ${mediaItems.size} items at index ${savedQueue.activeIndex}."
                    )
                }
            }
        }
    }

    private fun resetRecentTimer(mediaItem: MediaItem?) {
        recentJob?.cancel()
        recentJob = null
        currentMediaItemForRecent = null
        if (mediaItem != null && (exoPlayer.isPlaying || exoPlayer.playWhenReady)) {
            startRecentTimer(mediaItem)
        }
    }

    private fun startRecentTimer(mediaItem: MediaItem) {
        recentJob = serviceScope.launch {
            delay(3000.milliseconds)
            recentsRepository.saveToRecents(mediaItem.toMediaListItem())
            currentMediaItemForRecent = mediaItem
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(
            DefaultHttpDataSource.Factory(),
            YouTubeStreamUrlResolver(mediaRepository, streamUrlCache),
        )

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingDataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(playerListener)

        customCommandHandler = PlayerCustomCommandHandler(
            exoPlayer,
            mediaRepository,
            streamUrlCache,
            serviceScope,
        )
        mediaSessionCallback = PlayerMediaSessionCallback()

        val activityIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = TaskStackBuilder.create(this).run {
            addNextIntentWithParentStack(activityIntent)
            getPendingIntent(0, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        val mediaSessionBuilder = MediaSession.Builder(this, exoPlayer)
            .setCallback(mediaSessionCallback)
        if (pendingIntent != null) {
            mediaSessionBuilder.setSessionActivity(pendingIntent)
        }
        mediaSession = mediaSessionBuilder.build()

        restoreQueueState()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession =
        mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        Log.d(TAG, "onStartCommand received. Intent: $intent")

        intent?.let {
            val initialStreamUri = it.getStringExtra(EXTRA_INITIAL_STREAM_URI)
            val initialPlaylistUri = it.getStringExtra(EXTRA_INITIAL_PLAYLIST_URI)
            val autoPlay = it.getBooleanExtra(EXTRA_INITIAL_AUTO_PLAY, false)

            when {
                initialStreamUri != null -> {
                    Log.d(
                        TAG,
                        "onStartCommand: Handling initial Stream URI $initialStreamUri, autoPlay: $autoPlay"
                    )
                    customCommandHandler.processLoadStreamUri(initialStreamUri, autoPlay)
                }

                initialPlaylistUri != null -> {
                    Log.d(
                        TAG,
                        "onStartCommand: Handling initial Playlist URI $initialPlaylistUri, autoPlay: $autoPlay"
                    )
                    customCommandHandler.processLoadPlaylistUri(initialPlaylistUri, autoPlay)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        saveQueueJob?.cancel()
        val finalSnapshot = captureQueueSnapshot()
        if (finalSnapshot != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                queueRepository.saveQueue(
                    finalSnapshot.first,
                    finalSnapshot.second,
                    finalSnapshot.third
                )
            }
        }
        mediaSession.release()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private inner class PlayerMediaSessionCallback : MediaSession.Callback {

        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            Log.d(TAG, "MediaSession.Callback: onConnect from ${controller.packageName}")
            val availableSessionCommands = SessionCommands.Builder()
                .addSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.commands)
                .add(COMMAND_LOAD_STREAM_URI)
                .add(COMMAND_LOAD_PLAYLIST_URI)
                .add(COMMAND_ENQUEUE_URI)
                .add(COMMAND_ENQUEUE_NEXT_URI)
                .add(COMMAND_ENQUEUE_PLAYLIST_URI)
                .add(COMMAND_ENQUEUE_RADIO)
                .add(COMMAND_LOAD_MORE_QUEUE)
                .build()

            return AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(availableSessionCommands)
                .build()
        }

        @OptIn(UnstableApi::class)
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            Log.d(
                TAG,
                "onCustomCommand: ${customCommand.customAction} from ${controller.packageName}"
            )
            val handled = customCommandHandler.handleCustomCommand(customCommand, args)
            val resultCode = if (handled) {
                SessionResult.RESULT_SUCCESS
            } else {
                SessionError.ERROR_BAD_VALUE
            }
            return Futures.immediateFuture(SessionResult(resultCode))
        }
    }
}

private class PlayerCustomCommandHandler(
    private val exoPlayer: ExoPlayer,
    private val mediaRepository: MediaRepository,
    private val streamUrlCache: StreamUrlCache,
    private val serviceScope: CoroutineScope,
) {
    private val isFetchingMore = AtomicBoolean(false)
    private val currentPageState = AtomicReference<PlaylistPageState?>(null)

    fun handleCustomCommand(
        customCommand: SessionCommand,
        args: Bundle,
    ): Boolean {
        return when (customCommand) {
            PlayerService.COMMAND_LOAD_STREAM_URI,
            PlayerService.COMMAND_LOAD_PLAYLIST_URI,
            -> handleLoadCommand(customCommand, args)

            PlayerService.COMMAND_ENQUEUE_URI,
            PlayerService.COMMAND_ENQUEUE_NEXT_URI,
            PlayerService.COMMAND_ENQUEUE_PLAYLIST_URI,
            PlayerService.COMMAND_ENQUEUE_RADIO,
            -> handleEnqueueCommand(customCommand, args)

            PlayerService.COMMAND_LOAD_MORE_QUEUE -> processLoadMoreQueue()

            else -> false
        }
    }

    private fun handleLoadCommand(customCommand: SessionCommand, args: Bundle): Boolean {
        val autoPlay = args.getBoolean(PlayerService.KEY_PLAY_WHEN_READY, false)
        val isPlaylist = customCommand == PlayerService.COMMAND_LOAD_PLAYLIST_URI
        val key = if (isPlaylist) PlayerService.KEY_PLAYLIST_URI else PlayerService.KEY_URI
        val uri = args.getString(key) ?: return false

        if (isPlaylist) {
            return processLoadPlaylistUri(uri, autoPlay)
        }
        val item = args.toMediaListItemOrNull(uri)
        return if (item != null) {
            processLoadMediaItem(item, autoPlay)
        } else {
            processLoadStreamUri(uri, autoPlay)
        }
    }

    private fun handleEnqueueCommand(customCommand: SessionCommand, args: Bundle): Boolean {
        val key = if (customCommand == PlayerService.COMMAND_ENQUEUE_PLAYLIST_URI) {
            PlayerService.KEY_PLAYLIST_URI
        } else {
            PlayerService.KEY_URI
        }
        val uri = args.getString(key) ?: return false
        if (
            customCommand == PlayerService.COMMAND_ENQUEUE_URI ||
            customCommand == PlayerService.COMMAND_ENQUEUE_NEXT_URI
        ) {
            val item = args.toMediaListItemOrNull(uri)
            if (item != null) {
                return processEnqueueMediaItem(customCommand, item)
            }
        }
        return processEnqueue(customCommand, uri)
    }

    private fun processLoadMediaItem(item: MediaListItem, playWhenReady: Boolean): Boolean {
        currentPageState.set(null)
        serviceScope.launch(Dispatchers.Main) {
            exoPlayer.setMediaItem(item.toMediaItem())
            exoPlayer.playWhenReady = playWhenReady
            exoPlayer.prepare()
            Log.d(PlayerService.TAG, "Stream metadata loaded directly. Play when ready: $playWhenReady")
        }
        return true
    }

    private fun processEnqueueMediaItem(command: SessionCommand, item: MediaListItem): Boolean {
        serviceScope.launch(Dispatchers.Main) {
            val index = if (command == PlayerService.COMMAND_ENQUEUE_NEXT_URI) {
                (exoPlayer.currentMediaItemIndex + 1).coerceIn(0, exoPlayer.mediaItemCount)
            } else {
                exoPlayer.mediaItemCount
            }
            exoPlayer.addMediaItem(index, item.toMediaItem())
        }
        return true
    }

    fun processLoadMoreQueue(): Boolean {
        val state = currentPageState.get() ?: run {
            Log.d(
                PlayerService.TAG,
                "Load more queue requested, but no next page state is available."
            )
            return false
        }
        if (!isFetchingMore.compareAndSet(false, true)) {
            Log.d(
                PlayerService.TAG,
                "Load more queue requested, but a fetch is already in progress."
            )
            return false
        }
        serviceScope.launch {
            try {
                Log.d(PlayerService.TAG, "Fetching more items for queue...")
                mediaRepository.loadMorePlaylistItems(state)
                    .onSuccess { page ->
                        if (!currentPageState.compareAndSet(state, page.nextPageState)) {
                            Log.d(
                                PlayerService.TAG,
                                "Queue changed while fetching more items; discarding stale page."
                            )
                            return@onSuccess
                        }
                        if (page.items.isNotEmpty()) {
                            val mediaItemsToAdd = page.items.map { it.toMediaItem() }
                            withContext(Dispatchers.Main) {
                                exoPlayer.addMediaItems(mediaItemsToAdd)
                            }
                            Log.d(
                                PlayerService.TAG,
                                "Added ${mediaItemsToAdd.size} more items to queue."
                            )
                        } else {
                            Log.d(PlayerService.TAG, "No more items to fetch.")
                        }
                    }
                    .onFailure { error ->
                        Log.e(PlayerService.TAG, "Error fetching more items: $error")
                    }
            } finally {
                isFetchingMore.set(false)
            }
        }
        return true
    }

    fun processLoadStreamUri(uri: String, playWhenReady: Boolean): Boolean {
        serviceScope.launch {
            val result = mediaRepository.loadMediaUri(uri)
            result.onSuccess { item ->
                currentPageState.set(null)
                item.mediaUri?.let { streamUrlCache.put(uri, it) }
                withContext(Dispatchers.Main) {
                    exoPlayer.setMediaItem(item.toMediaItem())
                    exoPlayer.playWhenReady = playWhenReady
                    exoPlayer.prepare()
                    Log.d(PlayerService.TAG, "Stream URI loaded. Play when ready: $playWhenReady")
                }
            }.onFailure { error ->
                Log.e(PlayerService.TAG, "Error loading stream URI $uri: $error")
            }
        }
        return true
    }

    fun processLoadPlaylistUri(playlistUri: String, playWhenReady: Boolean): Boolean {
        serviceScope.launch {
            mediaRepository.loadPlaylistUri(playlistUri)
                .onSuccess { page ->
                    if (page.items.isNotEmpty()) {
                        currentPageState.set(page.nextPageState)
                        val mediaItems = page.items.map { it.toMediaItem() }
                        withContext(Dispatchers.Main) {
                            exoPlayer.clearMediaItems()
                            exoPlayer.setMediaItems(mediaItems)
                            exoPlayer.playWhenReady = playWhenReady
                            exoPlayer.prepare()
                            Log.d(PlayerService.TAG, "Playlist URI loaded. Play when ready: $playWhenReady")
                        }
                    } else {
                        Log.w(
                            PlayerService.TAG,
                            "No media items successfully loaded from playlist URI $playlistUri"
                        )
                    }
                }
                .onFailure { error ->
                    Log.e(
                        PlayerService.TAG,
                        "Error loading playlist $playlistUri: $error"
                    )
                }
        }
        return true
    }

    fun processEnqueue(command: SessionCommand, uri: String): Boolean {
        serviceScope.launch {
            when (command) {
                PlayerService.COMMAND_ENQUEUE_URI,
                PlayerService.COMMAND_ENQUEUE_NEXT_URI,
                -> {
                    val result = mediaRepository.loadMediaUri(uri)
                    result.onSuccess { item ->
                        item.mediaUri?.let { streamUrlCache.put(uri, it) }
                        withContext(Dispatchers.Main) {
                            val index = if (command == PlayerService.COMMAND_ENQUEUE_NEXT_URI) {
                                (exoPlayer.currentMediaItemIndex + 1).coerceIn(0, exoPlayer.mediaItemCount)
                            } else {
                                exoPlayer.mediaItemCount
                            }
                            exoPlayer.addMediaItem(index, item.toMediaItem())
                        }
                    }.onFailure { error ->
                        Log.e(PlayerService.TAG, "Error enqueueing URI $uri: $error")
                    }
                }

                PlayerService.COMMAND_ENQUEUE_PLAYLIST_URI -> {
                    mediaRepository.loadPlaylistUri(uri)
                        .onSuccess { page ->
                            if (page.items.isNotEmpty()) {
                                val mediaItems = page.items.map { it.toMediaItem() }
                                withContext(Dispatchers.Main) { exoPlayer.addMediaItems(mediaItems) }
                            }
                        }
                        .onFailure { error ->
                            Log.e(PlayerService.TAG, "Error enqueueing playlist URI $uri: $error")
                        }
                }

                PlayerService.COMMAND_ENQUEUE_RADIO -> {
                    mediaRepository.loadAutoPlaylistUri(uri)
                        .onSuccess { page ->
                            // Radio replaces the active pagination source so load-more continues the mix.
                            currentPageState.set(page.nextPageState)
                            if (page.items.isNotEmpty()) {
                                val mediaItems = page.items.map { it.toMediaItem() }
                                withContext(Dispatchers.Main) { exoPlayer.addMediaItems(mediaItems) }
                            }
                        }
                        .onFailure { error ->
                            Log.e(PlayerService.TAG, "Error loading radio URI $uri: $error")
                        }
                }
            }
        }
        return true
    }
}

private fun Bundle.toMediaListItemOrNull(uri: String): MediaListItem? {
    val mediaId = getString(PlayerService.KEY_MEDIA_ID)?.takeIf { it.isNotBlank() } ?: return null
    val ids = getStringArrayList(PlayerService.KEY_ARTIST_IDS).orEmpty()
    val names = getStringArrayList(PlayerService.KEY_ARTIST_NAMES).orEmpty()
    val artists = names.mapIndexedNotNull { index, name ->
        name.takeIf { it.isNotBlank() }?.let {
            ArtistRef(
                id = ids.getOrNull(index)?.takeIf { id -> id.isNotBlank() },
                name = it,
            )
        }
    }
    val duration = if (containsKey(PlayerService.KEY_DURATION_MS)) {
        getLong(PlayerService.KEY_DURATION_MS)
    } else {
        0L
    }
    return MediaListItem(
        id = mediaId,
        title = getString(PlayerService.KEY_TITLE),
        artist = getString(PlayerService.KEY_ARTIST),
        infoType = MediaInfoType.STREAM,
        thumbnailUri = getString(PlayerService.KEY_THUMBNAIL_URI),
        mediaUri = uri,
        duration = duration,
        artists = artists,
    )
}
