/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dev.crazo7924.onlymusic.features.player.PlayerViewModel
import dev.crazo7924.onlymusic.service.PlayerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutionException
import kotlin.time.Duration.Companion.milliseconds

class MediaControllerManager(
    context: Context,
    private val playerViewModel: PlayerViewModel,
    private val lifecycleScope: LifecycleCoroutineScope,
) {
    private val appContext: Context = context.applicationContext ?: context

    // For testing
    internal var mediaControllerBuilderFactory: (Context, SessionToken) -> MediaController.Builder =
        { ctx, sessionToken ->
            MediaController.Builder(ctx, sessionToken)
        }

    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var connectedController: MediaController? = null
    private var playerListener: PlayerListener? = null

    fun initialize() {
        if (mediaControllerFuture != null) {
            return
        }

        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, PlayerService::class.java)
        )

        val future = mediaControllerBuilderFactory(appContext, sessionToken).buildAsync()
        mediaControllerFuture = future
        future.addListener(
            {
                val mediaController = try {
                    future.get()
                } catch (e: ExecutionException) {
                    Log.e(TAG, "Failed to connect MediaController", e)
                    if (mediaControllerFuture === future) {
                        mediaControllerFuture = null
                    }
                    return@addListener
                } catch (_: CancellationException) {
                    if (mediaControllerFuture === future) {
                        mediaControllerFuture = null
                    }
                    return@addListener
                } ?: return@addListener

                Log.d(TAG, "MediaController connected.")
                connectedController = mediaController

                // Initial state that might have been missed before connection
                playerViewModel.updateStateFromPlayer(mediaController)

                val listener = PlayerListener(playerViewModel, lifecycleScope)
                playerListener = listener
                mediaController.addListener(listener)
                if (mediaController.isPlaying) {
                    listener.startPositionUpdates(mediaController)
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    fun release() {
        playerListener?.let { listener ->
            listener.stopPositionUpdates()
            connectedController?.removeListener(listener)
        }
        playerListener = null
        connectedController = null
        mediaControllerFuture?.let {
            MediaController.releaseFuture(it)
            Log.d(TAG, "MediaController released.")
        }
        mediaControllerFuture = null
    }

    fun getController(): MediaController? {
        val future = mediaControllerFuture?.takeIf { it.isDone } ?: return null
        return runCatching { future.get() }.getOrNull()
    }

    private class PlayerListener(
        private val playerViewModel: PlayerViewModel,
        private val coroutineScope: LifecycleCoroutineScope,
    ) : Player.Listener {

        private var positionUpdateJob: Job? = null

        fun stopPositionUpdates() {
            positionUpdateJob?.cancel()
            positionUpdateJob = null
        }

        fun startPositionUpdates(player: Player) {
            stopPositionUpdates() // Ensure only one job is running
            positionUpdateJob = coroutineScope.launch {
                while (isActive) {
                    // ALWAYS use the 'player' instance from the listener context
                    playerViewModel.updatePosition(player.currentPosition.coerceAtLeast(0L))
                    playerViewModel.updateDuration(player.duration.coerceAtLeast(0L))
                    delay(UPDATE_DELAY.milliseconds)
                }
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            super.onEvents(player, events)

            if (events.containsAny(*STATE_UPDATE_EVENTS)) {
                playerViewModel.updateStateFromPlayer(player)
            }

            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                if (player.isPlaying) {
                    startPositionUpdates(player)
                } else {
                    stopPositionUpdates()
                }
            }
            if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                // If the player stops or ends, stop polling for position.
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    stopPositionUpdates()
                }
            }
            if (events.contains(Player.EVENT_PLAYER_ERROR)) {
                Log.e(TAG, "Listener: onPlayerError", player.playerError)
                playerViewModel.setError(player.playerError?.message)
                stopPositionUpdates()
            }
        }
    }

    companion object {
        private const val TAG = "MediaControllerManager"
        const val UPDATE_DELAY = 500L
        private val STATE_UPDATE_EVENTS = intArrayOf(
            Player.EVENT_PLAYBACK_STATE_CHANGED,
            Player.EVENT_PLAY_WHEN_READY_CHANGED,
            Player.EVENT_IS_PLAYING_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_PLAYER_ERROR,
        )
    }
}
