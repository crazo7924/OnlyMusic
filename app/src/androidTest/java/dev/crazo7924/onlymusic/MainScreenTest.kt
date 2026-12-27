/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.crazo7924.onlymusic.features.player.PlayerUiState
import dev.crazo7924.onlymusic.features.player.PlayerViewModel
import dev.crazo7924.onlymusic.features.search.SearchUiState
import dev.crazo7924.onlymusic.features.search.SearchViewModel
import dev.crazo7924.onlymusic.ui.main.MainScreen
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun renderMainScreen_initialStates() {
        val mediaControllerManager: MediaControllerManager = mockk(relaxed = true)
        val playerViewModel: PlayerViewModel = mockk(relaxed = true)
        val searchViewModel: SearchViewModel = mockk(relaxed = true)

        every { playerViewModel.uiState } returns MutableStateFlow(PlayerUiState())
        every { playerViewModel.playbackPositionMs } returns MutableStateFlow(0L)
        every { searchViewModel.uiState } returns MutableStateFlow(SearchUiState())

        composeTestRule.setContent {
            MainScreen(
                playerViewModel = playerViewModel,
                searchViewModel = searchViewModel,
                mediaControllerManager = mediaControllerManager
            )
        }

        // Verify Search UI is displayed by checking for its placeholder text
        composeTestRule.onNodeWithText("Recently played").assertIsDisplayed()
    }

    @Test
    fun bottomSheet_expandsAndStaysCollapsed() {
        val mediaControllerManager: MediaControllerManager = mockk(relaxed = true)
        val playerViewModel: PlayerViewModel = mockk(relaxed = true)
        val searchViewModel: SearchViewModel = mockk(relaxed = true)

        every { playerViewModel.uiState } returns MutableStateFlow(PlayerUiState())
        every { playerViewModel.playbackPositionMs } returns MutableStateFlow(0L)
        every { searchViewModel.uiState } returns MutableStateFlow(SearchUiState())

        composeTestRule.setContent {
            MainScreen(
                playerViewModel = playerViewModel,
                searchViewModel = searchViewModel,
                mediaControllerManager = mediaControllerManager
            )
        }

        composeTestRule.onNodeWithText("Nothing is playing").assertIsDisplayed()
        composeTestRule.onNodeWithText("Nothing is playing").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("Collapse the player").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Collapse the player").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Nothing is playing").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Collapse the player").assertDoesNotExist()
    }
}
