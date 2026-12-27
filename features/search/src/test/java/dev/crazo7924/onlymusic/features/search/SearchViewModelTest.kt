/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.search

import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.data.repository.RecentsRepository
import dev.crazo7924.onlymusic.data.repository.SearchHistoryRepository
import dev.crazo7924.onlymusic.data.repository.SearchRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.InfoItem

@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private lateinit var viewModel: SearchViewModel
    private val searchRepository: SearchRepository = mockk(relaxed = true)
    private val searchHistoryRepository: SearchHistoryRepository = mockk(relaxed = true)
    private val recentsRepository: RecentsRepository = mockk(relaxed = true)
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        coEvery { recentsRepository.getRecentSongs() } returns flowOf(emptyList())
        coEvery { searchHistoryRepository.getRecentQueries() } returns flowOf(listOf("rock", "jazz"))
        coEvery { searchRepository.getSearchSuggestions(any()) } returns Result.success(emptyList())
        viewModel = SearchViewModel(searchRepository, searchHistoryRepository, recentsRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads recent queries into state`() = runTest {
        advanceUntilIdle()
        assertEquals(listOf("rock", "jazz"), viewModel.uiState.value.recentQueries)
    }

    @Test
    fun `updateQueryFrom fetches search suggestions`() = runTest {
        val query = "hello"
        val expectedSuggestions = listOf("hello world", "hello darkness")
        coEvery { searchRepository.getSearchSuggestions(query) } returns Result.success(expectedSuggestions)

        viewModel.updateQueryFrom(query)
        advanceUntilIdle()

        assertEquals("hello", viewModel.uiState.value.query)
        assertEquals(expectedSuggestions, viewModel.uiState.value.querySuggestions)
    }

    @Test
    fun `search adds query to recent queries history`() = runTest {
        val testQuery = "test"
        val mockItem = MediaListItem(
            id = "1",
            title = "Test Song",
            artist = "Test Artist",
            infoType = InfoItem.InfoType.STREAM,
            thumbnailUri = "dummy",
            duration = 1000L
        )
        coEvery { searchRepository.search(testQuery) } returns flowOf(Result.success(mockItem))

        viewModel.updateQueryFrom(testQuery)
        viewModel.search()
        advanceUntilIdle()

        coVerify { searchHistoryRepository.addRecentQuery(testQuery) }
    }

    @Test
    fun `deleteRecentQuery triggers repository deletion`() = runTest {
        viewModel.deleteRecentQuery("rock")
        advanceUntilIdle()

        coVerify { searchHistoryRepository.deleteRecentQuery("rock") }
    }

    @Test
    fun `search with short query resets state`() {
        viewModel.updateQueryFrom("a")
        viewModel.search()

        assertEquals(SearchState.INITIAL, viewModel.uiState.value.searchState)
        assertEquals(emptyList<MediaListItem>(), viewModel.uiState.value.suggestions)
        coVerify(exactly = 0) { searchRepository.search(any()) }
    }

    @Test
    fun `search with valid query updates state to SUCCESS`() = runTest {
        val testQuery = "test"
        val mockItem = MediaListItem(
            id = "1",
            title = "Test Song",
            artist = "Test Artist",
            infoType = InfoItem.InfoType.STREAM,
            thumbnailUri = "dummy",
            duration = 1000L
        )
        val mockFlow = flowOf(Result.success(mockItem))

        coEvery { searchRepository.search(testQuery) } returns mockFlow

        viewModel.updateQueryFrom(testQuery)
        viewModel.search()

        assertEquals(SearchState.SEARCHING, viewModel.uiState.value.searchState)

        advanceUntilIdle() // let the coroutine finish

        assertEquals(SearchState.SUCCESS, viewModel.uiState.value.searchState)
        assertEquals(listOf(mockItem), viewModel.uiState.value.suggestions)
    }

    @Test
    fun `search with empty results updates state to EMPTY`() = runTest {
        val testQuery = "empty"
        // Return an empty flow (no elements collected)
        coEvery { searchRepository.search(testQuery) } returns flowOf()

        viewModel.updateQueryFrom(testQuery)
        viewModel.search()

        advanceUntilIdle()

        assertEquals(SearchState.EMPTY, viewModel.uiState.value.searchState)
    }

    @Test
    fun `search with failure and no results updates state to ERROR`() = runTest {
        val testQuery = "broken"
        coEvery { searchRepository.search(testQuery) } returns flowOf(
            Result.failure(RuntimeException("Network error"))
        )

        viewModel.updateQueryFrom(testQuery)
        viewModel.search()

        advanceUntilIdle()

        assertEquals(SearchState.ERROR, viewModel.uiState.value.searchState)
    }

    @Test
    fun `updateQueryFrom with short query clears suggestions and does not fetch`() = runTest {
        val shortQuery = "a"

        viewModel.updateQueryFrom(shortQuery)
        advanceUntilIdle()

        assertEquals(shortQuery, viewModel.uiState.value.query)
        assertEquals(emptyList<String>(), viewModel.uiState.value.querySuggestions)
        coVerify(exactly = 0) { searchRepository.getSearchSuggestions(any()) }
    }

    @Test
    fun `onQuerySelected updates query and triggers search`() = runTest {
        val query = "jazz"
        val mockItem = MediaListItem(
            id = "1",
            title = "Jazz Song",
            artist = "Jazz Artist",
            infoType = InfoItem.InfoType.STREAM,
            thumbnailUri = "dummy",
            duration = 1000L
        )
        coEvery { searchRepository.search(query) } returns flowOf(Result.success(mockItem))

        viewModel.onQuerySelected(query)
        advanceUntilIdle()

        assertEquals(query, viewModel.uiState.value.query)
        coVerify { searchRepository.search(query) }
        coVerify(exactly = 0) { searchRepository.getSearchSuggestions(query) }
        assertEquals(SearchState.SUCCESS, viewModel.uiState.value.searchState)
    }

    @Test
    fun `updateQueryFrom debounces suggestion requests`() = runTest {
        coEvery { searchRepository.getSearchSuggestions("abc") } returns Result.success(listOf("abc song"))

        viewModel.updateQueryFrom("ab")
        viewModel.updateQueryFrom("abc")
        advanceUntilIdle()

        coVerify(exactly = 0) { searchRepository.getSearchSuggestions("ab") }
        coVerify(exactly = 1) { searchRepository.getSearchSuggestions("abc") }
    }
}
