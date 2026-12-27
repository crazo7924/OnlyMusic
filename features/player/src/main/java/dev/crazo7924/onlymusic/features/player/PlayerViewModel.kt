/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.player

import androidx.lifecycle.ViewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(value = PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackPositionMs = MutableStateFlow(0L)
    val playbackPositionMs: StateFlow<Long> = _playbackPositionMs.asStateFlow()

    fun updatePosition(position: Long) {
        _playbackPositionMs.value = position.coerceAtLeast(0L)
    }

    fun updateDuration(duration: Long) {
        val clamped = duration.coerceAtLeast(0L)
        if (_uiState.value.duration != clamped) {
            _uiState.update {
                it.copy(duration = clamped)
            }
        }
    }

    fun setError(errorMessage: String?) {
        _uiState.update {
            it.copy(playbackState = PlaybackState.ERROR, errorMessage = errorMessage)
        }
    }

    /**
     * Updates the various state values from the player object itself.
     *
     * Note that [Player.playbackState] cannot tell about the pause state
     * hence it must be handled separately using [Player.playWhenReady].
     */
    fun updateStateFromPlayer(player: Player) {
        val mappedState = when {
            player.playerError != null -> PlaybackState.ERROR
            player.playbackState == Player.STATE_BUFFERING -> PlaybackState.LOADING
            player.playbackState == Player.STATE_ENDED -> PlaybackState.STOPPED
            player.playbackState == Player.STATE_IDLE -> PlaybackState.INITIAL
            player.playWhenReady -> PlaybackState.PLAYING
            else -> PlaybackState.PAUSED
        }

        _playbackPositionMs.value = player.currentPosition.coerceAtLeast(0L)
        _uiState.update {
            it.copy(
                playbackState = mappedState,
                media = player.currentMediaItem,
                currentMediaItemIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                queue = player.currentTimeline.toMediaItems(),
                duration = player.duration.coerceAtLeast(0L),
                errorMessage = player.playerError?.message,
            )
        }
    }
}

private fun Timeline.toMediaItems(): List<MediaItem> {
    val count = windowCount
    if (count <= 0) return emptyList()
    val mediaItems = ArrayList<MediaItem>(count)
    val window = Timeline.Window()
    for (i in 0 until count) {
        getWindow(i, window)
        mediaItems.add(window.mediaItem)
    }
    return mediaItems
}
