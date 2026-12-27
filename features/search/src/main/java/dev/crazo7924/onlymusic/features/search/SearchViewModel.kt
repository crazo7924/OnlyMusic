/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.features.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.SearchRepository
import dev.crazo7924.onlymusic.data.repository.RecentsRepository
import dev.crazo7924.onlymusic.data.repository.SearchHistoryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

private const val SUGGESTIONS_DEBOUNCE_MS = 300L

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val searchHistoryRepository: SearchHistoryRepository,
    private val recentsRepository: RecentsRepository,
) : ViewModel() {

    val minQueryLength: Int = 2

    private val _uiState = MutableStateFlow(
        SearchUiState(
            query = "",
            searchState = SearchState.INITIAL,
            suggestions = listOf()
        )
    )
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var suggestionsJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            recentsRepository.getRecentSongs().collect { songs ->
                _uiState.update { it.copy(recentSongs = songs) }
            }
        }
        viewModelScope.launch {
            searchHistoryRepository.getRecentQueries().collect { queries ->
                _uiState.update { it.copy(recentQueries = queries) }
            }
        }
    }

    fun updateQueryFrom(updatedValue: String) {
        suggestionsJob?.cancel()
        _uiState.update { it.copy(query = updatedValue) }

        if (updatedValue.isBlank()) {
            searchJob?.cancel()
            searchJob = null
            _uiState.update {
                it.copy(
                    querySuggestions = emptyList(),
                    searchState = SearchState.INITIAL,
                    suggestions = emptyList()
                )
            }
            return
        }

        if (updatedValue.length < minQueryLength) {
            _uiState.update { it.copy(querySuggestions = emptyList()) }
            return
        }

        suggestionsJob = viewModelScope.launch {
            delay(SUGGESTIONS_DEBOUNCE_MS.milliseconds)
            val result = searchRepository.getSearchSuggestions(updatedValue)
            result.onSuccess { suggestions ->
                if (_uiState.value.query == updatedValue) {
                    _uiState.update { it.copy(querySuggestions = suggestions) }
                }
            }
        }
    }

    fun deleteRecentQuery(query: String) {
        viewModelScope.launch {
            searchHistoryRepository.deleteRecentQuery(query)
        }
    }

    fun onQuerySelected(query: String) {
        suggestionsJob?.cancel()
        suggestionsJob = null
        _uiState.update { it.copy(query = query, querySuggestions = emptyList()) }
        search()
    }

    fun search() {
        searchJob?.cancel()
        val currentQuery = uiState.value.query.trim()
        if (currentQuery.length < minQueryLength) {
            _uiState.update {
                it.copy(suggestions = emptyList(), searchState = SearchState.INITIAL)
            }
            return
        }

        _uiState.update {
            it.copy(
                suggestions = emptyList(),
                searchState = SearchState.SEARCHING
            )
        }

        viewModelScope.launch {
            searchHistoryRepository.addRecentQuery(currentQuery)
        }

        searchJob = viewModelScope.launch {
            val collected = mutableListOf<MediaListItem>()
            var hasError = false
            searchRepository.search(currentQuery).collect { resultItem ->
                resultItem
                    .onSuccess { media -> collected.add(media) }
                    .onFailure { hasError = true }
            }

            if (collected.isEmpty()) {
                _uiState.update {
                    it.copy(
                        suggestions = emptyList(),
                        searchState = if (hasError) SearchState.ERROR else SearchState.EMPTY
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    suggestions = collected.toList(),
                    searchState = SearchState.SUCCESS
                )
            }
        }
    }
}
