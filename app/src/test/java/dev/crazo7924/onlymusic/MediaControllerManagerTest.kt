/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic

import android.content.Context
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.media3.common.FlagSet
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.google.common.util.concurrent.Futures
import dev.crazo7924.onlymusic.features.player.PlayerViewModel
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MediaControllerManagerTest {

    private lateinit var mediaControllerManager: MediaControllerManager
    private val context: Context = RuntimeEnvironment.getApplication()
    private val playerViewModel: PlayerViewModel = mockk(relaxed = true)
    private val lifecycleScope: LifecycleCoroutineScope = mockk(relaxed = true)

    @Before
    fun setup() {
        mediaControllerManager = MediaControllerManager(context, playerViewModel, lifecycleScope)
    }

    @Test
    fun `initialize connects to MediaSession and adds listener`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val mockController = mockk<MediaController>(relaxed = true)
        val future = Futures.immediateFuture(mockController)

        every { mockBuilder.buildAsync() } returns future

        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()

        verify { playerViewModel.updateStateFromPlayer(mockController) }
        verify { mockController.addListener(any<Player.Listener>()) }
        assert(mediaControllerManager.getController() != null)
    }

    @Test
    fun `initialize handles failed future without crashing`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val failedFuture = Futures.immediateFailedFuture<MediaController>(RuntimeException("boom"))
        every { mockBuilder.buildAsync() } returns failedFuture
        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()

        assertNull(mediaControllerManager.getController())
    }

    @Test
    fun `release disconnects controller and removes listener`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val mockController = mockk<MediaController>(relaxed = true)
        val future = Futures.immediateFuture(mockController)
        val listenerSlot = slot<Player.Listener>()

        every { mockBuilder.buildAsync() } returns future
        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()
        verify { mockController.addListener(capture(listenerSlot)) }

        mediaControllerManager.release()

        verify { mockController.removeListener(listenerSlot.captured) }
        verify { mockController.release() }
        assertNull(mediaControllerManager.getController())
    }

    @Test
    fun `listener updates view model on relevant events only`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val mockController = mockk<MediaController>(relaxed = true)
        val future = Futures.immediateFuture(mockController)
        val listenerSlot = slot<Player.Listener>()

        every { mockBuilder.buildAsync() } returns future
        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()
        verify { mockController.addListener(capture(listenerSlot)) }
        clearMocks(playerViewModel, answers = false)

        val volumeEvent = Player.Events(FlagSet.Builder().add(Player.EVENT_VOLUME_CHANGED).build())
        listenerSlot.captured.onEvents(mockController, volumeEvent)
        verify(exactly = 0) { playerViewModel.updateStateFromPlayer(any()) }

        val playbackEvent = Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build())
        listenerSlot.captured.onEvents(mockController, playbackEvent)
        verify(exactly = 1) { playerViewModel.updateStateFromPlayer(mockController) }
    }

    @Test
    fun `listener updates view model on isPlaying change event`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val mockController = mockk<MediaController>(relaxed = true)
        val future = Futures.immediateFuture(mockController)
        val listenerSlot = slot<Player.Listener>()

        every { mockBuilder.buildAsync() } returns future
        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()
        verify { mockController.addListener(capture(listenerSlot)) }
        clearMocks(playerViewModel, answers = false)

        val playingEvent = Player.Events(FlagSet.Builder().add(Player.EVENT_IS_PLAYING_CHANGED).build())
        listenerSlot.captured.onEvents(mockController, playingEvent)
        verify(exactly = 1) { playerViewModel.updateStateFromPlayer(mockController) }
    }

    @Test
    fun `listener updates view model on media item transition event`() {
        val mockBuilder = mockk<MediaController.Builder>()
        val mockController = mockk<MediaController>(relaxed = true)
        val future = Futures.immediateFuture(mockController)
        val listenerSlot = slot<Player.Listener>()

        every { mockBuilder.buildAsync() } returns future
        mediaControllerManager.mediaControllerBuilderFactory = { _, _ -> mockBuilder }

        mediaControllerManager.initialize()
        verify { mockController.addListener(capture(listenerSlot)) }
        clearMocks(playerViewModel, answers = false)

        val transitionEvent = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_ITEM_TRANSITION).build())
        listenerSlot.captured.onEvents(mockController, transitionEvent)
        verify(exactly = 1) { playerViewModel.updateStateFromPlayer(mockController) }
    }
}
