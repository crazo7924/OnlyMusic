/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlayerViewModelTest {

    private lateinit var viewModel: PlayerViewModel

    @Before
    fun setup() {
        viewModel = PlayerViewModel()
    }

    @Test
    fun `updatePosition updates playbackPositionMs flow`() {
        viewModel.updatePosition(1500L)
        assertEquals(1500L, viewModel.playbackPositionMs.value)
    }

    @Test
    fun `updateDuration updates uiState duration`() {
        viewModel.updateDuration(5000L)
        assertEquals(5000L, viewModel.uiState.value.duration)
    }

    @Test
    fun `setError updates uiState correctly`() {
        val errorMsg = "Network Timeout"
        viewModel.setError(errorMsg)
        assertEquals(PlaybackState.ERROR, viewModel.uiState.value.playbackState)
        assertEquals(errorMsg, viewModel.uiState.value.errorMessage)
    }

    @Test
    fun `updateStateFromPlayer maps playing state correctly`() {
        val player = mockk<Player>()
        val mockTimeline = mockk<Timeline>()

        every { player.playbackState } returns Player.STATE_READY
        every { player.playWhenReady } returns true
        every { player.currentMediaItem } returns null
        every { player.currentMediaItemIndex } returns 0
        every { mockTimeline.windowCount } returns 0
        every { player.currentTimeline } returns mockTimeline
        every { player.currentPosition } returns 1000L
        every { player.duration } returns 5000L
        every { player.playerError } returns null

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.PLAYING, viewModel.uiState.value.playbackState)
        assertEquals(1000L, viewModel.playbackPositionMs.value)
        assertEquals(5000L, viewModel.uiState.value.duration)
    }

    @Test
    fun `updateStateFromPlayer maps paused state correctly`() {
        val player = mockk<Player>()
        val mockTimeline = mockk<Timeline>()

        every { player.playbackState } returns Player.STATE_READY
        every { player.playWhenReady } returns false
        every { player.currentMediaItem } returns null
        every { player.currentMediaItemIndex } returns 0
        every { mockTimeline.windowCount } returns 0
        every { player.currentTimeline } returns mockTimeline
        every { player.currentPosition } returns 1000L
        every { player.duration } returns 5000L
        every { player.playerError } returns null

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.PAUSED, viewModel.uiState.value.playbackState)
    }

    @Test
    fun `updateStateFromPlayer preserves buffering state even when playWhenReady is true`() {
        val player = mockPlayer(playbackState = Player.STATE_BUFFERING, playWhenReady = true)

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.LOADING, viewModel.uiState.value.playbackState)
    }

    @Test
    fun `updateStateFromPlayer preserves ended state`() {
        val player = mockPlayer(playbackState = Player.STATE_ENDED, playWhenReady = true)

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.STOPPED, viewModel.uiState.value.playbackState)
    }

    @Test
    fun `updateStateFromPlayer preserves idle state`() {
        val player = mockPlayer(playbackState = Player.STATE_IDLE, playWhenReady = false)

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.INITIAL, viewModel.uiState.value.playbackState)
    }

    @Test
    fun `updateStateFromPlayer maps playerError to ERROR state`() {
        val error = mockk<PlaybackException>()
        every { error.message } returns "Stream failed"
        val player = mockPlayer(playbackState = Player.STATE_IDLE, playWhenReady = true, error = error)

        viewModel.updateStateFromPlayer(player)

        assertEquals(PlaybackState.ERROR, viewModel.uiState.value.playbackState)
        assertEquals("Stream failed", viewModel.uiState.value.errorMessage)
    }

    private fun mockPlayer(
        playbackState: Int,
        playWhenReady: Boolean,
        error: PlaybackException? = null,
    ): Player {
        val player = mockk<Player>()
        val mockTimeline = mockk<Timeline>()
        every { player.playbackState } returns playbackState
        every { player.playWhenReady } returns playWhenReady
        every { player.currentMediaItem } returns null
        every { player.currentMediaItemIndex } returns 0
        every { mockTimeline.windowCount } returns 0
        every { player.currentTimeline } returns mockTimeline
        every { player.currentPosition } returns DEFAULT_POSITION_MS
        every { player.duration } returns DEFAULT_DURATION_MS
        every { player.playerError } returns error
        return player
    }

    private companion object {
        const val DEFAULT_POSITION_MS = 1000L
        const val DEFAULT_DURATION_MS = 5000L
    }
}
